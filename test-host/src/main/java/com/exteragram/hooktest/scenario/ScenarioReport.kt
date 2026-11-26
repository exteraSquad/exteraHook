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

import android.os.Build
import com.exteragram.hooktest.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

object ScenarioReport {
    fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, API ${Build.VERSION.SDK_INT}, " +
            "${Build.SUPPORTED_ABIS.firstOrNull()}, process ${if (is64BitProcess()) "64" else "32"}-bit, " +
            BuildConfig.BUILD_TYPE + "/" + BuildConfig.FLAVOR

    fun toJson(results: Collection<ScenarioResult>): JSONObject {
        val entries = JSONArray()
        results.sortedBy { it.scenario.id }.forEach { result ->
            entries.put(JSONObject().apply {
                put("id", result.scenario.id)
                put("area", result.scenario.area.key)
                put("status", status(result))
                put("durationMs", result.durationMs)
                when (result) {
                    is ScenarioResult.Failed -> put("error", result.error)
                    is ScenarioResult.Skipped -> put("reason", result.reason)
                    is ScenarioResult.Passed -> Unit
                }
                put("log", JSONArray(result.log))
            })
        }
        return JSONObject().apply {
            put("device", device())
            put("sdk", Build.VERSION.SDK_INT)
            put("abi", Build.SUPPORTED_ABIS.firstOrNull())
            put("process64", is64BitProcess())
            put("buildType", BuildConfig.BUILD_TYPE)
            put("flavor", BuildConfig.FLAVOR)
            put("passed", results.count { it is ScenarioResult.Passed })
            put("failed", results.count { it is ScenarioResult.Failed })
            put("skipped", results.count { it is ScenarioResult.Skipped })
            put("results", entries)
        }
    }

    fun status(result: ScenarioResult): String = when (result) {
        is ScenarioResult.Passed -> "passed"
        is ScenarioResult.Failed -> "failed"
        is ScenarioResult.Skipped -> "skipped"
    }

    private fun is64BitProcess(): Boolean = android.os.Process.is64Bit()
}
