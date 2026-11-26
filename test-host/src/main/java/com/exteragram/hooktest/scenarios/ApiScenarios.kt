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

import com.exteragram.hook.ErrorPolicy
import com.exteragram.hook.ExteraHook
import com.exteragram.hook.HookException
import com.exteragram.hook.HookHandle
import com.exteragram.hook.HookLogger
import com.exteragram.hook.engine.OriginalAcceleration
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
import java.util.concurrent.Executor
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

        scenario("api.direct-original", Area.API, "proceed calls the original directly once a hook is hot") {
            val threshold = OriginalAcceleration.threshold
            val executor = OriginalAcceleration.executor
            OriginalAcceleration.threshold = 2
            OriginalAcceleration.executor = Executor { it.run() }
            val handles = ArrayList<HookHandle>()
            try {
                val built = OriginalAcceleration.builtCount()
                val wide = ApiTargets.method("wide", Long::class.javaPrimitiveType!!, Double::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
                val mixed = ApiTargets::class.java.getDeclaredMethod(
                    "mixed", String::class.java, Double::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Char::class.javaPrimitiveType,
                )
                val sink = ApiTargets.method("sink", String::class.java)
                val identity = ApiTargets.method("identity", Any::class.java)
                val failing = ApiTargets.method("failing", String::class.java)
                val created = ApiTargets.Created::class.java.getDeclaredConstructor(String::class.java)
                handles += ExteraHook.hook(wide).intercept { it.proceed() }
                handles += ExteraHook.hook(mixed).intercept { it.proceed() }
                handles += ExteraHook.hook(sink).intercept { it.proceed() }
                handles += ExteraHook.hook(identity).intercept { it.proceed() }
                handles += ExteraHook.hook(failing).intercept { it.proceed() }
                handles += ExteraHook.hook(created).intercept { it.proceedWith(it.thisObject, arrayOf("ctor:" + it.arg(0))) }

                val receiver = ApiTargets("abc")
                ApiTargets.trace.clear()
                repeat(5) { round ->
                    Expect.equal(2_000_000_000_007L + round, ApiTargets.wide(1_000_000_000_000L, 2.0, 7 + round), "wide, round $round")
                    Expect.equal(3 + 2 + 1.5 + 'x'.code, receiver.mixed("de", 1.5, false, 'x'), "mixed, round $round")
                    Expect.equal(-(3 + 2 + 1.5), receiver.mixed("de", 1.5, true, 'x'), "mixed negated, round $round")
                    ApiTargets.sink("s$round")
                    val value = Any()
                    Expect.isTrue(ApiTargets.identity(value) === value, "identity, round $round")
                    Expect.equal(null, ApiTargets.identity(null), "identity null, round $round")
                    val error = try {
                        ApiTargets.failing("f")
                        null
                    } catch (e: IllegalStateException) {
                        e
                    }
                    Expect.equal("original:f", error?.message, "original exception, round $round")
                    Expect.equal("ctor:c$round", ApiTargets.Created("c$round").value, "constructor, round $round")
                }
                Expect.equal((0 until 5).map { "sink:s$it" }, ApiTargets.trace.toList(), "void method")
                Expect.equal(built + 6, OriginalAcceleration.builtCount(), "every hot hook got a direct original")

                handles += ExteraHook.hook(identity).intercept { it.proceed(arrayOf<Any?>(it.arg(0).toString())) }
                Expect.equal("7", ApiTargets.identity(7), "replaced arguments")
                val strings = ApiTargets.method("intercepted", String::class.java)
                handles += ExteraHook.hook(strings).intercept { it.proceed(arrayOf<Any?>(42)) }
                repeat(3) {
                    Expect.throws(IllegalArgumentException::class.java) { ApiTargets.intercepted("x") }
                }
                handles.forEach(HookHandle::unhook)
                handles.clear()
                Expect.equal(2_000_000_000_007L, ApiTargets.wide(1_000_000_000_000L, 2.0, 7), "after unhook")
                Expect.equal("c", ApiTargets.Created("c").value, "constructor after unhook")

                handles += ExteraHook.hook(wide).intercept { (it.proceed() as Long) + 1 }
                repeat(3) {
                    Expect.equal(2_000_000_000_008L, ApiTargets.wide(1_000_000_000_000L, 2.0, 7), "hooked again")
                }
                Expect.equal(built + 8, OriginalAcceleration.builtCount(), "a new hook builds a new direct original")
            } finally {
                handles.forEach(HookHandle::unhook)
                OriginalAcceleration.threshold = threshold
                OriginalAcceleration.executor = executor
            }
        },

        scenario("api.twin-late-callee-hook", Area.API, "A callee hooked after a compiled original inlined it runs its hook") {
            withEagerOriginals {
                val caller = ApiTargets.method("twinCaller0", Int::class.javaPrimitiveType!!)
                val callee = ApiTargets.method("twinCallee0", Int::class.javaPrimitiveType!!)
                if (!arrivesCompilable(caller) || !arrivesCompilable(callee)) {
                    log("the targets arrive marked as not compilable, nothing to check")
                    return@withEagerOriginals
                }
                val handles = ArrayList<HookHandle>()
                try {
                    val compilable = OriginalAcceleration.compilableCount()
                    handles += ExteraHook.hook(caller).intercept { it.proceed() }
                    warmTwin(caller, 0)
                    if (android.os.Build.VERSION.SDK_INT >= 28) {
                        Expect.equal(compilable + 1, OriginalAcceleration.compilableCount(), "the original runs in a compilable copy")
                    } else {
                        log("compilable copies created: ${OriginalAcceleration.compilableCount() - compilable}")
                    }
                    val start = System.nanoTime()
                    handles += ExteraHook.hook(callee).intercept { (it.proceed() as Int) + 1000 }
                    log("hooking the callee took ${(System.nanoTime() - start) / 1000}us")
                    Expect.equal(0, mismatches(caller, 0, 4000, 50_000), "calls that missed the callee hook")
                    handles.removeAt(1).unhook()
                    Expect.equal(0, mismatches(caller, 0, 0, 50_000), "calls after the callee hook is gone")
                } finally {
                    handles.forEach(HookHandle::unhook)
                }
            }
        },

        scenario("api.twin-inline-race", Area.API, "Callees hooked while compiled originals are being compiled run their hooks") {
            withEagerOriginals {
                val handles = ArrayList<HookHandle>()
                val windows = ArrayList<Long>()
                try {
                    for (pair in 1..8) {
                        val caller = ApiTargets.method("twinCaller$pair", Int::class.javaPrimitiveType!!)
                        val callee = ApiTargets.method("twinCallee$pair", Int::class.javaPrimitiveType!!)
                        if (!arrivesCompilable(caller) || !arrivesCompilable(callee)) {
                            log("pair $pair arrives marked as not compilable, skipped")
                            continue
                        }
                        handles += ExteraHook.hook(caller).intercept { it.proceed() }
                        val running = java.util.concurrent.atomic.AtomicBoolean(true)
                        val hammer = thread(name = "twin-hammer-$pair") {
                            var i = 0
                            while (running.get()) {
                                caller.invoke(null, i++ and 0xffff)
                            }
                        }
                        try {
                            val busy = awaitJitBusy(3_000)
                            val start = System.nanoTime()
                            handles += ExteraHook.hook(callee).intercept { (it.proceed() as Int) + 1000 }
                            val hooked = System.nanoTime()
                            var correct = 0
                            var i = 0
                            while (correct < 2_000) {
                                if (System.nanoTime() - hooked > 2_000_000_000L) {
                                    val direct = callee.invoke(null, 5) as Int
                                    val flags = java.lang.Long.toHexString(com.exteragram.hook.partial.PartialHooks.accessFlags(callee))
                                    val callerFlags = java.lang.Long.toHexString(com.exteragram.hook.partial.PartialHooks.accessFlags(caller))
                                    Expect.fail(
                                        "pair $pair never ran the callee hook: callee(5)=$direct hooked=${ExteraHook.isHooked(callee)} " +
                                            "callee flags=$flags caller flags=$callerFlags busy=$busy " +
                                            "sample=${caller.invoke(null, 7)} expected=${expectedTwin(pair, 7) + 4000}"
                                    )
                                }
                                correct = if (caller.invoke(null, i) as Int == expectedTwin(pair, i) + 4000) correct + 1 else 0
                                i = (i + 1) and 0xffff
                            }
                            windows += (System.nanoTime() - hooked) / 1000
                            log("pair $pair: hooked while jit was ${if (busy) "busy" else "idle"}, took ${(hooked - start) / 1000}us")
                            Expect.equal(0, mismatches(caller, pair, 4000, 20_000), "pair $pair after the window")
                        } finally {
                            running.set(false)
                            hammer.join()
                        }
                    }
                    log("time until 2000 correct calls in a row (us): $windows")
                } finally {
                    handles.forEach(HookHandle::unhook)
                }
            }
        },

        scenario("api.hook-during-compile", Area.API, "A method hooked while the JIT compiles it keeps its hook") {
            val busyHooks = ArrayList<Int>()
            for (index in 0 until 16) {
                val target = ApiTargets.method("compiledTarget$index", Int::class.javaPrimitiveType!!)
                if (!arrivesCompilable(target)) {
                    log("target $index arrives marked as not compilable, skipped")
                    continue
                }
                val expected = IntArray(1024) { target.invoke(null, it) as Int }
                val running = java.util.concurrent.atomic.AtomicBoolean(true)
                val hammer = thread(name = "compile-hammer-$index") {
                    var i = 0
                    while (running.get()) {
                        target.invoke(null, i++ and 1023)
                    }
                }
                var handle: HookHandle? = null
                try {
                    if (awaitJitBusy(3_000)) {
                        busyHooks += index
                    }
                    handle = ExteraHook.hook(target).intercept { (it.proceed() as Int) xor 0x5a5a }
                    val until = System.nanoTime() + 300_000_000L
                    var wrong = 0
                    var calls = 0
                    while (System.nanoTime() < until) {
                        val i = calls++ and 1023
                        if (target.invoke(null, i) as Int != expected[i] xor 0x5a5a) {
                            wrong++
                        }
                    }
                    Expect.equal(0, wrong, "target $index: calls that missed the hook out of $calls")
                } finally {
                    running.set(false)
                    hammer.join()
                    handle?.unhook()
                }
            }
            log("hooked while jit was busy: $busyHooks")
        },

        scenario("api.hook-install-cost", Area.API, "Cost of installing hooks with and without compiled originals around") {
            withEagerOriginals {
                val handles = ArrayList<HookHandle>()
                fun install(range: IntRange): Long {
                    var total = 0L
                    for (index in range) {
                        val target = ApiTargets.method("compiledTarget$index", Int::class.javaPrimitiveType!!)
                        val start = System.nanoTime()
                        handles += ExteraHook.hook(target).intercept { it.proceed() }
                        total += System.nanoTime() - start
                    }
                    return total / range.count() / 1000
                }
                try {
                    ExteraHook.hook(ApiTargets.method("hot", Int::class.javaPrimitiveType!!)).intercept { it.proceed() }.unhook()
                    val alone = install(0..7)
                    val twins = OriginalAcceleration.compilableCount()
                    for (pair in 1..4) {
                        val caller = ApiTargets.method("twinCaller$pair", Int::class.javaPrimitiveType!!)
                        handles += ExteraHook.hook(caller).intercept { it.proceed() }
                        repeat(20_000) { caller.invoke(null, it) }
                    }
                    val withTwins = install(8..15)
                    log(
                        "per hook: ${alone}us without compiled originals, ${withTwins}us with " +
                            "${OriginalAcceleration.compilableCount() - twins} compiled originals"
                    )
                } finally {
                    handles.forEach(HookHandle::unhook)
                }
            }
        },

        scenario("api.compiled-original", Area.API, "The original of a method hooked before it was compiled gets compiled") {
            val threshold = OriginalAcceleration.threshold
            val executor = OriginalAcceleration.executor
            OriginalAcceleration.threshold = 8
            OriginalAcceleration.executor = Executor { it.run() }
            val handles = ArrayList<HookHandle>()
            fun sum(calls: Int): Long {
                var total = 0L
                for (i in 0 until calls) {
                    total += ApiTargets.compiledOriginal(i)
                }
                return total
            }
            fun reference(calls: Int): Long {
                var total = 0L
                for (i in 0 until calls) {
                    total += ApiTargets.loopReference(i)
                }
                return total
            }
            fun perCall(): String {
                var best = Long.MAX_VALUE
                repeat(10) {
                    val start = System.nanoTime()
                    sum(20_000)
                    best = minOf(best, System.nanoTime() - start)
                }
                return String.format(java.util.Locale.ROOT, "%.1f", best / 20_000.0)
            }
            try {
                val method = ApiTargets.method("compiledOriginal", Int::class.javaPrimitiveType!!)
                val expected = reference(HOT_CALLS)
                val fresh = arrivesCompilable(method)
                if (!fresh) {
                    log("the target arrives marked as not compilable (runtime app image of an earlier run), no copy is expected")
                }
                val step = if (fresh) 1 else 0
                val compilable = OriginalAcceleration.compilableCount()
                val strictCounts = android.os.Build.VERSION.SDK_INT >= 28
                fun expectCopies(expected: Int, message: String) {
                    if (strictCounts) {
                        Expect.equal(expected, OriginalAcceleration.compilableCount(), message)
                    } else {
                        log("$message: ${OriginalAcceleration.compilableCount() - compilable} copies")
                    }
                }
                handles += ExteraHook.hook(method).intercept { it.proceed() }
                Expect.equal(reference(64), sum(64), "first calls")
                expectCopies(compilable + step, "the original got a compilable copy")
                Expect.equal(expected, sum(HOT_CALLS), "hot")
                log("hooked before the first call: ${perCall()}ns per call")
                log("jit collection: ${com.exteragram.hook.partial.PartialHooks.collectJitCode()}")
                Expect.equal(expected, sum(HOT_CALLS), "after a jit collection")

                handles.removeAt(0).unhook()
                com.exteragram.hook.partial.PartialHooks.collectJitCode()
                collectGarbage()
                Expect.equal(expected, sum(HOT_CALLS), "after unhook")

                handles += ExteraHook.hook(method).intercept { (it.proceed() as Int) + 1 }
                Expect.equal(reference(64) + 64, sum(64), "hooked again")
                expectCopies(compilable + 2 * step, "the copy is reused")
                Expect.equal(expected + HOT_CALLS, sum(HOT_CALLS), "hot again")
                com.exteragram.hook.partial.PartialHooks.collectJitCode()
                Expect.equal(expected + HOT_CALLS, sum(HOT_CALLS), "hot again after a jit collection")

                Expect.isTrue(ExteraHook.deoptimize(method), "deoptimize")
                Expect.equal(expected + HOT_CALLS, sum(HOT_CALLS), "deoptimized")
                expectCopies(compilable + 2 * step, "a deoptimized original is not accelerated")
                handles.removeAt(0).unhook()
                handles += ExteraHook.hook(method).intercept { it.proceed() }
                Expect.equal(reference(64), sum(64), "hooked after deoptimize")
                expectCopies(compilable + 2 * step, "deoptimize is permanent")
                handles.removeAt(0).unhook()

                OriginalAcceleration.compileOriginals = false
                val off = ApiTargets.method("compiledOriginalOff", Int::class.javaPrimitiveType!!)
                handles += ExteraHook.hook(off).intercept { it.proceed() }
                repeat(64) { Expect.equal(ApiTargets.loopReference(it), ApiTargets.compiledOriginalOff(it), "switched off") }
                expectCopies(compilable + 2 * step, "switched off")
            } finally {
                handles.forEach(HookHandle::unhook)
                OriginalAcceleration.compileOriginals = true
                OriginalAcceleration.threshold = threshold
                OriginalAcceleration.executor = executor
            }
        },

        scenario("api.compiled-original-churn", Area.API, "Hot callers survive hook, unhook and jit collections of compiled originals") {
            val threshold = OriginalAcceleration.threshold
            OriginalAcceleration.threshold = 32
            val methods = (0 until 4).map { ApiTargets.method("churn$it", Int::class.javaPrimitiveType!!) }
            val fresh = methods.all(::arrivesCompilable)
            val stop = java.util.concurrent.atomic.AtomicBoolean()
            val failure = AtomicReference<Throwable>()
            val calls = java.util.concurrent.atomic.AtomicLong()
            val hooked = CountDownLatch(1)
            val callers = (0 until 4).map { index ->
                thread(name = "churn-caller-$index") {
                    try {
                        hooked.await()
                        var i = index
                        while (!stop.get()) {
                            val expected = ApiTargets.loopReference(i)
                            val values = intArrayOf(ApiTargets.churn0(i), ApiTargets.churn1(i), ApiTargets.churn2(i), ApiTargets.churn3(i))
                            for (value in values) {
                                if (value != expected && value != expected + 1) {
                                    throw AssertionError("churn($i) returned $value, expected $expected")
                                }
                            }
                            calls.addAndGet(4)
                            i++
                        }
                    } catch (t: Throwable) {
                        failure.compareAndSet(null, t)
                    }
                }
            }
            var collections = 0
            val compilable = OriginalAcceleration.compilableCount()
            try {
                repeat(120) { round ->
                    val handles = methods.map { method ->
                        if (round % 2 == 0) ExteraHook.hook(method).intercept { it.proceed() }
                        else ExteraHook.hook(method).intercept { (it.proceed() as Int) + 1 }
                    }
                    hooked.countDown()
                    Thread.sleep(if (round == 0) 100 else 5)
                    if (com.exteragram.hook.partial.PartialHooks.collectJitCode()) collections++
                    handles.forEach(HookHandle::unhook)
                    if (com.exteragram.hook.partial.PartialHooks.collectJitCode()) collections++
                    if (round % 2 == 1) {
                        Runtime.getRuntime().gc()
                        System.runFinalization()
                    }
                    if (failure.get() != null) return@repeat
                }
            } finally {
                hooked.countDown()
                stop.set(true)
                callers.forEach { it.join() }
                OriginalAcceleration.threshold = threshold
            }
            failure.get()?.let { throw it }
            log("calls=${calls.get()} jit collections=$collections compiled originals=${OriginalAcceleration.compilableCount() - compilable}")
            if (!fresh) {
                log("the targets arrive marked as not compilable (runtime app image of an earlier run)")
            }
        },

        scenario("api.original-tier", Area.API, "Cost of the original when hooked before and after JIT") {
            val loop = ApiTargets::class.java.getDeclaredMethod("heavyLoop", Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            fun measure(cold: Boolean): String {
                ExteraHook.deoptimize(loop)
                var best = Long.MAX_VALUE
                repeat(20) {
                    val start = System.nanoTime()
                    ApiTargets.heavyLoop(cold, 20_000)
                    best = minOf(best, System.nanoTime() - start)
                }
                return String.format(java.util.Locale.ROOT, "%.1f", best / 20_000.0)
            }
            val heavyCold = ApiTargets.method("heavyCold", Int::class.javaPrimitiveType!!)
            log("entry before hooking: " + PartialCallSiteScenarios.locate(com.exteragram.hook.partial.PartialHooks.entryPoint(heavyCold)))
            val coldHandle = ExteraHook.hook(heavyCold).intercept { it.proceed() }
            val warmUnhooked = measure(false)
            val warmHandle = ExteraHook.hook(ApiTargets.method("heavyWarm", Int::class.javaPrimitiveType!!)).intercept { it.proceed() }
            try {
                log("per call: unhooked=${warmUnhooked}ns hooked after warm-up=${measure(false)}ns hooked before first call=${measure(true)}ns")
            } finally {
                coldHandle.unhook()
                warmHandle.unhook()
            }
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

    private inline fun withEagerOriginals(block: () -> Unit) {
        val threshold = OriginalAcceleration.threshold
        val executor = OriginalAcceleration.executor
        OriginalAcceleration.threshold = 8
        OriginalAcceleration.executor = Executor { it.run() }
        try {
            block()
        } finally {
            OriginalAcceleration.threshold = threshold
            OriginalAcceleration.executor = executor
        }
    }

    private fun expectedTwin(pair: Int, value: Int): Int {
        val base = 12 * value + 18 + 4 * pair
        if (pair == 0) {
            return base
        }
        var mix = value
        for (k in 0 until 24) {
            if (value and (1 shl k) != 0) {
                mix = mix * (31 + k) + (value ushr (k % 7)) - k * 7
            }
        }
        return base + if (mix == Int.MIN_VALUE) 1 else 0
    }

    private fun jitThreadStates(): List<String> {
        val tasks = java.io.File("/proc/self/task").listFiles() ?: return emptyList()
        return tasks.mapNotNull { task ->
            try {
                if (java.io.File(task, "comm").readText().trim().startsWith("Jit thread pool")) {
                    val stat = java.io.File(task, "stat").readText()
                    stat.substring(stat.lastIndexOf(')') + 2, stat.lastIndexOf(')') + 3)
                } else {
                    null
                }
            } catch (_: java.io.IOException) {
                null
            }
        }
    }

    private fun awaitJitBusy(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        val warmUntil = System.nanoTime() + 30_000_000L
        while (System.nanoTime() < deadline) {
            if (System.nanoTime() > warmUntil && jitThreadStates().any { it == "R" }) {
                return true
            }
        }
        return false
    }

    private fun warmTwin(caller: java.lang.reflect.Method, pair: Int) {
        repeat(30) {
            for (i in 0 until 20_000) {
                caller.invoke(null, i)
            }
            Thread.sleep(20)
        }
        Expect.equal(0, mismatches(caller, pair, 0, 1_000), "warm-up")
    }

    private fun mismatches(caller: java.lang.reflect.Method, pair: Int, extra: Int, calls: Int): Int {
        var wrong = 0
        for (i in 0 until calls) {
            if (caller.invoke(null, i) as Int != expectedTwin(pair, i) + extra) {
                wrong++
            }
        }
        return wrong
    }

    private fun arrivesCompilable(method: java.lang.reflect.Method): Boolean {
        val mask = if (android.os.Build.VERSION.SDK_INT >= 28) 0x02000000L else 0x01000000L
        return com.exteragram.hook.partial.PartialHooks.accessFlags(method) and mask == 0L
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
