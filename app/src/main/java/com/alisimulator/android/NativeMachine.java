package com.alisimulator.android;

/** All calls for an instance must occur on the same emulation worker. */
final class NativeMachine {
    static { System.loadLibrary("alisim_android"); }
    static native long create(byte[] firmware, byte[] flash);
    static native int run(long handle, int budget);
    static native boolean bootRom(long handle);
    static native long pc(long handle);
    static native int error(long handle);
    static native long faultAddress(long handle);
    static native byte[] uart(long handle);
    static native int[] frame(long handle);
    static native void destroy(long handle);
}
