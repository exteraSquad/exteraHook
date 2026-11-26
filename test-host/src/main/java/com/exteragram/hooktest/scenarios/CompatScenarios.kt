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

package com.exteragram.hooktest.scenarios

import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.Expect
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.after
import com.exteragram.hooktest.scenario.before
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.scenario.withHook
import com.exteragram.hooktest.support.GeneratedHooks
import com.exteragram.hooktest.support.Targets
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge

object CompatScenarios {
    val all: List<Scenario> = listOf(
        scenario("compat.callback-order", Area.COMPAT, "Befores run by descending priority, afters in reverse") {
            Targets.trace.clear()
            val hooks = listOf(10, 50, 90).map { priority ->
                object : XC_MethodHook(priority) {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        Targets.trace.add("before:$priority")
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        Targets.trace.add("after:$priority")
                    }
                }
            }
            val method = Targets.method("ordered", String::class.java)
            val unhooks = hooks.map { XposedBridge.hookMethod(method, it) }
            try {
                Expect.equal("x", Targets.ordered("x"))
                Expect.equal(
                    listOf("before:90", "before:50", "before:10", "original", "after:10", "after:50", "after:90"),
                    Targets.trace.toList()
                )
            } finally {
                unhooks.forEach { it.unhook() }
            }
        },

