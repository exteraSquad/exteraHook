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

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Member

fun scenario(
    id: String,
    area: Area,
    title: String,
    minApi: Int = 24,
    requirements: Set<Requirement> = emptySet(),
    body: ScenarioContext.() -> Unit,
): Scenario = object : Scenario(id, area, title) {
    override val minApi: Int = minApi
    override val requirements: Set<Requirement> = requirements
    override fun run(ctx: ScenarioContext) = ctx.body()
}

inline fun <T> withHook(member: Member, callback: XC_MethodHook, block: (XC_MethodHook.Unhook) -> T): T {
    val unhook = XposedBridge.hookMethod(member, callback)
    try {
        return block(unhook)
    } finally {
        unhook.unhook()
    }
}

fun before(priority: Int = XC_MethodHook.PRIORITY_DEFAULT, block: (XC_MethodHook.MethodHookParam) -> Unit) =
    object : XC_MethodHook(priority) {
        override fun beforeHookedMethod(param: MethodHookParam) = block(param)
    }

fun after(priority: Int = XC_MethodHook.PRIORITY_DEFAULT, block: (XC_MethodHook.MethodHookParam) -> Unit) =
    object : XC_MethodHook(priority) {
        override fun afterHookedMethod(param: MethodHookParam) = block(param)
    }
