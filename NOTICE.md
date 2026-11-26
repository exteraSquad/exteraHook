# Third-party material

exteraHook includes or builds the following third-party code. Each part keeps its own license,
found at the path listed.

| Component | Authors | Path | License | Modified |
|---|---|---|---|---|
| [LSPlant](https://github.com/LSPosed/LSPlant) | LSPosed | `third_party/LSPlant-master` | LGPL-3.0, `third_party/LSPlant-master/LICENSE` | Yes, see [EXTERAHOOK_CHANGES.md](third_party/LSPlant-master/EXTERAHOOK_CHANGES.md) |
| DexBuilder | LSPosed | `third_party/LSPlant-master/lsplant/src/main/jni/external/dex_builder` | LGPL-3.0, `LICENSE` in that directory | Yes, `include/slicer/hash_table.h` |
| [parallel-hashmap](https://github.com/greg7mdp/parallel-hashmap) | Gregory Popovitch | `.../dex_builder/external/parallel_hashmap` | Apache-2.0, `LICENSE` in that directory | No |
| [ShadowHook](https://github.com/bytedance/android-inline-hook) 2.0.1 | ByteDance Inc. | `third_party/shadowhook` | MIT, `third_party/shadowhook/LICENSE` | Build script only |
| [xDL](https://github.com/hexhacking/xDL) | HexHacking Team | `third_party/shadowhook/src/main/cpp/third_party/xdl` | MIT, `LICENSE` in that directory | No |
| [Linux Syscall Support](https://chromium.googlesource.com/linux-syscall-support) | Google Inc. | `third_party/shadowhook/src/main/cpp/third_party/lss` | BSD-3-Clause, `LICENSE` in that directory | No |
| slicer, from AOSP `android-12.0.0_r1` | The Android Open Source Project | `hook-core/src/main/cpp/third_party/slicer` | Apache-2.0, `LICENSE` in that directory | Yes, `instrumentation.cc` |
| [XZ Embedded](https://tukaani.org/xz/embedded.html) | Lasse Collin, Igor Pavlov | `hook-core/src/main/cpp/third_party/xz` | Public domain, `COPYING` in that directory | No |
| [Xposed API](https://github.com/rovo89/XposedBridge) | rovo89, Tungstwenty | `hook-core/src/main/java/de/robv/android/xposed` | Apache-2.0 | Yes, as marked in each file |

Modified files carry a notice in their header. LSPlant's changes are listed in
[EXTERAHOOK_CHANGES.md](third_party/LSPlant-master/EXTERAHOOK_CHANGES.md).

`hook-core` also depends on [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass)
(LSPosed, Apache-2.0) as a Maven artifact. It is not part of this repository.