        scenario("compat.return-early", Area.COMPAT, "setResult in before skips the original and lower hooks") {
            Targets.trace.clear()
            val high = object : XC_MethodHook(90) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("before:90")
                    param.result = "early"
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("after:90")
                }
            }
            val low = object : XC_MethodHook(10) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("before:10")
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("after:10")
                }
            }
            val method = Targets.method("earlyReturn", String::class.java)
            withHook(method, high) {
                withHook(method, low) {
                    Expect.equal("early", Targets.earlyReturn("x"))
                    Expect.equal(listOf("before:90", "after:90"), Targets.trace.toList())
                }
            }
        },

        scenario("compat.before-throws-is-isolated", Area.COMPAT, "A throwing before is logged and the call goes on") {
            Targets.trace.clear()
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("before")
                    throw IllegalStateException("boom")
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("after")
                }
            }
            withHook(Targets.method("beforeThrows", String::class.java), hook) {
                Expect.equal("x", Targets.beforeThrows("x"))
                Expect.equal(listOf("before", "original", "after"), Targets.trace.toList())
            }
        },

        scenario("compat.after-throws-restores-result", Area.COMPAT, "A throwing after rolls the result back") {
            var seenByHigh: Any? = null
            val low = after(10) {
                it.result = "low"
                throw IllegalStateException("boom")
            }
            val high = after(90) { seenByHigh = it.result }
            val method = Targets.method("afterThrows", String::class.java)
            withHook(method, low) {
                withHook(method, high) {
                    Expect.equal("x", Targets.afterThrows("x"))
                    Expect.equal("x", seenByHigh, "after with higher priority sees the restored result")
                }
            }
        },

        scenario("compat.set-throwable-in-before", Area.COMPAT, "setThrowable in before skips the original and throws") {
            Targets.trace.clear()
            val hook = before { it.throwable = IllegalArgumentException("from hook") }
            withHook(Targets.method("setThrowableInBefore", String::class.java), hook) {
                val error = Expect.throws(IllegalArgumentException::class.java) { Targets.setThrowableInBefore("x") }
                Expect.equal("from hook", error.message)
                Expect.equal(emptyList<String>(), Targets.trace.toList())
            }
        },

        scenario("compat.original-throws", Area.COMPAT, "Exceptions of the original reach after hooks and the caller") {
            var seen: Throwable? = null
            val hook = after {
                Expect.isTrue(it.hasThrowable(), "after sees the throwable")
                seen = it.throwable
            }
            withHook(Targets.method("originalThrows", String::class.java), hook) {
                val error = Expect.throws(IllegalStateException::class.java) { Targets.originalThrows("x") }
                Expect.equal("original:x", error.message)
                Expect.isTrue(seen === error, "the caller gets the same throwable the hook saw")
            }
        },

        scenario("compat.this-and-args", Area.COMPAT, "thisObject and args are exposed and writable") {
            val target = Targets("named")
            var seenThis: Any? = Unit
            val instanceHook = before {
                seenThis = it.thisObject
                it.args[0] = "changed"
            }
            withHook(Targets.method("echo", String::class.java), instanceHook) {
                Expect.equal("named:changed", target.echo("x"))
                Expect.isTrue(seenThis === target, "thisObject is the receiver")
            }
            var staticThis: Any? = Unit
            val staticHook = before { staticThis = it.thisObject }
            withHook(Targets.method("staticEcho", String::class.java), staticHook) {
                Expect.equal("static:x", Targets.staticEcho("x"))
                Expect.isNull(staticThis, "thisObject of a static method")
            }
        },

        scenario("compat.method-field", Area.COMPAT, "param.method is the hooked member") {
            val method = Targets.method("isHookedTarget")
            var seen: Any? = null
            withHook(method, before { seen = it.method }) {
                Targets.isHookedTarget()
                Expect.equal(method, seen)
            }
        },

        scenario("compat.invoke-original", Area.COMPAT, "invokeOriginalMethod bypasses hooks") {
            val method = Targets.method("invokeOriginal", String::class.java)
            withHook(method, XC_MethodReplacement.returnConstant("hooked")) {
                Expect.equal("hooked", Targets.invokeOriginal("x"))
                Expect.equal("original:x", XposedBridge.invokeOriginalMethod(method, null, arrayOf("x")))
            }
            Expect.equal(
                "static:y",
                XposedBridge.invokeOriginalMethod(Targets.method("staticEcho", String::class.java), null, arrayOf("y"))
            )
        },

        scenario("compat.hook-all-methods", Area.COMPAT, "hookAllMethods covers every overload") {
            val unhooks = XposedBridge.hookAllMethods(Targets::class.java, "overloaded", before { it.result = "hooked" })
            try {
                Expect.equal(2, unhooks.size)
                Expect.equal("hooked", Targets.overloaded("a"))
                Expect.equal("hooked", Targets.overloaded(1))
            } finally {
                unhooks.forEach { it.unhook() }
            }
            Expect.equal("string:a", Targets.overloaded("a"))
            Expect.equal("int:1", Targets.overloaded(1))
        },

        scenario("compat.hook-all-constructors", Area.COMPAT, "hookAllConstructors covers every constructor") {
            val seen = ArrayList<Any?>()
            val unhooks = XposedBridge.hookAllConstructors(
                Targets.ConstructorTarget::class.java,
                after { seen.add(it.args[0]) }
            )
            try {
                Expect.equal(2, unhooks.size)
                Expect.equal("a", Targets.ConstructorTarget("a").value)
                Expect.equal("int:1", Targets.ConstructorTarget(1).value)
                Expect.equal(listOf<Any?>("a", 1), seen.toList())
            } finally {
                unhooks.forEach { it.unhook() }
            }
        },

        scenario("compat.unhook-by-member", Area.COMPAT, "The deprecated unhookMethod removes one callback") {
            val method = Targets.method("unhookByMember", String::class.java)
            val callback = before { it.result = "hooked" }
            XposedBridge.hookMethod(method, callback)
            Expect.equal("hooked", Targets.unhookByMember("x"))
            @Suppress("DEPRECATION")
            XposedBridge.unhookMethod(method, callback)
            Expect.equal("original:x", Targets.unhookByMember("x"))
        },

        scenario("compat.is-hooked", Area.COMPAT, "isHooked follows hook and unhook") {
            val method = Targets.method("isHookedTarget")
            Expect.isFalse(XposedBridge.isHooked(method), "not hooked yet")
            withHook(method, before { }) {
                Expect.isTrue(XposedBridge.isHooked(method), "hooked")
            }
            Expect.isFalse(XposedBridge.isHooked(method), "unhooked")
        },

        scenario("compat.unhook-handle", Area.COMPAT, "Unhook exposes the member and the callback") {
            val method = Targets.method("isHookedTarget")
            val callback = before { }
            withHook(method, callback) { unhook ->
                Expect.equal(method, unhook.hookedMethod)
                Expect.isTrue(unhook.callback === callback, "getCallback returns the hook")
            }
        },

        scenario("compat.same-callback-twice", Area.COMPAT, "Hooking the same callback twice keeps one entry") {
            val method = Targets.method("hookTwiceSameCallback", String::class.java)
            var calls = 0
            val callback = before { calls++ }
            val first = XposedBridge.hookMethod(method, callback)
            val second = XposedBridge.hookMethod(method, callback)
            try {
                Targets.hookTwiceSameCallback("x")
                Expect.equal(1, calls, "callback runs once per call")
                first.unhook()
                Expect.isFalse(XposedBridge.isHooked(method), "one unhook removes the single entry")
            } finally {
                second.unhook()
            }
        },

        scenario("compat.generated-subclass", Area.COMPAT, "A runtime-generated XC_MethodHook subclass works") {
            val hook = GeneratedHooks.createBeforeHook(context)
            withHook(Targets.method("generatedSubclass", String::class.java), hook) {
                Expect.equal("generated:x", Targets.generatedSubclass("x"))
            }
            Expect.equal("original:x", Targets.generatedSubclass("x"))
        },

        scenario("compat.object-extra", Area.COMPAT, "Object extras set in before are visible in after") {
            var seen: Any? = null
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.setObjectExtra("key", 42)
                    param.extra.putString("bundle", "value")
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    seen = "${param.getObjectExtra("key")}/${param.extra.getString("bundle")}"
                }
            }
            withHook(Targets.method("objectExtra", String::class.java), hook) {
                Expect.equal("original:x", Targets.objectExtra("x"))
                Expect.equal("42/value", seen)
            }
        },

        scenario("compat.mixed-with-api", Area.COMPAT, "Xposed callbacks and new interceptors share one priority order") {
            Targets.trace.clear()
            val method = Targets.method("mixed", String::class.java)
            val xposed = object : XC_MethodHook(70) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("xposed:before")
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    Targets.trace.add("xposed:after")
                }
            }
            val api = com.exteragram.hook.ExteraHook.hook(method).priority(90).intercept { chain ->
                Targets.trace.add("api:in")
                chain.proceed().also { Targets.trace.add("api:out") }
            }
            val low = com.exteragram.hook.ExteraHook.hook(method).priority(10).intercept { chain -> "low(${chain.proceed()})" }
            try {
                withHook(method, xposed) {
                    Expect.equal("low(original:x)", Targets.mixed("x"))
                    Expect.equal(
                        listOf("api:in", "xposed:before", "original", "xposed:after", "api:out"),
                        Targets.trace.toList()
                    )
                }
            } finally {
                api.unhook()
                low.unhook()
            }
            Expect.isFalse(XposedBridge.isHooked(method), "everything unhooked")
        },

        scenario("compat.replace-do-nothing", Area.COMPAT, "DO_NOTHING skips a void method") {
            val target = Targets()
            target.count()
            Expect.equal(1, target.counter)
            withHook(Targets.method("count"), XC_MethodReplacement.DO_NOTHING) {
                target.count()
                Expect.equal(1, target.counter)
            }
            target.count()
            Expect.equal(2, target.counter)
        },

        primitiveFallback("compat.primitive-replacement-null", "returnConstant(null) on boolean falls back") {
            XC_MethodReplacement.returnConstant(null)
        },
        primitiveFallback("compat.primitive-replacement-wrong-type", "returnConstant(String) on boolean falls back") {
            XC_MethodReplacement.returnConstant("not a boolean")
        },
        primitiveFallback("compat.primitive-before-null", "setResult(null) in before on boolean falls back") {
            before { it.result = null }
        },
        primitiveFallback("compat.primitive-after-null", "setResult(null) in after on boolean is restored") {
            after { it.result = null }
        },
    )

    private fun primitiveFallback(id: String, title: String, hook: () -> XC_MethodHook) =
        scenario(id, Area.COMPAT, title) {
            val target = Targets()
            withHook(Targets.method("primitiveBoolean"), hook()) {
                Expect.isTrue(target.primitiveBoolean(), "original result")
                Expect.equal(1, target.counter, "original ran once")
            }
        }
}
