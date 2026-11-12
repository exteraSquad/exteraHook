module;

#include <android/api-level.h>
#include <unistd.h>

#include <atomic>
#include <cstdint>
#include <mutex>
#include <unordered_map>
#include <utility>
#include <vector>

#include "logging.hpp"

export module lsplant:jit_code_cache;

import :art_method;
import :common;
import :thread;
import hook_helper;

namespace lsplant::art::jit {
struct ReferenceTypeInfoValue {
    void *type_handle;
    bool is_exact;
};

struct Compiling {
    ArtMethod *method = nullptr;
    uint64_t epoch = 0;
    void *entry = nullptr;
    bool twin = false;
};

export class JitCodeCache {
    inline static auto MoveObsoleteMethod_ =
            "_ZN3art3jit12JitCodeCache18MoveObsoleteMethodEPNS_9ArtMethodES3_"_sym.as<void(JitCodeCache::*)(ArtMethod *, ArtMethod *)>;

    inline static std::atomic<JitCodeCache *> instance_{nullptr};

    inline static auto InvalidateCompiledCodeFor_ =
            "_ZN3art3jit12JitCodeCache25InvalidateCompiledCodeForEPNS_9ArtMethodEPKNS_20OatQuickMethodHeaderE"_sym.as<void(JitCodeCache::*)(ArtMethod *, const void *)>;

    inline static std::mutex compiling_lock_;
    inline static std::unordered_map<pid_t, Compiling> compiling_;

    inline static auto AddZombieCode_ =
            "_ZN3art3jit12JitCodeCache13AddZombieCodeEPNS_9ArtMethodEPKv"_sym.as<void(JitCodeCache::*)(ArtMethod *, const void *)>;
    inline static std::atomic<uint64_t> inline_epoch_{0};
    inline static std::mutex twin_code_lock_;
    inline static std::unordered_map<ArtMethod *, std::vector<void *>> twin_code_;
    inline static size_t header_size_ = 0;
    inline static bool begin_hooked_ = false;
    inline static bool done_hooked_ = false;
    inline static bool osr_hooked_ = false;
    inline static bool commit_guarded_ = false;
    inline static bool inliner_guarded_ = false;

    static const void *HeaderOf(void *entry) {
        auto code = reinterpret_cast<uintptr_t>(entry);
#if defined(__arm__)
        code &= ~uintptr_t{1};
#endif
        return reinterpret_cast<const void *>(code - header_size_);
    }

    static void Invalidate(JitCodeCache *thiz, ArtMethod *method, void *entry) {
        InvalidateCompiledCodeFor_(thiz, method, HeaderOf(entry));
    }

    inline static std::atomic<bool> collect_requested_{false};
    inline static std::atomic<uint64_t> collections_{0};

    static void ServeCollection(JitCodeCache *thiz, Thread *self) {
        if (collect_requested_.load(std::memory_order_acquire) &&
            collect_requested_.exchange(false, std::memory_order_acq_rel)) [[unlikely]] {
            instance_.store(thiz, std::memory_order_relaxed);
            CollectNow(thiz, self);
            collections_.fetch_add(1, std::memory_order_acq_rel);
        }
    }

    static void BeginCompiling(JitCodeCache *thiz, ArtMethod *method) {
        instance_.store(thiz, std::memory_order_relaxed);
        Compiling started{method, inline_epoch_.load(std::memory_order_seq_cst), method->GetEntryPoint(),
                          IsTwin(method)};
        std::lock_guard lk(compiling_lock_);
        compiling_.insert_or_assign(gettid(), started);
    }

    static bool IsCompilingHere(ArtMethod *method) {
        std::lock_guard lk(compiling_lock_);
        auto it = compiling_.find(gettid());
        return it != compiling_.end() && it->second.method == method;
    }

    static void EndCompiling(JitCodeCache *thiz, ArtMethod *method) {
        Compiling started;
        {
            std::lock_guard lk(compiling_lock_);
            auto it = compiling_.find(gettid());
            if (it == compiling_.end()) {
                return;
            }
            started = it->second;
            compiling_.erase(it);
        }
        if (!started.twin || started.method != method) [[likely]] {
            return;
        }
        void *entry = method->GetEntryPoint();
        if (entry == started.entry) {
            return;
        }
        {
            std::lock_guard lk(twin_code_lock_);
            twin_code_[method].push_back(entry);
        }
        if (started.epoch != inline_epoch_.load(std::memory_order_seq_cst)) {
            LOGD("Twin %p was compiled across a new hook, invalidating its code %p", method, entry);
            Invalidate(thiz, method, entry);
        }
    }

    static bool RefusesInlining(ArtMethod *method) {
        return method && (method->IsMarkedNonCompilable() || IsHooked(method, true));
    }

    inline static auto TryBuildAndInlineN_ =
            "_ZN3art8HInliner17TryBuildAndInlineEPNS_7HInvokeEPNS_9ArtMethodEPPNS_12HInstructionE"_sym.hook->*[]
        <Backup auto backup>
        (void *inliner, void *invoke, ArtMethod *method, void **replacement) static -> bool {
            if (RefusesInlining(method)) [[unlikely]] {
                return false;
            }
            return backup(inliner, invoke, method, replacement);
        };

