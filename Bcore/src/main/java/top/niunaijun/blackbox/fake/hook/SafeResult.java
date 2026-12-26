package top.niunaijun.blackbox.fake.hook;

import java.lang.reflect.Method;

/**
 * A java.lang.reflect.Proxy crashes the caller when a hook answers with null
 * for a primitive, or with a value of the wrong type. This turns such an
 * answer into the neutral value of the declared type.
 */
public final class SafeResult {
    private SafeResult() { }

    public static Object of(Method method, Object result) {
        Class<?> type = method.getReturnType();
        if (type == void.class) return null;
        if (!type.isPrimitive()) return type.isInstance(result) ? result : null;
        if (type == boolean.class) return result instanceof Boolean ? result : (Object) Boolean.FALSE;
        if (type == char.class) return result instanceof Character ? result : (Object) Character.valueOf((char) 0);
        if (type == int.class && result instanceof Integer) return result;
        if (type == long.class && result instanceof Long) return result;
        if (type == float.class && result instanceof Float) return result;
        if (type == double.class && result instanceof Double) return result;
        if (type == short.class && result instanceof Short) return result;
        if (type == byte.class && result instanceof Byte) return result;
        Number n = result instanceof Number ? (Number) result : (Number) Integer.valueOf(0);
        if (type == int.class) return n.intValue();
        if (type == long.class) return n.longValue();
        if (type == float.class) return n.floatValue();
        if (type == double.class) return n.doubleValue();
        if (type == short.class) return n.shortValue();
        return n.byteValue();
    }
}
