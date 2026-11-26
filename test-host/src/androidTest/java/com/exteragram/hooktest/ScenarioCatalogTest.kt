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

package com.exteragram.hooktest

import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.HostEnvironment
import com.exteragram.hooktest.scenario.ScenarioCatalog
import com.exteragram.hooktest.scenario.ScenarioResult
import com.exteragram.hooktest.scenario.ScenarioRunner
import com.exteragram.hooktest.scenario.Shell
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.FileInputStream

@RunWith(Parameterized::class)
class ScenarioCatalogTest(private val id: String) {
    @Test
    fun scenario() {
        val scenario = requireNotNull(ScenarioCatalog.byId(id)) { "unknown scenario $id" }
        when (val result = runner.run(scenario)) {
            is ScenarioResult.Passed -> result.log.forEach { Log.i("HookTestScenario", "$id: $it") }
            is ScenarioResult.Skipped -> Assume.assumeTrue(result.reason, false)
            is ScenarioResult.Failed -> throw AssertionError(
                buildString {
                    append(result.error)
                    if (result.log.isNotEmpty()) {
                        append("\nlog:\n").append(result.log.joinToString("\n"))
                    }
                }
            )
        }
    }

    companion object {
        private val runner = ScenarioRunner(InstrumentationEnvironment)

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> {
            val arguments = InstrumentationRegistry.getArguments()
            val areas = arguments.getString("area")?.split(',')?.map { Area.fromKey(it.trim()) }?.toSet()
            val ids = arguments.getString("scenario")?.split(',')?.map { it.trim() }?.toSet()
            return ScenarioCatalog.all
                .filter { areas == null || it.area in areas }
                .filter { ids == null || it.id in ids }
                .map { arrayOf<Any>(it.id) }
        }
    }
}

private object InstrumentationEnvironment : HostEnvironment {
    override val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    override val shell: Shell = Shell { command ->
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { it.readBytes().toString(Charsets.UTF_8) }
        }
    }
}
