#include <jni.h>
#include <dobby.h>
#include <sys/mman.h>
#include <sys/system_properties.h>
#include <cstdlib>
#include <mutex>
#include <string_view>
#include <vector>
#include "elf_img.h"
#include "logging.h"

import lsplant;

#define _uintval(p)               reinterpret_cast<uintptr_t>(p)
#define _ptr(p)                   reinterpret_cast<void *>(p)
#define _align_up(x, n)           (((x) + ((n) - 1)) & ~((n) - 1))
#define _align_down(x, n)         ((x) & -(n))
#define _page_size                4096
#define _page_align(n)            _align_up(static_cast<uintptr_t>(n), _page_size)
#define _ptr_align(x)             _ptr(_align_down(reinterpret_cast<uintptr_t>(x), _page_size))
#define _make_rwx(p, n)           ::mprotect(_ptr_align(p), \
                                              _page_align(_uintval(p) + n) != _page_align(_uintval(p)) ? _page_align(n) + _page_size : _page_align(n), \
                                              PROT_READ | PROT_WRITE | PROT_EXEC)

namespace {

constexpr std::string_view kGarbageCollectCacheSymbol =
        "_ZN3art3jit12JitCodeCache19GarbageCollectCacheEPNS_6ThreadE";
constexpr std::string_view kDoCollectionSymbol =
        "_ZN3art3jit12JitCodeCache12DoCollectionEPNS_6ThreadE";
constexpr std::string_view kMoveObsoleteMethodSymbol =
        "_ZN3art3jit12JitCodeCache18MoveObsoleteMethodEPNS_9ArtMethodES3_";

using CollectionFunction = void (*)(void *code_cache, void *self);
using MoveObsoleteMethodFunction = void (*)(void *code_cache, void *target, void *backup);

bool init_result;
pine::ElfImg art;

void *collection_symbols[2];
CollectionFunction lsplant_collection;
CollectionFunction art_collection;
MoveObsoleteMethodFunction art_move_obsolete_method;

char simulated_code_cache;
std::mutex moved_methods_lock;
std::vector<void *> moved_methods;

void MoveObsoleteMethod(void *code_cache, void *target, void *backup) {
    {
        std::lock_guard lk(moved_methods_lock);
        moved_methods.push_back(target);
    }
    if (code_cache != &simulated_code_cache) {
        art_move_obsolete_method(code_cache, target, backup);
    }
}

void CollectionBackup(void *code_cache, void *self) {
    if (code_cache != &simulated_code_cache) {
        art_collection(code_cache, self);
    }
}

void *ResolveArtSymbol(std::string_view symbol, bool match_prefix) {
    auto *address = art.GetSymbolAddress(symbol, false, match_prefix);
    if (!address) {
        return nullptr;
    }
    if (symbol == kGarbageCollectCacheSymbol) {
        collection_symbols[0] = address;
    } else if (symbol == kDoCollectionSymbol) {
        collection_symbols[1] = address;
    } else if (symbol == kMoveObsoleteMethodSymbol) {
        art_move_obsolete_method = reinterpret_cast<MoveObsoleteMethodFunction>(address);
        return reinterpret_cast<void *>(MoveObsoleteMethod);
    }
    return address;
}

void* InlineHooker(void* target, void* hooker) {
    _make_rwx(target, _page_size);
    void* origin_call;
    if (DobbyHook(target, hooker, &origin_call) != RS_SUCCESS) {
        return nullptr;
    }
    if (target == collection_symbols[0] || target == collection_symbols[1]) {
        lsplant_collection = reinterpret_cast<CollectionFunction>(hooker);
        art_collection = reinterpret_cast<CollectionFunction>(origin_call);
        return reinterpret_cast<void *>(CollectionBackup);
    }
    return origin_call;
}

bool InlineUnhooker(void* func) {
    return DobbyDestroy(func) == RT_SUCCESS;
}

}  // namespace

extern "C"
JNIEXPORT jboolean JNICALL
Java_org_lsposed_lsplant_LSPTest_initHooker(JNIEnv*, jclass) {
    return init_result;
}

extern "C"
JNIEXPORT jlongArray JNICALL
Java_org_lsposed_lsplant_LSPTest_simulateJitCollection(JNIEnv* env, jclass) {
    if (!lsplant_collection) {
        return nullptr;
    }
    lsplant_collection(&simulated_code_cache, nullptr);
    std::vector<void *> moved;
    {
        std::lock_guard lk(moved_methods_lock);
        moved.swap(moved_methods);
    }
    std::vector<jlong> targets;
    targets.reserve(moved.size());
    for (auto *method : moved) {
        targets.push_back(static_cast<jlong>(reinterpret_cast<uintptr_t>(method)));
    }
    auto result = env->NewLongArray(static_cast<jsize>(targets.size()));
    env->SetLongArrayRegion(result, 0, static_cast<jsize>(targets.size()), targets.data());
    return result;
}

extern "C"
JNIEXPORT jlong JNICALL
Java_org_lsposed_lsplant_LSPTest_artMethod(JNIEnv* env, jclass, jobject method) {
    static auto *art_method_field =
            env->GetFieldID(env->FindClass("java/lang/reflect/Executable"), "artMethod", "J");
    return env->GetLongField(method, art_method_field);
}

extern "C"
JNIEXPORT jobject JNICALL
Java_org_lsposed_lsplant_Hooker_doHook(JNIEnv* env, jobject thiz, jobject target, jobject callback) {
    return lsplant::Hook(env, target, thiz, callback);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_org_lsposed_lsplant_Hooker_doUnhook(JNIEnv* env, jobject, jobject target) {
    return lsplant::UnHook(env, target);
}

JNIEXPORT jint JNICALL
JNI_OnLoad(JavaVM* vm, void* reserved) {
    JNIEnv* env;
    if (vm->GetEnv((void**) &env, JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    char sdk[PROP_VALUE_MAX] = {};
    __system_property_get("ro.build.version.sdk", sdk);
    art.Init("libart.so", atoi(sdk));
    lsplant::InitInfo initInfo{
            .inline_hooker = InlineHooker,
            .inline_unhooker = InlineUnhooker,
            .art_symbol_resolver = [](std::string_view symbol) -> void* {
                return ResolveArtSymbol(symbol, false);
            },
            .art_symbol_prefix_resolver = [](auto symbol) {
                return ResolveArtSymbol(symbol, true);
            },
    };
    init_result = lsplant::Init(env, initInfo);
    return JNI_VERSION_1_6;
}
