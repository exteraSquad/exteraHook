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

import com.exteragram.hooktest.scenarios.ApiScenarios
import com.exteragram.hooktest.scenarios.CompatScenarios
import com.exteragram.hooktest.scenarios.InitScenarios
import com.exteragram.hooktest.scenarios.MethodHookScenarios
import com.exteragram.hooktest.scenarios.PartialCallSiteScenarios
import com.exteragram.hooktest.scenarios.PolicyScenarios
import com.exteragram.hooktest.scenarios.ServicesScenarios
import com.exteragram.hooktest.scenarios.StressScenarios
import com.exteragram.hooktest.scenarios.UnhookScenarios

object ScenarioCatalog {
    val all: List<Scenario> by lazy {
        val scenarios = InitScenarios.all +
            ApiScenarios.all +
            MethodHookScenarios.all +
            CompatScenarios.all +
            UnhookScenarios.all +
            PolicyScenarios.all +
            ServicesScenarios.all +
            StressScenarios.all +
            PartialCallSiteScenarios.all
        val duplicates = scenarios.groupBy { it.id }.filterValues { it.size > 1 }.keys
        check(duplicates.isEmpty()) { "duplicate scenario ids: $duplicates" }
        scenarios
    }

    fun byId(id: String): Scenario? = all.firstOrNull { it.id == id }

    fun byArea(area: Area): List<Scenario> = all.filter { it.area == area }
}
