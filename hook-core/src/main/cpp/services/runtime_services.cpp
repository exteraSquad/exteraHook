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

#include "services/runtime_services.h"

#include <mutex>
#include <string_view>

#include "backend/inline_hooker.h"
#include "common/jni_util.h"
#include "common/log.h"
#include "runtime/art_symbols.h"
#include "runtime/platform.h"

namespace exterahook::services {
namespace {

constexpr int kHiddenApiSince = 29;
constexpr std::string_view kSetHiddenApiExemptions =
        "_ZN3artL32VMRuntime_setHiddenApiExemptionsEP7_JNIEnvP7_jclassP13_jobjectArray";

constexpr std::string_view kProcessProfilingInfoMiui = "_ZN3art12ProfileSaver20ProcessProfilingInfoEbPtb";
constexpr std::string_view kProcessProfilingInfoApi24 = "_ZN3art12ProfileSaver20ProcessProfilingInfoEPt";
constexpr std::string_view kProcessProfilingInfoApi26 = "_ZN3art12ProfileSaver20ProcessProfilingInfoEbPt";
constexpr std::string_view kProcessProfilingInfoApi31 = "_ZN3art12ProfileSaver20ProcessProfilingInfoEbbPt";

bool IgnoreProfilingInfo() {
    LOGD("Ignoring profile saver request");
    return true;
}

void *FindProcessProfilingInfo(const runtime::ElfImage &art) {
    if (void *address = art.FindSymbol(kProcessProfilingInfoMiui); address != nullptr) {
        return address;
    }
    const int api = runtime::ApiLevel();
    const std::string_view primary = api < 26 ? kProcessProfilingInfoApi24
            : api < 31 ? kProcessProfilingInfoApi26
            : kProcessProfilingInfoApi31;
    if (void *address = art.FindSymbol(primary); address != nullptr) {
        return address;
    }
    return api >= 31 ? art.FindSymbol(kProcessProfilingInfoApi26) : nullptr;
}

}

bool DisableHiddenApiRestrictions(JNIEnv *env) {
    if (runtime::ApiLevel() < kHiddenApiSince) {
        return true;
    }
    const runtime::ElfImage *art = runtime::ArtImage();
    void *address = art == nullptr ? nullptr : art->FindSymbol(kSetHiddenApiExemptions, runtime::SymbolMatch::kPrefix, true);
    if (address == nullptr) {
        LOGE("Cannot find VMRuntime.setHiddenApiExemptions");
        return false;
    }
    jni::LocalRef<jclass> string_type(env, env->FindClass("java/lang/String"));
    jni::LocalRef<jstring> everything(env, env->NewStringUTF("L"));
    jni::LocalRef<jobjectArray> exemptions(env, env->NewObjectArray(1, string_type.get(), everything.get()));
    if (!exemptions) {
        jni::ClearException(env);
        return false;
    }
    auto set_exemptions = reinterpret_cast<void (*)(JNIEnv *, jclass, jobjectArray)>(address);
    set_exemptions(env, string_type.get(), exemptions.get());
    return true;
}

bool DisableProfileSaver() {
    static std::mutex mutex;
    static void *backup = nullptr;
    std::lock_guard<std::mutex> lock(mutex);
    if (backup != nullptr) {
        LOGW("ProfileSaver is already disabled");
        return true;
    }
    const runtime::ElfImage *art = runtime::ArtImage();
    void *target = art == nullptr ? nullptr : FindProcessProfilingInfo(*art);
    if (target == nullptr) {
        LOGE("Cannot disable ProfileSaver: ProcessProfilingInfo not found");
        return false;
    }
    if (!backend::InlineHook(target, reinterpret_cast<void *>(IgnoreProfilingInfo), &backup)) {
        LOGE("Cannot disable ProfileSaver");
        return false;
    }
    LOGI("ProfileSaver disabled");
    return true;
}

}
