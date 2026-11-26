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

package com.exteragram.hook.engine

import com.exteragram.hook.HookTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class HookRecordBackupTest {
    private val engine = HookEngine(object : HookBackend {
        override fun check(target: Member) = TargetVerdict.ALLOWED
        override fun install(trampoline: Trampoline, target: Member): Method? = null
        override fun uninstall(target: Member) = true
        override fun deoptimize(target: Member) = true
    }) { com.exteragram.hook.HookLogger { _, _ -> } }

    private fun record() = HookRecord(HookTarget.Method(ECHO), engine)

    @Test
    fun publishedBackupIsUsed() {
        val record = record()
        record.publishBackup(ECHO)
        assertEquals("x", record.invokeOriginal(null, arrayOf("x")))
    }

    @Test
    fun installingThreadCannotWaitForItself() {
        val record = record()
        val error = assertThrows(IllegalStateException::class.java) { record.invokeOriginal(null, arrayOf("x")) }
        assertTrue(error.message!!.contains("still being installed on this thread"))
    }

    @Test(timeout = 10_000)
    fun otherThreadsWaitForThePublishedBackup() {
        val record = record()
        val started = CountDownLatch(1)
        val result = AtomicReference<Any?>()
        val worker = thread {
            started.countDown()
            result.set(runCatching { record.invokeOriginal(null, arrayOf("x")) }.getOrElse { it })
        }
        started.await(5, TimeUnit.SECONDS)
        Thread.sleep(50)
        record.publishBackup(ECHO)
        worker.join()
        assertEquals("x", result.get())
    }

    @Test(timeout = 10_000)
    fun failedInstallReleasesWaiters() {
        val record = record()
        val result = AtomicReference<Any?>()
        val worker = thread { result.set(runCatching { record.invokeOriginal(null, arrayOf("x")) }.exceptionOrNull()) }
        Thread.sleep(50)
        record.markInstallFailed()
        worker.join()
        assertTrue((result.get() as Throwable).message!!.contains("failed"))
    }

    @Test(timeout = 10_000)
    fun waitingSurvivesInterruptsAndRestoresTheFlag() {
        val record = record()
        val interrupted = AtomicReference<Boolean>()
        val result = AtomicReference<Any?>()
        val worker = thread {
            result.set(runCatching { record.invokeOriginal(null, arrayOf("x")) }.getOrElse { it })
            interrupted.set(Thread.currentThread().isInterrupted)
        }
        Thread.sleep(50)
        worker.interrupt()
        Thread.sleep(50)
        record.publishBackup(ECHO)
        worker.join()
        assertEquals("x", result.get())
        assertTrue(interrupted.get())
    }

    companion object {
        private val ECHO: Method = Targets::class.java.getDeclaredMethod("echo", String::class.java)
    }
}
