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

    public static int twinCaller0(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee0(value + i);
        }
        return result;
    }

    public static int twinCallee0(int value) {
        return value * 3 + 0;
    }

    public static int twinCaller1(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee1(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee1(int value) {
        return value * 3 + 1;
    }

    public static int twinCaller2(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee2(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee2(int value) {
        return value * 3 + 2;
    }

    public static int twinCaller3(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee3(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee3(int value) {
        return value * 3 + 3;
    }

    public static int twinCaller4(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee4(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee4(int value) {
        return value * 3 + 4;
    }

    public static int twinCaller5(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee5(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee5(int value) {
        return value * 3 + 5;
    }

    public static int twinCaller6(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee6(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee6(int value) {
        return value * 3 + 6;
    }

    public static int twinCaller7(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee7(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee7(int value) {
        return value * 3 + 7;
    }

    public static int twinCaller8(int value) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result += twinCallee8(value + i);
        }
        int mix = value;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return result + (mix == Integer.MIN_VALUE ? 1 : 0);
    }

    public static int twinCallee8(int value) {
        return value * 3 + 8;
    }

    public static int compiledTarget0(int value) {
        int mix = value + 0;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget1(int value) {
        int mix = value + 1;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget2(int value) {
        int mix = value + 2;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget3(int value) {
        int mix = value + 3;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget4(int value) {
        int mix = value + 4;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget5(int value) {
        int mix = value + 5;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget6(int value) {
        int mix = value + 6;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget7(int value) {
        int mix = value + 7;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget8(int value) {
        int mix = value + 8;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget9(int value) {
        int mix = value + 9;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget10(int value) {
        int mix = value + 10;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget11(int value) {
        int mix = value + 11;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget12(int value) {
        int mix = value + 12;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget13(int value) {
        int mix = value + 13;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget14(int value) {
        int mix = value + 14;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
    }

    public static int compiledTarget15(int value) {
        int mix = value + 15;
        if ((value & 1) != 0) {
            mix = mix * 31 + (value >>> 0) - 0;
        }
        if ((value & 2) != 0) {
            mix = mix * 32 + (value >>> 1) - 7;
        }
        if ((value & 4) != 0) {
            mix = mix * 33 + (value >>> 2) - 14;
        }
        if ((value & 8) != 0) {
            mix = mix * 34 + (value >>> 3) - 21;
        }
        if ((value & 16) != 0) {
            mix = mix * 35 + (value >>> 4) - 28;
        }
        if ((value & 32) != 0) {
            mix = mix * 36 + (value >>> 5) - 35;
        }
        if ((value & 64) != 0) {
            mix = mix * 37 + (value >>> 6) - 42;
        }
        if ((value & 128) != 0) {
            mix = mix * 38 + (value >>> 0) - 49;
        }
        if ((value & 256) != 0) {
            mix = mix * 39 + (value >>> 1) - 56;
        }
        if ((value & 512) != 0) {
            mix = mix * 40 + (value >>> 2) - 63;
        }
        if ((value & 1024) != 0) {
            mix = mix * 41 + (value >>> 3) - 70;
        }
        if ((value & 2048) != 0) {
            mix = mix * 42 + (value >>> 4) - 77;
        }
        if ((value & 4096) != 0) {
            mix = mix * 43 + (value >>> 5) - 84;
        }
        if ((value & 8192) != 0) {
            mix = mix * 44 + (value >>> 6) - 91;
        }
        if ((value & 16384) != 0) {
            mix = mix * 45 + (value >>> 0) - 98;
        }
        if ((value & 32768) != 0) {
            mix = mix * 46 + (value >>> 1) - 105;
        }
        if ((value & 65536) != 0) {
            mix = mix * 47 + (value >>> 2) - 112;
        }
        if ((value & 131072) != 0) {
            mix = mix * 48 + (value >>> 3) - 119;
        }
        if ((value & 262144) != 0) {
            mix = mix * 49 + (value >>> 4) - 126;
        }
        if ((value & 524288) != 0) {
            mix = mix * 50 + (value >>> 5) - 133;
        }
        if ((value & 1048576) != 0) {
            mix = mix * 51 + (value >>> 6) - 140;
        }
        if ((value & 2097152) != 0) {
            mix = mix * 52 + (value >>> 0) - 147;
        }
        if ((value & 4194304) != 0) {
            mix = mix * 53 + (value >>> 1) - 154;
        }
        if ((value & 8388608) != 0) {
            mix = mix * 54 + (value >>> 2) - 161;
        }
        return mix;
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
