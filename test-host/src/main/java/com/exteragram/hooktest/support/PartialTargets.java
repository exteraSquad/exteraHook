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

import com.exteragram.hooktest.support.other.PartialOtherBase;

import java.lang.reflect.Method;

public class PartialTargets extends PartialOtherBase {
    private static int staticSecret = 3;

    private int secret = 7;
    private int lateSecret = 40;
    int packageField = 5;

    public static Method method(String name, Class<?>... parameterTypes) {
        try {
            return PartialTargets.class.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static int twice(int value) {
        return value * 2;
    }

    public String label(String value) {
        return "<" + value + ">";
    }

    private int hidden(int value) {
        return value + secret;
    }

    private int lateHidden(int value) {
        return value - lateSecret;
    }

    public static long widen(long left, double right) {
        return left + (long) right;
    }

    public static int failing(int value) {
        throw new IllegalStateException("original:" + value);
    }

    @Override
    public String describe(String value) {
        return "override:" + value;
    }

    public volatile int counter = 3;
    public static volatile long total = 10L;

    public int readsField(int add) {
        return counter + add + counter;
    }

    public void writesField(int value) {
        counter = value * 2;
    }

    public static long staticWide(long add) {
        total = total + add;
        return total;
    }

    public String greet(int mode) {
        String prefix = "hello";
        if (mode > 0) {
            return prefix + mode;
        }
        return prefix;
    }

    public long pick(boolean first) {
        if (first) {
            return 1L;
        }
        return counter + 1L;
    }

    public static boolean above(int value) {
        return value > 3;
    }

    public static int marker() {
        return 0x5EC0DE01;
    }

    public boolean callsProtected(java.lang.reflect.Member member) {
        return de.robv.android.xposed.XposedBridge.isHooked(member);
    }

    public int callsStatic(int value) {
        return twice(value) + 1;
    }

    public String callsVirtual(String value) {
        return label(value) + "!";
    }

    public int callsPrivate(int value) {
        return hidden(value) * 10;
    }

    public int repeated(int value) {
        return twice(value) + twice(value + 1) * 100 + twice(value + 2) * 10000;
    }

    public String guarded(int value) {
        StringBuilder trace = new StringBuilder();
        try {
            String result = "ok:" + failing(value);
            trace.append(result);
        } catch (IllegalStateException e) {
            trace.append("caught:").append(e.getMessage());
        } finally {
            trace.append("|finally");
        }
        return trace.toString();
    }

    public int privateState(int value) {
        secret += value;
        staticSecret++;
        return twice(secret) + staticSecret + hidden(1);
    }

    public double wide(long first, double second, int third, long fourth) {
        long widened = widen(first, second);
        return widened * 2 + third + fourth + second;
    }

    public long callerLoop(long seed, String tag, double scale) {
        long total = 0;
        for (int i = 0; i < 3; i++) {
            total += widen(seed + i, scale) + tag.length();
        }
        return total + (long) scale + tag.length() + seed;
    }

    public int packageAccess(int value) {
        PartialPackagePrivate holder = new PartialPackagePrivate(value);
        PartialPackagePrivate.counter++;
        return twice(PartialPackagePrivate.bump(value)) + holder.triple() + holder.value + packageField;
    }

    public int protectedAccess(int value) {
        inherited += 1;
        return twice(shielded(value)) + inherited;
    }

    public int lateAccess(int value) {
        if (value < 0) {
            lateSecret += 2;
            return lateHidden(value) + twice(value);
        }
        return twice(value);
    }

    public int latePackageAccess(int value) {
        if (value < 0) {
            return new PartialPackagePrivate(value).triple() + twice(value);
        }
        return twice(value);
    }

    public String superCall(String value) {
        return super.describe(value) + "/" + twice(1);
    }

    public static int hot(int value) {
        return twice(value) + 1;
    }

    public static int coldSite(int value) {
        if (value < 0) {
            return twice(value);
        }
        return value + 1;
    }

    public static long coldSiteLoop(int count) {
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += coldSite(i);
        }
        return sum;
    }

    public static long hotLoop(int count) {
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += hot(i);
        }
        return sum;
    }

    public int hotPrivate(int value) {
        return twice(value) + hidden(value);
    }

    public int resetState() {
        secret = 7;
        lateSecret = 40;
        staticSecret = 3;
        inherited = 11;
        PartialPackagePrivate.counter = 100;
        return secret;
    }
}
