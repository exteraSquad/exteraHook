/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 *
 * Licensed under the GNU LGPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

#include <jni.h>

#include <algorithm>
#include <charconv>
#include <cstring>
#include <fcntl.h>
#include <mutex>
#include <sys/syscall.h>
#include <unistd.h>
#include <optional>
#include <string_view>
#include <string>
#include <vector>

#include <lsplant.hpp>

#include "common/jni_util.h"
#include "common/log.h"
#include "jni/natives.h"
#include "partial/art_access.h"
#include "partial/dex_patcher.h"
#include "partial/dex_validator.h"
#include "slicer/dex_format.h"
#include "partial/partial_jni.h"
#include "policy/target_blacklist.h"

namespace exterahook::partial {

namespace {

constexpr const char *kNativeClass = "com/exteragram/hook/partial/PartialNative";
constexpr std::string_view kGeneratedPackage = "com.exteragram.hook.partial.gen.";
constexpr uint32_t kAccPublic = 0x0001;
constexpr uint32_t kAccSkipAccessChecks = 0x00080000;

void ThrowState(JNIEnv *env, const std::string &message) {
    jni::LocalRef<jclass> type(env, env->FindClass("java/lang/IllegalStateException"));
    if (type) {
        env->ThrowNew(type.get(), message.c_str());
    }
}

std::string StringOf(JNIEnv *env, jstring value) {
    return jni::ToString(env, value).value_or(std::string());
}

std::vector<std::string> Split(const std::string &value, char separator) {
    std::vector<std::string> parts;
    size_t start = 0;
    while (true) {
        size_t end = value.find(separator, start);
        if (end == std::string::npos) {
            parts.push_back(value.substr(start));
            return parts;
        }
        parts.push_back(value.substr(start, end - start));
        start = end + 1;
    }
}

std::optional<int> IntOf(const std::string &value) {
    int result = 0;
    const char *end = value.data() + value.size();
    const auto parsed = std::from_chars(value.data(), end, result);
    if (value.empty() || parsed.ec != std::errc() || parsed.ptr != end) {
        return std::nullopt;
    }
    return result;
}

bool IsHex(const std::string &value) {
    if (value.size() % 2 != 0) {
        return false;
    }
    for (char c : value) {
        if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
            return false;
        }
    }
    return true;
}

std::vector<std::string> StringsOf(JNIEnv *env, jobjectArray array) {
    std::vector<std::string> values;
    if (array == nullptr) {
        return values;
    }
    const jsize count = env->GetArrayLength(array);
    for (jsize i = 0; i < count; i++) {
        jni::LocalRef<jstring> item(env, static_cast<jstring>(env->GetObjectArrayElement(array, i)));
        values.push_back(StringOf(env, item.get()));
    }
    return values;
}

std::string ClassNameOfDescriptor(const std::string &descriptor) {
    if (descriptor.size() < 3 || descriptor.front() != 'L' || descriptor.back() != ';') {
        return descriptor;
    }
    std::string name = descriptor.substr(1, descriptor.size() - 2);
    for (char &c : name) {
        if (c == '/') {
            c = '.';
        }
    }
    return name;
}

bool IsRefusedReference(const std::string &owner_descriptor, const std::string &member_name) {
    return policy::IsTargetBlacklisted(ClassNameOfDescriptor(owner_descriptor), member_name);
}

std::optional<std::string> ClassNameOf(JNIEnv *env, jclass clazz) {
    jni::LocalRef<jclass> holder(env, env->FindClass("java/lang/Class"));
    if (!holder || jni::ClearException(env)) {
        return std::nullopt;
    }
    jmethodID get_name = env->GetMethodID(holder.get(), "getName", "()Ljava/lang/String;");
    if (get_name == nullptr || jni::ClearException(env)) {
        return std::nullopt;
    }
    jni::LocalRef<jstring> name(env, static_cast<jstring>(env->CallObjectMethod(clazz, get_name)));
    if (jni::ClearException(env)) {
        return std::nullopt;
    }
    return jni::ToString(env, name.get());
}

bool MayChangeMemberFlags(JNIEnv *env, jobject member, uint32_t flags) {
    const auto identity = jni::IdentifyMember(env, member);
    if (!identity) {
        return false;
    }
    if (std::string_view(identity->class_name).starts_with(kGeneratedPackage)) {
        return (flags & ~(kAccPublic | kAccSkipAccessChecks)) == 0;
    }
    if ((flags & ~kAccPublic) != 0) {
        return false;
    }
    return !policy::IsTargetBlacklisted(identity->class_name, identity->member_name);
}

struct Image {
    const uint8_t *data = nullptr;
    size_t size = 0;
};

Image ImageOf(JNIEnv *env, jobject buffer) {
    Image image;
    if (buffer == nullptr) {
        return image;
    }
    image.data = static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer));
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    image.size = capacity > 0 ? static_cast<size_t>(capacity) : 0;
    return image;
}

