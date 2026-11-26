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
import com.exteragram.hooktest.scenario.ScenarioContext
import com.exteragram.hooktest.scenario.before
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.Targets
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference

object UnhookScenarios {
    private const val HOT_CALLS = 200_000

    val all: List<Scenario> = listOf(
        scenario("unhook.after-jit-and-gc", Area.UNHOOK, "Unhook a JIT-hot method, collect garbage, keep calling") {
            val method = Targets.method("hot", Int::class.javaPrimitiveType!!)
            val expected = hotSum()
            val unhook = XposedBridge.hookMethod(method, before { })
            Expect.equal(expected, hotSum(), "hooked")
            unhook.unhook()
            repeat(3) {
                Runtime.getRuntime().gc()
                System.runFinalization()
                Thread.sleep(100)
            }
            Expect.equal(expected, hotSum(), "after unhook and GC")
            log("calls per phase: $HOT_CALLS")
        },

        scenario("unhook.callback-released", Area.UNHOOK, "A removed callback becomes collectable") {
            val reference = hookAndRelease()
            var attempts = 0
            while (reference.get() != null && attempts < 10) {
                Runtime.getRuntime().gc()
                System.runFinalization()
                Thread.sleep(100)
                attempts++
            }
            log("gc attempts: $attempts")
            Expect.isNull(reference.get(), "callback is still reachable after unhook")
        },
    )

    private fun hotSum(): Long {
        var sum = 0L
        for (i in 0 until HOT_CALLS) {
            sum += Targets.hot(i)
        }
        return sum
    }

    private fun ScenarioContext.hookAndRelease(): WeakReference<Any> {
        val callback = before { it.result = "hooked:" + it.args[0] }
        val unhook = XposedBridge.hookMethod(Targets.method("leakTarget", String::class.java), callback)
        Expect.equal("hooked:x", Targets.leakTarget("x"))
        unhook.unhook()
        Expect.equal("original:x", Targets.leakTarget("x"))
        log("hooked and released")
        return WeakReference(callback)
    }
}
