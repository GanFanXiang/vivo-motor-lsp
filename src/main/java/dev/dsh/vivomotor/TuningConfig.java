package dev.dsh.vivomotor;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

/**
 * Settings live in Settings.Secure so both the module UI (as the module app) and the
 * hook (inside system_server) can read the same values without any file/SELinux tricks.
 * Keys are only ever written through the app with WRITE_SECURE_SETTINGS.
 */
public final class TuningConfig {
    private static final String PREFIX = "vivo_motor_lsp_";

    public static final String K_ENABLED = PREFIX + "enabled";
    public static final String K_TOUCH_PRIM = PREFIX + "touch_prim";
    public static final String K_TOUCH_STEP = PREFIX + "touch_step";
    public static final String K_OTHER = PREFIX + "other";
    public static final String K_LIFT_PREBAKED = PREFIX + "lift_prebaked";
    public static final String K_DEBUG = PREFIX + "debug";
    public static final String K_OVERDRIVE = PREFIX + "overdrive";
    public static final String K_OVERDRIVE_PCT = PREFIX + "overdrive_pct";
    /** Diagnostic only: attempt the raw HAL CompositeEffect.scale > 1.0 path. Default off. */
    public static final String K_RAW_COMPOSITE = PREFIX + "raw_composite";

    public static final int DEFAULT_ENABLED = 1;
    public static final int DEFAULT_TOUCH_PRIM = 130;
    public static final int DEFAULT_TOUCH_STEP = 115;
    public static final int DEFAULT_OTHER = 100;
    public static final int DEFAULT_LIFT_PREBAKED = 1;
    public static final int DEFAULT_DEBUG = 1;
    public static final int DEFAULT_OVERDRIVE = 0;
    public static final int DEFAULT_OVERDRIVE_PCT = 150;

    public static final int MIN_TOUCH_PRIM = 50;
    public static final int MAX_TOUCH_PRIM = 400;
    public static final int MIN_TOUCH_STEP = 50;
    public static final int MAX_TOUCH_STEP = 300;
    public static final int MIN_OTHER = 50;
    public static final int MAX_OTHER = 250;
    public static final int MIN_OVERDRIVE_PCT = 100;
    public static final int MAX_OVERDRIVE_PCT = 300;

    public final boolean enabled;
    public final float touchPrimGain;
    public final float touchStepGain;
    public final float otherGain;
    public final boolean liftPrebaked;
    public final boolean debug;
    public final boolean overdrive;
    public final float overdriveGain;
    public final boolean rawComposite;

    private TuningConfig(boolean enabled, float touchPrimGain, float touchStepGain,
                         float otherGain, boolean liftPrebaked, boolean debug,
                         boolean overdrive, float overdriveGain, boolean rawComposite) {
        this.enabled = enabled;
        this.touchPrimGain = touchPrimGain;
        this.touchStepGain = touchStepGain;
        this.otherGain = otherGain;
        this.liftPrebaked = liftPrebaked;
        this.debug = debug;
        this.overdrive = overdrive;
        this.overdriveGain = overdriveGain;
        this.rawComposite = rawComposite;
    }

    public static TuningConfig defaults() {
        return new TuningConfig(true, DEFAULT_TOUCH_PRIM / 100f, DEFAULT_TOUCH_STEP / 100f,
                DEFAULT_OTHER / 100f, true, false, false, DEFAULT_OVERDRIVE_PCT / 100f, false);
    }

    public static TuningConfig read(Context context) {
        if (context == null) {
            return defaults();
        }
        try {
            ContentResolver cr = context.getContentResolver();
            return new TuningConfig(
                    getInt(cr, K_ENABLED, DEFAULT_ENABLED) != 0,
                    clamp(getInt(cr, K_TOUCH_PRIM, DEFAULT_TOUCH_PRIM), MIN_TOUCH_PRIM, MAX_TOUCH_PRIM) / 100f,
                    clamp(getInt(cr, K_TOUCH_STEP, DEFAULT_TOUCH_STEP), MIN_TOUCH_STEP, MAX_TOUCH_STEP) / 100f,
                    clamp(getInt(cr, K_OTHER, DEFAULT_OTHER), MIN_OTHER, MAX_OTHER) / 100f,
                    getInt(cr, K_LIFT_PREBAKED, DEFAULT_LIFT_PREBAKED) != 0,
                    getInt(cr, K_DEBUG, DEFAULT_DEBUG) != 0,
                    getInt(cr, K_OVERDRIVE, DEFAULT_OVERDRIVE) != 0,
                    clamp(getInt(cr, K_OVERDRIVE_PCT, DEFAULT_OVERDRIVE_PCT),
                            MIN_OVERDRIVE_PCT, MAX_OVERDRIVE_PCT) / 100f,
                    getInt(cr, K_RAW_COMPOSITE, 0) != 0);
        } catch (Throwable t) {
            return defaults();
        }
    }

    private static int getInt(ContentResolver cr, String key, int def) {
        try {
            return Settings.Secure.getInt(cr, key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }
}
