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

import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Parcel
import android.os.Process
import android.os.ResultReceiver
import android.os.SystemClock
import android.util.Log
import com.exteragram.hooktest.BuildConfig
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicReference

class ScenarioRunner(private val env: HostEnvironment) {
    fun skipReason(scenario: Scenario): String? {
        val sdk = Build.VERSION.SDK_INT
        return when {
            sdk < scenario.minApi -> "needs API ${scenario.minApi}+, device is $sdk"
            sdk > scenario.maxApi -> "needs API <= ${scenario.maxApi}, device is $sdk"
            Requirement.SHELL in scenario.requirements && env.shell == null ->
                "needs adb shell, run it from instrumentation"
            Requirement.FAULT_INJECTION in scenario.requirements && !BuildConfig.FAULT_INJECTION ->
                "needs a build with fault injection"
            else -> null
        }
    }

    fun run(scenario: Scenario): ScenarioResult {
        skipReason(scenario)?.let { return ScenarioResult.Skipped(scenario, it) }

        val startedAt = SystemClock.uptimeMillis()
        var log: List<String> = emptyList()
        return try {
            scenario.prepare(env)
            log = if (Requirement.ISOLATED_PROCESS in scenario.requirements) {
                runIsolated(scenario)
            } else {
                runLocal(scenario)
            }
            scenario.verify(env, log)
            ScenarioResult.Passed(scenario, log, SystemClock.uptimeMillis() - startedAt)
        } catch (t: Throwable) {
            val combinedLog = if (t is RemoteScenarioFailure) t.log else log
            Log.e(TAG, "Scenario ${scenario.id} failed", t)
            ScenarioResult.Failed(scenario, combinedLog, SystemClock.uptimeMillis() - startedAt, describe(t))
        } finally {
            try {
                scenario.cleanup(env)
            } catch (t: Throwable) {
                Log.e(TAG, "Cleanup of ${scenario.id} failed", t)
            }
        }
    }

    private fun runLocal(scenario: Scenario): List<String> {
        val ctx = ScenarioContext(env.context)
        try {
            scenario.run(ctx)
        } catch (t: Throwable) {
            throw RemoteScenarioFailure(describe(t), ctx.log)
        }
        return ctx.log
    }

    private fun runIsolated(scenario: Scenario): List<String> {
        killIsolatedProcess()
        val thread = HandlerThread("scenario-result").apply { start() }
        try {
            val result = AtomicReference<Bundle>()
            val receiver = object : ResultReceiver(Handler(thread.looper)) {
                override fun onReceiveResult(resultCode: Int, resultData: Bundle) {
                    result.set(resultData)
                }
            }
            val context = env.context
            context.startService(
                Intent(context, IsolatedScenarioService::class.java)
                    .putExtra(IsolatedScenarioService.EXTRA_SCENARIO, scenario.id)
                    .putExtra(IsolatedScenarioService.EXTRA_RECEIVER, asPlainReceiver(receiver))
            )

            var seenProcess = false
            val deadline = SystemClock.uptimeMillis() + ISOLATED_TIMEOUT_MS
            while (SystemClock.uptimeMillis() < deadline) {
                result.get()?.let { return unpack(it) }
                val alive = isolatedProcessPid() != 0
                if (seenProcess && !alive) {
                    result.get()?.let { return unpack(it) }
                    val crash = env.shell?.run("logcat -d -b crash") ?: "(no shell for crash log)"
                    throw ScenarioFailure("isolated process died:\n$crash")
                }
                seenProcess = seenProcess || alive
                SystemClock.sleep(50)
            }
            throw ScenarioFailure("isolated scenario timed out after ${ISOLATED_TIMEOUT_MS}ms")
        } finally {
            thread.quitSafely()
            killIsolatedProcess()
        }
    }

    private fun unpack(bundle: Bundle): List<String> {
        val log = bundle.getStringArrayList(IsolatedScenarioService.EXTRA_LOG) ?: arrayListOf()
        val error = bundle.getString(IsolatedScenarioService.EXTRA_ERROR)
        if (error != null) {
            throw RemoteScenarioFailure(error, log)
        }
        return log
    }

    private fun isolatedProcessPid(): Int {
        val context = env.context
        val am = context.getSystemService(ActivityManager::class.java)
        val name = context.packageName + IsolatedScenarioService.PROCESS_SUFFIX
        return am.runningAppProcesses?.firstOrNull { it.processName == name }?.pid ?: 0
    }

    private fun killIsolatedProcess() {
        val pid = isolatedProcessPid()
        if (pid == 0) {
            return
        }
        Process.killProcess(pid)
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (isolatedProcessPid() != 0 && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(50)
        }
        if (isolatedProcessPid() != 0) {
            throw ScenarioFailure("isolated process is still alive")
        }
    }

    private class RemoteScenarioFailure(message: String, val log: List<String>) : AssertionError(message)

    companion object {
        private const val TAG = "ScenarioRunner"
        private const val ISOLATED_TIMEOUT_MS = 60_000L

        fun describe(t: Throwable): String {
            if (t is RemoteScenarioFailure) {
                return t.message.orEmpty()
            }
            val writer = StringWriter()
            t.printStackTrace(PrintWriter(writer))
            return writer.toString()
        }

        private fun asPlainReceiver(receiver: ResultReceiver): ResultReceiver {
            val parcel = Parcel.obtain()
            try {
                receiver.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                return ResultReceiver.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
        }
    }
}
