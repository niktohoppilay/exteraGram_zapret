package com.exteragram.zapret;

import android.content.Context;
import android.content.SharedPreferences;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.romanvht.byedpi.core.ByeDpiProxy;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;

public class ZapretManager {

    public static final int SOCKS_PORT = 1080;
    public static final int TG_WS_PORT = 1082;
    public static final String DEFAULT_SECRET = "0123456789abcdef0123456789abcdef";
    public static final String DEFAULT_DC_IPS = "1:149.154.175.50,2:149.154.167.220,3:149.154.175.100,4:149.154.167.220,5:91.108.56.130";

    public static final String[] PRESETS = new String[]{
            "--split 1 --disorder 1 --auto=torst --tlsrec 1+s",
            "--split 2 --disorder 2 --fake -1 --ttl 8 --tlsrec 1+s",
            "--oob 1 --split 1 --auto=ssl_err --tlsrec 3+s",
            "--disoob 1 --split 2 --fake -1 --ttl 6",
            "--split 1+s --disorder 3+s --mod-http=h,d",
            "--fake -1 --ttl 5 --split 1 --disorder 1",
            "--fake -1 --ttl 9 --oob 1 --tlsrec 1+s",
            "--disorder 1 --split 1 --drop-sack",
            "--split 3 --fake -1 --ttl 7 --auto=torst",
            "--oob 2 --disoob 1 --tlsrec 2+s",
            "--split 1 --fake -1 --ttl 4 --tlsrec 1+s",
            "--disoob 2 --disorder 1 --auto=torst",
            "--fake -1 --ttl 10 --split 2 --tlsrec 5+s",
            "--split 1+s --oob 1 --fake -1 --ttl 7",
            "--disorder 2 --fake -1 --ttl 6 --tlsrec 1+s"
    };

    public interface TgWsLib extends Library {
        int StartProxy(String host, int port, String dcIps, String secret, int verbose);
        int StopProxy();
        void SetPoolSize(int size);
        void SetCfProxyCacheDir(String cacheDir);
        void SetCfProxyConfig(int enabled, int priority, String userDomain);
        Pointer GetSecretWithPrefix();
        void FreeString(Pointer p);
    }

    private static volatile boolean running = false;
    private static ByeDpiProxy byeDpiProxy;
    private static TgWsLib tgWsLib;

