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

package com.exteragram.hook.engine

import com.exteragram.hook.ErrorPolicy
import com.exteragram.hook.HookException
import com.exteragram.hook.HookHandle
import com.exteragram.hook.HookTarget
import com.exteragram.hook.Interceptor
import com.exteragram.hook.Priority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Member
import java.lang.reflect.Method

class HookEngineTest {
    private lateinit var backend: FakeBackend
    private lateinit var engine: HookEngine
    private val logged = ArrayList<String>()

    @Before
    fun setUp() {
        backend = FakeBackend()
        engine = HookEngine(backend) { com.exteragram.hook.HookLogger { message, _ -> logged.add(message) } }
        Targets.trace.clear()
        Targets.calls = 0
    }

    private fun hook(
        member: Member,
        priority: Int = Priority.DEFAULT,
        policy: ErrorPolicy = ErrorPolicy.ISOLATE,
        interceptor: Interceptor,
    ): HookHandle = engine.install(HookTarget.Method(member), priority, policy, interceptor)

    private fun call(member: Member, vararg raw: Any?): Any? = backend.trampolines.getValue(member).callback(arrayOf(*raw))

    @Test
    fun interceptorsRunByDescendingPriorityAroundTheOriginal() {
        listOf(10, 90, 50).forEach { priority ->
            hook(ECHO, priority) { chain ->
                Targets.trace.add("in:$priority")
                chain.proceed().also { Targets.trace.add("out:$priority") }
            }
        }
        assertEquals("x", call(ECHO, "x"))
        assertEquals(listOf("in:90", "in:50", "in:10", "echo:x", "out:10", "out:50", "out:90"), Targets.trace)
    }

    @Test
    fun equalPrioritiesKeepInstallOrder() {
        hook(ECHO) { Targets.trace.add("first"); it.proceed() }
        hook(ECHO) { Targets.trace.add("second"); it.proceed() }
        call(ECHO, "x")
        assertEquals(listOf("first", "second", "echo:x"), Targets.trace)
    }

    @Test
    fun proceedCanRunTwiceAndChangeArguments() {
        hook(ECHO) { chain -> "${chain.proceed()}|${chain.proceed(arrayOf("y"))}" }
        assertEquals("x|y", call(ECHO, "x"))
        assertEquals(2, Targets.calls)
    }

    @Test
    fun proceedWithReplacesTheReceiver() {
        hook(NAME) { chain -> chain.proceedWith(Targets("other"), arrayOf()) }
        assertEquals("other", call(NAME, Targets("self")))
    }

    @Test
    fun instanceCallsExposeThisAndArgs() {
        val self = Targets("self")
        var seenThis: Any? = null
        var seenArgs: List<Any?> = emptyList()
        hook(GREET) { chain ->
            seenThis = chain.thisObject
            seenArgs = chain.args
            chain.proceed()
        }
        assertEquals("self:hi", call(GREET, self, "hi"))
        assertSame(self, seenThis)
        assertEquals(listOf("hi"), seenArgs)
    }

    @Test
    fun argsViewIsReadOnly() {
        var failure: Throwable? = null
        hook(ECHO) { chain ->
            failure = runCatching { (chain.args as MutableList<Any?>)[0] = "z" }.exceptionOrNull()
            chain.proceed()
        }
        assertEquals("x", call(ECHO, "x"))
        assertTrue(failure is UnsupportedOperationException)
    }

    @Test
    fun isolatedFailureBeforeProceedFallsBackToTheChain() {
        hook(ECHO) { throw IllegalStateException("boom") }
        assertEquals("x", call(ECHO, "x"))
        assertEquals(1, Targets.calls)
        assertEquals(1, logged.size)
    }

    @Test
    fun isolatedFailureAfterProceedKeepsTheRecordedResult() {
        hook(ECHO) { chain ->
            chain.proceed()
            throw IllegalStateException("boom")
        }
        assertEquals("x", call(ECHO, "x"))
        assertEquals(1, Targets.calls)
        assertEquals(1, logged.size)
    }

