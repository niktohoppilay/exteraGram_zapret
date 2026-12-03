package io.github.romanvht.byedpi.core;

public class ByeDpiProxy {
    static {
        System.loadLibrary("byedpi");
    }

    public int startProxy(String[] args) {
        return jniStartProxy(args);
    }

    public int stopProxy() {
        return jniStopProxy();
    }

    private native int jniStartProxy(String[] args);
    private native int jniStopProxy();
} 