ssize_t RawWrite(int fd, const void *buffer, size_t size) {
    return static_cast<ssize_t>(syscall(__NR_write, fd, buffer, size));
}

ssize_t RawRead(int fd, void *buffer, size_t size) {
    return static_cast<ssize_t>(syscall(__NR_read, fd, buffer, size));
}

bool SafeRead(uintptr_t address, void *out, size_t size) {
    static std::mutex mutex;
    static int fds[2] = {-1, -1};
    std::lock_guard<std::mutex> lock(mutex);
    if (fds[0] < 0 && pipe2(fds, O_CLOEXEC | O_NONBLOCK) != 0) {
        fds[0] = fds[1] = -1;
        return false;
    }
    if (address == 0) {
        return false;
    }
    const ssize_t written = RawWrite(fds[1], reinterpret_cast<const void *>(address), size);
    if (written == static_cast<ssize_t>(size)) {
        return RawRead(fds[0], out, size) == written;
    }
    uint8_t discarded[64];
    for (ssize_t left = written; left > 0;) {
        const ssize_t count = RawRead(fds[0], discarded, std::min<size_t>(sizeof(discarded), static_cast<size_t>(left)));
        if (count <= 0) {
            break;
        }
        left -= count;
    }
    return false;
}

jobject MemoryImageNative(JNIEnv *env, jclass, jlong dex_file) {
    if (!natives::EnsureAllowed(env)) {
        return nullptr;
    }
    constexpr size_t kWords = 6;
    uintptr_t words[kWords] = {};
    if (!SafeRead(static_cast<uintptr_t>(dex_file), words, sizeof(words))) {
        return nullptr;
    }
    for (size_t i = 0; i + 1 < kWords; i++) {
        const uintptr_t begin = words[i];
        const uintptr_t size = words[i + 1];
        if (begin == 0 || begin % 4 != 0 || size < sizeof(dex::Header) || size > (1u << 30)) {
            continue;
        }
        dex::Header header{};
        if (!SafeRead(begin, &header, sizeof(header)) || std::memcmp(header.magic, "dex\n", 4) != 0 ||
            header.file_size < sizeof(dex::Header) || header.file_size > size) {
            continue;
        }
        uint8_t last = 0;
        if (!SafeRead(begin + header.file_size - 1, &last, 1)) {
            continue;
        }
        return env->NewDirectByteBuffer(reinterpret_cast<void *>(begin), header.file_size);
    }
    return nullptr;
}

jstring ValidateNative(JNIEnv *env, jclass, jobject buffer) {
    Image image = ImageOf(env, buffer);
    const std::string error = ValidateImage(image.data, image.size);
    return error.empty() ? nullptr : env->NewStringUTF(error.c_str());
}

jboolean ContainsClassNative(JNIEnv *env, jclass, jobject buffer, jstring descriptor) {
    if (!natives::EnsureAllowed(env)) {
        return JNI_FALSE;
    }
    Image image = ImageOf(env, buffer);
    return ContainsClass(image.data, image.size, StringOf(env, descriptor)) ? JNI_TRUE : JNI_FALSE;
}

jobjectArray ScanNative(JNIEnv *env, jclass, jobject buffer, jstring owner, jstring name, jstring signature) {
    if (!natives::EnsureAllowed(env)) {
        ThrowState(env, "hook runtime is unavailable");
        return nullptr;
    }
    Image image = ImageOf(env, buffer);
    ScanResult scan = Scan(image.data, image.size, {StringOf(env, owner), StringOf(env, name),
                                                    StringOf(env, signature)});
    if (!scan.error.empty()) {
        ThrowState(env, scan.error);
        return nullptr;
    }
    jni::LocalRef<jclass> string_class(env, env->FindClass("java/lang/String"));
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(scan.refs.size() + 1), string_class.get(), nullptr);
    if (result == nullptr) {
        return nullptr;
    }
    jni::LocalRef<jstring> header(env, env->NewStringUTF(scan.is_static ? "static" : "instance"));
    env->SetObjectArrayElement(result, 0, header.get());
    for (size_t i = 0; i < scan.refs.size(); i++) {
        const auto &ref = scan.refs[i];
        std::string line;
        line += ref.kind;
        line += '\t';
        line += ref.op;
        line += '\t';
        line += ref.owner;
        line += '\t';
        line += ref.name;
        line += '\t';
        line += ref.signature;
        jni::LocalRef<jstring> item(env, env->NewStringUTF(line.c_str()));
        env->SetObjectArrayElement(result, static_cast<jsize>(i + 1), item.get());
    }
    return result;
}

