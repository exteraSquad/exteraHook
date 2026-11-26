# Host Integration

This is the short version of how to drop `exteraHook` into a host app without guessing.

If you only need one thing to remember, it is this:

- the public entry point is `com.exteragram.hook.ExteraHook`; `de.robv.android.xposed.XposedBridge` is a thin compatibility layer over it
- the host app must package the right native dependencies
- the host app should stick to `armeabi-v7a` and `arm64-v8a`
- ShadowHook is vendored and built locally as `2.0.1`; the arm64 build uses `-mbranch-protection=standard`

By default, `exterahook` warms the runtime very early at process start through `com.exteragram.hook.runtime.HookInitProvider`. Hosts that link the static library into their own `.so` call `ExteraHook.useEmbeddedRuntime()` before the first hook and usually remove the provider with `tools:node="remove"`.

## What You Add To The Host App

There are two common ways to use `exteraHook`.

## Option 1: Depend On `exterahook` Directly

If the host app is in the same Gradle project, this is the easiest setup.

`settings.gradle.kts`

```kotlin
include(":exterahook")
include(":shadowhook")
include(":host-app")

project(":shadowhook").projectDir = file("third_party/shadowhook")
```

`host-app/build.gradle.kts`

```kotlin
plugins {
    id("com.android.application")
}

android {
    defaultConfig {
        minSdk = 24

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }
}

dependencies {
    implementation(project(":shadowhook"))
    implementation(project(":exterahook"))
}
```

That is enough because `exterahook` already pulls in:

- `com.exteragram.hook.thirdparty:lsplant:6.4-extera.9`
- local `:shadowhook` (`com.bytedance.android:shadowhook:2.0.1` when published)
- `org.lsposed.hiddenapibypass:hiddenapibypass:6.1`

## Option 2: Use The Published Local Maven Artifact

This is the cleanest option when another repository wants a committed binary but still needs the native code to link into its own library through `prefab`.

Publish into a file-based Maven repository:

```bash
./gradlew :exterahook:publish \
  -PlocalPublishRepo=/absolute/path/to/host-app/Tools/maven
./gradlew :shadowhook:publish \
  -PlocalPublishRepo=/absolute/path/to/host-app/Tools/maven
cd third_party/LSPlant-master
./gradlew :LSPlant-master:lsplant:publishLsplantPublicationToLocalExteraRepoRepository \
  -PlocalPublishRepo=/absolute/path/to/host-app/Tools/maven
```

Then consume it from the host app:

`host-app/build.gradle.kts`

```kotlin
android {
    buildFeatures {
        prefab = true
    }

    defaultConfig {
        minSdk = 24

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }
}

repositories {
    google()
    mavenCentral()
    maven {
        url = uri("$rootDir/Tools/maven")
    }
}

dependencies {
    implementation("com.exteragram.hook:hook-core:1.0.1")
    implementation("com.exteragram.hook.thirdparty:lsplant:6.4-extera.9")
    implementation("com.bytedance.android:shadowhook:2.0.1")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
}
```

`CMakeLists.txt`

```cmake
find_package(lsplant REQUIRED CONFIG)
find_package(shadowhook REQUIRED CONFIG)
find_package(exterahook REQUIRED CONFIG)

target_link_libraries(host_native_lib
        exterahook::exterahook
        lsplant::lsplant
        lsplant::dex_builder_static
        shadowhook::shadowhook
        z)
```

With this setup, the committed Maven files live in the host repository and no sibling source checkout is needed for the normal app build.

The `lsplant` archive carries LTO bitcode, so link the host library with the same NDK it was built with (`29.0.14206865`) or a newer one; older linkers fail with `Unknown attribute kind`.

Calling `ExteraHookJniOnLoad` from the host's `JNI_OnLoad` is cheap: `libart.so` is parsed and the ART hooks are installed lazily, on the first exteraHook call that needs them, on whatever thread makes it.

## ABI Rules

`exterahook` only ships:

- `armeabi-v7a`
- `arm64-v8a`

The host app should use the same ABI set. If the host app still packages `x86` or `x86_64`, you are setting yourself up for inconsistent installs or missing native libs.

## Basic Usage

The native API is an interceptor chain:

