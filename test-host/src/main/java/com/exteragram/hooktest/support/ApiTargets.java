/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

package com.exteragram.hooktest.support;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class ApiTargets {
    public static final List<String> trace = new ArrayList<>();
    public static int calls;

    private final String name;

    public ApiTargets(String name) {
        this.name = name;
    }

    public static Method method(String name, Class<?>... parameterTypes) {
        try {
            return ApiTargets.class.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public String greet(String value) {
        return name + ":" + value;
    }

    public static String intercepted(String value) {
        calls++;
        return "original:" + value;
    }

    public static String ordered(String value) {
        trace.add("original");
        return value;
    }

    public static String twice(String value) {
        calls++;
        return value;
    }

    public static String isolated(String value) {
        calls++;
        return "original:" + value;
    }

    public static String deliberate(String value) {
        calls++;
        return value;
    }

    public static int primitive(int value) {
        return value + 1;
    }

    public static String before(String value) {
        return "original:" + value;
    }

    public static String after(String value) {
        return "original:" + value;
    }

    public static String afterThrows(String value) {
        throw new IllegalArgumentException("original:" + value);
    }

    public static String replaced(String value) {
        calls++;
        return "original:" + value;
    }

    public static String invokeOriginal(String value) {
        return "original:" + value;
    }

    public static String coexisting(String value) {
        return "original:" + value;
    }

    public static int hot(int value) {
        return value * 17 + 3;
    }

    public static int concurrent(int value) {
        return value + 1;
    }

    public static String leak(String value) {
        return "original:" + value;
    }

    public static long wide(long value, double scale, int shift) {
        return (long) (value * scale) + shift;
    }

    public double mixed(String label, double value, boolean negate, char suffix) {
        calls++;
        double result = name.length() + label.length() + value;
        return negate ? -result : result + suffix;
    }

    public static void sink(String value) {
        trace.add("sink:" + value);
    }

    public static int heavyCold(int value) {
        int result = value;
        for (int i = 0; i < 64; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int heavyWarm(int value) {
        int result = value;
        for (int i = 0; i < 64; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int compiledOriginal(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int compiledOriginalOff(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int churn0(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int churn1(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int churn2(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int churn3(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static int loopReference(int value) {
        int result = value;
        for (int i = 0; i < 48; i++) {
            result = result * 31 + i;
        }
        return result;
    }

    public static long heavyLoop(boolean cold, int count) {
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += cold ? heavyCold(i) : heavyWarm(i);
        }
        return sum;
    }

    public static Object identity(Object value) {
        return value;
    }

    public static String failing(String value) {
        throw new IllegalStateException("original:" + value);
    }

    public static native boolean unboundNative();

    public abstract static class Abstract {
        public abstract void run();
    }

    public static class Created {
        public final String value;

        public Created(String value) {
            this.value = value;
        }
    }
}
