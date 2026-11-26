/*
 * Originally written by rovo89 as part of the original Xposed
 * Copyright 2013 rovo89, Tungstwenty
 * Licensed under the Apache License, Version 2.0, see http://www.apache.org/licenses/LICENSE-2.0
 *
 * Modified by exteraHook.
 * Copyright (c) exteraHook, 2026
 *
 * The modifications are licensed under the GNU LGPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package de.robv.android.xposed.callbacks;

/**
 * Interface for objects that can be used to remove callbacks.
 *
 * @param <T> The class of the callback.
 */
public interface IXUnhook<T> {
    /**
     * Returns the callback that has been registered.
     */
    T getCallback();

    /**
     * Removes the callback.
     */
    void unhook();
}
