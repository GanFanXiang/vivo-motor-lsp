package android.app;

import android.content.Context;

/** Compile-time-only shape of the hidden ActivityThread methods used by MotorModule. */
public final class ActivityThread {
    public static ActivityThread currentActivityThread() { return null; }
    public Context getSystemContext() { return null; }
}
