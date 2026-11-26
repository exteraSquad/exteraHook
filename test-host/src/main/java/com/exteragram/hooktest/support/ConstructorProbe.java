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

public class ConstructorProbe {
    private boolean initialized;
    private Object reference;
    private int primitive;
    private Integer boxed;
    protected String text;

    public ConstructorProbe() {
        initialized = true;
    }

    public ConstructorProbe(Object reference, int primitive, Integer boxed, String text) {
        this.reference = reference;
        this.primitive = primitive;
        this.boxed = boxed;
        this.text = text;
    }

    public ConstructorProbe(Object... ignored) {
    }

    public boolean isInitialized() {
        return initialized;
    }

    public Object getReference() {
        return reference;
    }

    public int getPrimitive() {
        return primitive;
    }

    public Integer getBoxed() {
        return boxed;
    }

    public String getText() {
        return text;
    }

    public static class Child extends ConstructorProbe {
        public Child() {
            super();
            text = "child";
        }
    }
}