jbyteArray PatchNative(JNIEnv *env, jclass, jobject buffer, jstring owner, jstring name, jstring signature,
                       jstring generated_class, jobjectArray sites, jobjectArray accessors,
                       jobjectArray site_info) {
    if (!natives::EnsureAllowed(env)) {
        ThrowState(env, "hook runtime is unavailable");
        return nullptr;
    }
    Image image = ImageOf(env, buffer);
    PatchRequest request;
    request.target = {StringOf(env, owner), StringOf(env, name), StringOf(env, signature)};
    if (IsRefusedReference(request.target.owner, request.target.name)) {
        ThrowState(env, "the target is protected by the hook policy");
        return nullptr;
    }
    request.generated_class = StringOf(env, generated_class);

    for (const auto &line : StringsOf(env, sites)) {
        auto parts = Split(line, '\t');
        if (parts.size() != 5 && (parts.size() != 6 || parts[5].size() != 1)) {
            ThrowState(env, "malformed call site spec");
            return nullptr;
        }
        const auto site_id = IntOf(parts[0]);
        const auto occurrence = IntOf(parts[4]);
        const char target = parts.size() == 6 ? parts[5][0] : 'M';
        if (!site_id || *site_id < 0 || !occurrence || (target == 'S' && !IsHex(parts[2]))) {
            ThrowState(env, "malformed call site spec");
            return nullptr;
        }
        CallSiteSpec site;
        site.id = *site_id;
        site.owners = Split(parts[1], ',');
        site.name = parts[2];
        site.signature = parts[3];
        site.occurrence = *occurrence;
        site.target = target;
        for (const auto &site_owner : site.owners) {
            if (IsRefusedReference(site_owner, site.name)) {
                ThrowState(env, "the call site target is protected by the hook policy");
                return nullptr;
            }
        }
        request.sites.push_back(std::move(site));
    }
    for (const auto &line : StringsOf(env, accessors)) {
        auto parts = Split(line, '\t');
        if (parts.size() != 6 || parts[1].size() != 1) {
            ThrowState(env, "malformed accessor spec");
            return nullptr;
        }
        const auto accessor_id = IntOf(parts[0]);
        if (!accessor_id || *accessor_id < 0) {
            ThrowState(env, "malformed accessor spec");
            return nullptr;
        }
        AccessorSpec accessor;
        accessor.id = *accessor_id;
        accessor.ref = {parts[1][0], parts[2], parts[3], parts[4], parts[5]};
        request.accessors.push_back(std::move(accessor));
    }

    PatchResult patch = Patch(image.data, image.size, request);
    if (!patch.error.empty()) {
        ThrowState(env, patch.error);
        return nullptr;
    }
    if (site_info != nullptr) {
        const jsize count = env->GetArrayLength(site_info);
        for (jsize i = 0; i < count && static_cast<size_t>(i) < request.sites.size(); i++) {
            const auto &site = request.sites[i];
            std::string info = site.kind + "\t" + std::to_string(site.hits);
            jni::LocalRef<jstring> item(env, env->NewStringUTF(info.c_str()));
            env->SetObjectArrayElement(site_info, i, item.get());
        }
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(patch.image.size()));
    if (result != nullptr) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(patch.image.size()),
                                reinterpret_cast<const jbyte *>(patch.image.data()));
    }
    return result;
}

jboolean AddMethodFlagsNative(JNIEnv *env, jclass, jobject executable, jint flags, jint modifiers) {
    return natives::EnsureAllowed(env) && MayChangeMemberFlags(env, executable, static_cast<uint32_t>(flags)) &&
           AddMethodAccessFlags(env, executable, static_cast<uint32_t>(flags), static_cast<uint32_t>(modifiers))
           ? JNI_TRUE : JNI_FALSE;
}

