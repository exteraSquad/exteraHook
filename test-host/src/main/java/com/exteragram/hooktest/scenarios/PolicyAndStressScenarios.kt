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
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.Targets
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Member
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

object PolicyScenarios {
    val all: List<Scenario> = listOf(
        scenario("policy.refuse-blacklisted", Area.POLICY, "Hooking a blacklisted member is refused") {
            val target = XposedBridge::class.java.getDeclaredMethod("isHooked", Member::class.java)
            val error = Expect.throws(IllegalStateException::class.java) {
                XposedBridge.hookMethod(target, XC_MethodReplacement.returnConstant(true))
            }
            Expect.equal("Failed to hook method", error.message)
            Expect.isFalse(XposedBridge.isHooked(target), "refused target is not registered")
        },
    )
}

object StressScenarios {
    private const val THREADS = 8
    private const val ITERATIONS = 200

    val all: List<Scenario> = listOf(
        scenario("stress.concurrent-hook-unhook", Area.STRESS, "Threads hook, call and unhook one method at once") {
            val method = Targets.method("concurrent", Int::class.javaPrimitiveType!!)
            val start = CountDownLatch(1)
            val failure = AtomicReference<Throwable>()
            val workers = (0 until THREADS).map { index ->
                thread(name = "stress-$index") {
                    try {
                        start.await()
                        repeat(ITERATIONS) {
                            val unhook = XposedBridge.hookMethod(method, after { })
                            val value = Targets.concurrent(index)
                            if (value != index + 1) {
                                throw AssertionError("concurrent($index) returned $value")
                            }
                            unhook.unhook()
                        }
                    } catch (t: Throwable) {
                        failure.compareAndSet(null, t)
                    }
                }
            }
            start.countDown()
            workers.forEach { it.join(TimeUnit.SECONDS.toMillis(60)) }
            Expect.isFalse(workers.any { it.isAlive }, "workers finished in time")
            failure.get()?.let { throw AssertionError("worker failed", it) }
            Expect.isFalse(XposedBridge.isHooked(method), "nothing left hooked")
            Expect.equal(2, Targets.concurrent(1))
            log("threads=$THREADS iterations=$ITERATIONS")
        },
    )
}
