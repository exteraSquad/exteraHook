# Changes made by exteraHook

This directory holds LSPlant by LSPosed, imported from the `master` branch of
<https://github.com/LSPosed/LSPlant> on 2026-03-31 and modified since. It stays under the GNU Lesser
General Public License, version 3 (see [LICENSE](LICENSE)). It is published as
`com.exteragram.hook.thirdparty:lsplant:6.4-extera.N`.

Changes, by date:

- 2026-03-31: build limited to `armeabi-v7a` and `arm64-v8a`.
- 2026-04-07: initialization fallback for Android 17; local Maven publication with static native
  libraries for prefab.
- 2026-04-25 to 2026-06-17: fixes by Eirv: API level detection, the `CompilationKind::kOptimized`
  value in the JIT, a JIT crash when hooking intrinsic boot classpath methods on Android 15 and
  later, trampoline addresses based on `getpagesize`, the default dex path of `PathClassLoader`,
  the type of `access_flags` and `kAccFinal`, and `JNI_TRUE` for reflected hook and backup methods.
- 2026-10-01: `UnHook` cancels a pending JIT code movement and keeps the hooker class alive when it
  cannot.
- 2026-10-23: the backup of an inline hook is published before the target is patched; faster and
  safer lazy runtime initialization.
- 2026-11-10: support for the `com.exteragram.hook` engine and for call-site, field and instruction
  hooks.
- 2026-11-12: entry retargeting, compilable twins of original methods, and tracking of inlining into
  them (`art/runtime/jit/jit_code_cache.cxx`).
- DexBuilder's `include/slicer/hash_table.h` inserts outside `SLICER_CHECK`, which is empty in
  release builds.

The exact changes are in the history of this repository:
`git log -p -- third_party/LSPlant-master`.
