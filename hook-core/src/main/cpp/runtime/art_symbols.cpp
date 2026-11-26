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

#include "runtime/art_symbols.h"

#include <shadowhook.h>

#include <memory>
#include <mutex>
#include <string>

#include "common/log.h"
#include "runtime/platform.h"

namespace exterahook::runtime {
namespace {

constexpr std::string_view kJitGarbageCollectCache = "_ZN3art3jit12JitCodeCache19GarbageCollectCacheEPNS_6ThreadE";
constexpr std::string_view kCompilerSymbolPrefix = "_ZN3art8HInliner";
constexpr std::string_view kJitDoCollection = "_ZN3art3jit12JitCodeCache12DoCollectionEPNS_6ThreadE";

#if defined(__LP64__)
constexpr const char *kArtCandidates[] = {
        "libart.so",
        "/apex/com.android.art/lib64/libart.so",
        "/system/lib64/libart.so",
};
#else
constexpr const char *kArtCandidates[] = {
        "libart.so",
        "/apex/com.android.art/lib/libart.so",
        "/system/lib/libart.so",
};
#endif

void *ShadowhookArtHandle() {
    static std::mutex mutex;
    static void *handle = nullptr;
    std::lock_guard<std::mutex> lock(mutex);
    if (handle != nullptr) {
        return handle;
    }
    for (const char *candidate : kArtCandidates) {
        if (void *opened = shadowhook_dlopen(candidate); opened != nullptr) {
            handle = opened;
            LOGI("shadowhook_dlopen(%s) -> %p", candidate, opened);
            return handle;
        }
    }
    LOGW("Cannot open libart.so through shadowhook");
    return nullptr;
}

void *ResolveWithShadowhook(std::string_view symbol, bool prefer_prefix, bool allow_symtab) {
    void *handle = ShadowhookArtHandle();
    if (handle == nullptr) {
        return nullptr;
    }
    const std::string name(symbol);
    if (!allow_symtab) {
        return shadowhook_dlsym_dynsym(handle, name.c_str());
    }
    void *address = prefer_prefix ? shadowhook_dlsym_symtab(handle, name.c_str()) : shadowhook_dlsym(handle, name.c_str());
    if (address == nullptr) {
        address = prefer_prefix ? shadowhook_dlsym(handle, name.c_str()) : shadowhook_dlsym_symtab(handle, name.c_str());
    }
    if (address == nullptr) {
        address = shadowhook_dlsym_dynsym(handle, name.c_str());
    }
    return address;
}

void *ShadowhookCompilerHandle() {
    static std::mutex mutex;
    static void *handle = nullptr;
    std::lock_guard<std::mutex> lock(mutex);
    if (handle == nullptr) {
        handle = shadowhook_dlopen("libart-compiler.so");
    }
    return handle;
}

void *ResolveCompilerSymbol(std::string_view symbol) {
    void *handle = ShadowhookCompilerHandle();
    if (handle == nullptr) {
        LOGW("Cannot open libart-compiler.so through shadowhook");
        return nullptr;
    }
    const std::string name(symbol);
    void *address = shadowhook_dlsym_dynsym(handle, name.c_str());
    if (address == nullptr) {
        address = shadowhook_dlsym(handle, name.c_str());
    }
    LOGI("compiler symbol %s -> %p", name.c_str(), address);
    return address;
}

void *ResolveOne(std::string_view symbol, bool prefer_prefix) {
    const ElfImage *image = ArtImage();
    if (image != nullptr) {
        if (void *address = image->FindSymbol(symbol); address != nullptr) {
            return address;
        }
    }
    const bool allow_symtab = image == nullptr || !image->has_symtab();
    if (void *address = ResolveWithShadowhook(symbol, prefer_prefix, allow_symtab); address != nullptr) {
        return address;
    }
    return image == nullptr ? nullptr : image->FindSymbol(symbol, SymbolMatch::kPrefix);
}

}

const ElfImage *ArtImage() {
    static std::once_flag once;
    static std::unique_ptr<ElfImage> image;
    std::call_once(once, [] { image = ElfImage::Load("libart.so", ApiLevel()); });
    return image.get();
}

void *ResolveArtSymbol(std::string_view symbol, bool prefer_prefix) {
    if (symbol.starts_with(kCompilerSymbolPrefix)) {
        return ResolveCompilerSymbol(symbol);
    }
    void *address = ResolveOne(symbol, prefer_prefix);
    const bool is_jit_gc = symbol == kJitGarbageCollectCache;
    if (address == nullptr && is_jit_gc) {
        address = ResolveOne(kJitDoCollection, prefer_prefix);
    }
    if (is_jit_gc || symbol == kJitDoCollection) {
        LOGI("ART symbol %.*s -> %p", static_cast<int>(symbol.size()), symbol.data(), address);
    }
    return address;
}

}
