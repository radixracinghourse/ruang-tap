package top.niunaijun.blackbox.fake.hook;

import android.app.AppOpsManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * "Allowed", in the form the called app-ops method declares: a plain int up to
 * Android 11, a SyncNotedAppOp object from Android 12 on.
 */
public final class AppOpResult {
    private AppOpResult() { }

    public static Object allowed(Method method, Object[] args) {
        Class<?> type = method.getReturnType();
        if (!"android.app.SyncNotedAppOp".equals(type.getName())) return AppOpsManager.MODE_ALLOWED;
        int op = 0;
        if (args != null) {
            for (Object a : args) {
                if (a instanceof Integer) { op = (Integer) a; break; }
            }
        }
        Object result = create(type, op);
        if (result == null) throw new IllegalStateException("cannot create " + type.getName());
        return result;
    }

    static Object create(Class<?> type, int op) {
        try { // (int opMode, int opCode, String attributionTag, String packageName)
            Constructor<?> c = type.getDeclaredConstructor(int.class, int.class, String.class, String.class);
            c.setAccessible(true);
            return c.newInstance(AppOpsManager.MODE_ALLOWED, op, null, "android");
        } catch (Throwable ignored) {
            // older form below
        }
        try { // (int opCode, String attributionTag), which starts out as "ignored"
            Constructor<?> c = type.getDeclaredConstructor(int.class, String.class);
            c.setAccessible(true);
            Object result = c.newInstance(op, null);
            Field mode = type.getDeclaredField("mOpMode");
            mode.setAccessible(true);
            mode.setInt(result, AppOpsManager.MODE_ALLOWED);
            return result;
        } catch (Throwable t) {
            return null;
        }
    }
}
