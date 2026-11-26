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

package com.exteragram.hooktest.support;

import java.lang.reflect.Method;

public class PartialHiddenTargets {
    static PartialHidden slot = new PartialHidden(9);

    public static Method method(Class<?> owner, String name, Class<?>... parameterTypes) {
        try {
            return owner.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Class<?> hidden() {
        return PartialHidden.class;
    }

    public static int runHiddenOwner(int input) {
        return new PartialHidden(1).own(input);
    }

    static PartialHidden make(int value) {
        return new PartialHidden(value);
    }

    public static Object makeObject(int value) {
        return make(value);
    }

    public static Object readSlot() {
        return slot;
    }

    public static int valueOf(Object hidden) {
        return ((PartialHidden) hidden).value;
    }

    public static void nothing(int value) {
        PartialTargets.twice(value);
    }
}
