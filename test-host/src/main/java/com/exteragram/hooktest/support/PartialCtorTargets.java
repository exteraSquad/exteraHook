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

public class PartialCtorTargets {
    public volatile int builds;

    public static Method method(String name, Class<?>... parameterTypes) {
        try {
            return PartialCtorTargets.class.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static int twice(int value) {
        return value * 2;
    }

    public static String wrap(String value) {
        return "<" + value + ">";
    }

    public String builds(String value) {
        builds++;
        Box box = new Box(value, twice(3));
        return box.describe();
    }

    public static String buildsStatic(String value, boolean flag) {
        Box box = new Box(flag ? wrap(value) : value, flag ? 1 : twice(2));
        return box.describe();
    }

    public String buildsHidden(long first, double second) {
        Hidden hidden = new Hidden(first, second, "h");
        Hidden other = new Hidden(first + 1, second, "o");
        return hidden.text + "/" + other.text;
    }

    public static class Box {
        public final String text;
        public final int count;

        public Box(String text, int count) {
            this.text = text;
            this.count = count;
        }

        public String describe() {
            return text + ":" + count;
        }
    }

    static class Hidden {
        final String text;

        Hidden(long first, double second, String label) {
            this.text = label + (first + (long) second);
        }
    }

    public static class MadeBase {
        protected final String base;

        MadeBase(String base) {
            this.base = "base:" + base;
        }
    }

    public static final class Made extends MadeBase {
        private final String text;
        private final int number;
        public volatile long extra;

        public Made(String text, int number) {
            super(wrap(text));
            this.text = text;
            this.number = twice(number);
            this.extra = number > 0 ? 1L : 2L;
        }

        public Made(String text) {
            this(text + "!", 7);
        }

        public String show() {
            return base + "|" + text + "|" + number + "|" + extra;
        }
    }
}
