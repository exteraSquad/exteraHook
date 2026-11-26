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

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class Targets {
    public static final List<String> trace = new ArrayList<>();

    public int counter;
    private final String name;

    public Targets() {
        this("default");
    }

    public Targets(String name) {
        this.name = name;
    }

    public static Method method(String name, Class<?>... parameterTypes) {
        try {
            return Targets.class.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Constructor<Targets> constructor(Class<?>... parameterTypes) {
        try {
            return Targets.class.getDeclaredConstructor(parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public String getName() {
        return name;
    }

    public static int add(int x, int y) {
        return x + y;
    }

    public static String smoke() {
        return "smoke";
    }

    public boolean primitiveBoolean() {
        counter++;
        return true;
    }

    public void count() {
        counter++;
    }

    public String echo(String value) {
        return name + ":" + value;
    }

    public static String staticEcho(String value) {
        return "static:" + value;
    }

    public static String ordered(String value) {
        trace.add("original");
        return value;
    }

    public static String earlyReturn(String value) {
        trace.add("original");
        return value;
    }

    public static String beforeThrows(String value) {
        trace.add("original");
        return value;
    }

    public static String afterThrows(String value) {
        return value;
    }

    public static String setThrowableInBefore(String value) {
        trace.add("original");
        return value;
    }

    public static String originalThrows(String value) {
        throw new IllegalStateException("original:" + value);
    }

    public static String invokeOriginal(String value) {
        return "original:" + value;
    }

    public static String overloaded(String value) {
        return "string:" + value;
    }

    public static String overloaded(int value) {
        return "int:" + value;
    }

    public static String unhookByMember(String value) {
        return "original:" + value;
    }

    public static String isHookedTarget() {
        return "original";
    }

    public static String objectExtra(String value) {
        return "original:" + value;
    }

    public static String mixed(String value) {
        trace.add("original");
        return "original:" + value;
    }

    public static String generatedSubclass(String value) {
        return "original:" + value;
    }

    public static String hookTwiceSameCallback(String value) {
        return "original:" + value;
    }

    public static int hot(int value) {
        return value * 31 + 7;
    }

    public static int concurrent(int value) {
        return value + 1;
    }

    public static String leakTarget(String value) {
        return "original:" + value;
    }

    public static native boolean unboundNative();

    public abstract static class AbstractTarget {
        public abstract void abstractMethod();
    }

    public interface InterfaceTarget {
        void interfaceMethod();
    }

    public static class ConstructorTarget {
        public final String value;

        public ConstructorTarget(String value) {
            this.value = value;
        }

        public ConstructorTarget(int value) {
            this.value = "int:" + value;
        }
    }
}
