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

package com.exteragram.hooktest.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.HostEnvironment
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.ScenarioCatalog
import com.exteragram.hooktest.scenario.ScenarioReport
import com.exteragram.hooktest.scenario.ScenarioResult
import com.exteragram.hooktest.scenario.ScenarioRunner
import com.exteragram.hooktest.scenario.Shell
import java.io.File
import java.util.concurrent.Executors

class TestHostActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "scenario-ui") }
    private val results = LinkedHashMap<String, ScenarioResult>()
    private val rows = HashMap<String, TextView>()
    private lateinit var summary: TextView
    private lateinit var runner: ScenarioRunner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        runner = ScenarioRunner(object : HostEnvironment {
            override val context: Context = app
            override val shell: Shell? = null
        })
        setContentView(buildContent())
        updateSummary()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun buildContent(): ScrollView {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        column.addView(TextView(this).apply {
            text = ScenarioReport.device()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        })
        summary = TextView(this).apply { setPadding(0, dp(8), 0, dp(8)) }
        column.addView(summary)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "Run all"
            setOnClickListener { runAll(ScenarioCatalog.all) }
        })
        actions.addView(Button(this).apply {
            text = "Export report"
            setOnClickListener { exportReport() }
        })
        column.addView(actions)

        Area.entries.forEach { area ->
            val scenarios = ScenarioCatalog.byArea(area)
            if (scenarios.isEmpty()) {
                return@forEach
            }
            column.addView(TextView(this).apply {
                text = "${area.key} (${scenarios.size}) ▶"
                setTypeface(typeface, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(0, dp(16), 0, dp(4))
                setOnClickListener { runAll(scenarios) }
            })
            scenarios.forEach { scenario ->
                val row = TextView(this).apply {
                    setPadding(0, dp(6), 0, dp(6))
                    setOnClickListener { runAll(listOf(scenario)) }
                    setOnLongClickListener { showDetails(scenario); true }
                }
                rows[scenario.id] = row
                render(scenario)
                column.addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        return ScrollView(this).apply { addView(column) }
    }

    private fun runAll(scenarios: List<Scenario>) {
        scenarios.forEach { scenario ->
            rows[scenario.id]?.text = "… ${scenario.id}\n${scenario.title}"
            executor.execute {
                val result = runner.run(scenario)
                runOnUiThread {
                    results[scenario.id] = result
                    render(scenario)
                    updateSummary()
                }
            }
        }
    }

    private fun render(scenario: Scenario) {
        val row = rows[scenario.id] ?: return
        val result = results[scenario.id]
        val (mark, color) = when (result) {
            null -> "○" to Color.GRAY
            is ScenarioResult.Passed -> "✓" to Color.rgb(0x2E, 0x7D, 0x32)
            is ScenarioResult.Failed -> "✗" to Color.rgb(0xC6, 0x28, 0x28)
            is ScenarioResult.Skipped -> "–" to Color.rgb(0x9E, 0x6A, 0x00)
        }
        val suffix = when (result) {
            is ScenarioResult.Skipped -> "\nskipped: ${result.reason}"
            is ScenarioResult.Failed -> "\n" + result.error.lineSequence().first()
            else -> ""
        }
        row.text = "$mark ${scenario.id}\n${scenario.title}$suffix"
        row.setTextColor(color)
    }

    private fun updateSummary() {
        val values = results.values
        summary.text = "${ScenarioCatalog.all.size} scenarios · " +
            "${values.count { it is ScenarioResult.Passed }} passed · " +
            "${values.count { it is ScenarioResult.Failed }} failed · " +
            "${values.count { it is ScenarioResult.Skipped }} skipped"
    }

    private fun showDetails(scenario: Scenario) {
        val result = results[scenario.id]
        val text = buildString {
            append(scenario.title).append("\n\n")
            when (result) {
                null -> append("Not run yet.")
                is ScenarioResult.Skipped -> append("Skipped: ").append(result.reason)
                is ScenarioResult.Failed -> append(result.error)
                is ScenarioResult.Passed -> append("Passed in ").append(result.durationMs).append(" ms")
            }
            if (result != null && result.log.isNotEmpty()) {
                append("\n\nLog:\n").append(result.log.joinToString("\n"))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(scenario.id)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun exportReport() {
        val json = ScenarioReport.toJson(results.values).toString(2)
        val file = File(getExternalFilesDir(null), "scenario-report.json")
        file.writeText(json)
        Toast.makeText(this, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, json),
            "Share report"
        ))
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
