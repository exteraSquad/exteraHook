/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hooktest.scenarios

import com.exteragram.hook.ErrorPolicy
import com.exteragram.hook.ExteraHook
import com.exteragram.hook.HookException
import com.exteragram.hook.HookHandle
import com.exteragram.hook.HookLogger
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.Expect
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.ScenarioContext
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.ApiTargets
import com.exteragram.hooktest.support.ConstructorProbe
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Member
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

object ApiScenarios {
    private const val HOT_CALLS = 200_000

    val all: List<Scenario> = listOf(
        scenario("api.intercept", Area.API, "intercept wraps a static method and unhooks cleanly") {
            ApiTargets.calls = 0
            val handle = ExteraHook.hook(ApiTargets.method("intercepted", String::class.java))
                .intercept { chain -> "hooked(${chain.proceed()})" }
            try {
                Expect.isTrue(handle.isActive, "handle is active")
                Expect.isTrue(ExteraHook.isHooked(ApiTargets.method("intercepted", String::class.java)), "isHooked")
                Expect.equal("hooked(original:x)", ApiTargets.intercepted("x"))
            } finally {
                handle.unhook()
            }
            Expect.isFalse(handle.isActive, "handle is inactive")
            Expect.equal("original:y", ApiTargets.intercepted("y"))
            Expect.equal(2, ApiTargets.calls)
        },

        scenario("api.instance-receiver", Area.API, "thisObject, args and proceedWith on an instance method") {
            val self = ApiTargets("self")
            var seen: Any? = null
            ExteraHook.hook(ApiTargets.method("greet", String::class.java)).intercept { chain ->
                seen = chain.thisObject
                "${chain.proceed()}|${chain.proceedWith(ApiTargets("other"), arrayOf("y"))}"
            }.use {
                Expect.equal("self:x|other:y", self.greet("x"))
                Expect.isTrue(seen === self, "thisObject is the receiver")
            }
        },

        scenario("api.priority-order", Area.API, "Interceptors nest by descending priority") {
            ApiTargets.trace.clear()
            val method = ApiTargets.method("ordered", String::class.java)
            val handles = listOf(10, 90, 50).map { priority ->
                ExteraHook.hook(method).priority(priority).intercept { chain ->
                    ApiTargets.trace.add("in:$priority")
                    chain.proceed().also { ApiTargets.trace.add("out:$priority") }
                }
            }
            try {
                ApiTargets.ordered("x")
                Expect.equal(
                    listOf("in:90", "in:50", "in:10", "original", "out:10", "out:50", "out:90"),
                    ApiTargets.trace.toList()
                )
            } finally {
                handles.forEach(HookHandle::unhook)
            }
        },

        scenario("api.proceed-twice", Area.API, "proceed can run the original twice with other arguments") {
            ApiTargets.calls = 0
            ExteraHook.hook(ApiTargets.method("twice", String::class.java))
                .intercept { chain -> "${chain.proceed()}|${chain.proceed(arrayOf("b"))}" }
                .use { Expect.equal("a|b", ApiTargets.twice("a")) }
            Expect.equal(2, ApiTargets.calls)
        },

        scenario("api.isolate", Area.API, "A failing interceptor is logged and the call goes on") {
            ApiTargets.calls = 0
            val logged = withCapturedLog {
                ExteraHook.hook(ApiTargets.method("isolated", String::class.java))
                    .intercept { throw IllegalStateException("boom") }
                    .use { Expect.equal("original:x", ApiTargets.isolated("x")) }
            }
            Expect.equal(1, ApiTargets.calls)
            Expect.equal(1, logged.size)
        },

        scenario("api.propagate", Area.API, "PROPAGATE hands interceptor failures to the caller") {
            ExteraHook.hook(ApiTargets.method("isolated", String::class.java))
                .errorPolicy(ErrorPolicy.PROPAGATE)
                .intercept { throw IllegalStateException("boom") }
                .use {
                    val error = Expect.throws(IllegalStateException::class.java) { ApiTargets.isolated("x") }
                    Expect.equal("boom", error.message)
                }
        },

        scenario("api.throw-to-caller", Area.API, "throwToCaller reaches the caller under isolation") {
            ApiTargets.calls = 0
            val logged = withCapturedLog {
                ExteraHook.hook(ApiTargets.method("deliberate", String::class.java))
                    .intercept { chain -> chain.throwToCaller(IllegalArgumentException("deliberate")) }
                    .use {
                        val error = Expect.throws(IllegalArgumentException::class.java) { ApiTargets.deliberate("x") }
                        Expect.equal("deliberate", error.message)
                    }
            }
            Expect.equal(0, ApiTargets.calls)
            Expect.equal(0, logged.size)
        },

        scenario("api.primitive-result", Area.API, "A wrong result for a primitive method falls back") {
            val logged = withCapturedLog {
                ExteraHook.hook(ApiTargets.method("primitive", Int::class.javaPrimitiveType!!))
                    .intercept { null }
                    .use { Expect.equal(2, ApiTargets.primitive(1)) }
            }
            Expect.equal(1, logged.size)
        },

        scenario("api.before", Area.API, "before rewrites args, returns early and throws early") {
            val method = ApiTargets.method("before", String::class.java)
            ExteraHook.hook(method).before { it.args[0] = "changed" }.use {
                Expect.equal("original:changed", ApiTargets.before("x"))
            }
            ExteraHook.hook(method).before { it.returnEarly("early") }.use {
                Expect.equal("early", ApiTargets.before("x"))
            }
            ExteraHook.hook(method).before { it.throwEarly(IllegalStateException("early")) }.use {
                Expect.equal("early", Expect.throws(IllegalStateException::class.java) { ApiTargets.before("x") }.message)
            }
        },

        scenario("api.after", Area.API, "after sees and replaces results and throwables") {
            ExteraHook.hook(ApiTargets.method("after", String::class.java)).after { it.setResult("${it.result}!") }.use {
                Expect.equal("original:x!", ApiTargets.after("x"))
            }
            var seen: Throwable? = null
            ExteraHook.hook(ApiTargets.method("afterThrows", String::class.java)).after {
                seen = it.throwable
                it.setResult("recovered")
            }.use {
                Expect.equal("recovered", ApiTargets.afterThrows("x"))
                Expect.isTrue(seen is IllegalArgumentException, "after saw the original exception")
            }
        },

        scenario("api.replace", Area.API, "replace skips the original") {
            ApiTargets.calls = 0
            ExteraHook.hook(ApiTargets.method("replaced", String::class.java))
                .replace { "replaced:${it.args[0]}" }
                .use { Expect.equal("replaced:x", ApiTargets.replaced("x")) }
            Expect.equal(0, ApiTargets.calls)
        },

        scenario("api.constructor", Area.API, "Constructors can be intercepted") {
            val constructor = ApiTargets.Created::class.java.getDeclaredConstructor(String::class.java)
            ExteraHook.hook(constructor).before { it.args[0] = "changed:${it.args[0]}" }.use {
                Expect.equal("changed:x", ApiTargets.Created("x").value)
            }
            Expect.equal("x", ApiTargets.Created("x").value)
        },

        scenario("api.unbound-native", Area.API, "A native method without code can be replaced") {
            Expect.throws(UnsatisfiedLinkError::class.java) { ApiTargets.unboundNative() }
            ExteraHook.hook(ApiTargets.method("unboundNative")).replace { true }.use {
                Expect.isTrue(ApiTargets.unboundNative(), "replaced native")
            }
            Expect.throws(UnsatisfiedLinkError::class.java) { ApiTargets.unboundNative() }
        },

        scenario("api.invoke-original", Area.API, "invokeOriginal bypasses interceptors") {
            val method = ApiTargets.method("invokeOriginal", String::class.java)
            ExteraHook.hook(method).replace { "hooked" }.use {
                Expect.equal("hooked", ApiTargets.invokeOriginal("x"))
                Expect.equal("original:x", ExteraHook.invokeOriginal(method, null, "x"))
            }
        },

        scenario("api.refused", Area.API, "Blacklisted targets are refused with HookException.Refused") {
            val target = XposedBridge::class.java.getDeclaredMethod("isHooked", Member::class.java)
            Expect.throws(HookException.Refused::class.java) { ExteraHook.hook(target).replace { true } }
            Expect.isFalse(ExteraHook.isHooked(target), "refused target is not registered")
            val own = ExteraHook::class.java.getDeclaredMethod("isHooked", Member::class.java)
            Expect.throws(HookException.Refused::class.java) { ExteraHook.hook(own).replace { true } }
        },

        scenario("api.unsupported", Area.API, "Abstract methods are rejected") {
            Expect.throws(HookException.Unsupported::class.java) {
                ExteraHook.hook(ApiTargets.Abstract::class.java.getDeclaredMethod("run")).replace { null }
            }
        },

        scenario("api.coexists-with-xposed", Area.API, "The new API and the Xposed bridge hook different methods together") {
            val newHandle = ExteraHook.hook(ApiTargets.method("coexisting", String::class.java)).replace { "new" }
            val oldHandle = XposedBridge.hookMethod(ApiTargets.method("intercepted", String::class.java), XC_MethodReplacement.returnConstant("old"))
            try {
                Expect.equal("new", ApiTargets.coexisting("x"))
                Expect.equal("old", ApiTargets.intercepted("x"))
            } finally {
                newHandle.unhook()
                oldHandle.unhook()
            }
            Expect.equal("original:x", ApiTargets.coexisting("x"))
            Expect.equal("original:x", ApiTargets.intercepted("x"))
        },

        scenario("api.unhook-after-jit-and-gc", Area.API, "Unhook a JIT-hot method, collect garbage, keep calling") {
            val expected = hotSum()
            ExteraHook.hook(ApiTargets.method("hot", Int::class.javaPrimitiveType!!)).intercept { it.proceed() }.use {
                Expect.equal(expected, hotSum(), "hooked")
            }
            collectGarbage()
            Expect.equal(expected, hotSum(), "after unhook and GC")
        },

        scenario("api.interceptor-released", Area.API, "A removed interceptor becomes collectable") {
            val reference = hookAndRelease()
            var attempts = 0
            while (reference.get() != null && attempts < 10) {
                collectGarbage()
                attempts++
            }
            log("gc attempts: $attempts")
            Expect.isNull(reference.get(), "interceptor is still reachable after unhook")
        },

        scenario("api.concurrent", Area.API, "Threads hook, call and unhook one method at once") {
            val method = ApiTargets.method("concurrent", Int::class.javaPrimitiveType!!)
            val start = CountDownLatch(1)
            val failure = AtomicReference<Throwable>()
            val workers = (0 until 8).map { index ->
                thread(name = "api-stress-$index") {
                    try {
                        start.await()
                        repeat(200) {
                            ExteraHook.hook(method).intercept { it.proceed() }.use {
                                val value = ApiTargets.concurrent(index)
                                if (value != index + 1) throw AssertionError("concurrent($index) returned $value")
                            }
                        }
                    } catch (t: Throwable) {
                        failure.compareAndSet(null, t)
                    }
                }
            }
            start.countDown()
            workers.forEach { it.join(60_000) }
            Expect.isFalse(workers.any { it.isAlive }, "workers finished in time")
            failure.get()?.let { throw AssertionError("worker failed", it) }
            Expect.isFalse(ExteraHook.isHooked(method), "nothing left hooked")
        },

        scenario("api.runtime-services", Area.API, "Runtime services work through ExteraHook.runtime") {
            val runtime = ExteraHook.runtime
            val instance = runtime.allocateInstance(ConstructorProbe::class.java)
            Expect.isFalse(instance.isInitialized, "constructor did not run")
            Expect.isTrue(runtime.invokeConstructor(instance, ConstructorProbe::class.java.getDeclaredConstructor()), "invokeConstructor")
            Expect.isTrue(instance.isInitialized, "constructor ran")
            Expect.isTrue(runtime.disableProfileSaver(), "disableProfileSaver")
            Expect.isTrue(runtime.disableHiddenApiRestrictions(), "disableHiddenApiRestrictions")
        },
    )

    private fun hotSum(): Long {
        var sum = 0L
        for (i in 0 until HOT_CALLS) {
            sum += ApiTargets.hot(i)
        }
        return sum
    }

    private fun collectGarbage() {
        repeat(3) {
            Runtime.getRuntime().gc()
            System.runFinalization()
            Thread.sleep(100)
        }
    }

    private fun ScenarioContext.hookAndRelease(): WeakReference<Any> {
        val interceptor = com.exteragram.hook.Interceptor { chain -> "hooked:${chain.arg(0)}" }
        ExteraHook.hook(ApiTargets.method("leak", String::class.java)).intercept(interceptor).use {
            Expect.equal("hooked:x", ApiTargets.leak("x"))
        }
        Expect.equal("original:x", ApiTargets.leak("x"))
        log("hooked and released")
        return WeakReference(interceptor)
    }

    private inline fun withCapturedLog(block: () -> Unit): List<String> {
        val logged = ArrayList<String>()
        ExteraHook.setLogger(HookLogger { message, _ -> synchronized(logged) { logged.add(message) } })
        try {
            block()
        } finally {
            ExteraHook.setLogger(null)
        }
        return logged
    }
}