    inline static auto TryBuildAndInlineO_ =
            "_ZN3art8HInliner17TryBuildAndInlineEPNS_7HInvokeEPNS_9ArtMethodENS_17ReferenceTypeInfoEPPNS_12HInstructionE"_sym.hook->*[]
        <Backup auto backup>
        (void *inliner, void *invoke, ArtMethod *method, ReferenceTypeInfoValue receiver, void **replacement) static -> bool {
            if (RefusesInlining(method)) [[unlikely]] {
                return false;
            }
            return backup(inliner, invoke, method, receiver, replacement);
        };

    inline static auto UpdateMethodsCode_ =
            "_ZN3art15instrumentation15Instrumentation17UpdateMethodsCodeEPNS_9ArtMethodEPKv"_sym.hook->*[]
        <Backup auto backup>
        (void *instrumentation, ArtMethod *method, const void *code) static -> void {
            if (IsHooked(method) && IsCompilingHere(method)) [[unlikely]] {
                LOGD("Drop JIT code %p of %p: the method was hooked while it was being compiled", code, method);
                auto *thiz = instance_.load(std::memory_order_relaxed);
                if (thiz && AddZombieCode_ && GetAndroidApiLevel() >= __ANDROID_API_V__) {
                    AddZombieCode_(thiz, method, code);
                }
                return;
            }
            backup(instrumentation, method, code);
        };

    inline static auto NotifyCompilationOfN_ =
            "_ZN3art3jit12JitCodeCache19NotifyCompilationOfEPNS_9ArtMethodEPNS_6ThreadEb"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self, bool osr) static -> bool {
            ServeCollection(thiz, self);
            bool started = backup(thiz, method, self, osr);
            if (started) BeginCompiling(thiz, method);
            return started;
        };

    inline static auto NotifyCompilationOfR_ =
            "_ZN3art3jit12JitCodeCache19NotifyCompilationOfEPNS_9ArtMethodEPNS_6ThreadEbbbPNS0_15JitMemoryRegionE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self, bool osr, bool prejit, bool baseline,
         void *region) static -> bool {
            ServeCollection(thiz, self);
            bool started = backup(thiz, method, self, osr, prejit, baseline, region);
            if (started) BeginCompiling(thiz, method);
            return started;
        };

    inline static auto NotifyCompilationOfS_ =
            "_ZN3art3jit12JitCodeCache19NotifyCompilationOfEPNS_9ArtMethodEPNS_6ThreadENS_15CompilationKindEb"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self, int kind, bool prejit) static -> bool {
            ServeCollection(thiz, self);
            bool started = backup(thiz, method, self, kind, prejit);
            if (started) BeginCompiling(thiz, method);
            return started;
        };

    inline static auto DoneCompilingN_ =
            "_ZN3art3jit12JitCodeCache13DoneCompilingEPNS_9ArtMethodEPNS_6ThreadEb"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self, bool osr) static -> void {
            backup(thiz, method, self, osr);
            EndCompiling(thiz, method);
        };

    inline static auto DoneCompilingS_ =
            "_ZN3art3jit12JitCodeCache13DoneCompilingEPNS_9ArtMethodEPNS_6ThreadENS_15CompilationKindE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self, int kind) static -> void {
            backup(thiz, method, self, kind);
            EndCompiling(thiz, method);
        };

    inline static auto DoneCompilingU_ =
            "_ZN3art3jit12JitCodeCache13DoneCompilingEPNS_9ArtMethodEPNS_6ThreadE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method, Thread *self) static -> void {
            backup(thiz, method, self);
            EndCompiling(thiz, method);
        };

    static void MoveObsoleteMethods(JitCodeCache *thiz) {
        instance_.store(thiz, std::memory_order_relaxed);
        auto movements = GetJitMovements();
        LOGD("Before jit cache collection, moving %zu hooked methods", movements.size());
        for (auto [target, backup] : movements) {
            if (MoveObsoleteMethod_) [[likely]]
                MoveObsoleteMethod_(thiz, target, backup);
            else {
                backup->SetData(backup->GetData());
                target->SetData(nullptr);
            }
        }
    }

    inline static auto GarbageCollectCache_ =
            "_ZN3art3jit12JitCodeCache19GarbageCollectCacheEPNS_6ThreadE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, Thread *self) static -> void {
            MoveObsoleteMethods(thiz);
            backup(thiz, self);
        };

    inline static auto DoCollection_ =
            "_ZN3art3jit12JitCodeCache12DoCollectionEPNS_6ThreadE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, Thread *self) static -> void {
            MoveObsoleteMethods(thiz);
            backup(thiz, self);
        };

    inline static auto LookupOsrMethodHeader_ =
            "_ZN3art3jit12JitCodeCache21LookupOsrMethodHeaderEPNS_9ArtMethodE"_sym.hook->*[]
        <MemBackup auto backup>
        (JitCodeCache *thiz, ArtMethod *method) static -> void * {
            instance_.store(thiz, std::memory_order_relaxed);
            if (IsDeoptimized(method) || IsTwin(method)) [[unlikely]] {
                return nullptr;
            }
            return backup(thiz, method);
        };

    inline static auto WriteImageToDisk_ =
            "_ZN3art12RuntimeImage16WriteImageToDiskEPNSt3__112basic_stringIcNS1_11char_traitsIcEENS1_9allocatorIcEEEE"_sym.hook->*[]
        <Backup auto backup>
        (void *error_msg) static -> bool {
            LOGD("Skip the runtime app image: it would keep access flags changed by hooks");
            return false;
        };

