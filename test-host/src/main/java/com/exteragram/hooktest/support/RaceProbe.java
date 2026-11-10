/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hooktest.support;

public final class RaceProbe {
    static int value;

    static {
        value = System.identityHashCode(RaceProbe.class);
    }

    private RaceProbe() {
    }
}
