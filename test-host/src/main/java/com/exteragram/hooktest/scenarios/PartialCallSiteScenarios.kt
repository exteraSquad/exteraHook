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

@file:OptIn(ExperimentalPartialHooks::class)

package com.exteragram.hooktest.scenarios

import android.os.Build
import android.util.Log
import com.exteragram.hook.Chain
import com.exteragram.hook.ErrorPolicy
import com.exteragram.hook.ExperimentalPartialHooks
import com.exteragram.hook.ExteraHook
import com.exteragram.hook.HookException
import com.exteragram.hook.HookTarget
import com.exteragram.hook.InstructionMatcher
import com.exteragram.hook.engine.OriginalAcceleration
import com.exteragram.hook.Priority
import com.exteragram.hook.partial.AccessStrategy
import com.exteragram.hook.partial.PartialGeneration
import com.exteragram.hook.partial.PartialHooks
import com.exteragram.hooktest.BuildConfig
import com.exteragram.hooktest.scenario.Area
import com.exteragram.hooktest.scenario.Expect
import com.exteragram.hooktest.scenario.Requirement
import com.exteragram.hooktest.scenario.Scenario
import com.exteragram.hooktest.scenario.ScenarioContext
import com.exteragram.hooktest.scenario.scenario
import com.exteragram.hooktest.support.PartialHiddenTargets
import com.exteragram.hooktest.support.PartialCtorTargets
import com.exteragram.hooktest.support.PartialTargets
import com.exteragram.hooktest.support.other.PartialOtherBase
import de.robv.android.xposed.XposedBridge
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.nio.ByteBuffer
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteOrder
import java.util.zip.Adler32
import java.util.zip.ZipFile

object PartialCallSiteScenarios {
    private const val TAG = "PartialSpike"
    private const val HOT_CALLS = 100_000

    private val int = Int::class.javaPrimitiveType!!
    private val long = Long::class.javaPrimitiveType!!
    private val double = Double::class.javaPrimitiveType!!
    private val twice = PartialTargets.method("twice", int)

