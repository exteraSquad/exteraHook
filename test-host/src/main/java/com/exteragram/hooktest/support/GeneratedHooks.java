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

import android.content.Context;

import com.android.dx.Code;
import com.android.dx.DexMaker;
import com.android.dx.MethodId;
import com.android.dx.TypeId;

import java.io.File;
import java.lang.reflect.Modifier;

import de.robv.android.xposed.XC_MethodHook;

public final class GeneratedHooks {
    private GeneratedHooks() {
    }

    public static void onBefore(XC_MethodHook.MethodHookParam param) {
        param.setResult("generated:" + param.args[0]);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static XC_MethodHook createBeforeHook(Context context) throws Exception {
        TypeId<XC_MethodHook> superType = TypeId.get(XC_MethodHook.class);
        TypeId generated = TypeId.get("Lcom/exteragram/hooktest/generated/GeneratedBeforeHook;");
        TypeId<XC_MethodHook.MethodHookParam> paramType = TypeId.get(XC_MethodHook.MethodHookParam.class);
        TypeId<GeneratedHooks> callbacks = TypeId.get(GeneratedHooks.class);

        DexMaker dexMaker = new DexMaker();
        dexMaker.declare(generated, "GeneratedBeforeHook.generated", Modifier.PUBLIC, superType);

        MethodId constructor = generated.getConstructor();
        Code ctor = dexMaker.declare(constructor, Modifier.PUBLIC);
        ctor.invokeDirect(superType.getConstructor(), null, ctor.getThis(generated));
        ctor.returnVoid();

        MethodId before = generated.getMethod(TypeId.VOID, "beforeHookedMethod", paramType);
        Code code = dexMaker.declare(before, Modifier.PUBLIC);
        MethodId<GeneratedHooks, Void> onBefore = callbacks.getMethod(TypeId.VOID, "onBefore", paramType);
        code.invokeStatic(onBefore, null, code.getParameter(0, paramType));
        code.returnVoid();

        ClassLoader loader = dexMaker.generateAndLoad(GeneratedHooks.class.getClassLoader(), cacheDir(context));
        Class<?> hookClass = loader.loadClass("com.exteragram.hooktest.generated.GeneratedBeforeHook");
        return (XC_MethodHook) hookClass.getDeclaredConstructor().newInstance();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object instantiateSubclass(Context context, Class<?> superclass) throws Exception {
        TypeId superType = TypeId.get(superclass);
        String name = "com.exteragram.hooktest.generated.Sub" + superclass.getSimpleName();
        TypeId generated = TypeId.get("L" + name.replace('.', '/') + ";");

        DexMaker dexMaker = new DexMaker();
        dexMaker.declare(generated, "Sub" + superclass.getSimpleName() + ".generated", Modifier.PUBLIC, superType);
        Code ctor = dexMaker.declare(generated.getConstructor(), Modifier.PUBLIC);
        ctor.invokeDirect(superType.getConstructor(), null, ctor.getThis(generated));
        ctor.returnVoid();

        ClassLoader loader = dexMaker.generateAndLoad(superclass.getClassLoader(), cacheDir(context));
        return loader.loadClass(name).getDeclaredConstructor().newInstance();
    }

    private static File cacheDir(Context context) {
        File cacheDir = new File(context.getCodeCacheDir(), "generated-hooks");
        if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) {
            throw new IllegalStateException("cannot create " + cacheDir);
        }
        return cacheDir;
    }
}
