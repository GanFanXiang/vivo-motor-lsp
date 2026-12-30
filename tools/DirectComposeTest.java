package dev.dsh.vibtest;

import android.os.IBinder;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Root-shell experiment: call the vendor IVibrator.compose Binder directly, bypassing the
 *  java system_server / native wrapper, with a chosen CompositeEffect.scale. */
public final class DirectComposeTest {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "amp".equals(args[0])) {
            testSetAmplitude(args.length > 1 ? Float.parseFloat(args[1]) : 1.5f);
            return;
        }
        float scale = args.length > 0 ? Float.parseFloat(args[0]) : 1.5f;
        int primitive = args.length > 1 ? Integer.parseInt(args[1]) : 1; // 1 = CLICK

        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class)
                .invoke(null, "android.hardware.vibrator.IVibrator/default");
        System.out.println("binder=" + binder);
        if (binder == null) {
            return;
        }
        Class<?> stub = Class.forName("android.hardware.vibrator.IVibrator$Stub");
        Object proxy = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class<?> ce = Class.forName("android.hardware.vibrator.CompositeEffect");
        Object effect = ce.getDeclaredConstructor().newInstance();
        ce.getField("primitive").setInt(effect, primitive);
        ce.getField("scale").setFloat(effect, scale);
        ce.getField("delayMs").setInt(effect, 0);
        Object arr = Array.newInstance(ce, 1);
        Array.set(arr, 0, effect);

        Class<?> iface = Class.forName("android.hardware.vibrator.IVibrator");
        Class<?> cb = Class.forName("android.hardware.vibrator.IVibratorCallback");
        Method compose = iface.getMethod("compose", arr.getClass(), cb);
        try {
            compose.invoke(proxy, arr, null);
            System.out.println("compose OK scale=" + scale + " primitive=" + primitive);
        } catch (InvocationTargetException e) {
            System.out.println("compose FAILED: " + e.getCause());
            e.getCause().printStackTrace(System.out);
        }
        Thread.sleep(600);
        try {
            iface.getMethod("off").invoke(proxy);
            System.out.println("off OK");
        } catch (Throwable t) {
            System.out.println("off failed: " + t);
        }
    }

    private static void testSetAmplitude(float amplitude) throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class)
                .invoke(null, "android.hardware.vibrator.IVibrator/default");
        System.out.println("binder=" + binder);
        Class<?> stub = Class.forName("android.hardware.vibrator.IVibrator$Stub");
        Object proxy = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class<?> iface = Class.forName("android.hardware.vibrator.IVibrator");
        Method setAmplitude = iface.getMethod("setAmplitude", float.class);
        try {
            setAmplitude.invoke(proxy, amplitude);
            System.out.println("setAmplitude OK amplitude=" + amplitude);
        } catch (InvocationTargetException e) {
            System.out.println("setAmplitude FAILED: " + e.getCause());
            e.getCause().printStackTrace(System.out);
        }
    }
}
