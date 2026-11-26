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

object Expect {
    fun equal(expected: Any?, actual: Any?, message: String = "") {
        if (expected != actual) {
            fail(prefix(message) + "expected <$expected> but was <$actual>")
        }
    }

    fun isTrue(condition: Boolean, message: String) {
        if (!condition) {
            fail(message)
        }
    }

    fun isFalse(condition: Boolean, message: String) {
        if (condition) {
            fail(message)
        }
    }

    fun notNull(value: Any?, message: String) {
        if (value == null) {
            fail(message)
        }
    }

    fun isNull(value: Any?, message: String) {
        if (value != null) {
            fail("$message: <$value>")
        }
    }

    fun <T : Throwable> throws(type: Class<T>, block: () -> Unit): T {
        try {
            block()
        } catch (t: Throwable) {
            if (type.isInstance(t)) {
                return type.cast(t)!!
            }
            throw ScenarioFailure("expected ${type.name} but got ${t.javaClass.name}: ${t.message}", t)
        }
        fail("expected ${type.name} but nothing was thrown")
    }

    fun fail(message: String): Nothing = throw ScenarioFailure(message)

    private fun prefix(message: String) = if (message.isEmpty()) "" else "$message: "
}