    @Test
    fun propagatingFailureReachesTheCaller() {
        hook(ECHO, policy = ErrorPolicy.PROPAGATE) { throw IllegalStateException("boom") }
        val error = assertThrows(IllegalStateException::class.java) { call(ECHO, "x") }
        assertEquals("boom", error.message)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun exceptionsOfTheOriginalPassThroughIsolatedInterceptors() {
        hook(FAIL) { chain -> chain.proceed() }
        val error = assertThrows(IllegalArgumentException::class.java) { call(FAIL, "x") }
        assertEquals("fail:x", error.message)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun throwToCallerBypassesIsolation() {
        hook(ECHO) { chain -> chain.throwToCaller(IllegalArgumentException("deliberate")) }
        val error = assertThrows(IllegalArgumentException::class.java) { call(ECHO, "x") }
        assertEquals("deliberate", error.message)
        assertEquals(0, Targets.calls)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun invalidPrimitiveResultIsIsolated() {
        hook(ADD) { null }
        assertEquals(5, call(ADD, 2, 3))
        assertEquals(1, logged.size)
    }

    @Test
    fun invalidPrimitiveResultPropagatesWhenAsked() {
        hook(ADD, policy = ErrorPolicy.PROPAGATE) { "nope" }
        assertThrows(IllegalStateException::class.java) { call(ADD, 2, 3) }
    }

    @Test
    fun invalidReferenceResultIsIsolated() {
        hook(ECHO) { 42 }
        assertEquals("x", call(ECHO, "x"))
        assertEquals(1, logged.size)
    }

    @Test
    fun voidMethodsIgnoreResults() {
        hook(TOUCH) { chain -> chain.proceed(); "ignored" }
        assertNull(call(TOUCH))
        assertEquals(1, Targets.calls)
    }

    @Test
    fun beforeCanRewriteArgsReturnEarlyOrThrow() {
        val handle = engine.install(HookTarget.Method(ECHO), 90, ErrorPolicy.ISOLATE, Interceptors.before { it.args[0] = "changed" })
        assertEquals("changed", call(ECHO, "x"))
        handle.unhook()

        engine.install(HookTarget.Method(ECHO), 90, ErrorPolicy.ISOLATE, Interceptors.before { it.returnEarly("early") })
        assertEquals("early", call(ECHO, "x"))
        assertEquals(1, Targets.calls)

        engine.install(HookTarget.Method(FAIL), 90, ErrorPolicy.ISOLATE, Interceptors.before { it.throwEarly(IllegalStateException("early")) })
        assertEquals("early", assertThrows(IllegalStateException::class.java) { call(FAIL, "x") }.message)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun afterSeesResultsAndThrowables() {
        engine.install(HookTarget.Method(ECHO), 50, ErrorPolicy.ISOLATE, Interceptors.after { it.setResult("${it.result}!") })
        assertEquals("x!", call(ECHO, "x"))

        var seen: Throwable? = null
        engine.install(HookTarget.Method(FAIL), 50, ErrorPolicy.ISOLATE, Interceptors.after {
            seen = it.throwable
            it.setResult("recovered")
        })
        assertEquals("recovered", call(FAIL, "x"))
        assertTrue(seen is IllegalArgumentException)

        engine.install(HookTarget.Method(ADD), 50, ErrorPolicy.ISOLATE, Interceptors.after { it.setThrowable(IllegalStateException("after")) })
        assertEquals("after", assertThrows(IllegalStateException::class.java) { call(ADD, 1, 1) }.message)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun replaceSkipsTheOriginal() {
        engine.install(HookTarget.Method(ECHO), 50, ErrorPolicy.ISOLATE, Interceptors.replace { "replaced:${it.args[0]}" })
        assertEquals("replaced:x", call(ECHO, "x"))
        assertEquals(0, Targets.calls)
    }

    @Test
    fun lastUnhookUninstallsOnceAndHandlesAreIdempotent() {
        val first = hook(ECHO) { it.proceed() }
        val second = hook(ECHO) { it.proceed() }
        assertEquals(1, backend.installs)
        first.unhook()
        first.unhook()
        assertTrue(engine.isHooked(ECHO))
        assertFalse(first.isActive)
        assertTrue(second.isActive)
        second.close()
        assertFalse(engine.isHooked(ECHO))
        assertEquals(listOf<Member>(ECHO), backend.uninstalls)
    }

    @Test
    fun unhookDuringDispatchFinishesTheCurrentCall() {
        lateinit var handle: HookHandle
        handle = hook(ECHO, 90) { chain ->
            handle.unhook()
            chain.proceed()
        }
        hook(ECHO, 10) { chain -> "low:${chain.proceed()}" }
        assertEquals("low:x", call(ECHO, "x"))
        assertEquals("low:x", call(ECHO, "x"))
        assertTrue(engine.isHooked(ECHO))
    }

    @Test
    fun refusedTargetsAreNotRegistered() {
        backend.refused += ECHO
        assertThrows(HookException.Refused::class.java) { hook(ECHO) { it.proceed() } }
        assertFalse(engine.isHooked(ECHO))
        assertEquals(0, backend.installs)
    }

    @Test
    fun failedInstallIsRolledBackAndCanBeRetried() {
        backend.failNext = true
        assertThrows(HookException.InstallFailed::class.java) { hook(ECHO) { it.proceed() } }
        assertFalse(engine.isHooked(ECHO))
        hook(ECHO) { chain -> "again:${chain.proceed()}" }
        assertEquals("again:x", call(ECHO, "x"))
    }

    @Test
    fun abstractMethodsAreUnsupported() {
        assertThrows(HookException.Unsupported::class.java) {
            hook(Shape::class.java.getDeclaredMethod("area")) { it.proceed() }
        }
    }

    @Test
    fun invokeOriginalBypassesHooks() {
        hook(ECHO) { "hooked" }
        assertEquals("hooked", call(ECHO, "x"))
        assertEquals("x", engine.invokeOriginal(ECHO, null, arrayOf("x"), true))
        assertEquals(5, engine.invokeOriginal(ADD, null, arrayOf(2, 3), true))
    }

    private abstract class Shape {
        abstract fun area(): Int
    }

    private class FakeBackend : HookBackend {
        val trampolines = HashMap<Member, Trampoline>()
        val refused = HashSet<Member>()
        val uninstalls = ArrayList<Member>()
        var installs = 0
        var failNext = false

        override fun check(target: Member) = if (target in refused) TargetVerdict.REFUSED else TargetVerdict.ALLOWED

        override fun install(trampoline: Trampoline, target: Member): Method? {
            if (failNext) {
                failNext = false
                return null
            }
            installs++
            trampolines[target] = trampoline
            return target as Method
        }

        override fun uninstall(target: Member): Boolean {
            uninstalls += target
            trampolines.remove(target)
            return true
        }

        override fun deoptimize(target: Member) = true
    }

    companion object {
        private val ECHO: Method = Targets::class.java.getDeclaredMethod("echo", String::class.java)
        private val FAIL: Method = Targets::class.java.getDeclaredMethod("fail", String::class.java)
        private val ADD: Method = Targets::class.java.getDeclaredMethod("add", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        private val TOUCH: Method = Targets::class.java.getDeclaredMethod("touch")
        private val NAME: Method = Targets::class.java.getDeclaredMethod("name")
        private val GREET: Method = Targets::class.java.getDeclaredMethod("greet", String::class.java)
    }
}

class Targets(private val label: String) {
    fun name(): String = label

    fun greet(value: String): String = "$label:$value"

    companion object {
        val trace = ArrayList<String>()
        var calls = 0

        @JvmStatic
        fun echo(value: String): String {
            calls++
            trace.add("echo:$value")
            return value
        }

        @JvmStatic
        fun fail(value: String): String = throw IllegalArgumentException("fail:$value")

        @JvmStatic
        fun add(x: Int, y: Int): Int = x + y

        @JvmStatic
        fun touch() {
            calls++
        }
    }
}
