-keep class de.robv.android.xposed.** { *; }
-keep public class com.exteragram.hook.* { public *; }
-keep public class com.exteragram.hook.partial.* { public *; }
-keep class com.exteragram.hook.engine.Trampoline { *; }
-keep public class com.exteragram.hook.engine.OriginalAcceleration { public *; }
-keep class com.exteragram.hook.runtime.NativeBindings { *; }
-keep class com.exteragram.hook.runtime.Runtimes { *; }
-keep class com.exteragram.hook.runtime.HookInitProvider { *; }

-keepclasseswithmembers class * {
    native <methods>;
}
-keep class com.exteragram.hook.partial.LayoutProbe { *; }