    val all: List<Scenario> = listOf(
        scenario("partial.callsite.static", Area.PARTIAL_CALLSITE, "Hook a static call inside a method") {
            val target = PartialTargets()
            Expect.equal(11, target.callsStatic(5), "original")
            hooked(PartialTargets.method("callsStatic", int), twice, { (it.proceed() as Int) + 1000 }) { generation ->
                Expect.equal(1011, target.callsStatic(5), "hooked")
                Expect.equal(10, PartialTargets.twice(5), "callee outside the site")
                Expect.equal("static", generation.stats.siteKinds[0])
                note(describe(generation))
            }
            Expect.equal(11, target.callsStatic(5), "after unhook")
        },

        scenario("partial.callsite.policy", Area.PARTIAL_CALLSITE, "Protected callees and flag writes are refused") {
            val inMethod = PartialTargets.method("callsProtected", Member::class.java)
            val protectedCallee = XposedBridge::class.java.getDeclaredMethod("isHooked", Member::class.java)
            Expect.throws(HookException.Refused::class.java) {
                ExteraHook.hook(HookTarget.callSite(inMethod, protectedCallee)).intercept { true }
            }
            Expect.isTrue(PartialHooks.generationOf(inMethod) == null, "no generation for a refused site")
            Expect.isFalse(PartialTargets().callsProtected(inMethod), "caller still runs the original")

            val natives = Class.forName("com.exteragram.hook.partial.PartialNative")
            fun native(name: String) = natives.declaredMethods.first { it.name == name }.apply { isAccessible = true }
            val addMethodFlags = native("addMethodFlags")
            val addFieldFlags = native("addFieldFlags")
            val addClassFlags = native("addClassFlags")
            val own = PartialTargets.method("hidden", int)
            Expect.isFalse(addMethodFlags.invoke(null, protectedCallee, 0x0001, protectedCallee.modifiers) as Boolean, "protected method")
            Expect.isFalse(addMethodFlags.invoke(null, own, 0x00080000, own.modifiers) as Boolean, "skip-access-checks outside generated code")
            Expect.isFalse(addMethodFlags.invoke(null, own, 0x0010, own.modifiers) as Boolean, "flags beyond public")
            val field = PartialTargets::class.java.getDeclaredField("packageField")
            Expect.isFalse(addFieldFlags.invoke(null, field, 0x0010, field.modifiers) as Boolean, "field flags beyond public")
            Expect.isFalse(addClassFlags.invoke(null, XposedBridge::class.java, 0x0001) as Boolean, "protected class")
            Expect.isFalse(addClassFlags.invoke(null, PartialTargets::class.java, 0x0010) as Boolean, "class flags beyond public")

            val patch = native("patch")
            val site = "1\tLde/robv/android/xposed/XposedBridge;\tisHooked\t(Ljava/lang/reflect/Member;)Z\t-1"
            val error = Expect.throws(InvocationTargetException::class.java) {
                patch.invoke(
                    null, ByteBuffer.allocateDirect(16), "Lcom/exteragram/hooktest/support/PartialTargets;",
                    "callsProtected", "(Ljava/lang/reflect/Member;)Z", "Lcom/exteragram/hook/partial/gen/Policy;",
                    arrayOf(site), arrayOf<String>(), null,
                )
            }
            Expect.isTrue(error.cause?.message?.contains("hook policy") == true, "native patch refuses: ${error.cause}")
            val malformed = Expect.throws(InvocationTargetException::class.java) {
                patch.invoke(
                    null, ByteBuffer.allocateDirect(16), "Lcom/exteragram/hooktest/support/PartialTargets;",
                    "callsStatic", "(I)I", "Lcom/exteragram/hook/partial/gen/Policy;",
                    arrayOf("x\tLa;\tb\t()V\t-1"), arrayOf<String>(), null,
                )
            }
            Expect.isTrue(malformed.cause?.message?.contains("malformed") == true, "malformed spec: ${malformed.cause}")
        },

        scenario("partial.callsite.damaged-dex", Area.PARTIAL_CALLSITE, "Damaged dex and unsupported bodies fail without aborting") {
            val natives = Class.forName("com.exteragram.hook.partial.PartialNative")
            fun native(name: String) = natives.declaredMethods.first { it.name == name }.apply { isAccessible = true }
            val validate = native("validate")
            val scan = native("scan")
            val marker = byteArrayOf(0x01, 0xDE.toByte(), 0xC0.toByte(), 0x5E)
            val image = ZipFile(context.applicationInfo.sourceDir).use { zip ->
                zip.entries().asSequence().filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                    .map { entry -> zip.getInputStream(entry).use { it.readBytes() } }
                    .first { constAt(it, marker) >= 0 }
            }
            fun direct(bytes: ByteArray) = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.flip() }
            Expect.isTrue(validate.invoke(null, direct(image)) == null, "the APK dex is valid")

            val flipped = image.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0x5A).toByte() }
            Expect.equal("dex checksum mismatch", validate.invoke(null, direct(flipped)))
            Expect.isTrue(validate.invoke(null, direct(image.copyOf(image.size / 2))) != null, "truncated image is rejected")
            Expect.isTrue(validate.invoke(null, direct(ByteArray(8))) != null, "tiny image is rejected")

            val methodHandle = image.copyOf()
            methodHandle[constAt(methodHandle, marker)] = 0xFE.toByte()
            val adler = Adler32().apply { update(methodHandle, 12, methodHandle.size - 12) }.value.toInt()
            ByteBuffer.wrap(methodHandle, 8, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(adler)
            Expect.isTrue(validate.invoke(null, direct(methodHandle)) == null, "rewritten image keeps a valid checksum")
            val error = Expect.throws(InvocationTargetException::class.java) {
                scan.invoke(null, direct(methodHandle), "Lcom/exteragram/hooktest/support/PartialTargets;", "marker", "()I")
            }
            Expect.isTrue(error.cause?.message?.contains("const-method-handle") == true, "unsupported body: ${error.cause}")
            Expect.equal(1, PartialTargets.marker() and 0xff, "marker still runs")
        },

        scenario("partial.callsite.hidden-types", Area.PARTIAL_CALLSITE, "Package-private owners, return types and field types") {
            val own = PartialHiddenTargets.method(PartialHiddenTargets.hidden(), "own", int)
            Expect.equal(11, PartialHiddenTargets.runHiddenOwner(5), "original")
            ExteraHook.hook(HookTarget.callSite(own, twice)).errorPolicy(ErrorPolicy.PROPAGATE)
                .intercept { (it.proceed() as Int) + 1000 }.use {
                    Expect.equal(1011, PartialHiddenTargets.runHiddenOwner(5), "method of a package-private class")
                }

            val makeObject = PartialHiddenTargets.method(PartialHiddenTargets::class.java, "makeObject", int)
            val make = PartialHiddenTargets.method(PartialHiddenTargets::class.java, "make", int)
            ExteraHook.hook(HookTarget.callSite(makeObject, make)).errorPolicy(ErrorPolicy.PROPAGATE)
                .intercept { it.proceed() }.use {
                    Expect.equal(4, PartialHiddenTargets.valueOf(PartialHiddenTargets.makeObject(4)), "package-private return type")
                }

            val readSlot = PartialHiddenTargets.method(PartialHiddenTargets::class.java, "readSlot")
            val slot = PartialHiddenTargets::class.java.getDeclaredField("slot")
            ExteraHook.hook(HookTarget.fieldRead(readSlot, slot)).errorPolicy(ErrorPolicy.PROPAGATE)
                .intercept { it.proceed() }.use {
                    Expect.equal(9, PartialHiddenTargets.valueOf(PartialHiddenTargets.readSlot()), "package-private field type")
                }

            ExteraHook.hook(HookTarget.instruction(make, InstructionMatcher.returnValue()))
                .errorPolicy(ErrorPolicy.PROPAGATE).intercept { it.proceed() }.use {
                    Expect.equal(4, PartialHiddenTargets.valueOf(PartialHiddenTargets.makeObject(4)), "package-private returned value")
                }

            Expect.equal(11, PartialHiddenTargets.runHiddenOwner(5), "after unhook")
        },

        scenario("partial.callsite.slot-reuse", Area.PARTIAL_CALLSITE, "Repeated hook cycles reuse dispatch slots") {
            val tables = Class.forName("com.exteragram.hook.partial.PartialDispatch").declaredFields
                .filter { it.type.isArray }.onEach { it.isAccessible = true }
            Expect.equal(2, tables.size, "dispatch tables")
            fun slots() = tables.sumOf { (it.get(null) as Array<*>).size }
            val callsStatic = PartialTargets.method("callsStatic", int)
            val superCall = PartialTargets.method("superCall", String::class.java)
            fun cycle() {
                ExteraHook.hook(HookTarget.callSite(callsStatic, twice)).intercept { it.proceed() }.unhook()
                ExteraHook.hook(HookTarget.callSite(superCall, twice)).intercept { it.proceed() }.unhook()
            }
            cycle()
            val before = slots()
            repeat(50) { cycle() }
            Expect.equal(before, slots(), "call and accessor slots")
            Expect.equal(11, PartialTargets().callsStatic(5), "after the cycles")
        },

        scenario("partial.dex-source", Area.PARTIAL_CALLSITE, "Dex images come from ART memory, including in-memory loaders", minApi = 26) {
            val target = PartialTargets()
            hooked(PartialTargets.method("callsStatic", int), twice, { it.proceed() }) { generation ->
                note("host class source: ${generation.stats.origin}")
            }
            PartialHooks.memoryImages = false
            try {
                hooked(PartialTargets.method("callsPrivate", int), PartialTargets.method("hidden", int), { it.proceed() }) { generation ->
                    Expect.isTrue(generation.stats.origin.endsWith("!classes.dex") || generation.stats.origin.contains("!classes"),
                        "cookie source: ${generation.stats.origin}")
                    Expect.equal(80, target.callsPrivate(1), "hooked through the cookie source")
                    note("cookie source: ${generation.stats.origin}")
                }
            } finally {
                PartialHooks.memoryImages = true
            }

            val prefix = "com.exteragram.hooktest.support.Partial"
            val image = ZipFile(context.applicationInfo.sourceDir).use { zip ->
                zip.entries().asSequence().filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                    .map { entry -> zip.getInputStream(entry).use { it.readBytes() } }
                    .first { constAt(it, byteArrayOf(0x01, 0xDE.toByte(), 0xC0.toByte(), 0x5E)) >= 0 }
            }
            val appLoader = PartialTargets::class.java.classLoader
            val filter = object : ClassLoader(appLoader) {
                override fun loadClass(name: String, resolve: Boolean): Class<*> {
                    if (name.startsWith(prefix)) {
                        throw ClassNotFoundException(name)
                    }
                    return super.loadClass(name, resolve)
                }
            }
            val loader = InMemoryDexClassLoader(ByteBuffer.wrap(image), filter)
            val isolated = loader.loadClass(PartialTargets::class.java.name)
            Expect.isTrue(isolated !== PartialTargets::class.java, "class is defined by the in-memory loader")
            val instance = isolated.getDeclaredConstructor().newInstance()
            val callsStatic = isolated.getDeclaredMethod("callsStatic", int)
            val isolatedTwice = isolated.getDeclaredMethod("twice", int)
            Expect.equal(11, callsStatic.invoke(instance, 5), "original")
            hooked(callsStatic, isolatedTwice, { (it.proceed() as Int) + 1000 }) { generation ->
                Expect.equal(1011, callsStatic.invoke(instance, 5), "hooked")
                Expect.isTrue(generation.stats.origin.startsWith("memory@"), "in-memory source: ${generation.stats.origin}")
                note("in-memory loader source: ${generation.stats.origin}")
            }
            Expect.equal(11, callsStatic.invoke(instance, 5), "after unhook")
            Expect.equal(11, target.callsStatic(5), "host class untouched")
        },

        scenario("partial.field.read", Area.PARTIAL_FIELD, "Intercept field reads, all and one occurrence") {
            val target = PartialTargets()
            val counter = PartialTargets::class.java.getDeclaredField("counter")
            val readsField = PartialTargets.method("readsField", int)
            Expect.equal(7, target.readsField(1), "original")
            val handle = ExteraHook.hook(HookTarget.fieldRead(readsField, counter)).intercept { call ->
                Expect.isTrue(call.thisObject === target && call.caller === target, "receiver and caller")
                Expect.equal(0, call.args.size)
                (call.proceed() as Int) * 10
            }
            try {
                Expect.equal(61, target.readsField(1), "both reads")
                Expect.equal(3, target.counter, "direct reads are untouched")
            } finally {
                handle.unhook()
            }
            ExteraHook.hook(HookTarget.fieldRead(readsField, counter, 1)).intercept { (it.proceed() as Int) * 10 }.use {
                Expect.equal(34, target.readsField(1), "second read only")
            }
            Expect.equal(7, target.readsField(1), "after unhook")
        },

        scenario("partial.field.write", Area.PARTIAL_FIELD, "Intercept and suppress field writes") {
            val target = PartialTargets()
            val counter = PartialTargets::class.java.getDeclaredField("counter")
            val writesField = PartialTargets.method("writesField", int)
            ExteraHook.hook(HookTarget.fieldWrite(writesField, counter)).intercept { call ->
                Expect.isTrue(call.thisObject === target, "receiver")
                call.proceed(arrayOf((call.arg(0) as Int) + 1))
            }.use {
                target.writesField(5)
                Expect.equal(11, target.counter, "rewritten value")
            }
            ExteraHook.hook(HookTarget.fieldWrite(writesField, counter)).intercept { null }.use {
                target.writesField(50)
                Expect.equal(11, target.counter, "suppressed write")
            }
            target.writesField(4)
            Expect.equal(8, target.counter, "after unhook")
        },

        scenario("partial.field.static-wide", Area.PARTIAL_FIELD, "Static wide fields inside a static method") {
            val total = PartialTargets::class.java.getDeclaredField("total")
            val staticWide = PartialTargets.method("staticWide", long)
            PartialTargets.total = 10L
            val writes = ArrayList<Any?>()
            ExteraHook.hook(HookTarget.fieldRead(staticWide, total)).intercept { call ->
                Expect.isTrue(call.thisObject == null && call.caller == null, "static access")
                (call.proceed() as Long) + 100
            }.use {
                ExteraHook.hook(HookTarget.fieldWrite(staticWide, total)).intercept { call ->
                    writes.add(call.arg(0))
                    call.proceed()
                }.use {
                    Expect.equal(215L, PartialTargets.staticWide(5L), "both reads and the write hooked")
                }
            }
            Expect.equal(listOf<Any?>(115L), writes)
            Expect.equal(116L, PartialTargets.staticWide(1L), "after unhook")
            PartialTargets.total = 10L
        },

        scenario("partial.instruction.const-string", Area.PARTIAL_INSTRUCTION, "Replace a string literal inside a method") {
            val target = PartialTargets()
            val greet = PartialTargets.method("greet", int)
            Expect.equal("hello2", target.greet(2), "original")
            ExteraHook.hook(HookTarget.instruction(greet, InstructionMatcher.constString("hello"))).intercept { call ->
                Expect.equal("hello", call.arg(0))
                Expect.equal("hello", call.proceed())
                Expect.isTrue(call.caller === target, "caller")
                "hey"
            }.use {
                Expect.equal("hey2", target.greet(2), "branch with concatenation")
                Expect.equal("hey", target.greet(0), "plain branch")
            }
            Expect.equal("hello", target.greet(0), "after unhook")
            Expect.throws(HookException::class.java) {
                ExteraHook.hook(HookTarget.instruction(greet, InstructionMatcher.constString("absent"))).intercept { it.proceed() }
            }
            Expect.isTrue(PartialHooks.generationOf(greet) == null, "failed install leaves no generation")
        },

        scenario("partial.instruction.return", Area.PARTIAL_INSTRUCTION, "Filter returned values of every return instruction") {
            val target = PartialTargets()
            val pick = PartialTargets.method("pick", Boolean::class.javaPrimitiveType!!)
            ExteraHook.hook(HookTarget.instruction(pick, InstructionMatcher.returnValue())).intercept { call ->
                (call.proceed() as Long) + 10
            }.use {
                Expect.equal(11L, target.pick(true), "first return")
                Expect.equal(14L, target.pick(false), "second return")
            }
            Expect.equal(4L, target.pick(false), "after unhook")

            val greet = PartialTargets.method("greet", int)
            ExteraHook.hook(HookTarget.instruction(greet, InstructionMatcher.returnValue())).intercept { call ->
                (call.proceed() as String).uppercase()
            }.use {
                ExteraHook.hook(HookTarget.instruction(greet, InstructionMatcher.constString("hello"))).intercept { "hi" }.use {
                    Expect.equal("HI5", target.greet(5), "string and return hooks in one generation")
                }
                Expect.equal("HELLO", target.greet(0), "return hook alone")
            }

            Expect.throws(HookException.Unsupported::class.java) {
                ExteraHook.hook(
                    HookTarget.instruction(PartialHiddenTargets.method(PartialHiddenTargets::class.java, "nothing", int), InstructionMatcher.returnValue())
                ).intercept { it.proceed() }
            }

            val above = PartialTargets.method("above", int)
            ExteraHook.hook(HookTarget.instruction(above, InstructionMatcher.returnValue())).intercept { call ->
                Expect.isTrue(call.caller == null, "static method")
                !(call.proceed() as Boolean)
            }.use {
                Expect.isTrue(PartialTargets.above(1), "inverted false")
                Expect.isFalse(PartialTargets.above(9), "inverted true")
            }
            Expect.isTrue(PartialTargets.above(9), "after unhook")
        },

        scenario("partial.callsite.large-class", Area.PARTIAL_CALLSITE, "Classes large enough to grow slicer lookup tables") {
            val owner = Class.forName("kotlin.collections.CollectionsKt___CollectionsKt")
            Expect.isTrue(owner.declaredMethods.size > 200, "owner has ${owner.declaredMethods.size} methods")
            val joinToString = owner.declaredMethods.first { it.name == "joinToString" && it.parameterTypes.size == 7 }
            val joinTo = owner.declaredMethods.first { it.name == "joinTo" && it.parameterTypes.size == 8 }
            var calls = 0
            hooked(joinToString, joinTo, { call ->
                calls++
                (call.proceed() as java.lang.Appendable).append("!")
            }) {
                Expect.equal("1|2!", listOf(1, 2).joinToString("|"), "hooked")
            }
            Expect.equal(1, calls)
            Expect.equal("1|2", listOf(1, 2).joinToString("|"), "after unhook")
        },

        scenario("partial.callsite.virtual", Area.PARTIAL_CALLSITE, "Hook a virtual call and change its argument") {
            val target = PartialTargets()
            val label = PartialTargets.method("label", String::class.java)
            hooked(PartialTargets.method("callsVirtual", String::class.java), label, { call ->
                Expect.isTrue(call.thisObject === target, "receiver is the caller's this")
                Expect.equal("a", call.arg(0))
                "[" + call.proceed(arrayOf("b")) + "]"
            }) { generation ->
                Expect.equal("[<b>]!", target.callsVirtual("a"), "hooked")
                Expect.equal("<a>", target.label("a"), "callee outside the site")
                Expect.equal("virtual", generation.stats.siteKinds[0])
            }
            Expect.equal("<a>!", target.callsVirtual("a"), "after unhook")
        },

        scenario("partial.callsite.private", Area.PARTIAL_CALLSITE, "Hook a call to a private method") {
            val target = PartialTargets()
            val hidden = PartialTargets.method("hidden", int)
            Expect.equal(80, target.callsPrivate(1), "original")
            hooked(PartialTargets.method("callsPrivate", int), hidden, { (it.proceed() as Int) + 1 }) { generation ->
                Expect.equal(90, target.callsPrivate(1), "hooked")
                Expect.equal("direct", generation.stats.siteKinds[0])
            }
            Expect.equal(80, target.callsPrivate(1), "after unhook")
        },

        scenario("partial.access.revert", Area.PARTIAL_CALLSITE, "Published access flags are reverted once the generation is collected") {
            val methodOffset = PartialHooks.accessFlagsOffset(false)
            val fieldOffset = PartialHooks.accessFlagsOffset(true)
            note("access flags offset: method=$methodOffset field=$fieldOffset")
            Expect.isTrue(methodOffset >= 0 && fieldOffset >= 0, "access flags were located")
            fun secretPublic() = Modifier.isPublic(PartialTargets::class.java.getDeclaredField("secret").modifiers)
            fun hiddenPublic() = Modifier.isPublic(PartialTargets.method("hidden", int).modifiers)
            fun drain(): Int {
                var attempts = 0
                while (PartialHooks.publishedCount() != 0 && attempts < 40) {
                    Runtime.getRuntime().gc()
                    System.runFinalization()
                    Thread.sleep(50)
                    attempts++
                }
                return attempts
            }
            drain()
            Expect.equal(0, PartialHooks.publishedCount(), "nothing is published before the hook")
            Expect.isTrue(!secretPublic() && !hiddenPublic(), "starts private")
            val target = PartialTargets()
            target.resetState()
            val expected = target.privateState(2)
            val privateState = PartialTargets.method("privateState", int)
            fun hookedRound(round: Int) {
                hooked(privateState, twice, { it.proceed() }) {
                    Expect.equal(expected, target.privateState(2), "hooked, round $round")
                    Expect.isTrue(secretPublic() && hiddenPublic(), "published while hooked, round $round")
                    Expect.isTrue(PartialHooks.publishedCount() > 0, "publications are counted, round $round")
                }
            }
            repeat(2) { round ->
                target.resetState()
                hookedRound(round)
                note("round $round: reverted after ${drain()} collections")
                Expect.equal(0, PartialHooks.publishedCount(), "everything is reverted, round $round")
                Expect.isTrue(!secretPublic() && !hiddenPublic(), "private again, round $round")
                target.resetState()
                Expect.equal(expected, target.privateState(2), "original after the revert, round $round")
            }
        },

        scenario("partial.access.overridable", Area.PARTIAL_CALLSITE, "Package-private virtual methods are bridged, not published") {
            val holder = Class.forName("com.exteragram.hooktest.support.PartialPackagePrivate")
            fun triplePublic() = Modifier.isPublic(holder.getDeclaredMethod("triple").modifiers)
            val target = PartialTargets()
            target.resetState()
            val expected = target.packageAccess(4)
            val packageAccess = PartialTargets.method("packageAccess", int)
            target.resetState()
            if (triplePublic()) {
                note("the build made the package-private method public, nothing to shield")
                return@scenario
            }
            hooked(packageAccess, twice, { it.proceed() }) { generation ->
                Expect.equal(expected, target.packageAccess(4), "hooked")
                Expect.isTrue(!triplePublic(), "the overridable method keeps its access")
                Expect.isTrue(generation.stats.bridged.any { "triple" in it }, "bridged: ${generation.stats.bridged}")
            }
            PartialHooks.publishOverridableMethods = true
            try {
                target.resetState()
                hooked(packageAccess, twice, { it.proceed() }) { generation ->
                    Expect.equal(expected, target.packageAccess(4), "hooked with publication")
                    Expect.isTrue(triplePublic(), "published on request")
                    Expect.isTrue(generation.stats.bridged.none { "triple" in it }, "not bridged: ${generation.stats.bridged}")
                }
            } finally {
                PartialHooks.publishOverridableMethods = false
            }
        },

        scenario("partial.ctor.callsite", Area.PARTIAL_CALLSITE, "Hook an object creation inside a method") {
            val string = String::class.java
            val box = PartialCtorTargets.Box::class.java.getDeclaredConstructor(string, int)
            val builds = PartialCtorTargets.method("builds", string)
            val target = PartialCtorTargets()
            Expect.equal("x:6", target.builds("x"), "original")
            var receiver: Any? = Unit
            var caller: Any? = null
            ExteraHook.hook(HookTarget.callSite(builds, box)).intercept { chain ->
                receiver = chain.thisObject
                caller = chain.caller
                chain.proceed(arrayOf("hooked:" + chain.arg(0), chain.arg(1)))
            }.use {
                Expect.equal("hooked:x:6", target.builds("x"), "arguments replaced")
                Expect.isNull(receiver, "an object creation has no receiver")
                Expect.isTrue(caller === target, "caller is the object that creates")
                Expect.equal("new", PartialHooks.generationOf(builds)!!.stats.siteKinds[0])
                var total = 0
                repeat(HOT_CALLS) { total += target.builds("y").length }
                Expect.equal(HOT_CALLS * "hooked:y:6".length, total, "hot")
            }
            Expect.equal("x:6", target.builds("x"), "after unhook")

            ExteraHook.hook(HookTarget.callSite(builds, box)).intercept { PartialCtorTargets.Box("other", 1) }.use {
                Expect.equal("other:1", target.builds("x"), "the interceptor supplies the object")
            }
            ExteraHook.hook(HookTarget.callSite(builds, box)).intercept { "not a box" }.use {
                Expect.equal("x:6", target.builds("x"), "a wrong result is isolated")
            }

            val buildsStatic = PartialCtorTargets.method("buildsStatic", string, Boolean::class.javaPrimitiveType!!)
            Expect.equal("<x>:1", buildsStatic.invoke(null, "x", true), "static original")
            ExteraHook.hook(HookTarget.callSite(buildsStatic, box)).intercept { chain ->
                val made = chain.proceed() as PartialCtorTargets.Box
                PartialCtorTargets.Box(made.text + "+", made.count + 10)
            }.use {
                Expect.equal("<x>+:11", buildsStatic.invoke(null, "x", true), "static caller, first branch")
                Expect.equal("x+:14", buildsStatic.invoke(null, "x", false), "static caller, second branch")
            }
            Expect.equal("x:4", buildsStatic.invoke(null, "x", false), "static after unhook")

            val hidden = Class.forName("com.exteragram.hooktest.support.PartialCtorTargets\$Hidden")
                .getDeclaredConstructor(Long::class.javaPrimitiveType, Double::class.javaPrimitiveType, string)
            val buildsHidden = PartialCtorTargets.method("buildsHidden", Long::class.javaPrimitiveType!!, Double::class.javaPrimitiveType!!)
            Expect.equal("h5/o6", target.buildsHidden(2, 3.5), "hidden original")
            ExteraHook.hook(HookTarget.callSite(buildsHidden, hidden, 1)).intercept { chain ->
                chain.proceed(arrayOf(100L, chain.arg(1), chain.arg(2)))
            }.use {
                Expect.equal("h5/o103", target.buildsHidden(2, 3.5), "second creation with a hidden constructor and wide arguments")
            }
            Expect.equal("h5/o6", target.buildsHidden(2, 3.5), "hidden after unhook")
        },

        scenario("partial.ctor.body", Area.PARTIAL_CALLSITE, "Partial hooks inside a constructor") {
            val string = String::class.java
            val made = PartialCtorTargets.Made::class.java
            val ctor = made.getDeclaredConstructor(string, int)
            val delegating = made.getDeclaredConstructor(string)
            val twiceStatic = PartialCtorTargets.method("twice", int)
            val wrap = PartialCtorTargets.method("wrap", string)
            Expect.equal("base:<a>|a|6|1", PartialCtorTargets.Made("a", 3).show(), "original")
            Expect.equal("base:<a!>|a!|14|1", PartialCtorTargets.Made("a").show(), "delegating original")

            var caller: Any? = null
            ExteraHook.hook(HookTarget.callSite(ctor, twiceStatic)).intercept { chain ->
                caller = chain.caller
                (chain.proceed() as Int) + 1
            }.use {
                val built = PartialCtorTargets.Made("a", 3)
                Expect.equal("base:<a>|a|7|1", built.show(), "call inside the constructor")
                Expect.isTrue(caller === built, "caller is the object under construction")
                Expect.equal("base:<a!>|a!|15|1", PartialCtorTargets.Made("a").show(), "through the delegating constructor")
                var total = 0L
                repeat(HOT_CALLS / 4) { total += PartialCtorTargets.Made("b", it).show().length }
                Expect.isTrue(total > 0, "hot")
                Expect.equal("base:<c>|c|9|1", PartialCtorTargets.Made("c", 4).show(), "after the hot loop")

                ExteraHook.hook(HookTarget.callSite(ctor, wrap)).intercept { "[" + it.arg(0) + "]" }.use {
                    Expect.equal("base:[a]|a|7|1", PartialCtorTargets.Made("a", 3).show(), "argument of the super call")
                }
                ExteraHook.hook(HookTarget.fieldWrite(ctor, made.getDeclaredField("extra"))).intercept {
                    it.proceed(arrayOf<Any?>(40L))
                }.use {
                    Expect.equal("base:<a>|a|7|40", PartialCtorTargets.Made("a", 3).show(), "field write inside the constructor")
                }
                ExteraHook.hook(ctor).intercept { chain ->
                    chain.proceed(arrayOf(chain.arg(0).toString() + "#", chain.arg(1)))
                }.use {
                    Expect.equal("base:<a#>|a#|7|1", PartialCtorTargets.Made("a", 3).show(), "with a whole-constructor hook")
                }
            }
            Expect.equal("base:<a>|a|6|1", PartialCtorTargets.Made("a", 3).show(), "after unhook")

            ExteraHook.hook(HookTarget.instruction(delegating, InstructionMatcher.constString("!"))).intercept { "?" }.use {
                Expect.equal("base:<a?>|a?|14|1", delegating.newInstance("a").show(), "constant before the this call")
            }
            Expect.equal("base:<a!>|a!|14|1", delegating.newInstance("a").show(), "delegating after unhook")

            val failure = try {
                ExteraHook.hook(HookTarget.callSite(delegating, ctor)).intercept { it.proceed() }.unhook()
                null
            } catch (e: HookException) {
                e
            }
            Expect.isTrue(failure is HookException.InstallFailed || failure is HookException.Unsupported, "the this call is not a call site: $failure")
        },

        scenario("partial.callsite.nth-occurrence", Area.PARTIAL_CALLSITE, "Hook only one of several occurrences") {
            val target = PartialTargets()
            val repeated = PartialTargets.method("repeated", int)
            Expect.equal(60402, target.repeated(1), "original")
            hooked(repeated, twice, { 0 }, occurrence = 1) { generation ->
                Expect.equal(60002, target.repeated(1), "second occurrence")
                Expect.equal(1, generation.stats.siteHits[0])
            }
            hooked(repeated, twice, { 0 }, occurrence = 2) {
                Expect.equal(402, target.repeated(1), "third occurrence")
            }
            hooked(repeated, twice, { 0 }) { generation ->
                Expect.equal(0, target.repeated(1), "all occurrences")
                Expect.equal(3, generation.stats.siteHits[0])
            }
            Expect.throws(HookException.InstallFailed::class.java) {
                ExteraHook.hook(HookTarget.callSite(repeated, twice, 7)).intercept { 0 }.unhook()
            }
            Expect.isFalse(ExteraHook.isHooked(repeated), "a failed install leaves no hook")
            Expect.equal(60402, target.repeated(1), "after unhook")
        },

        scenario("partial.callsite.try-catch", Area.PARTIAL_CALLSITE, "Exceptions at a call site inside try/catch") {
            val target = PartialTargets()
            val guarded = PartialTargets.method("guarded", int)
            val failing = PartialTargets.method("failing", int)
            Expect.equal("caught:original:4|finally", target.guarded(4), "original")
            hooked(guarded, failing, { 9 }) {
                Expect.equal("ok:9|finally", target.guarded(4), "interceptor result")
            }
            hooked(guarded, failing, { throw IllegalStateException("hook") }) {
                Expect.equal("caught:hook|finally", target.guarded(4), "interceptor exception")
            }
            hooked(guarded, failing, { it.proceed() }) {
                Expect.equal("caught:original:4|finally", target.guarded(4), "original exception")
            }
            hooked(guarded, failing, { throw UnsupportedOperationException("escape") }) {
                val error = Expect.throws(UnsupportedOperationException::class.java) { target.guarded(4) }
                Expect.equal("escape", error.message)
            }
            Expect.equal("caught:original:4|finally", target.guarded(4), "after unhook")
        },

        scenario("partial.callsite.wide", Area.PARTIAL_CALLSITE, "Wide registers survive the rewrite") {
            val target = PartialTargets()
            val widen = PartialTargets.method("widen", long, double)
            Expect.equal(33.5, target.wide(10L, 2.5, 3, 4L), "original")
            hooked(PartialTargets.method("wide", long, double, int, long), widen, { call ->
                Expect.equal(10L, call.arg(0))
                Expect.equal(2.5, call.arg(1))
                (call.proceed() as Long) + 1
            }) {
                Expect.equal(35.5, target.wide(10L, 2.5, 3, 4L), "hooked")
            }
            Expect.equal(33.5, target.wide(10L, 2.5, 3, 4L), "after unhook")
        },

        scenario("partial.callsite.caller", Area.PARTIAL_CALLSITE, "chain.caller is the this of the patched method") {
            val target = PartialTargets()
            val widen = PartialTargets.method("widen", long, double)
            val callerLoop = PartialTargets.method("callerLoop", long, String::class.java, double)
            Expect.equal(59L, target.callerLoop(10L, "ab", 2.5), "original")
            val callers = ArrayList<Any?>()
            hooked(callerLoop, widen, { call ->
                callers.add(call.caller)
                Expect.isTrue(call.thisObject == null, "static callee has no receiver")
                (call.proceed() as Long) + 1000
            }) {
                Expect.equal(3059L, target.callerLoop(10L, "ab", 2.5), "hooked")
            }
            Expect.equal(3, callers.size)
            Expect.isTrue(callers.all { it === target }, "caller is the patched instance: $callers")
            Expect.equal(59L, target.callerLoop(10L, "ab", 2.5), "after unhook")

            val label = PartialTargets.method("label", String::class.java)
            hooked(PartialTargets.method("callsVirtual", String::class.java), label, { call ->
                Expect.isTrue(call.caller === target && call.thisObject === target, "virtual callee")
                call.proceed()
            }) {
                Expect.equal("<a>!", target.callsVirtual("a"))
            }

            hooked(PartialTargets.method("hot", int), twice, { call ->
                Expect.isTrue(call.caller == null, "static methods have no caller")
                call.proceed()
            }) {
                Expect.equal(3, PartialTargets.hot(1))
            }
        },

        scenario("partial.callsite.private-state", Area.PARTIAL_CALLSITE, "Patched body keeps private access") {
            val target = PartialTargets()
            target.resetState()
            Expect.equal(32, target.privateState(2), "original")
            hooked(PartialTargets.method("privateState", int), twice, { (it.proceed() as Int) + 100 }) { generation ->
                target.resetState()
                Expect.equal(132, target.privateState(2), "hooked")
                note(describe(generation))
            }
            target.resetState()
            Expect.equal(32, target.privateState(2), "after unhook")
        },

        scenario("partial.callsite.package-access", Area.PARTIAL_CALLSITE, "Patched body keeps package access") {
            val target = PartialTargets()
            target.resetState()
            Expect.equal(213, target.packageAccess(1), "original")
            hooked(PartialTargets.method("packageAccess", int), twice, { (it.proceed() as Int) + 1000 }) {
                target.resetState()
                Expect.equal(1213, target.packageAccess(1), "hooked")
            }
            target.resetState()
            Expect.equal(213, target.packageAccess(1), "after unhook")
        },

        scenario("partial.callsite.protected-access", Area.PARTIAL_CALLSITE, "Patched body keeps protected access") {
            val target = PartialTargets()
            target.resetState()
            Expect.equal(40, target.protectedAccess(2), "original")
            hooked(PartialTargets.method("protectedAccess", int), twice, { (it.proceed() as Int) + 1000 }) {
                target.resetState()
                Expect.equal(1040, target.protectedAccess(2), "hooked")
            }
            target.resetState()
            Expect.equal(40, target.protectedAccess(2), "after unhook")
        },

        scenario("partial.callsite.super-call", Area.PARTIAL_CALLSITE, "invoke-super inside and as the call site") {
            val target = PartialTargets()
            val superCall = PartialTargets.method("superCall", String::class.java)
            Expect.equal("base:x/2", target.superCall("x"), "original")
            hooked(superCall, twice, { 5 }) { generation ->
                Expect.equal("base:x/5", target.superCall("x"), "super call stays non-virtual")
                Expect.equal(1, generation.stats.bridged.size, "invoke-super is bridged")
            }
            val describe = PartialOtherBase::class.java.getDeclaredMethod("describe", String::class.java)
            hooked(superCall, describe, { "[" + it.proceed() + "]" }) { generation ->
                Expect.equal("[base:x]/2", target.superCall("x"), "hooked super call")
                Expect.equal("super", generation.stats.siteKinds[0])
            }
            Expect.equal("base:x/2", target.superCall("x"), "after unhook")
        },

        scenario("partial.callsite.unhook", Area.PARTIAL_CALLSITE, "Removing a partial hook restores the method") {
            val target = PartialTargets()
            val callsStatic = PartialTargets.method("callsStatic", int)
            val handle = ExteraHook.hook(HookTarget.callSite(callsStatic, twice)).intercept { 0 }
            Expect.equal(1, target.callsStatic(5), "hooked")
            Expect.isTrue(ExteraHook.isHooked(callsStatic), "method is hooked")
            Expect.isTrue(handle.isActive, "handle is active")
            handle.unhook()
            handle.unhook()
            Expect.isFalse(handle.isActive, "handle is inactive")
            Expect.isFalse(ExteraHook.isHooked(callsStatic), "method is unhooked")
            Expect.isNull(PartialHooks.generationOf(callsStatic), "generation is dropped")
            Expect.equal(11, target.callsStatic(5), "after unhook")
            hooked(callsStatic, twice, { 1 }) {
                Expect.equal(2, target.callsStatic(5), "hooked again")
            }
            Expect.equal(11, target.callsStatic(5), "after second unhook")
        },

        scenario("partial.callsite.chain", Area.PARTIAL_CALLSITE, "Several interceptors and sites on one method") {
            val target = PartialTargets()
            val repeated = PartialTargets.method("repeated", int)
            val site = HookTarget.callSite(repeated, twice, 0)
            val order = ArrayList<String>()
            val low = ExteraHook.hook(site).priority(Priority.LOWEST).intercept {
                order.add("low")
                (it.proceed() as Int) + 1
            }
            val first = PartialHooks.generationOf(repeated)
            val high = ExteraHook.hook(site).priority(Priority.HIGHEST).intercept {
                order.add("high")
                (it.proceed() as Int) * 10
            }
            Expect.isTrue(first === PartialHooks.generationOf(repeated), "same site reuses the generation")
            Expect.equal(60430, target.repeated(1), "both interceptors")
            Expect.equal(listOf("high", "low"), order, "priority order")

            val third = ExteraHook.hook(HookTarget.callSite(repeated, twice, 2)).intercept { 0 }
            Expect.isFalse(first === PartialHooks.generationOf(repeated), "a new site makes a new generation")
            Expect.equal(430, target.repeated(1), "two sites")
            Expect.throws(HookException.Unsupported::class.java) {
                ExteraHook.hook(HookTarget.callSite(repeated, twice)).intercept { 0 }
            }

            val whole = ExteraHook.hook(repeated).intercept { (it.proceed() as Int) + 7 }
            Expect.equal(437, target.repeated(1), "whole-method hook wraps the patched body")
            Expect.equal(60402, ExteraHook.invokeOriginal(repeated, target, 1), "original stays reachable")

            high.unhook()
            Expect.equal(410, target.repeated(1), "one interceptor removed")
            low.unhook()
            Expect.equal(409, target.repeated(1), "first site removed")
            third.unhook()
            Expect.equal(60409, target.repeated(1), "only the whole-method hook is left")
            Expect.isTrue(ExteraHook.isHooked(repeated), "whole-method hook keeps the record")
            whole.unhook()
            Expect.isFalse(ExteraHook.isHooked(repeated), "everything removed")
            Expect.equal(60402, target.repeated(1), "after unhook")
        },

        scenario("partial.callsite.error-policy", Area.PARTIAL_CALLSITE, "Interceptor failures follow the error policy") {
            val target = PartialTargets()
            val callsStatic = PartialTargets.method("callsStatic", int)
            hooked(callsStatic, twice, { throw IllegalArgumentException("broken") }, policy = ErrorPolicy.ISOLATE) {
                Expect.equal(11, target.callsStatic(5), "isolated failure falls through")
            }
            hooked(callsStatic, twice, { "wrong type" }, policy = ErrorPolicy.ISOLATE) {
                Expect.equal(11, target.callsStatic(5), "invalid result falls through")
            }
            hooked(callsStatic, twice, { it.throwToCaller(IllegalArgumentException("deliberate")) }, policy = ErrorPolicy.ISOLATE) {
                Expect.throws(IllegalArgumentException::class.java) { target.callsStatic(5) }
            }
            Expect.equal(11, target.callsStatic(5), "after unhook")
        },

        scenario("partial.callsite.direct-entry", Area.PARTIAL_CALLSITE, "Methods with only partial hooks enter the patched body directly") {
            val target = PartialTargets()
            val callsStatic = PartialTargets.method("callsStatic", int)
            val repeated = PartialTargets.method("repeated", int)
            hooked(callsStatic, twice, { (it.proceed() as Int) + 100 }) {
                Expect.equal(111, target.callsStatic(5), "direct entry")
                val direct = PartialHooks.entryPoint(callsStatic)
                val readable = direct != 0L
                val whole = ExteraHook.hook(callsStatic).intercept { (it.proceed() as Int) * 2 }
                val stub = PartialHooks.entryPoint(callsStatic)
                if (readable) {
                    Expect.isTrue(stub != direct, "a whole-method hook moves the method back to its stub")
                }
                Expect.equal(222, target.callsStatic(5), "whole-method hook over the patched body")
                whole.unhook()
                if (readable) {
                    Expect.equal(direct, PartialHooks.entryPoint(callsStatic), "direct entry after the whole-method hook is gone")
                }
                Expect.equal(111, target.callsStatic(5), "direct entry again")

                PartialHooks.directEntry = false
                val returned = try {
                    ExteraHook.hook(HookTarget.instruction(callsStatic, InstructionMatcher.returnValue())).intercept { it.proceed() }
                } finally {
                    PartialHooks.directEntry = true
                }
                if (readable) {
                    Expect.equal(stub, PartialHooks.entryPoint(callsStatic), "a generation without direct entry uses the stub")
                }
                Expect.equal(111, target.callsStatic(5), "stub path")
                returned.unhook()
                if (readable) {
                    Expect.isTrue(PartialHooks.entryPoint(callsStatic) != stub, "direct entry after regenerating")
                } else {
                    log("entry points cannot be read on this runtime, only results are checked")
                }
                Expect.equal(111, target.callsStatic(5), "direct entry after regenerating")
            }
            Expect.equal(11, target.callsStatic(5), "after unhook")
            Expect.isFalse(ExteraHook.isHooked(callsStatic), "record removed")

            val generations = PartialHooks.generationCount()
            hooked(repeated, twice, { (it.proceed() as Int) + 1 }, occurrence = 0) {
                val first = target.repeated(1)
                hooked(repeated, twice, { (it.proceed() as Int) + 1 }, occurrence = 1) {
                    Expect.equal(first + 100, target.repeated(1), "second generation is entered directly")
                }
                Expect.equal(first, target.repeated(1), "regenerated after removing a site")
            }
            Expect.isTrue(PartialHooks.generationCount() >= generations + 3, "every change made a generation")
            Expect.equal(60402, target.repeated(1), "after unhook")
        },

        scenario("partial.callsite.jit-warmup", Area.PARTIAL_CALLSITE, "100k calls before and after the hook") {
            val hot = PartialTargets.method("hot", int)
            val loop = PartialTargets.method("hotLoop", int)
            val expected = PartialTargets.hotLoop(HOT_CALLS)
            Expect.equal(expected, PartialTargets.hotLoop(HOT_CALLS), "second pass before the hook")
            hooked(hot, twice, { (it.proceed() as Int) + 1 }) { generation ->
                val cold = PartialHooks.entryPoint(generation.body)
                var sum = PartialTargets.hotLoop(HOT_CALLS)
                if (sum != expected + HOT_CALLS) {
                    note("caller was compiled with the target inlined (sum=$sum), deoptimizing the caller")
                    Expect.isTrue(ExteraHook.deoptimize(loop), "caller deoptimized")
                    sum = PartialTargets.hotLoop(HOT_CALLS)
                }
                Expect.equal(expected + HOT_CALLS, sum, "hooked")
                Expect.equal(expected + HOT_CALLS, PartialTargets.hotLoop(HOT_CALLS), "hooked, second pass")
                note("body entry point cold=${locate(cold)} warm=${locate(PartialHooks.entryPoint(generation.body))}")
            }
            Expect.equal(expected, PartialTargets.hotLoop(HOT_CALLS), "after unhook")
            Runtime.getRuntime().gc()
            Expect.equal(expected, PartialTargets.hotLoop(HOT_CALLS), "after unhook and GC")
        },

        scenario(
            "partial.access.matrix", Area.PARTIAL_CALLSITE, "Access strategies against private, package and protected members",
            requirements = setOf(Requirement.ISOLATED_PROCESS),
        ) {
            val cases = listOf(
                AccessCase("public", PartialTargets.method("callsStatic", int), 5),
                AccessCase("private", PartialTargets.method("privateState", int), 2),
                AccessCase("package", PartialTargets.method("packageAccess", int), 1),
                AccessCase("protected", PartialTargets.method("protectedAccess", int), 2),
                AccessCase("private-late", PartialTargets.method("lateAccess", int), 3, -5),
                AccessCase("package-late", PartialTargets.method("latePackageAccess", int), 3, -5),
            )
            val target = PartialTargets()
            val untouched = PartialTargets.method("label", String::class.java)
            note("runtime: sdk=${Build.VERSION.SDK_INT} debuggable=${BuildConfig.DEBUG} cold app method entry=${locate(PartialHooks.entryPoint(untouched))}")
            val expected = cases.associate { case ->
                target.resetState()
                val regular = case.call(target, case.argument)
                target.resetState()
                case.name to (regular to case.lateArgument?.let { case.call(target, it) })
            }
            val outcomes = LinkedHashMap<String, String>()
            for (strategy in AccessStrategy.values()) {
                for (case in cases) {
                    val (regular, late) = expected.getValue(case.name)
                    outcomes["$strategy/${case.name}"] = probe(target, case, strategy, regular, late)
                }
            }
            outcomes.forEach { (key, value) -> note("access $key = $value") }
            for (case in cases) {
                val outcome = outcomes.getValue("${PartialHooks.DEFAULT_STRATEGY}/${case.name}")
                val wanted = "ok cold, ok warm" + if (case.lateArgument != null) ", ok late" else ""
                Expect.isTrue(outcome.startsWith(wanted), "${case.name}: $outcome")
            }
        },

        scenario(
            "partial.callsite.cost", Area.PARTIAL_CALLSITE, "Generation and per-call cost",
            requirements = setOf(Requirement.ISOLATED_PROCESS),
        ) {
            val hot = PartialTargets.method("hot", int)
            val hotPrivate = PartialTargets.method("hotPrivate", int)
            val target = PartialTargets()
            val strategies = listOf(
                AccessStrategy.ACCESSOR_BRIDGES, AccessStrategy.SKIP_ACCESS_CHECKS, AccessStrategy.PUBLICIZE
            )

            val direct = nanosPerCall { PartialTargets.hotLoop(HOT_CALLS) }
            val plain = nanosPerCall { reflectiveSum(hot, null) }
            val whole = ExteraHook.hook(hot).intercept { it.proceed() }
            val wholeHook = nanosPerCall { reflectiveSum(hot, null) }
            whole.unhook()
            note("per call: direct unhooked=${direct}ns reflective unhooked=${plain}ns reflective whole-method-hook=${wholeHook}ns")

            for (strategy in strategies) {
                hooked(hot, twice, { it.proceed() }, strategy = strategy) { generation ->
                    note("per call: $strategy reflective partial pass-through=${nanosPerCall { reflectiveSum(hot, null) }}ns")
                    note(describe(generation))
                }
                hooked(hot, twice, { 0 }, strategy = strategy) {
                    note("per call: $strategy reflective partial without proceed=${nanosPerCall { reflectiveSum(hot, null) }}ns")
                }
            }

            val coldSite = PartialTargets.method("coldSite", int)
            val coldLoop = PartialTargets.method("coldSiteLoop", int)
            val coldExpected = PartialTargets.coldSiteLoop(HOT_CALLS)
            val coldUnhooked = entryNanos(coldLoop)
            OriginalAcceleration.enabled = false
            val coldWhole = ExteraHook.hook(coldSite).intercept { it.proceed() }
            val coldWholeHook = entryNanos(coldLoop)
            coldWhole.unhook()
            OriginalAcceleration.enabled = true
            val threshold = OriginalAcceleration.threshold
            val executor = OriginalAcceleration.executor
            OriginalAcceleration.threshold = 1
            OriginalAcceleration.executor = java.util.concurrent.Executor { it.run() }
            val coldAccelerated = ExteraHook.hook(coldSite).intercept { it.proceed() }
            val buildStart = System.nanoTime()
            PartialTargets.coldSite(1)
            val buildMicros = (System.nanoTime() - buildStart) / 1000
            val coldDirectOriginal = entryNanos(coldLoop)
            coldAccelerated.unhook()
            OriginalAcceleration.threshold = threshold
            OriginalAcceleration.executor = executor
            note("per call: whole-method-hook with a direct original=${coldDirectOriginal}ns (built in ${buildMicros}us)")
            hooked(coldSite, twice, { it.proceed() }) {
                Expect.equal(coldExpected, PartialTargets.coldSiteLoop(HOT_CALLS), "cold site result")
                val partial = entryNanos(coldLoop)
                note("per call: entry unhooked=${coldUnhooked}ns whole-method-hook=${coldWholeHook}ns partial with the site not reached=${partial}ns")
            }

            note("per call: reflective unhooked private access=${nanosPerCall { reflectiveSum(hotPrivate, target) }}ns")
            for (strategy in strategies) {
                try {
                    hooked(hotPrivate, twice, { it.proceed() }, strategy = strategy) { generation ->
                        val nanos = nanosPerCall { reflectiveSum(hotPrivate, target) }
                        note("per call: $strategy reflective private access=${nanos}ns bridged=${generation.stats.bridged.size}")
                    }
                } catch (t: Throwable) {
                    note("per call: $strategy private access failed with ${t.javaClass.simpleName}: ${t.message?.take(120)}")
                }
            }

            val samples = ArrayList<Long>()
            repeat(20) {
                hooked(hot, twice, { it.proceed() }) { generation -> samples.add(generation.stats.totalNanos) }
            }
            samples.sort()
            note("generation total: max=${samples.last() / 1000}us median=${samples[samples.size / 2] / 1000}us min=${samples.first() / 1000}us")
        },
    )

    private class AccessCase(val name: String, val method: Method, val argument: Int, val lateArgument: Int? = null) {
        fun call(target: PartialTargets, value: Int): Int = try {
            method.invoke(target, value) as Int
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun probe(
        target: PartialTargets,
        case: AccessCase,
        strategy: AccessStrategy,
        expected: Int,
        expectedLate: Int?,
    ): String {
        PartialHooks.accessStrategy = strategy
        val handle = try {
            ExteraHook.hook(HookTarget.callSite(case.method, twice))
                .errorPolicy(ErrorPolicy.PROPAGATE)
                .intercept { (it.proceed() as Int) + 1000 }
        } catch (t: Throwable) {
            return "install failed: ${t.javaClass.simpleName}: ${t.message?.take(160)}"
        } finally {
            PartialHooks.accessStrategy = PartialHooks.DEFAULT_STRATEGY
        }
        val generation = PartialHooks.generationOf(case.method)!!
        try {
            val cold = PartialHooks.entryPoint(generation.body)
            target.resetState()
            val first = try {
                case.call(target, case.argument)
            } catch (t: Throwable) {
                return "${t.javaClass.simpleName} cold: ${t.message?.take(160)}"
            }
            if (first != expected + 1000) {
                return "wrong result cold: $first"
            }
            val initialized = PartialHooks.entryPoint(generation.body)
            repeat(HOT_CALLS) {
                target.resetState()
                val value = try {
                    case.call(target, case.argument)
                } catch (t: Throwable) {
                    return "ok cold, ${t.javaClass.simpleName} warm at $it: ${t.message?.take(160)}"
                }
                if (value != expected + 1000) {
                    return "ok cold, wrong result warm at $it: $value"
                }
            }
            val details = "(cold=${locate(cold)}, first=${locate(initialized)}, " +
                "warm=${locate(PartialHooks.entryPoint(generation.body))}, " +
                "flags=0x${PartialHooks.accessFlags(generation.body).toString(16)}, " +
                "bridged=${generation.stats.bridged.size}, inaccessible=${generation.stats.inaccessible.size})"
            val lateArgument = case.lateArgument ?: return "ok cold, ok warm $details"
            target.resetState()
            val value = try {
                case.call(target, lateArgument)
            } catch (t: Throwable) {
                return "ok cold, ok warm, ${t.javaClass.simpleName} late: ${t.message?.take(120)} $details"
            }
            return if (value == expectedLate!! + 1000) {
                "ok cold, ok warm, ok late $details"
            } else {
                "ok cold, ok warm, wrong result late: $value $details"
            }
        } finally {
            handle.unhook()
        }
    }

    private inline fun <T> hooked(
        inMethod: Method,
        callee: Method,
        crossinline interceptor: (Chain) -> Any?,
        occurrence: Int = HookTarget.ALL_OCCURRENCES,
        strategy: AccessStrategy = PartialHooks.DEFAULT_STRATEGY,
        policy: ErrorPolicy = ErrorPolicy.PROPAGATE,
        block: (PartialGeneration) -> T,
    ): T {
        PartialHooks.accessStrategy = strategy
        val handle = try {
            ExteraHook.hook(HookTarget.callSite(inMethod, callee, occurrence))
                .errorPolicy(policy)
                .intercept { interceptor(it) }
        } finally {
            PartialHooks.accessStrategy = PartialHooks.DEFAULT_STRATEGY
        }
        try {
            return block(PartialHooks.generationOf(inMethod)!!)
        } finally {
            handle.unhook()
        }
    }

    internal fun locate(address: Long): String {
        if (address == 0L) {
            return "n/a"
        }
        for (line in File("/proc/self/maps").readLines()) {
            val parts = line.trim().split(Regex("\\s+"), 6)
            val range = parts[0].split('-')
            val start = range[0].toULong(16).toLong()
            val end = range[1].toULong(16).toLong()
            if (address in start until end) {
                val name = parts.getOrNull(5)?.substringAfterLast('/') ?: "anonymous"
                return name + "+0x" + (address - start + parts[2].toULong(16).toLong()).toString(16)
            }
        }
        return "0x" + address.toString(16)
    }

    private fun reflectiveSum(method: Method, receiver: Any?): Long {
        var sum = 0L
        for (i in 0 until HOT_CALLS) {
            sum += method.invoke(receiver, i) as Int
        }
        return sum
    }

    private fun entryNanos(loop: Method): String {
        ExteraHook.deoptimize(loop)
        var best = Long.MAX_VALUE
        repeat(20) {
            val start = System.nanoTime()
            PartialTargets.coldSiteLoop(HOT_CALLS)
            best = minOf(best, System.nanoTime() - start)
        }
        return String.format(java.util.Locale.ROOT, "%.2f", best.toDouble() / HOT_CALLS)
    }

    private inline fun nanosPerCall(block: () -> Unit): Long {
        var best = Long.MAX_VALUE
        repeat(8) {
            val start = System.nanoTime()
            block()
            best = minOf(best, System.nanoTime() - start)
        }
        return best / HOT_CALLS
    }

    private fun describe(generation: PartialGeneration): String {
        val stats = generation.stats
        return "generation ${generation.strategy}: source=${stats.origin} (${stats.sourceDexBytes} bytes) " +
            "generated=${stats.generatedDexBytes} bytes refs=${stats.references} " +
            "inaccessible=${stats.inaccessible.size} bridged=${stats.bridged.size} " +
            "locate=${stats.locateNanos / 1000}us scan=${stats.scanNanos / 1000}us plan=${stats.planNanos / 1000}us " +
            "patch=${stats.patchNanos / 1000}us load=${stats.loadNanos / 1000}us total=${stats.totalNanos / 1000}us"
    }

    private fun constAt(haystack: ByteArray, literal: ByteArray): Int {
        outer@ for (i in 0..haystack.size - literal.size - 2) {
            if (i % 2 != 0 || haystack[i] != 0x14.toByte()) {
                continue
            }
            for (j in literal.indices) {
                if (haystack[i + 2 + j] != literal[j]) {
                    continue@outer
                }
            }
            return i
        }
        return -1
    }

    private fun ScenarioContext.note(message: String) {
        log(message)
        Log.i(TAG, message)
    }
}