jboolean AddFieldFlagsNative(JNIEnv *env, jclass, jobject field, jint flags, jint modifiers) {
    return natives::EnsureAllowed(env) && MayChangeMemberFlags(env, field, static_cast<uint32_t>(flags)) &&
           AddFieldAccessFlags(env, field, static_cast<uint32_t>(flags), static_cast<uint32_t>(modifiers))
           ? JNI_TRUE : JNI_FALSE;
}

jboolean AddClassFlagsNative(JNIEnv *env, jclass, jclass target, jint flags) {
    if (!natives::EnsureAllowed(env) || static_cast<uint32_t>(flags) != kAccPublic || target == nullptr) {
        return JNI_FALSE;
    }
    const auto class_name = ClassNameOf(env, target);
    if (!class_name || policy::IsTargetBlacklisted(*class_name, {})) {
        return JNI_FALSE;
    }
    return AddClassAccessFlags(env, target, static_cast<uint32_t>(flags))
           ? JNI_TRUE : JNI_FALSE;
}

jboolean RemoveMethodFlagsNative(JNIEnv *env, jclass, jobject executable, jint flags, jint modifiers) {
    if (!natives::EnsureAllowed(env) || static_cast<uint32_t>(flags) != kAccPublic || executable == nullptr) {
        return JNI_FALSE;
    }
    return MayChangeMemberFlags(env, executable, kAccPublic) &&
           RemoveMethodPublicFlag(env, executable, static_cast<uint32_t>(modifiers)) ? JNI_TRUE : JNI_FALSE;
}

jboolean RemoveFieldFlagsNative(JNIEnv *env, jclass, jobject field, jint flags, jint modifiers) {
    if (!natives::EnsureAllowed(env) || static_cast<uint32_t>(flags) != kAccPublic || field == nullptr) {
        return JNI_FALSE;
    }
    return MayChangeMemberFlags(env, field, kAccPublic) &&
           RemoveFieldPublicFlag(env, field, static_cast<uint32_t>(modifiers)) ? JNI_TRUE : JNI_FALSE;
}

jboolean RemoveClassFlagsNative(JNIEnv *env, jclass, jclass target, jint flags) {
    if (!natives::EnsureAllowed(env) || static_cast<uint32_t>(flags) != kAccPublic || target == nullptr) {
        return JNI_FALSE;
    }
    const auto class_name = ClassNameOf(env, target);
    if (!class_name || policy::IsTargetBlacklisted(*class_name, {})) {
        return JNI_FALSE;
    }
    return RemoveClassPublicFlag(env, target) ? JNI_TRUE : JNI_FALSE;
}

jint FlagsOffsetNative(JNIEnv *env, jclass, jboolean field) {
    if (!natives::EnsureAllowed(env)) {
        return -1;
    }
    return AccessFlagsOffset(env, field == JNI_TRUE);
}

jbyteArray BuildOriginalNative(JNIEnv *env, jclass, jstring generated_class, jstring shorty, jboolean is_static,
                               jint id) {
    if (!natives::EnsureAllowed(env)) {
        ThrowState(env, "hook runtime is unavailable");
        return nullptr;
    }
    OriginalRequest request;
    request.generated_class = StringOf(env, generated_class);
    request.shorty = StringOf(env, shorty);
    request.is_static = is_static == JNI_TRUE;
    request.id = id;
    std::string prefix = "L" + std::string(kGeneratedPackage);
    std::replace(prefix.begin(), prefix.end(), '.', '/');
    if (!request.generated_class.starts_with(prefix)) {
        ThrowState(env, "generated class must be in " + std::string(kGeneratedPackage));
        return nullptr;
    }
    OriginalResult built = BuildOriginal(request);
    if (!built.error.empty()) {
        ThrowState(env, built.error);
        return nullptr;
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(built.image.size()));
    if (result != nullptr) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(built.image.size()),
                                reinterpret_cast<const jbyte *>(built.image.data()));
    }
    return result;
}

