/*
 * Originally written by rovo89 as part of the original Xposed
 * Copyright 2013 rovo89, Tungstwenty
 * Licensed under the Apache License, Version 2.0, see http://www.apache.org/licenses/LICENSE-2.0
 *
 * Rewritten by exteraHook as a compatibility layer over com.exteragram.hook.
 * Copyright (c) exteraHook, 2026
 *
 * The modifications are licensed under the GNU LGPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package de.robv.android.xposed;

import com.exteragram.hook.ExteraHook;
import com.exteragram.hook.HookException;
import com.exteragram.hook.HookHandle;
import com.exteragram.hook.runtime.Runtimes;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class XposedBridge {
    private static final Object[] EMPTY_ARRAY = new Object[0];

    private static final Object lock = new Object();
    private static final Map<Member, Map<XC_MethodHook, HookHandle>> hooks = new HashMap<>();

    public static boolean disableProfileSaver() {
        return ExteraHook.getRuntime().disableProfileSaver();
    }

    public static boolean disableHiddenApiRestrictions() {
        return ExteraHook.getRuntime().disableHiddenApiRestrictions();
    }

    /**
     * Tells whether a method or constructor currently has at least one hook installed.
     *
     * @param method A method or constructor, or {@code null}.
     * @return {@code true} if a hook is installed on it.
     */
    public static boolean isHooked(Member method) {
        return method != null && ExteraHook.isHooked(method);
    }

    /**
     * Lets other classes extend {@code clazz}: clears its {@code final} flag and turns its
     * private constructors into protected ones.
     *
     * @param clazz The class to open for subclassing.
     * @return {@code true} on success.
     */
    public static boolean makeClassInheritable(Class<?> clazz) {
        if (clazz == null) throw new NullPointerException("clazz");
        return ExteraHook.getRuntime().makeClassInheritable(clazz);
    }

    /**
     * Drops the compiled code of a method so that it runs in the interpreter. Use it on callers that
     * inlined a hooked method and therefore skip the hook.
     *
     * @param method The method or constructor to run interpreted.
     * @return {@code true} on success.
     */
    public static boolean deoptimizeMethod(Member method) {
        requireHookable(method);
        return ExteraHook.deoptimize(method);
    }

    /**
     * Hook any method (or constructor) with the specified callback.
     *
     * @param method   The method to be hooked.
     * @param callback The callback to be executed when the hooked method is called.
     * @return An object that can be used to remove the hook.
     */
    public static XC_MethodHook.Unhook hookMethod(Member method, XC_MethodHook callback) {
        requireHookable(method);
        if (callback == null) throw new NullPointerException("callback");

        synchronized (lock) {
            var callbacks = hooks.get(method);
            if (callbacks == null || !callbacks.containsKey(callback)) {
                HookHandle handle;
                try {
                    handle = ExteraHook.hook(method)
                            .priority(callback.priority)
                            .intercept(new XposedInterceptor(callback, method));
                } catch (HookException e) {
                    throw new IllegalStateException("Failed to hook method", e);
                }
                if (callbacks == null) {
                    callbacks = new HashMap<>();
                    hooks.put(method, callbacks);
                }
                callbacks.put(callback, handle);
            }
        }
        return callback.new Unhook(method);
    }

    /**
     * Hooks all methods with a certain name that were declared in the specified class. Inherited
     * methods and constructors are not considered. For constructors, use
     * {@link #hookAllConstructors} instead.
     *
     * @param hookClass  The class to check for declared methods.
     * @param methodName The name of the method(s) to hook.
     * @param callback   The callback to be executed when the hooked methods are called.
     * @return A set containing one object for each found method which can be used to unhook it.
     */
    @SuppressWarnings("UnusedReturnValue")
    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> unhooks = new HashSet<>();
        try {
            for (Member method : hookClass.getDeclaredMethods())
                if (method.getName().equals(methodName))
                    unhooks.add(hookMethod(method, callback));
            return unhooks;
        } catch (RuntimeException | Error failure) {
            rollbackHooks(unhooks, failure);
            throw failure;
        }
    }

    /**
     * Hook all constructors of the specified class.
     *
     * @param hookClass The class to check for constructors.
     * @param callback  The callback to be executed when the hooked constructors are called.
     * @return A set containing one object for each found constructor which can be used to unhook it.
     */
    @SuppressWarnings("UnusedReturnValue")
    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> unhooks = new HashSet<>();
        try {
            for (Member constructor : hookClass.getDeclaredConstructors())
                unhooks.add(hookMethod(constructor, callback));
            return unhooks;
        } catch (RuntimeException | Error failure) {
            rollbackHooks(unhooks, failure);
            throw failure;
        }
    }

    private static void rollbackHooks(Set<XC_MethodHook.Unhook> unhooks, Throwable failure) {
        for (XC_MethodHook.Unhook unhook : unhooks) {
            try {
                unhook.unhook();
            } catch (Throwable rollbackFailure) {
                if (rollbackFailure != failure)
                    failure.addSuppressed(rollbackFailure);
            }
        }
    }

    /**
     * Removes the callback for a hooked method/constructor.
     *
     * @param method   The method for which the callback should be removed.
     * @param callback The reference to the callback as specified in {@link #hookMethod}.
     * @deprecated Use {@link XC_MethodHook.Unhook#unhook} instead. An instance of the {@code Unhook}
     * class is returned when you hook the method.
     */
    @Deprecated
    public static void unhookMethod(Member method, XC_MethodHook callback) {
        HookHandle handle;
        synchronized (lock) {
            var callbacks = hooks.get(method);
            if (callbacks == null) {
                return;
            }
            handle = callbacks.remove(callback);
            if (callbacks.isEmpty()) {
                hooks.remove(method);
            }
            if (handle != null) {
                handle.unhook();
            }
        }
    }

    /**
     * Basically the same as {@link Method#invoke}, but calls the original method
     * as it was before the interception by Xposed. Also, access permissions are not checked.
     *
     * @param method     The method to be called.
     * @param thisObject For non-static calls, the "this" pointer, otherwise {@code null}.
     * @param args       Arguments for the method call as Object[] array.
     * @return The result returned from the invoked method.
     * @throws NullPointerException      if {@code receiver == null} for a non-static method
     * @throws IllegalAccessException    if this method is not accessible (see {@link java.lang.reflect.AccessibleObject})
     * @throws IllegalArgumentException  if the number of arguments doesn't match the number of parameters, the receiver
     *                                   is incompatible with the declaring class, or an argument could not be unboxed
     *                                   or converted by a widening conversion to the corresponding parameter type
     * @throws InvocationTargetException if an exception was thrown by the invoked method
     */
    public static Object invokeOriginalMethod(Member method, Object thisObject, Object[] args)
            throws NullPointerException, IllegalAccessException, IllegalArgumentException, InvocationTargetException {
        if (args == null)
            args = EMPTY_ARRAY;
        if (!ExteraHook.isHooked(method))
            requireHookable(method);
        try {
            return Runtimes.getEngine().invokeOriginal(method, thisObject, args, false);
        } catch (NullPointerException | IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
            throw e;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new InvocationTargetException(t);
        }
    }

    /**
     * Creates an instance of {@code clazz} without running any of its constructors. All fields keep
     * their default values.
     *
     * @param clazz The class to instantiate.
     * @return The new, uninitialized instance.
     */
    public static <T> T allocateInstance(Class<T> clazz) {
        if (clazz == null) throw new NullPointerException("clazz");
        return ExteraHook.getRuntime().allocateInstance(clazz);
    }

    /**
     * Runs a constructor on an object that already exists, for example one made by
     * {@link #allocateInstance}.
     *
     * @param instance    The object to initialize.
     * @param constructor A constructor of the object's class or of one of its superclasses.
     * @param args        The constructor arguments, or {@code null} for none.
     * @return {@code true} on success.
     */
    public static <S, T extends S> boolean invokeConstructor(T instance, Constructor<S> constructor, Object... args) {
        if (instance == null) throw new NullPointerException("instance");
        if (constructor == null) throw new NullPointerException("constructor");
        if (constructor.isVarArgs())
            throw new IllegalArgumentException("Varargs constructors are not supported: " + constructor);
        return ExteraHook.getRuntime().invokeConstructor(instance, constructor, args == null ? EMPTY_ARRAY : args);
    }

    private static void requireHookable(Member method) {
        if (method == null)
            throw new NullPointerException("method");
        if (!(method instanceof Method) && !(method instanceof Constructor<?>))
            throw new IllegalArgumentException("Only methods and constructors can be hooked: " + method);
        if (Modifier.isAbstract(method.getModifiers()))
            throw new IllegalArgumentException("Cannot hook abstract methods: " + method);
    }

    static void log(Throwable t) {
        Runtimes.log("Uncaught exception in an Xposed callback", t);
    }
}
