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

class PartialPackagePrivate {
    static int counter = 100;

    final int value;

    PartialPackagePrivate(int value) {
        this.value = value;
    }

    static int bump(int value) {
        return value + counter;
    }

    int triple() {
        return value * 3;
    }
}