public:
    static bool TracksInlining() {
        return (GetAndroidApiLevel() >= __ANDROID_API_P__ || inliner_guarded_) && begin_hooked_ && done_hooked_ && osr_hooked_ &&
               commit_guarded_ && InvalidateCompiledCodeFor_ && header_size_;
    }

    static uint64_t AdvanceInlineEpoch() { return inline_epoch_.fetch_add(1, std::memory_order_seq_cst) + 1; }

    static std::unordered_map<ArtMethod *, std::vector<void *>> TakeTwinCode() {
        std::lock_guard lk(twin_code_lock_);
        return std::exchange(twin_code_, {});
    }

    static bool InvalidateIfPossible(ArtMethod *method, void *entry) {
        auto *thiz = instance_.load(std::memory_order_relaxed);
        if (!thiz || !InvalidateCompiledCodeFor_) {
            return false;
        }
        Invalidate(thiz, method, entry);
        return true;
    }

    static bool CollectNow(JitCodeCache *thiz, Thread *self) {
        MoveObsoleteMethods(thiz);
        if (GarbageCollectCache_) {
            GarbageCollectCache_(thiz, self);
        } else if (DoCollection_) {
            DoCollection_(thiz, self);
        } else {
            return false;
        }
        return true;
    }

    static bool Collect() {
        auto *thiz = instance_.load(std::memory_order_relaxed);
        if (!thiz) {
            return false;
        }
        if (GetAndroidApiLevel() >= __ANDROID_API_V__) {
            return CollectNow(thiz, Thread::Current());
        }
        if (!begin_hooked_) {
            return false;
        }
        auto before = collections_.load(std::memory_order_acquire);
        collect_requested_.store(true, std::memory_order_release);
        for (int i = 0; i < 200; i++) {
            if (collections_.load(std::memory_order_acquire) != before) {
                return true;
            }
            usleep(5000);
        }
        collect_requested_.store(false, std::memory_order_release);
        return false;
    }

    static bool Init(const HookHandler &handler) {
        auto sdk_int = GetAndroidApiLevel();
        if (sdk_int >= __ANDROID_API_O__) [[likely]] {
            if (!handler(MoveObsoleteMethod_)) [[unlikely]] {
                return false;
            }
        }
        if (sdk_int >= __ANDROID_API_N__) [[likely]] {
            if (!handler(GarbageCollectCache_, DoCollection_)) [[unlikely]] {
                return false;
            }
            if (sdk_int < __ANDROID_API_P__) {
                inliner_guarded_ = handler(TryBuildAndInlineO_, TryBuildAndInlineN_);
                if (!inliner_guarded_) [[unlikely]] {
                    LOGW("Failed to guard the inliner: hooked methods may be inlined into callers compiled later");
                }
            }
            osr_hooked_ = handler(LookupOsrMethodHeader_);
            if (!osr_hooked_) [[unlikely]] {
                LOGW("Failed to hook LookupOsrMethodHeader, deoptimized methods may enter stale OSR code");
            }
            handler(InvalidateCompiledCodeFor_);
            if (sdk_int >= __ANDROID_API_V__) {
                handler(AddZombieCode_);
            }
            begin_hooked_ = handler(NotifyCompilationOfS_, NotifyCompilationOfR_, NotifyCompilationOfN_);
            done_hooked_ = handler(DoneCompilingU_, DoneCompilingS_, DoneCompilingN_);
            header_size_ = sdk_int >= __ANDROID_API_S__ ? 4
                         : sdk_int >= __ANDROID_API_Q__ ? 8
                         : sdk_int >= __ANDROID_API_O__ ? 24
                                                         : 20;
            commit_guarded_ = begin_hooked_ && done_hooked_ && handler(UpdateMethodsCode_);
            if (!commit_guarded_) [[unlikely]] {
                LOGW("Failed to guard JIT commits: a method hooked while it is compiled may lose its hook");
            }
            if (!TracksInlining()) [[unlikely]] {
                LOGW("JIT compilation of originals is disabled: cannot track inlining into them");
            }
            if (sdk_int >= __ANDROID_API_U__ && !handler(WriteImageToDisk_)) [[unlikely]] {
                LOGW("Failed to hook WriteImageToDisk, changed access flags may reach the runtime app image");
            }
        }
        return true;
    }
};
}  // namespace lsplant::art::jit
