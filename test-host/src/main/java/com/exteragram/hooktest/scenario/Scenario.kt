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

package com.exteragram.hooktest.scenario

import android.content.Context

enum class Area(val key: String) {
    INIT("init"),
    API("api"),
    METHOD_HOOK("method-hook"),
    COMPAT("compat"),
    UNHOOK("unhook"),
    POLICY("policy"),
    SERVICES("services"),
    STRESS("stress"),
    PARTIAL_CALLSITE("partial-callsite"),
    PARTIAL_FIELD("partial-field"),
    PARTIAL_INSTRUCTION("partial-instruction");

    companion object {
        fun fromKey(key: String): Area = entries.first { it.key == key }
    }
}

enum class Requirement {
    SHELL,
    FAULT_INJECTION,
    ISOLATED_PROCESS,
}

fun interface Shell {
    fun run(command: String): String
}

interface HostEnvironment {
    val context: Context
    val shell: Shell?
}

class ScenarioContext(val context: Context) {
    private val lines = ArrayList<String>()

    val log: List<String>
        get() = synchronized(lines) { ArrayList(lines) }

    fun log(message: String) {
        synchronized(lines) { lines.add(message) }
    }
}

abstract class Scenario(
    val id: String,
    val area: Area,
    val title: String,
) {
    open val minApi: Int = 24
    open val maxApi: Int = Int.MAX_VALUE
    open val requirements: Set<Requirement> = emptySet()

    open fun prepare(env: HostEnvironment) {}

    abstract fun run(ctx: ScenarioContext)

    open fun verify(env: HostEnvironment, log: List<String>) {}

    open fun cleanup(env: HostEnvironment) {}
}

sealed class ScenarioResult {
    abstract val scenario: Scenario
    abstract val log: List<String>
    abstract val durationMs: Long

    data class Passed(
        override val scenario: Scenario,
        override val log: List<String>,
        override val durationMs: Long,
    ) : ScenarioResult()

    data class Failed(
        override val scenario: Scenario,
        override val log: List<String>,
        override val durationMs: Long,
        val error: String,
    ) : ScenarioResult()

    data class Skipped(
        override val scenario: Scenario,
        val reason: String,
    ) : ScenarioResult() {
        override val log: List<String> get() = emptyList()
        override val durationMs: Long get() = 0
    }
}

class ScenarioFailure(message: String, cause: Throwable? = null) : AssertionError(message, cause)
