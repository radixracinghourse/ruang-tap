package top.niunaijun.blackbox.fake.service;

import android.app.job.JobInfo;
import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.app.job.BRIJobSchedulerStub;
import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackbox.utils.UIDSpoofingHelper;


public class IJobServiceProxy extends BinderInvocationStub {
    public static final String TAG = "JobServiceStub";

    public IJobServiceProxy() {
        super(BRServiceManager.get().getService(Context.JOB_SCHEDULER_SERVICE));
    }

    @Override
    protected Object getWho() {
        IBinder jobScheduler = BRServiceManager.get().getService("jobscheduler");
        return BRIJobSchedulerStub.get().asInterface(jobScheduler);
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(Context.JOB_SCHEDULER_SERVICE);
    }

    // Android 14 put a namespace in front of these arguments, so look them up
    // by type instead of by position.
    static int indexOf(Object[] args, Class<?> type) {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (type.isInstance(args[i])) return i;
            }
        }
        return -1;
    }

    private static Object submit(Object who, Method method, Object[] args) throws Throwable {
        int at = indexOf(args, JobInfo.class);
        if (at < 0) return method.invoke(who, args);
        try {
            JobInfo proxied = BlackBoxCore.getBJobManager().schedule((JobInfo) args[at]);
            if (proxied == null) return 0; // JobScheduler.RESULT_FAILURE
            args[at] = proxied;
            return method.invoke(who, args);
        } catch (Exception e) {
            Slog.w(TAG, method.getName() + " refused: " + (e.getCause() != null ? e.getCause() : e));
            return 0;
        }
    }

    @ProxyMethod("schedule")
    public static class Schedule extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            return submit(who, method, args);
        }
    }

    @ProxyMethod("enqueue")
    public static class Enqueue extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            return submit(who, method, args);
        }
    }

    @ProxyMethod("cancel")
    public static class Cancel extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            int at = indexOf(args, Integer.class);
            if (at >= 0) {
                args[at] = BlackBoxCore.getBJobManager()
                        .cancel(BActivityThread.getAppConfig().processName, (Integer) args[at]);
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("cancelAll")
    public static class CancelAll extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            BlackBoxCore.getBJobManager().cancelAll(BActivityThread.getAppConfig().processName);
            return method.invoke(who, args);
        }
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }
}