jint RedirectNative(JNIEnv *env, jclass, jobject from, jobject target, jobject twin) {
    if (!natives::EnsureAllowed(env) || from == nullptr || target == nullptr) {
        return 0;
    }
    const auto identity = jni::IdentifyMember(env, target);
    if (!identity || policy::IsTargetBlacklisted(identity->class_name, identity->member_name)) {
        return 0;
    }
    const auto generated = jni::IdentifyMember(env, from);
    if (!generated || !generated->class_name.starts_with(kGeneratedPackage)) {
        return 0;
    }
    if (twin != nullptr) {
        const auto spare = jni::IdentifyMember(env, twin);
        if (!spare || spare->class_name != generated->class_name) {
            return 0;
        }
    }
    return static_cast<jint>(lsplant::RedirectToOriginal(env, from, target, twin));
}

jboolean RetargetNative(JNIEnv *env, jclass, jobject target, jobject body) {
    if (!natives::EnsureAllowed(env) || target == nullptr) {
        return JNI_FALSE;
    }
    const auto identity = jni::IdentifyMember(env, target);
    if (!identity || policy::IsTargetBlacklisted(identity->class_name, identity->member_name)) {
        return JNI_FALSE;
    }
    if (body != nullptr) {
        const auto generated = jni::IdentifyMember(env, body);
        if (!generated || !generated->class_name.starts_with(kGeneratedPackage)) {
            return JNI_FALSE;
        }
    }
    return lsplant::Retarget(env, target, body) ? JNI_TRUE : JNI_FALSE;
}

jboolean CollectJitCodeNative(JNIEnv *env, jclass) {
    if (!natives::EnsureAllowed(env)) {
        return JNI_FALSE;
    }
    return lsplant::CollectJitCode() ? JNI_TRUE : JNI_FALSE;
}

jlong MethodFlagsNative(JNIEnv *env, jclass, jobject executable) {
    return ReadMethodAccessFlags(env, executable);
}

jlong EntryPointNative(JNIEnv *env, jclass, jobject executable) {
    return ReadEntryPoint(env, executable);
}

jobject InvokeNonvirtualNative(JNIEnv *env, jclass, jobject method, jclass declaring, jobject receiver,
                               jobjectArray references, jlongArray primitives, jstring shorty_string,
                               jlongArray out) {
    if (!natives::EnsureAllowed(env)) {
        ThrowState(env, "hook runtime is unavailable");
        return nullptr;
    }
    const std::string shorty = StringOf(env, shorty_string);
    jmethodID id = env->FromReflectedMethod(method);
    if (shorty.empty() || id == nullptr || receiver == nullptr) {
        ThrowState(env, "invalid nonvirtual call");
        return nullptr;
    }
    const size_t count = shorty.size() - 1;
    std::vector<jvalue> values(count + 1);
    std::vector<jlong> raw(count + 1);
    if (count > 0) {
        env->GetLongArrayRegion(primitives, 0, static_cast<jsize>(count), raw.data());
    }
    for (size_t i = 0; i < count; i++) {
        jvalue &value = values[i];
        switch (shorty[i + 1]) {
            case 'Z':
                value.z = raw[i] != 0 ? JNI_TRUE : JNI_FALSE;
                break;
            case 'B':
                value.b = static_cast<jbyte>(raw[i]);
                break;
            case 'C':
                value.c = static_cast<jchar>(raw[i]);
                break;
            case 'S':
                value.s = static_cast<jshort>(raw[i]);
                break;
            case 'I':
                value.i = static_cast<jint>(raw[i]);
                break;
            case 'J':
                value.j = raw[i];
                break;
            case 'F': {
                const auto bits = static_cast<jint>(raw[i]);
                std::memcpy(&value.f, &bits, sizeof(bits));
                break;
            }
            case 'D':
                std::memcpy(&value.d, &raw[i], sizeof(jlong));
                break;
            default:
                value.l = env->GetObjectArrayElement(references, static_cast<jsize>(i));
                break;
        }
    }

    jobject result = nullptr;
    jlong bits = 0;
    const jvalue *args = values.data();
    switch (shorty[0]) {
        case 'V':
            env->CallNonvirtualVoidMethodA(receiver, declaring, id, args);
            break;
        case 'Z':
            bits = env->CallNonvirtualBooleanMethodA(receiver, declaring, id, args);
            break;
        case 'B':
            bits = env->CallNonvirtualByteMethodA(receiver, declaring, id, args);
            break;
        case 'C':
            bits = env->CallNonvirtualCharMethodA(receiver, declaring, id, args);
            break;
        case 'S':
            bits = env->CallNonvirtualShortMethodA(receiver, declaring, id, args);
            break;
        case 'I':
            bits = env->CallNonvirtualIntMethodA(receiver, declaring, id, args);
            break;
        case 'J':
            bits = env->CallNonvirtualLongMethodA(receiver, declaring, id, args);
            break;
        case 'F': {
            const jfloat value = env->CallNonvirtualFloatMethodA(receiver, declaring, id, args);
            jint narrow = 0;
            std::memcpy(&narrow, &value, sizeof(narrow));
            bits = narrow;
            break;
        }
        case 'D': {
            const jdouble value = env->CallNonvirtualDoubleMethodA(receiver, declaring, id, args);
            std::memcpy(&bits, &value, sizeof(bits));
            break;
        }
        default:
            result = env->CallNonvirtualObjectMethodA(receiver, declaring, id, args);
            break;
    }
    if (!env->ExceptionCheck() && out != nullptr) {
        env->SetLongArrayRegion(out, 0, 1, &bits);
    }
    return result;
}

