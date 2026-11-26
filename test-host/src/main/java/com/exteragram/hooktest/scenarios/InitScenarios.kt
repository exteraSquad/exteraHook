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

import android.os.SystemClock
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.Expect
import com.exteragram.hooktest.scenario.HostEnvironment
import com.exteragram.hooktest.scenario.Requirement
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.ScenarioContext
import com.exteragram.hooktest.scenario.after
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.RaceProbe
import com.exteragram.hooktest.support.Targets
import dalvik.system.PathClassLoader
import de.robv.android.xposed.XposedBridge
import com.exteragram.hook.ExteraHook
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

object InitScenarios {
    private const val PATCH_DELAY = "debug.exterahook.patch_delay_ms"
    private const val FAIL_HOOKS_AFTER = "debug.exterahook.fail_after"

    val all: List<Scenario> = listOf(
        scenario(
            "init.fresh-process",
            Area.INIT,
            "The first hook in a fresh process initializes the runtime",
            requirements = setOf(Requirement.ISOLATED_PROCESS),
        ) {
            Expect.equal("OK", hookRoundTrip())
        },

        RaceScenario(
            id = "init.lazy-race-survives",
            title = "Class loading during lazy init does not crash",
            patchDelayMs = 300,
            failHooksAfter = -1,
        ) { log, env ->
            val result = log.last()
            Expect.isTrue(result.contains("hooks=OK"), result)
            Expect.isTrue(classLoadsDuringInit(result) > 0, "no class loads raced the init: $result")
        },

        RaceScenario(
            id = "init.failed-init-rolls-back",
            title = "A failed init rolls back its inline hooks",
            patchDelayMs = 100,
            failHooksAfter = 1,
        ) { log, env ->
            val result = log.last()
            Expect.isTrue(result.contains("hooks=FAILED"), result)
            val logcat = env.shell!!.run("logcat -d -s exteraHook:W")
            Expect.isTrue(logcat.contains("Rolled back 1 inline hooks of the failed lsplant init"), logcat)
        },
    )

    private class RaceScenario(
        id: String,
        title: String,
        private val patchDelayMs: Int,
        private val failHooksAfter: Int,
        private val check: (List<String>, HostEnvironment) -> Unit,
    ) : Scenario(id, Area.INIT, title) {
        override val requirements = setOf(Requirement.ISOLATED_PROCESS, Requirement.SHELL, Requirement.FAULT_INJECTION)

        override fun prepare(env: HostEnvironment) {
            val shell = env.shell!!
            shell.run("logcat -c")
            shell.run("setprop $PATCH_DELAY $patchDelayMs")
            shell.run("setprop $FAIL_HOOKS_AFTER $failHooksAfter")
        }

        override fun run(ctx: ScenarioContext) = ctx.raceLazyInit()

        override fun verify(env: HostEnvironment, log: List<String>) {
            Expect.isTrue(log.isNotEmpty() && log.last().startsWith("RACE_REPRO_SURVIVED"), "log: $log")
            check(log, env)
        }

        override fun cleanup(env: HostEnvironment) {
            val shell = env.shell ?: return
            shell.run("setprop $PATCH_DELAY 0")
            shell.run("setprop $FAIL_HOOKS_AFTER -1")
        }
    }

    private fun ScenarioContext.raceLazyInit() {
        val apk = context.applicationInfo.sourceDir
        val bootLoader = ClassLoader.getSystemClassLoader().parent
        val stop = AtomicBoolean(false)
        val loads = AtomicLong()
        val loader = thread(name = "race-classloader") {
            while (!stop.get()) {
                Class.forName(RaceProbe::class.java.name, true, PathClassLoader(apk, bootLoader))
                loads.incrementAndGet()
            }
        }
        try {
            while (loads.get() < 3) {
                Thread.sleep(10)
            }
            val before = loads.get()
            val startedAt = SystemClock.uptimeMillis()
            ExteraHook.initialize()
            val elapsed = SystemClock.uptimeMillis() - startedAt
            val during = loads.get() - before
            stop.set(true)
            val hooks = try {
                hookRoundTrip()
            } catch (t: Throwable) {
                "FAILED(${t.javaClass.simpleName}: ${t.message})"
            }
            log("RACE_REPRO_SURVIVED init=${elapsed}ms classLoadsDuringInit=$during hooks=$hooks")
        } finally {
            stop.set(true)
            loader.join()
        }
    }

    private fun hookRoundTrip(): String {
        val method = Targets.method("staticEcho", String::class.java)
        val unhook = XposedBridge.hookMethod(method, after { it.result = "hooked(${it.result})" })
        val hooked = Targets.staticEcho("a")
        unhook.unhook()
        val restored = Targets.staticEcho("b")
        return if (hooked == "hooked(static:a)" && restored == "static:b") "OK" else "BROKEN $hooked $restored"
    }

    private fun classLoadsDuringInit(result: String): Long {
        val marker = "classLoadsDuringInit="
        val start = result.indexOf(marker) + marker.length
        val end = result.indexOf(' ', start).let { if (it < 0) result.length else it }
        return result.substring(start, end).toLong()
    }
}
