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

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class MinApiReferencesTest {
    @Test
    fun noClassReferencesTypesMissingBelowApi26() {
        val root = File(HookEngine::class.java.protectionDomain!!.codeSource!!.location.toURI())
        val forbidden = listOf("java/lang/reflect/Executable")
        fun offends(bytes: ByteArray) = String(bytes, Charsets.ISO_8859_1).let { text -> forbidden.any(text::contains) }
        val scanned = ArrayList<String>()
        val offenders = if (root.isDirectory) {
            root.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".class") }
                .onEach { scanned += it.name }
                .filter { offends(it.readBytes()) }
                .map { it.relativeTo(root).path }
                .toList()
        } else {
            ZipFile(root).use { zip ->
                zip.entries().asSequence()
                    .filter { it.name.endsWith(".class") }
                    .onEach { scanned += it.name }
                    .filter { entry -> offends(zip.getInputStream(entry).use { it.readBytes() }) }
                    .map { it.name }
                    .toList()
            }
        }
        assertTrue("no classes found in $root", scanned.any { it.endsWith("HookEngine.class") })
        assertTrue("classes reference types missing on API 24-25: $offenders", offenders.isEmpty())
    }
}