    public static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("zapret_prefs", Context.MODE_PRIVATE);
    }

    public static boolean isEnabled() {
        return prefs().getBoolean("enabled", true);
    }

    public static void setEnabled(boolean enabled) {
        prefs().edit().putBoolean("enabled", enabled).apply();
        if (enabled) start();
        else stop();
    }

    public static String getCurrentArgs() {
        return prefs().getString("cmd_args", PRESETS[0]);
    }

    public static void setCustomArgs(String args) {
        prefs().edit().putString("cmd_args", args.trim()).apply();
        if (isEnabled()) restart();
    }

    public static synchronized void start() {
        if (running || !isEnabled()) return;
        running = true;

        Thread byeThread = new Thread(() -> {
            try {
                if (byeDpiProxy == null) byeDpiProxy = new ByeDpiProxy();
                List<String> cmd = new ArrayList<>();
                cmd.add("ciadpi");
                cmd.add("--ip");
                cmd.add("127.0.0.1");
                cmd.add("--port");
                cmd.add(String.valueOf(SOCKS_PORT));
                for (String token : getCurrentArgs().split("\\s+")) {
                    if (!token.isEmpty()) cmd.add(token);
                }
                byeDpiProxy.startProxy(cmd.toArray(new String[0]));
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }, "ByeDPI-Thread");
        byeThread.setDaemon(true);
        byeThread.start();

        Thread tgThread = new Thread(() -> {
            try {
                if (tgWsLib == null) {
                    tgWsLib = Native.load("tgwsproxy", TgWsLib.class);
                }
                tgWsLib.SetPoolSize(4);
                tgWsLib.SetCfProxyCacheDir(ApplicationLoader.applicationContext.getCacheDir().getAbsolutePath());
                tgWsLib.SetCfProxyConfig(1, 0, "");
                tgWsLib.StartProxy("127.0.0.1", TG_WS_PORT, DEFAULT_DC_IPS, DEFAULT_SECRET, 0);
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }, "TgWs-Thread");
        tgThread.setDaemon(true);
        tgThread.start();

        applyTelegramProxy(true);
    }

    public static synchronized void stop() {
        running = false;
        try {
            if (byeDpiProxy != null) byeDpiProxy.stopProxy();
        } catch (Throwable ignored) {}
        try {
            if (tgWsLib != null) tgWsLib.StopProxy();
        } catch (Throwable ignored) {}
        applyTelegramProxy(false);
    }

    public static void restart() {
        stop();
        try { Thread.sleep(250); } catch (InterruptedException ignored) {}
        start();
    }

    public static void applyTelegramProxy(boolean enable) {
        try {
            String fullSecret = "dd" + DEFAULT_SECRET;
            if (enable && tgWsLib != null) {
                Pointer ptr = tgWsLib.GetSecretWithPrefix();
                if (ptr != null) {
                    String s = ptr.getString(0);
                    tgWsLib.FreeString(ptr);
                    if (s != null && !s.isEmpty()) fullSecret = s;
                }
            }
            final String secretFinal = fullSecret;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    SharedPreferences mainPrefs = MessagesController.getGlobalMainSettings();
                    if (enable) {
                        SharedConfig.loadProxyList();
                        SharedConfig.ProxyInfo target = null;
                        for (SharedConfig.ProxyInfo p : SharedConfig.proxyList) {
                            if ("127.0.0.1".equals(p.address) && p.port == TG_WS_PORT) {
                                target = p;
                                target.secret = secretFinal;
                                break;
                            }
                        }
                        if (target == null) {
                            target = new SharedConfig.ProxyInfo("127.0.0.1", TG_WS_PORT, "", "", secretFinal);
                            SharedConfig.addProxy(target);
                        }
                        SharedConfig.currentProxy = target;
                        SharedConfig.saveProxyList();
                        mainPrefs.edit().putBoolean("proxy_enabled", true).apply();
                        ConnectionsManager.setProxySettings(true, new ConnectionsManager.ProxySettings("127.0.0.1", TG_WS_PORT, "", "", secretFinal));
                    } else {
                        mainPrefs.edit().putBoolean("proxy_enabled", false).apply();
                        ConnectionsManager.setProxySettings(false, new ConnectionsManager.ProxySettings("", 0, "", "", ""));
                    }
                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    public static Proxy getYouTubeProxy() {
        if (!isEnabled()) return Proxy.NO_PROXY;
        return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", SOCKS_PORT));
    }

    public static boolean isYouTubeHost(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("ytimg.com") || u.contains("youtube.com") || u.contains("youtu.be") || u.contains("googlevideo.com");
    }

    public static int autoSelectBestStrategy(Runnable onStep) {
        int bestIdx = 0;
        long bestPing = Long.MAX_VALUE;
        for (int i = 0; i < PRESETS.length; i++) {
            prefs().edit().putString("cmd_args", PRESETS[i]).apply();
            restart();
            try { Thread.sleep(400); } catch (InterruptedException ignored) {}
            long start = System.currentTimeMillis();
            try {
                URL url = new URL("https://ytimg.com");
                HttpsURLConnection conn = (HttpsURLConnection) url.openConnection(getYouTubeProxy());
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(2500);
                int code = conn.getResponseCode();
                conn.disconnect();
                if (code == 200) {
                    long ping = System.currentTimeMillis() - start;
                    if (ping < bestPing) {
                        bestPing = ping;
                        bestIdx = i;
                    }
                }
            } catch (Throwable ignored) {}
            if (onStep != null) onStep.run();
        }
        prefs().edit().putString("cmd_args", PRESETS[bestIdx]).apply();
        restart();
        return bestIdx;
    }
} 