```kotlin
import com.exteragram.hook.ExteraHook

val target = SomeClass::class.java.getDeclaredMethod("targetMethod", String::class.java)

ExteraHook.hook(target).priority(60).intercept { chain ->
    "hooked(${chain.proceed()})"
}.use {
    SomeClass().targetMethod("x")
}

val handle = ExteraHook.hook(target).before { call -> call.args[0] = "changed" }
handle.unhook()
```

- `chain.proceed()` may run the rest of the chain more than once, with other arguments (`proceed(args)`) or another receiver (`proceedWith`).
- By default a throwing interceptor is isolated: the failure goes to `ExteraHook.setLogger(...)` and the call goes on. Use `chain.throwToCaller(t)` for a deliberate exception, or `errorPolicy(ErrorPolicy.PROPAGATE)`.
- Failures are typed: `HookException.Refused` (policy), `Unsupported`, `InstallFailed`, `Unavailable`.
- Runtime helpers live in `ExteraHook.runtime`.

The compatibility API stays under the classic package names and shares the same priority order:

```java
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

Method target = SomeClass.class.getDeclaredMethod("targetMethod");

XC_MethodHook.Unhook unhook = XposedBridge.hookMethod(target, new XC_MethodHook() {
    @Override
    protected void beforeHookedMethod(MethodHookParam param) {
        param.setResult("hooked-result");
    }
});
```

To remove the hook later:

```java
unhook.unhook();
```

## Kotlin Example

```kotlin
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

val target = SomeClass::class.java.getDeclaredMethod("targetMethod")

val unhook = XposedBridge.hookMethod(target, object : XC_MethodHook() {
    override fun beforeHookedMethod(param: MethodHookParam) {
        param.result = "hooked-result"
    }
})
```

## Hidden API Bypass

If your runtime path needs hidden API access, call:

```java
boolean ok = XposedBridge.disableHiddenApiRestrictions();
```

What happens under the hood:

- `AndroidHiddenApiBypass` is tried first
- native fallback is used if the Java path is unavailable or blocked

You do not need to choose the strategy manually.

One practical warning: this can be a policy problem for Google Play builds. Treat it as a shipping decision, not just a helper call.

## Profile Saver

Profile saver disabling is exposed through:

```java
boolean ok = XposedBridge.disableProfileSaver();
```

This path is native-only.

## Original Calls

`proceed()` of a whole-method hook calls the original through reflection until the hook has
called it `OriginalAcceleration.threshold` times (4096 by default). After that a small direct
invoker is generated on a background daemon thread named `exteraHook-original`, and later calls
skip reflection. Calls with arguments of the wrong type still go through reflection.

```kotlin
OriginalAcceleration.threshold = 4096
OriginalAcceleration.executor = Executor { task -> myBackgroundExecutor.execute(task) }
OriginalAcceleration.enabled = false
```

A method that has only partial hooks enters its patched body directly; set
`PartialHooks.directEntry = false` to go through the hook stub instead.

### Compiled originals

A method hooked before the JIT compiled it used to run its original in the interpreter for the
life of the process. When the direct invoker is built and the backup still has an interpreter
entry point, the original now runs through a compilable copy of the method, which the JIT warms up
and compiles like any other method. Things a host should know:

- The copy and the generated class that holds it stay for the life of the process, one per
  accelerated method. The class of that method is pinned as well.
- `ExteraHook.deoptimize(method)` on a hooked method switches its original back to the interpreted
  backup for good.
- The compiled original may inline a small callee. When a method is hooked for the first time,
  the compiled code of every copy is invalidated through ART, and a compilation of a copy that
  started before the hook is discarded when it finishes, so the copies are recompiled without the
  newly hooked method. Calls that are already running in the old code finish there. The first hook
  of a method costs one more pass over the copies while threads are suspended; re-hooking a method
  that was hooked once does not.
- The copies are only created when the runtime could hook the JIT functions this relies on
  (`NotifyCompilationOf`, `DoneCompiling`, `InvalidateCompiledCodeFor`, `UpdateMethodsCode`,
  `LookupOsrMethodHeader`, and on API 24–27 also `HInliner::TryBuildAndInline` in
  `libart-compiler.so`). Otherwise originals stay interpreted as before. The copies never use
  OSR code.
- On API 24–25 the original of a method that already had JIT code when it was hooked runs in the
  interpreter: ART 7 cannot hand that code over to the backup, and it would be freed under it.
