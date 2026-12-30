package dev.dsh.vivomotor;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;

/**
 * LibXposed API 102 entry point.
 *
 * Only system_server ("system" scope) is targeted.  The hooks live entirely in memory.
 *
 * Layer 1 (always on when the module is enabled): HalVibration.scaleEffects() runs after
 * OriginOS' own VibrationScaler and shapes PrimitiveSegment / StepSegment / ExtPrebaked /
 * Prebaked effects inside the official 0..1.0 amplitude range.
 *
 * Layer 2 (experimental overdrive, default OFF): applied at the final HAL bridges, after
 * all validation/adaptation has finished.  It can push the composite primitive scale and
 * waveform amplitude above 1.0 and the vivo stepless strength above 59.  This intentionally
 * leaves the official/spec range.  It is only used when the user explicitly turns it on in
 * the app and accepts the risk.
 */
public final class MotorModule extends XposedModule {
    private static final String TAG = "VivoMotorLsp";
    private static volatile boolean sInstalled;
    private static volatile XposedModule sSelf;
    private static final AtomicLong sOverdriveLogs = new AtomicLong();
    private static final long OVERDRIVE_LOG_LIMIT = 24L;
    /** Broadcast channel used by the UI when WRITE_SECURE_SETTINGS is not granted. */
    public static final String ACTION_UPDATE_SETTING = "dev.dsh.vivomotor.action.UPDATE_SETTING";
    public static final String PERMISSION_WRITE_TUNING = "dev.dsh.vivomotor.permission.WRITE_TUNING";
    public static final String EXTRA_SETTING_KEY = "key";
    public static final String EXTRA_SETTING_VALUE = "value";
    private static final Object sSettingsReceiverLock = new Object();
    private static volatile boolean sSettingsReceiverRegistered;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        sSelf = this;
        log(Log.INFO, TAG, "module loaded in " + param.getProcessName());
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        try {
            if (sInstalled) {
                return;
            }
            sSelf = this;
            ClassLoader cl = param.getClassLoader();

            // -------- Layer 1: safe in-spec shaping --------
            Class<?> halVibration = Class.forName("com.android.server.vibrator.HalVibration", false, cl);
            Class<?> scaler = Class.forName("com.android.server.vibrator.VibrationScaler", false, cl);
            Method scaleEffects = halVibration.getDeclaredMethod("scaleEffects", scaler);
            hook(scaleEffects)
                    .setId("vivomotor_scale_effects")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            EffectTuner.tune(chain.getThisObject());
                        } catch (Throwable t) {
                            log(Log.WARN, TAG, "tune failed: " + t);
                        }
                        return result;
                    });

            // -------- Layer 2: opt-in HAL overdrive --------
            Class<?> nativeHandler = Class.forName(
                    "com.android.server.vibrator.VibratorManagerService$NativeHandler", false, cl);

            // Prebaked / ExtPrebaked: the HAL-facing strength int.  Values 11..59 are the
            // vivo stepless scale; <=10 are the plain LIGHT/MEDIUM/STRONG enum and are left
            // untouched.  Overdrive may lift it up to 127 (positive signed-byte max).
            Method vibratePrebaked = nativeHandler.getDeclaredMethod("vibrateWithCallback",
                    int.class, long.class, long.class, int.class, int.class);
            hook(vibratePrebaked)
                    .setId("vivomotor_overdrive_strength")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray();
                        TuningConfig cfg = currentConfig();
                        float factor = overdriveFactor(cfg);
                        if (factor > 1.0f && args.length == 5 && args[4] instanceof Integer) {
                            int oldStrength = (Integer) args[4];
                            if (oldStrength > 10) {
                                int boosted = (int) Math.round(oldStrength * (double) factor);
                                int capped = Math.min(127, Math.max(oldStrength, boosted));
                                if (capped != oldStrength) {
                                    args[4] = capped;
                                    maybeLog(cfg, "overdrive strength effectId=" + args[3]
                                            + " " + oldStrength + " -> " + capped);
                                    return chain.proceed(args);
                                }
                            }
                        }
                        return chain.proceed();
                    });

            // Primitive composites: CompositeEffect.scale is the final float sent to the HAL.
            // Device test (V2337A / OriginOS 7): stock HAL rejects values > 1.0 with
            // ignored_error_dispatching, so overdrive saturates at 1.0 unless the separate
            // KSU HAL patch is installed AND raw_composite is explicitly enabled.
            Class<?> compositeEffect = Class.forName("android.hardware.vibrator.CompositeEffect", false, cl);
            final Field compositeScale = findField(compositeEffect, "scale");
            Class<?> compositeArray = Array.newInstance(compositeEffect, 0).getClass();
            Method vibrateComposite = nativeHandler.getDeclaredMethod("vibrateWithCallback",
                    int.class, long.class, long.class, compositeArray);
            hook(vibrateComposite)
                    .setId("vivomotor_overdrive_composite")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray();
                        TuningConfig cfg = currentConfig();
                        float factor = overdriveFactor(cfg);
                        if (factor > 1.0f && args.length == 4 && args[3] instanceof Object[]) {
                            Object[] effects = (Object[]) args[3];
                            StringBuilder detail = null;
                            boolean changed = false;
                            for (Object effect : effects) {
                                if (effect == null) {
                                    continue;
                                }
                                float oldScale = compositeScale.getFloat(effect);
                                if (oldScale <= 0f) {
                                    continue;
                                }
                                float rawScale = oldScale * factor;
                                float newScale = cfg.rawComposite
                                        ? Math.min(3.0f, rawScale) : Math.min(1.0f, rawScale);
                                if (newScale > oldScale + 0.0001f) {
                                    compositeScale.setFloat(effect, newScale);
                                    changed = true;
                                    if (detail == null) {
                                        detail = new StringBuilder();
                                    }
                                    if (detail.length() < 140) {
                                        if (detail.length() > 0) {
                                            detail.append(", ");
                                        }
                                        detail.append(String.format(java.util.Locale.ROOT,
                                                "%.2f->%.2f", oldScale, newScale));
                                    }
                                }
                            }
                            if (changed) {
                                maybeLog(cfg, "overdrive composite n=" + effects.length + ": " + detail);
                                return chain.proceed();
                            }
                        }
                        return chain.proceed();
                    });

            // Waveform/StepSegment amplitude: on this ROM the HAL-facing setter is
            // VintfHalVibrator$DefaultHalVibrator.setAmplitude(float), which calls the vendor
            // IVibrator.setAmplitude directly (it does not go through VibratorController).
            Class<?> halVibratorImpl = Class.forName(
                    "com.android.server.vibrator.VintfHalVibrator$DefaultHalVibrator", false, cl);
            Method setAmplitude = halVibratorImpl.getDeclaredMethod("setAmplitude", float.class);
            hook(setAmplitude)
                    .setId("vivomotor_overdrive_amplitude")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray();
                        TuningConfig cfg = currentConfig();
                        float factor = overdriveFactor(cfg);
                        if (factor > 1.0f && args.length == 1 && args[0] instanceof Float) {
                            float oldAmplitude = (Float) args[0];
                            if (oldAmplitude > 0f) {
                                float newAmplitude = Math.min(3.0f, oldAmplitude * factor);
                                if (!cfg.rawComposite) {
                                    // Stock vendor HAL rejects setAmplitude > 1.0.
                                    newAmplitude = Math.min(1.0f, newAmplitude);
                                }
                                if (newAmplitude > oldAmplitude + 0.0001f) {
                                    args[0] = newAmplitude;
                                    maybeLog(cfg, "overdrive amplitude " + oldAmplitude + " -> " + newAmplitude);
                                    return chain.proceed(args);
                                }
                            }
                        }
                        return chain.proceed();
                    });

            sInstalled = true;
            log(Log.INFO, TAG, "hooked HalVibration.scaleEffects on api=" + getApiVersion()
                    + " framework=" + getFrameworkName() + " " + getFrameworkVersion());
            log(Log.INFO, TAG, "hooked overdrive bridges: strength, CompositeEffect.scale, setAmplitude");
            Context ctx = EffectTuner.resolveSystemContext();
            if (ctx != null) {
                log(Log.INFO, TAG, "system context ready: " + ctx.getPackageName());
                registerSettingsReceiver(ctx);
                scheduleSettingsReceiverRetries(ctx);
            } else {
                log(Log.WARN, TAG, "system context not ready yet; will retry lazily in tune()");
            }
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "install failed", t);
        }
    }

    private static TuningConfig currentConfig() {
        Context ctx = EffectTuner.resolveSystemContext();
        if (ctx != null && !sSettingsReceiverRegistered) {
            registerSettingsReceiver(ctx);
        }
        return ctx == null ? TuningConfig.defaults() : TuningConfig.read(ctx);
    }

    /**
     * The UI normally does not have WRITE_SECURE_SETTINGS (that used to require an adb
     * command).  It sends a small signature-protected broadcast to the "android" package
     * instead; this receiver lives in system_server, writes the value with system identity,
     * and the regular TuningConfig.read() path picks it up on the next vibration.
     */
    private static void registerSettingsReceiver(final Context context) {
        if (context == null || sSettingsReceiverRegistered) return;
        synchronized (sSettingsReceiverLock) {
            if (sSettingsReceiverRegistered) return;
            try {
                IntentFilter filter = new IntentFilter(ACTION_UPDATE_SETTING);
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context c, Intent intent) {
                        if (intent == null || !ACTION_UPDATE_SETTING.equals(intent.getAction())) return;
                        String key = intent.getStringExtra(EXTRA_SETTING_KEY);
                        int value = intent.getIntExtra(EXTRA_SETTING_VALUE, Integer.MIN_VALUE);
                        if (key == null || !key.startsWith("vivo_motor_lsp_")
                                || value == Integer.MIN_VALUE) {
                            return;
                        }
                        try {
                            boolean ok = Settings.Secure.putInt(c.getContentResolver(), key, value);
                            XposedModule self = sSelf;
                            if (self != null) {
                                self.log(ok ? Log.INFO : Log.WARN, TAG,
                                        "remote setting " + key + "=" + value + " ok=" + ok);
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "remote setting failed: " + key, t);
                        }
                    }
                };
                context.registerReceiver(receiver, filter, PERMISSION_WRITE_TUNING, null,
                        Context.RECEIVER_EXPORTED);
                sSettingsReceiverRegistered = true;
                XposedModule self = sSelf;
                if (self != null) self.log(Log.INFO, TAG, "settings broadcast receiver registered");
            } catch (Throwable t) {
                Log.w(TAG, "settings receiver registration failed, will retry", t);
            }
        }
    }

    private static void scheduleSettingsReceiverRetries(final Context context) {
        try {
            Handler handler = new Handler(Looper.getMainLooper());
            long[] delays = {1000L, 3000L, 8000L, 16000L};
            for (final long delay : delays) {
                handler.postDelayed(() -> {
                    if (!sSettingsReceiverRegistered) registerSettingsReceiver(context);
                }, delay);
            }
        } catch (Throwable t) {
            Log.w(TAG, "could not schedule settings receiver retries", t);
        }
    }

    private static float overdriveFactor(TuningConfig cfg) {
        if (!cfg.enabled || !cfg.overdrive) {
            return 1.0f;
        }
        return Math.max(1.0f, Math.min(3.0f, cfg.overdriveGain));
    }

    private static void maybeLog(TuningConfig cfg, String message) {
        if (cfg.debug && sOverdriveLogs.incrementAndGet() <= OVERDRIVE_LOG_LIMIT) {
            XposedModule self = sSelf;
            if (self != null) {
                self.log(Log.INFO, TAG, message);
            } else {
                Log.i(TAG, message);
            }
        }
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name + " on " + type.getName());
    }
}
