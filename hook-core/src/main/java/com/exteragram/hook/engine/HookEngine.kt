/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hook.engine

import com.exteragram.hook.ErrorPolicy
import com.exteragram.hook.HookException
import com.exteragram.hook.HookHandle
import com.exteragram.hook.HookLogger
import com.exteragram.hook.HookTarget
import com.exteragram.hook.Interceptor
import java.lang.reflect.AccessibleObject
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier

class HookEngine(
    private val backend: HookBackend,
    private val logger: () -> HookLogger,
) {
    private val lock = Any()
    private val records = HashMap<Member, HookRecord>()
    private var sequence = 0L

    fun install(target: HookTarget, priority: Int, policy: ErrorPolicy, interceptor: Interceptor): HookHandle {
        val member = validate(target)
        synchronized(lock) {
            val entry = Entry(interceptor, priority, sequence++, policy)
            records[member]?.let { existing ->
                existing.add(entry)
                return Handle(this, existing, entry)
            }
            when (backend.check(member)) {
                TargetVerdict.ALLOWED -> Unit
                TargetVerdict.REFUSED -> throw HookException.Refused(member)
                TargetVerdict.UNAVAILABLE -> throw HookException.Unavailable("native runtime refused to start")
            }
            val record = HookRecord(target, this)
            record.add(entry)
            records[member] = record
            var installed = false
            try {
                val backup = backend.install(Trampoline(record), member) ?: throw HookException.InstallFailed(member)
                record.publishBackup(backup)
                installed = true
            } catch (e: HookException) {
                throw e
            } catch (t: Throwable) {
                throw HookException.InstallFailed(member, t)
            } finally {
                if (!installed) {
                    records.remove(member)
                    record.markInstallFailed()
                }
            }
            return Handle(this, record, entry)
        }
    }

    fun isHooked(member: Member): Boolean = synchronized(lock) { records.containsKey(member) }

    @Throws(Throwable::class)
    fun invokeOriginal(member: Member, thisObject: Any?, args: Array<Any?>, unwrap: Boolean): Any? {
        val record = synchronized(lock) { records[member] }
        if (record != null) {
            return if (unwrap) record.invokeOriginal(thisObject, args) else record.invokeOriginalReflectively(thisObject, args)
        }
        validate(HookTarget.Method(member))
        (member as AccessibleObject).let { if (!it.isAccessible) it.isAccessible = true }
        try {
            return when (member) {
                is Method -> member.invoke(thisObject, *args)
                is Constructor<*> -> member.newInstance(*args)
                else -> throw HookException.Unsupported(member, "not a method or constructor")
            }
        } catch (e: InvocationTargetException) {
            if (!unwrap) throw e
            throw e.cause ?: e
        }
    }

    fun deoptimize(member: Member): Boolean = backend.deoptimize(validate(HookTarget.Method(member)))

    internal fun remove(record: HookRecord, entry: Entry) {
        synchronized(lock) {
            if (!record.remove(entry) || record.entries.isNotEmpty()) {
                return
            }
            if (records[record.member] === record) {
                records.remove(record.member)
                backend.uninstall(record.member)
            }
        }
    }

    internal fun isInstalled(record: HookRecord): Boolean = synchronized(lock) { records[record.member] === record }

    internal fun reportFailure(message: String, throwable: Throwable) {
        try {
            logger().log(message, throwable)
        } catch (_: Throwable) {
        }
    }

    private fun validate(target: HookTarget): Member {
        val member = target.member
        if (member !is Method && member !is Constructor<*>) {
            throw HookException.Unsupported(member, "not a method or constructor")
        }
        if (Modifier.isAbstract(member.modifiers)) {
            throw HookException.Unsupported(member, "abstract methods have no code")
        }
        return member
    }

    private class Handle(
        private val engine: HookEngine,
        private val record: HookRecord,
        private val entry: Entry,
    ) : HookHandle {
        @Volatile
        private var active = true

        override val target: HookTarget get() = record.target

        override val priority: Int get() = entry.priority

        override val isActive: Boolean get() = active && engine.isInstalled(record)

        override fun unhook() {
            if (!active) {
                return
            }
            active = false
            engine.remove(record, entry)
        }
    }
}
