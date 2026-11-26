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

#include "services/constructor_invoker.h"

#include <array>
#include <mutex>
#include <vector>

#include "common/jni_util.h"

namespace exterahook::services {
namespace {

enum class Primitive {
    kInt,
    kLong,
    kShort,
    kChar,
    kBoolean,
    kByte,
    kFloat,
    kDouble,
};

struct PrimitiveSpec {
    Primitive kind;
    const char *box_class;
    const char *unbox_method;
    const char *unbox_signature;
    const char *null_message;
    const char *type_message;
};

constexpr std::array<PrimitiveSpec, 8> kPrimitives{{
        {Primitive::kInt, "java/lang/Integer", "intValue", "()I",
                "Tried to unbox a null argument; expected Integer", "Tried to unbox arg of wrong type; expected Integer"},
        {Primitive::kLong, "java/lang/Long", "longValue", "()J",
                "Tried to unbox a null argument; expected Long", "Tried to unbox arg of wrong type; expected Long"},
        {Primitive::kShort, "java/lang/Short", "shortValue", "()S",
                "Tried to unbox a null argument; expected Short", "Tried to unbox arg of wrong type; expected Short"},
        {Primitive::kChar, "java/lang/Character", "charValue", "()C",
                "Tried to unbox a null argument; expected Character", "Tried to unbox arg of wrong type; expected Character"},
        {Primitive::kBoolean, "java/lang/Boolean", "booleanValue", "()Z",
                "Tried to unbox a null argument; expected Boolean", "Tried to unbox arg of wrong type; expected Boolean"},
        {Primitive::kByte, "java/lang/Byte", "byteValue", "()B",
                "Tried to unbox a null argument; expected Byte", "Tried to unbox arg of wrong type; expected Byte"},
        {Primitive::kFloat, "java/lang/Float", "floatValue", "()F",
                "Tried to unbox a null argument; expected Float", "Tried to unbox arg of wrong type; expected Float"},
        {Primitive::kDouble, "java/lang/Double", "doubleValue", "()D",
                "Tried to unbox a null argument; expected Double", "Tried to unbox arg of wrong type; expected Double"},
}};

struct PrimitiveBinding {
    jni::GlobalRef<jclass> primitive;
    jni::GlobalRef<jclass> box;
    jmethodID unbox = nullptr;
};

struct InvokerCache {
    std::array<PrimitiveBinding, kPrimitives.size()> primitives;
    jmethodID get_parameter_types = nullptr;
    bool loaded = false;
};

std::mutex cache_mutex;
InvokerCache cache;

bool LoadPrimitive(JNIEnv *env, const PrimitiveSpec &spec, PrimitiveBinding &binding) {
    jni::LocalRef<jclass> box(env, env->FindClass(spec.box_class));
    if (!box) {
        return false;
    }
    jfieldID type_field = env->GetStaticFieldID(box.get(), "TYPE", "Ljava/lang/Class;");
    if (type_field == nullptr) {
        return false;
    }
    jni::LocalRef<jclass> primitive(env, static_cast<jclass>(env->GetStaticObjectField(box.get(), type_field)));
    jmethodID unbox = env->GetMethodID(box.get(), spec.unbox_method, spec.unbox_signature);
    if (!primitive || unbox == nullptr) {
        return false;
    }
    binding.box = jni::GlobalRef<jclass>(env, box.get());
    binding.primitive = jni::GlobalRef<jclass>(env, primitive.get());
    binding.unbox = unbox;
    return true;
}

void Reset(JNIEnv *env) {
    for (auto &binding : cache.primitives) {
        binding.box.Reset(env);
        binding.primitive.Reset(env);
        binding.unbox = nullptr;
    }
    cache.get_parameter_types = nullptr;
    cache.loaded = false;
}

bool Unbox(JNIEnv *env, const PrimitiveSpec &spec, const PrimitiveBinding &binding, jobject arg, jvalue &out) {
    switch (spec.kind) {
        case Primitive::kInt: out.i = env->CallIntMethod(arg, binding.unbox); break;
        case Primitive::kLong: out.j = env->CallLongMethod(arg, binding.unbox); break;
        case Primitive::kShort: out.s = env->CallShortMethod(arg, binding.unbox); break;
        case Primitive::kChar: out.c = env->CallCharMethod(arg, binding.unbox); break;
        case Primitive::kBoolean: out.z = env->CallBooleanMethod(arg, binding.unbox); break;
        case Primitive::kByte: out.b = env->CallByteMethod(arg, binding.unbox); break;
        case Primitive::kFloat: out.f = env->CallFloatMethod(arg, binding.unbox); break;
        case Primitive::kDouble: out.d = env->CallDoubleMethod(arg, binding.unbox); break;
    }
    return !env->ExceptionCheck();
}

bool ConvertArgument(JNIEnv *env, jclass parameter, jobject arg, jvalue &out) {
    jni::LocalRef<jclass> arg_type(env, arg == nullptr ? nullptr : env->GetObjectClass(arg));
    for (std::size_t i = 0; i < kPrimitives.size(); ++i) {
        const auto &binding = cache.primitives[i];
        if (!env->IsSameObject(parameter, binding.primitive.get())) {
            continue;
        }
        const auto &spec = kPrimitives[i];
        if (arg == nullptr) {
            jni::ThrowIllegalArgument(env, spec.null_message);
            return false;
        }
        if (!env->IsSameObject(arg_type.get(), binding.box.get())) {
            jni::ThrowIllegalArgument(env, spec.type_message);
            return false;
        }
        return Unbox(env, spec, binding, arg, out);
    }
    if (arg != nullptr && !env->IsAssignableFrom(arg_type.get(), parameter)) {
        jni::ThrowIllegalArgument(env, "Tried to invoke function with arg of incompatible type");
        return false;
    }
    out.l = arg;
    return true;
}

}

bool LoadConstructorInvoker(JNIEnv *env) {
    std::lock_guard<std::mutex> lock(cache_mutex);
    if (cache.loaded) {
        return true;
    }
    for (std::size_t i = 0; i < kPrimitives.size(); ++i) {
        if (!LoadPrimitive(env, kPrimitives[i], cache.primitives[i])) {
            Reset(env);
            return false;
        }
    }
    jni::LocalRef<jclass> constructor_type(env, env->FindClass("java/lang/reflect/Constructor"));
    if (!constructor_type) {
        Reset(env);
        return false;
    }
    cache.get_parameter_types = env->GetMethodID(constructor_type.get(), "getParameterTypes", "()[Ljava/lang/Class;");
    if (cache.get_parameter_types == nullptr) {
        Reset(env);
        return false;
    }
    cache.loaded = true;
    return true;
}

void UnloadConstructorInvoker(JNIEnv *env) {
    std::lock_guard<std::mutex> lock(cache_mutex);
    Reset(env);
}

bool InvokeConstructor(JNIEnv *env, jobject instance, jobject constructor, jobjectArray args) {
    jmethodID constructor_id = env->FromReflectedMethod(constructor);
    if (constructor_id == nullptr) {
        return false;
    }
    jni::LocalRef<jobjectArray> parameters(
            env, static_cast<jobjectArray>(env->CallObjectMethod(constructor, cache.get_parameter_types)));
    if (env->ExceptionCheck()) {
        return false;
    }
    const jsize parameter_count = env->GetArrayLength(parameters.get());
    const jsize arg_count = args == nullptr ? 0 : env->GetArrayLength(args);
    if (arg_count != parameter_count) {
        jni::ThrowIllegalArgument(env, "Tried to invoke method with wrong number of arguments");
        return false;
    }

    std::vector<jvalue> values(static_cast<std::size_t>(arg_count));
    std::vector<jni::LocalRef<jobject>> held;
    held.reserve(values.size());
    for (jsize i = 0; i < arg_count; ++i) {
        jni::LocalRef<jclass> parameter(env, static_cast<jclass>(env->GetObjectArrayElement(parameters.get(), i)));
        held.emplace_back(env, env->GetObjectArrayElement(args, i));
        if (env->ExceptionCheck() || !ConvertArgument(env, parameter.get(), held.back().get(), values[i])) {
            return false;
        }
    }

    env->CallVoidMethodA(instance, constructor_id, values.data());
    return !env->ExceptionCheck();
}

}
