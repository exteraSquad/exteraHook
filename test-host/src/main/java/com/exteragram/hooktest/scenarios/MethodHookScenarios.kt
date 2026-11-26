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
import com.exteragram.hooktest.support.Targets
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge

object MethodHookScenarios {
    val all: List<Scenario> = listOf(
        scenario("method-hook.smoke", Area.METHOD_HOOK, "Hook, call, unhook a static method") {
            Expect.equal("smoke", Targets.smoke())
            withHook(Targets.method("smoke"), before { it.result = "hooked" }) {
                Expect.equal("hooked", Targets.smoke())
            }
            Expect.equal("smoke", Targets.smoke())
        },

        scenario("method-hook.stacked-hooks", Area.METHOD_HOOK, "Two hooks on one method compose and unhook separately") {
            val method = Targets.method("add", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
            Expect.equal(5, Targets.add(2, 3))
            val zeroFirst = XposedBridge.hookMethod(method, before { it.args[0] = 0 })
            Expect.equal(3, Targets.add(2, 3))
            val timesTen = XposedBridge.hookMethod(method, after { it.result = (it.result as Int) * 10 })
            Expect.equal(30, Targets.add(2, 3))
            zeroFirst.unhook()
            Expect.equal(50, Targets.add(2, 3))
            timesTen.unhook()
            Expect.equal(5, Targets.add(2, 3))
        },

        scenario("method-hook.unbound-native", Area.METHOD_HOOK, "A native method without an implementation can be replaced") {
            Expect.throws(UnsatisfiedLinkError::class.java) { Targets.unboundNative() }
            withHook(Targets.method("unboundNative"), XC_MethodReplacement.returnConstant(true)) {
                Expect.isTrue(Targets.unboundNative(), "replaced native")
            }
            Expect.throws(UnsatisfiedLinkError::class.java) { Targets.unboundNative() }
        },

        scenario("method-hook.refuse-abstract", Area.METHOD_HOOK, "Abstract methods are rejected") {
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.hookMethod(
                    Targets.AbstractTarget::class.java.getDeclaredMethod("abstractMethod"),
                    XC_MethodReplacement.DO_NOTHING
                )
            }
        },

        scenario("method-hook.refuse-interface", Area.METHOD_HOOK, "Interface methods are rejected") {
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.hookMethod(
                    Targets.InterfaceTarget::class.java.getDeclaredMethod("interfaceMethod"),
                    XC_MethodReplacement.DO_NOTHING
                )
            }
        },

        scenario("method-hook.refuse-field", Area.METHOD_HOOK, "Fields are rejected") {
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.hookMethod(Targets::class.java.getDeclaredField("counter"), XC_MethodReplacement.DO_NOTHING)
            }
        },
    )
}
