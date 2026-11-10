/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hooktest.support.other;

public class PartialOtherBase {
    protected int inherited = 11;

    public String describe(String value) {
        return "base:" + value;
    }

    protected int shielded(int value) {
        return value + inherited;
    }
}