const JNINativeMethod kMethods[] = {
        {"validate", "(Ljava/nio/ByteBuffer;)Ljava/lang/String;", reinterpret_cast<void *>(ValidateNative)},
        {"memoryImage", "(J)Ljava/nio/ByteBuffer;", reinterpret_cast<void *>(MemoryImageNative)},
        {"containsClass", "(Ljava/nio/ByteBuffer;Ljava/lang/String;)Z",
         reinterpret_cast<void *>(ContainsClassNative)},
        {"scan",
         "(Ljava/nio/ByteBuffer;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)[Ljava/lang/String;",
         reinterpret_cast<void *>(ScanNative)},
        {"patch",
         "(Ljava/nio/ByteBuffer;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;"
         "[Ljava/lang/String;[Ljava/lang/String;[Ljava/lang/String;)[B",
         reinterpret_cast<void *>(PatchNative)},
        {"addMethodFlags", "(Ljava/lang/reflect/Member;II)Z", reinterpret_cast<void *>(AddMethodFlagsNative)},
        {"addFieldFlags", "(Ljava/lang/reflect/Field;II)Z", reinterpret_cast<void *>(AddFieldFlagsNative)},
        {"addClassFlags", "(Ljava/lang/Class;I)Z", reinterpret_cast<void *>(AddClassFlagsNative)},
        {"removeMethodFlags", "(Ljava/lang/reflect/Member;II)Z", reinterpret_cast<void *>(RemoveMethodFlagsNative)},
        {"removeFieldFlags", "(Ljava/lang/reflect/Field;II)Z", reinterpret_cast<void *>(RemoveFieldFlagsNative)},
        {"removeClassFlags", "(Ljava/lang/Class;I)Z", reinterpret_cast<void *>(RemoveClassFlagsNative)},
        {"flagsOffset", "(Z)I", reinterpret_cast<void *>(FlagsOffsetNative)},
        {"retarget", "(Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)Z", reinterpret_cast<void *>(RetargetNative)},
        {"buildOriginal", "(Ljava/lang/String;Ljava/lang/String;ZI)[B", reinterpret_cast<void *>(BuildOriginalNative)},
        {"redirect", "(Ljava/lang/reflect/Method;Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)I", reinterpret_cast<void *>(RedirectNative)},
        {"collectJitCode", "()Z", reinterpret_cast<void *>(CollectJitCodeNative)},
        {"methodFlags", "(Ljava/lang/reflect/Member;)J", reinterpret_cast<void *>(MethodFlagsNative)},
        {"entryPoint", "(Ljava/lang/reflect/Member;)J", reinterpret_cast<void *>(EntryPointNative)},
        {"invokeNonvirtual",
         "(Ljava/lang/reflect/Member;Ljava/lang/Class;Ljava/lang/Object;[Ljava/lang/Object;[JLjava/lang/String;[J)"
         "Ljava/lang/Object;",
         reinterpret_cast<void *>(InvokeNonvirtualNative)},
};

}

bool RegisterNatives(JNIEnv *env) {
    jni::LocalRef<jclass> holder(env, env->FindClass(kNativeClass));
    if (!holder || jni::ClearException(env)) {
        LOGE("partial: %s is missing", kNativeClass);
        return false;
    }
    const jint count = static_cast<jint>(sizeof(kMethods) / sizeof(kMethods[0]));
    if (env->RegisterNatives(holder.get(), kMethods, count) != JNI_OK) {
        jni::DescribeAndClearException(env, "partial natives");
        return false;
    }
    return true;
}

}
