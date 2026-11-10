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
        minSdk = 21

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

- `com.exteragram.hook.thirdparty:lsplant:6.4-extera.4`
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
        minSdk = 21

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
    implementation("com.exteragram.hook:hook-core:1.0.0")
    implementation("com.exteragram.hook.thirdparty:lsplant:6.4-extera.4")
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
- publish `com.exteragram.hook:hook-core:1.0.0` into the host repository and consume it through `prefab`
- make sure `lsplant`, local `shadowhook`, and `hiddenapibypass` are available in the host app
- call hidden API bypass only if you really need it
- test on a real device, especially if Chaquopy is involved
