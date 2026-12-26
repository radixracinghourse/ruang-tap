package top.niunaijun.blackboxa.autotap;

import android.util.Log;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.List;

/** Notes which servers the target app contacts and which attempts fail. Host names only, no content. */
final class NetWatch extends ProxySelector {
    private final ProxySelector base;

    private NetWatch(ProxySelector base) { this.base = base; }

    static void install() {
        ProxySelector now = ProxySelector.getDefault();
        if (now != null && !(now instanceof NetWatch)) ProxySelector.setDefault(new NetWatch(now));
    }

    @Override public List<java.net.Proxy> select(URI uri) {
        if (uri != null) Log.i(AutoTap.TAG, "[jaringan] menghubungi " + uri.getHost());
        return base.select(uri);
    }

    @Override public void connectFailed(URI uri, SocketAddress address, IOException e) {
        Log.w(AutoTap.TAG, "[jaringan] GAGAL " + (uri == null ? "?" : uri.getHost()) + ": " + e);
        base.connectFailed(uri, address, e);
    }
}
