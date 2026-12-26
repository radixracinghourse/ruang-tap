package top.niunaijun.blackboxa.autotap;

import android.os.Looper;
import android.util.Log;

/**
 * One failing background task inside Play services or the Play Store should not
 * take the whole process down, because every other app in here depends on it.
 * Other apps keep their own crash behaviour.
 */
public final class GoogleGuard {
    private GoogleGuard() { }

    public static void install(String packageName) {
        if (!"com.google.android.gms".equals(packageName) && !"com.google.android.gsf".equals(packageName)
                && !"com.android.vending".equals(packageName)) return;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                if (t != Looper.getMainLooper().getThread() && !(e instanceof OutOfMemoryError)) {
                    Log.w("GoogleGuard", "background task failed in " + t.getName() + ": " + e);
                    return;
                }
                if (previous != null) previous.uncaughtException(t, e);
            }
        });
    }
}
