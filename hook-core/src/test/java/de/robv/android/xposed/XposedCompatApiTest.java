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

package de.robv.android.xposed;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class XposedCompatApiTest {
    private static final Path SNAPSHOT = Paths.get("api", "xposed-compat.api");

    private static final String[] CLASSES = {
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XC_MethodHook",
            "de.robv.android.xposed.XC_MethodHook$MethodHookParam",
            "de.robv.android.xposed.XC_MethodHook$Unhook",
            "de.robv.android.xposed.XC_MethodReplacement",
            "de.robv.android.xposed.callbacks.XCallback",
            "de.robv.android.xposed.callbacks.XCallback$Param",
            "de.robv.android.xposed.callbacks.IXUnhook",
    };

    @Test
    public void publicApiMatchesSnapshot() throws Exception {
        String actual = dump();
        if (Boolean.getBoolean("compatApi.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.write(SNAPSHOT, actual.getBytes(StandardCharsets.UTF_8));
            return;
        }
        assertEquals(
                "Xposed compat API changed; rerun with -PupdateApiSnapshot only if the change is intended",
                readSnapshot(),
                actual
        );
    }

    private static String readSnapshot() throws IOException {
        return new String(Files.readAllBytes(SNAPSHOT), StandardCharsets.UTF_8);
    }

    private static String dump() throws Exception {
        StringBuilder out = new StringBuilder();
        for (String name : CLASSES) {
            Class<?> clazz = Class.forName(name);
            out.append(describeClass(clazz)).append('\n');
            for (String member : members(clazz)) {
                out.append("    ").append(member).append('\n');
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static String describeClass(Class<?> clazz) {
        StringBuilder line = new StringBuilder();
        line.append(modifiers(clazz.getModifiers() & ~Modifier.INTERFACE));
        line.append(clazz.isInterface() ? "interface " : "class ");
        line.append(clazz.getName()).append(typeParameters(clazz.getTypeParameters()));
        if (clazz.getSuperclass() != null && clazz.getSuperclass() != Object.class) {
            line.append(" extends ").append(clazz.getSuperclass().getName());
        }
        Type[] interfaces = clazz.getGenericInterfaces();
        if (interfaces.length > 0) {
            line.append(clazz.isInterface() ? " extends " : " implements ");
            line.append(Arrays.stream(interfaces).map(Type::getTypeName).collect(Collectors.joining(", ")));
        }
        return line.toString();
    }

    private static List<String> members(Class<?> clazz) throws IllegalAccessException {
        List<String> result = new ArrayList<>();
        for (Field field : clazz.getDeclaredFields()) {
            if (!isVisible(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            StringBuilder line = new StringBuilder("field ")
                    .append(modifiers(field.getModifiers()))
                    .append(field.getGenericType().getTypeName()).append(' ')
                    .append(field.getName());
            int mods = field.getModifiers();
            if (Modifier.isStatic(mods) && Modifier.isFinal(mods)
                    && (field.getType().isPrimitive() || field.getType() == String.class)) {
                field.setAccessible(true);
                line.append(" = ").append(field.get(null));
            }
            result.add(line.toString());
        }
        for (Constructor<?> constructor : clazz.getDeclaredConstructors()) {
            if (!isVisible(constructor.getModifiers()) || constructor.isSynthetic()) {
                continue;
            }
            result.add("ctor " + modifiers(constructor.getModifiers())
                    + "(" + typeList(constructor.getGenericParameterTypes()) + ")"
                    + throwsClause(constructor.getGenericExceptionTypes()));
        }
        for (Method method : clazz.getDeclaredMethods()) {
            if (!isVisible(method.getModifiers()) || method.isSynthetic() || method.isBridge()) {
                continue;
            }
            result.add("method " + modifiers(method.getModifiers())
                    + prefixTypeParameters(method.getTypeParameters())
                    + method.getGenericReturnType().getTypeName() + " "
                    + method.getName()
                    + "(" + typeList(method.getGenericParameterTypes()) + ")"
                    + throwsClause(method.getGenericExceptionTypes()));
        }
        result.sort(null);
        return result;
    }

    private static boolean isVisible(int modifiers) {
        return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers);
    }

    private static String modifiers(int modifiers) {
        int relevant = modifiers & (Modifier.PUBLIC | Modifier.PROTECTED | Modifier.STATIC
                | Modifier.FINAL | Modifier.ABSTRACT | Modifier.INTERFACE);
        String text = Modifier.toString(relevant);
        return text.isEmpty() ? "" : text + " ";
    }

    private static String typeList(Type[] types) {
        return Arrays.stream(types).map(Type::getTypeName).collect(Collectors.joining(", "));
    }

    private static String typeParameters(TypeVariable<?>[] variables) {
        if (variables.length == 0) {
            return "";
        }
        return Arrays.stream(variables)
                .map(variable -> {
                    Type[] bounds = variable.getBounds();
                    boolean plain = bounds.length == 1 && bounds[0] == Object.class;
                    return plain ? variable.getName() : variable.getName() + " extends " + typeList(bounds);
                })
                .collect(Collectors.joining(", ", "<", ">"));
    }

    private static String prefixTypeParameters(TypeVariable<?>[] variables) {
        String text = typeParameters(variables);
        return text.isEmpty() ? "" : text + " ";
    }

    private static String throwsClause(Type[] types) {
        return types.length == 0 ? "" : " throws " + typeList(types);
    }
}
