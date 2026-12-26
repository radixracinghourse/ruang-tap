package top.niunaijun.blackbox.fake.delegate;

import android.os.Parcel;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import java.io.FileDescriptor;

/**
 * Pembungkus IBinder yang hanya mencatat transaksi (kode, mulai, selesai, durasi, exception).
 * Semua panggilan diteruskan apa adanya ke binder asli, jadi perilakunya tidak berubah.
 * Dipakai untuk melihat apakah panggilan token Play Integrity keluar dan apakah kembali.
 */
public final class TraceBinder implements IBinder {
    public static final String TAG = "IntegrityTrace";

    private final IBinder mBase;
    private final String mLabel;

    private TraceBinder(IBinder base, String label) {
        this.mBase = base;
        this.mLabel = label;
    }

    /** Membungkus hanya untuk service Play Store / Play Integrity. Service lain dikembalikan apa adanya. */
    public static IBinder wrapIfNeeded(android.content.ComponentName name, IBinder service) {
        if (service == null || name == null) return service;
        String pkg = name.getPackageName();
        String cls = name.getClassName();
        boolean target = "com.android.vending".equals(pkg)
                || (cls != null && cls.toLowerCase().contains("integrity"));
        if (!target) return service;
        String label = pkg + "/" + cls;
        Log.i(TAG, "connected " + label + " binder=" + service.getClass().getName()
                + " descriptor=" + safeDescriptor(service));
        return new TraceBinder(service, label);
    }

    private static String safeDescriptor(IBinder b) {
        try {
            return b.getInterfaceDescriptor();
        } catch (RemoteException e) {
            return "?";
        }
    }

    @Override
    public String getInterfaceDescriptor() throws RemoteException {
        return mBase.getInterfaceDescriptor();
    }

    @Override
    public boolean pingBinder() {
        return mBase.pingBinder();
    }

    @Override
    public boolean isBinderAlive() {
        return mBase.isBinderAlive();
    }

    @Override
    public IInterface queryLocalInterface(String descriptor) {
        return mBase.queryLocalInterface(descriptor);
    }

    @Override
    public void dump(FileDescriptor fd, String[] args) throws RemoteException {
        mBase.dump(fd, args);
    }

    @Override
    public void dumpAsync(FileDescriptor fd, String[] args) throws RemoteException {
        mBase.dumpAsync(fd, args);
    }

    @Override
    public void shellCommand(FileDescriptor in, FileDescriptor out, FileDescriptor err,
                             String[] args, android.os.ShellCallback callback,
                             android.os.ResultReceiver resultReceiver) throws RemoteException {
        mBase.shellCommand(in, out, err, args, callback, resultReceiver);
    }

    @Override
    public boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        long start = SystemClock.elapsedRealtime();
        Log.i(TAG, mLabel + " mulai transact code=" + code + " flags=" + flags);
        try {
            boolean ok = mBase.transact(code, data, reply, flags);
            Log.i(TAG, mLabel + " selesai transact code=" + code + " ok=" + ok
                    + " ms=" + (SystemClock.elapsedRealtime() - start));
            return ok;
        } catch (RemoteException e) {
            Log.w(TAG, mLabel + " GAGAL transact code=" + code + " ms="
                    + (SystemClock.elapsedRealtime() - start) + ": " + e);
            throw e;
        }
    }

    @Override
    public void linkToDeath(DeathRecipient recipient, int flags) throws RemoteException {
        mBase.linkToDeath(recipient, flags);
    }

    @Override
    public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
        return mBase.unlinkToDeath(recipient, flags);
    }

    @Override
    public IBinder getExtension() throws RemoteException {
        return mBase.getExtension();
    }
}
