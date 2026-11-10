/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hook

import java.lang.reflect.Constructor
import java.lang.reflect.Member

sealed class HookTarget {
    abstract val member: Member

    data class Method(override val member: Member) : HookTarget()
}

interface HookHandle : AutoCloseable {
    val target: HookTarget
    val priority: Int
    val isActive: Boolean

    fun unhook()

    override fun close() = unhook()
}

enum class ErrorPolicy {
    ISOLATE,
    PROPAGATE,
}

object Priority {
    const val LOWEST = -10000
    const val DEFAULT = 50
    const val HIGHEST = 10000
}

sealed class HookException(message: String, cause: Throwable? = null) : RuntimeException(message, cause) {
    class Refused(target: Member) : HookException("Hooking $target is not allowed")

    class Unsupported(target: Member, reason: String) : HookException("Cannot hook $target: $reason")

    class InstallFailed(target: Member, cause: Throwable? = null) :
        HookException("Failed to hook $target", cause)

    class Unavailable(reason: String, cause: Throwable? = null) :
        HookException("Hook runtime is unavailable: $reason", cause)
}

fun interface HookLogger {
    fun log(message: String, throwable: Throwable?)
}

interface HookRuntime {
    fun disableHiddenApiRestrictions(): Boolean
    fun disableProfileSaver(): Boolean
    fun makeClassInheritable(clazz: Class<*>): Boolean
    fun <T> allocateInstance(clazz: Class<T>): T
    fun invokeConstructor(instance: Any, constructor: Constructor<*>, vararg args: Any?): Boolean
}