- `OriginalAcceleration.compileOriginals = false` keeps the old behaviour.

### Inlining on API 24–27

The ART compiler of Android 7.0–8.1 inlines methods it was told not to compile, so a hooked method
could end up inlined into callers compiled after the hook. The runtime hooks the inliner on these
versions and refuses to inline hooked methods. Callers that were compiled before the hook keep the
old code, as on every version (`ExteraHook.deoptimize(caller)`).

### Methods hooked while they are compiled

A JIT compilation that was running when its method got hooked used to finish by writing the
compiled code over the hook, so the hook silently stopped working. The runtime now drops such a
result; the method keeps its hook and its original keeps running through the backup.

### Runtime app image and generated dex files

On API 34+ ART writes a runtime app image (`cache/oat_primary`) for apps without a compiled app
image. It stores method and field access flags as they are at that moment, so flags changed by
hooks (not compilable, public) would come back in the next process. Once the hook runtime is
initialized the image is not written, and an image left by an earlier version is deleted when the
library loads. Apps that are compiled with a profile have a regular app image and are not affected.

Dex files generated for hooks are never unmapped: ART clears interpreter caches without waiting
for running threads when such a file is closed, which crashed the collector under hook/unhook
churn. Each one is a few kilobytes.

## Partial Hooks: Access And Constructors

- Members that a patched body needs are made public only while a generation that uses them is
  alive. When the generation is collected, the flag is removed and `getModifiers()` shows the
  declared access again. `PartialHooks.publishedCount()` reports how many are published now.
- Package-private virtual methods of non-final classes are called through a bridge instead of
  being published, so a class from another package cannot start overriding them. The bridge costs
  a reflective call; `PartialHooks.publishOverridableMethods = true` publishes them instead.
- `HookTarget.callSite`, `fieldRead`, `fieldWrite` and `instruction` accept a constructor as the
  method that contains the hook. The super or this call itself cannot be a call site.
- `HookTarget.callSite(inMethod, constructor)` hooks `new X(...)`. `chain.thisObject` is null,
  `proceed()` creates and returns the object, and the result of the interceptor is the object the
  code gets, so it must be an instance of `X`. The object allocated by the original `new-instance`
  is dropped.

## Chaquopy / Python

The old package names are kept on purpose so existing Python-side integrations do not have to be rewritten.

Minimal example:

```python
from java import jclass

XposedBridge = jclass("de.robv.android.xposed.XposedBridge")
XC_MethodHook = jclass("de.robv.android.xposed.XC_MethodHook")
TargetClass = jclass("com.example.host.TargetClass")

target = TargetClass.class_.getDeclaredMethod("targetMethod")

class MyHook(XC_MethodHook):
    def beforeHookedMethod(self, param):
        param.setResult("hooked-from-python")

unhook = XposedBridge.hookMethod(target, MyHook())
```

Make sure the host app dependency graph also pulls in `lsplant`, `shadowhook`, and `hiddenapibypass`. Those are the easiest pieces to miss when wiring the runtime.

## ShadowHook Packaging

`exterahook` intentionally does not package:

- `libshadowhook.so`
- `libshadowhook_nothing.so`

That is expected. The host app gets those through the local `shadowhook` module or through the locally published `com.bytedance.android:shadowhook:2.0.1` artifact. Do not replace it with Maven Central if you need the `-mbranch-protection=standard` arm64 build.

You also do not need to call `ShadowHook.init(...)` yourself when you use `XposedBridge`; the runtime does that lazily.

## Test Host Reference

Every runtime path has a scenario in the test host, for example:

- [test-host/src/main/java/com/exteragram/hooktest/scenarios/](../test-host/src/main/java/com/exteragram/hooktest/scenarios/)

Scenarios are grouped by area: init, method hooks, Xposed compat semantics, unhook, policy, runtime services and stress.

## Checklist

- use `armeabi-v7a` and `arm64-v8a`
- publish `com.exteragram.hook:hook-core:1.0.1` into the host repository and consume it through `prefab`
- make sure `lsplant`, local `shadowhook`, and `hiddenapibypass` are available in the host app
- call hidden API bypass only if you really need it
- test on a real device, especially if Chaquopy is involved
