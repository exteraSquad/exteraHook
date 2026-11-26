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

import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ResultReceiver
import kotlin.concurrent.thread

class IsolatedScenarioService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val receiver = intent?.let { receiverOf(it) }
        val scenario = intent?.getStringExtra(EXTRA_SCENARIO)?.let(ScenarioCatalog::byId)
        if (receiver == null || scenario == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        thread(name = "isolated-scenario") {
            val ctx = ScenarioContext(applicationContext)
            val error = try {
                scenario.run(ctx)
                null
            } catch (t: Throwable) {
                ScenarioRunner.describe(t)
            }
            receiver.send(0, Bundle().apply {
                putStringArrayList(EXTRA_LOG, ArrayList(ctx.log))
                putString(EXTRA_ERROR, error)
            })
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun receiverOf(intent: Intent): ResultReceiver? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RECEIVER, ResultReceiver::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RECEIVER)
        }

    companion object {
        const val EXTRA_SCENARIO = "scenario"
        const val EXTRA_RECEIVER = "receiver"
        const val EXTRA_LOG = "log"
        const val EXTRA_ERROR = "error"
        const val PROCESS_SUFFIX = ":isolated"
    }
}
