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

package com.exteragram.hooktest.scenarios

import android.os.Build
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.Expect
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.ConstructorProbe
import com.exteragram.hooktest.support.FinalTarget
import com.exteragram.hooktest.support.GeneratedHooks
import com.exteragram.hooktest.support.Targets
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier

object ServicesScenarios {
    val all: List<Scenario> = listOf(
        scenario("services.allocate-instance", Area.SERVICES, "allocateInstance skips constructors") {
            val instance = XposedBridge.allocateInstance(ConstructorProbe::class.java)
            Expect.notNull(instance, "allocated instance")
            Expect.isFalse(instance.isInitialized, "constructor did not run")
        },

        scenario("services.invoke-constructor", Area.SERVICES, "invokeConstructor runs a no-arg constructor") {
            val instance = XposedBridge.allocateInstance(ConstructorProbe::class.java)
            Expect.isTrue(XposedBridge.invokeConstructor(instance, ConstructorProbe::class.java.getDeclaredConstructor()), "invoked")
            Expect.isTrue(instance.isInitialized, "constructor ran")
        },

        scenario("services.invoke-super-constructor", Area.SERVICES, "invokeConstructor can run a supertype constructor") {
            val instance = XposedBridge.allocateInstance(ConstructorProbe.Child::class.java)
            Expect.isTrue(XposedBridge.invokeConstructor(instance, ConstructorProbe::class.java.getDeclaredConstructor()), "invoked")
            Expect.isTrue(instance.isInitialized, "supertype constructor ran")
            Expect.isNull(instance.text, "subtype constructor did not run")
        },

        scenario("services.invoke-sub-constructor", Area.SERVICES, "invokeConstructor runs the subtype constructor chain") {
            val instance = XposedBridge.allocateInstance(ConstructorProbe.Child::class.java)
            Expect.isTrue(
                XposedBridge.invokeConstructor(instance, ConstructorProbe.Child::class.java.getDeclaredConstructor()),
                "invoked"
            )
            Expect.isTrue(instance.isInitialized, "supertype constructor ran")
            Expect.equal("child", instance.text)
        },

        scenario("services.invoke-args-constructor", Area.SERVICES, "invokeConstructor passes boxed and object args") {
            val a = Any()
            val c = Integer.valueOf(420)
            val instance = XposedBridge.allocateInstance(ConstructorProbe::class.java)
            val constructor = ConstructorProbe::class.java.getDeclaredConstructor(
                Any::class.java, Int::class.javaPrimitiveType, Integer::class.java, String::class.java
            )
            Expect.isTrue(XposedBridge.invokeConstructor(instance, constructor, a, 42, c, "value"), "invoked")
            Expect.isFalse(instance.isInitialized, "the no-arg constructor did not run")
            Expect.isTrue(instance.reference === a, "reference")
            Expect.equal(42, instance.primitive)
            Expect.equal(c, instance.boxed)
            Expect.equal("value", instance.text)
        },

        scenario("services.reject-varargs-constructor", Area.SERVICES, "Varargs constructors are rejected") {
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.invokeConstructor(ConstructorProbe(), ConstructorProbe::class.java.getDeclaredConstructor(Array<Any>::class.java))
            }
        },

        scenario("services.reject-wrong-arg-count", Area.SERVICES, "A wrong argument count is rejected") {
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.invokeConstructor(ConstructorProbe(), ConstructorProbe::class.java.getDeclaredConstructor(), "unexpected")
            }
        },

        scenario("services.reject-wrong-arg-types", Area.SERVICES, "Mismatched argument types are rejected") {
            val constructor = ConstructorProbe::class.java.getDeclaredConstructor(
                Any::class.java, Int::class.javaPrimitiveType, Integer::class.java, String::class.java
            )
            Expect.throws(IllegalArgumentException::class.java) {
                XposedBridge.invokeConstructor(ConstructorProbe(), constructor, "unexpected", Integer.valueOf(1), "mismatch", Any())
            }
        },

        scenario("services.make-class-inheritable", Area.SERVICES, "makeClassInheritable lets a final class be subclassed") {
            val clazz = FinalTarget::class.java
            Expect.isTrue(Modifier.isFinal(clazz.modifiers), "final before")
            Expect.isTrue(XposedBridge.makeClassInheritable(clazz), "makeClassInheritable")
            Expect.isFalse(Modifier.isFinal(clazz.modifiers), "final after")
            Expect.isFalse(Modifier.isPrivate(clazz.getDeclaredConstructor().modifiers), "constructor is no longer private")
            val instance = GeneratedHooks.instantiateSubclass(context, clazz) as FinalTarget
            Expect.equal("final", instance.name())
        },

        scenario("services.deoptimize", Area.SERVICES, "deoptimizeMethod accepts a regular method") {
            Expect.isTrue(XposedBridge.deoptimizeMethod(Targets.method("hot", Int::class.javaPrimitiveType!!)), "deoptimize")
        },

        scenario("services.disable-profile-saver", Area.SERVICES, "disableProfileSaver succeeds") {
            Expect.isTrue(XposedBridge.disableProfileSaver(), "disableProfileSaver")
        },

        scenario("services.hidden-api-bypass", Area.SERVICES, "Hidden API restrictions can be lifted", minApi = 29) {
            Expect.isTrue(XposedBridge.disableHiddenApiRestrictions(), "disableHiddenApiRestrictions")
            val runtime = Class.forName("dalvik.system.VMRuntime")
            val method = runtime.getDeclaredMethod("setHiddenApiExemptions", Array<String>::class.java)
            Expect.equal("setHiddenApiExemptions", method.name)
            val field = runtime.getDeclaredField("hiddenApiUsageLogger")
            Expect.equal(Class.forName("dalvik.system.VMRuntime\$HiddenApiUsageLogger"), field.type)
            log("sdk ${Build.VERSION.SDK_INT}")
        },
    )
}
