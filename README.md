# exteraHook

`exteraHook` is an Android library project that builds a hook-compatible `aar` for embedding into a host app.

The main goal here is simple:

- keep the familiar `de.robv.android.xposed.*` API for existing integrations
- move the implementation into a standalone project
- ship a reusable library instead of tying everything to one app

## Modules

- `exterahook` - the library itself
- `shadowhook` - vendored ShadowHook 2.0.1, built from source for the supported ABIs
- `test-host` - scenario catalog run by instrumentation, Gradle Managed Devices or by hand from its UI

## What It Uses

- `LSPlant` for ART hooking
- `ShadowHook` for inline hooks
- `AndroidHiddenApiBypass` as the preferred hidden API bypass path, with native fallback

The public compatibility layer stays under `de.robv.android.xposed.*`.
The native API is `com.exteragram.hook` (interceptor chain). `de.robv.android.xposed.*` is a thin compatibility layer over it.

## Build

From the project root:

```bash
./gradlew :exterahook:testDebugUnitTest
./gradlew :exterahook:assembleRelease
./gradlew :test-host:connectedUniversalDebugAndroidTest
./gradlew :test-host:matrixCheck
```

Local Maven publication:

```bash
./gradlew :exterahook:publish \
  -PlocalPublishRepo=/absolute/path/to/exteraGram-Dev/Tools/maven
./gradlew :shadowhook:publish \
  -PlocalPublishRepo=/absolute/path/to/exteraGram-Dev/Tools/maven
cd third_party/LSPlant-master
./gradlew :LSPlant-master:lsplant:publishLsplantPublicationToLocalExteraRepoRepository \
  -PlocalPublishRepo=/absolute/path/to/exteraGram-Dev/Tools/maven
```

This publishes:

- `com.exteragram.hook:hook-core:1.0.0`
- `com.exteragram.hook.thirdparty:lsplant:6.4-extera.8`
- `com.bytedance.android:shadowhook:2.0.1` from the local vendored source build

## Integrating It

The practical integration notes are in [docs/host-integration.md](docs/host-integration.md).

That document covers:

- depending on `exterahook` from another module
- consuming the published local Maven artifact with `prefab`
- required runtime dependencies in the host app
- ABI expectations
- basic Java, Kotlin, and Chaquopy usage
- publishing a versioned artifact into a local Maven repository

## Notes

- supported ABIs are `armeabi-v7a` and `arm64-v8a`
- `exterahook` does not package `libshadowhook.so` or `libshadowhook_nothing.so` inside its own `aar`
- `shadowhook` is built locally from `third_party/shadowhook`; arm64 builds use `-mbranch-protection=standard`
- when a host app consumes `exterahook`, its dependency graph must also include the local `lsplant` artifact, local `shadowhook`, and `hiddenapibypass`
- hidden API bypass may be a problem for Google Play distribution, so treat that as a product decision, not just a technical toggle

## License

exteraHook is licensed under the [GNU Lesser General Public License v3.0 or later](COPYING.LESSER),
with [additional terms](ADDITIONAL_TERMS.md): an app that ships exteraHook and has a user interface
must name it, with a link to this repository, among the legal notices it displays.

Third-party code in this repository keeps its own license, see [NOTICE.md](NOTICE.md).
LSPlant is modified, see [its list of changes](third_party/LSPlant-master/EXTERAHOOK_CHANGES.md).
