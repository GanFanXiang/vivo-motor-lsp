package dev.dsh.vivomotor;

import android.content.Context;
import android.os.CombinedVibration;
import android.os.RichTapVibrationEffect;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.vibrator.ExtPrebakedSegment;
import android.os.vibrator.PrebakedSegment;
import android.os.vibrator.PrimitiveSegment;
import android.os.vibrator.StepSegment;
import android.os.vibrator.VibrationEffectSegment;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * In-memory haptic shaping for the OriginOS vibrator pipeline.
 *
 * The framework scales an effect first (VibrationScaler / HalVibration.scaleEffects) and then
 * hands it to the vendor HAL.  This class runs immediately after that scaling and only
 * rewrites the safe, public parts of an effect:
 *
 *   PrimitiveSegment.scale     0..1     -> multiplied, clamped to 1.0
 *   StepSegment.amplitude      0..1     -> multiplied, clamped to 1.0 (never -1 / off steps)
 *   ExtPrebaked / Prebaked     stepless -> lifted only up to the vendor's existing maximum 1.0
 *   RichTap ExtPrebaked        strength-> lifted inside 1..100
 *
 * Opaque vendor payloads, PWLE packets, repeating/notification timing and the
 * already-maxed vendor prebaked strength (mStepless == 1.0, HAL strength 59) are left
 * untouched.  Nothing is written to a system partition.
 */
final class EffectTuner {
    private static final String TAG = "VivoMotorLsp";
    private static final long LOG_LIMIT = 32L;

    private static volatile Context sSystemContext;
    private static long sLogged;

    private EffectTuner() {}

    static void setSystemContext(Context context) {
        sSystemContext = context;
    }

    /**
     * ActivityThread.getSystemContext() is declared with a covariant return type
     * (ContextImpl) in this ROM, so a direct stub call fails with NoSuchMethodError.
     * Resolve it reflectively by name and retry lazily until system_server's context exists.
     */
    static Context resolveSystemContext() {
        Context cached = sSystemContext;
        if (cached != null) {
            return cached;
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getDeclaredMethod("currentActivityThread");
            current.setAccessible(true);
            Object thread = current.invoke(null);
            if (thread == null) {
                return null;
            }
            Object contextObj;
            try {
                Method get = at.getDeclaredMethod("getSystemContext");
                get.setAccessible(true);
                contextObj = get.invoke(thread);
            } catch (NoSuchMethodException e) {
                Method getUi = at.getDeclaredMethod("getSystemUiContext");
                getUi.setAccessible(true);
                contextObj = getUi.invoke(thread);
            }
            if (contextObj instanceof Context) {
                Context context = (Context) contextObj;
                try {
                    Context app = context.getApplicationContext();
                    if (app != null) {
                        context = app;
                    }
                } catch (Throwable ignored) {
                }
                sSystemContext = context;
                return context;
            }
        } catch (Throwable t) {
            Log.w(TAG, "resolveSystemContext failed: " + t);
        }
        return null;
    }

    static void tune(Object halVibration) {
        try {
            Context context = resolveSystemContext();
            TuningConfig cfg = context == null ? TuningConfig.defaults() : TuningConfig.read(context);
            if (!cfg.enabled) {
                return;
            }

            Object effectObj = readField(halVibration, "mEffectToPlay");
            if (!(effectObj instanceof CombinedVibration)) {
                return;
            }
            CombinedVibration effect = (CombinedVibration) effectObj;
            Object caller = readField(halVibration, "callerInfo");
            VibrationAttributes attrs = (VibrationAttributes) readField(caller, "attrs");
            int usage = attrs == null ? VibrationAttributes.USAGE_UNKNOWN : attrs.getUsage();
            String opPkg = String.valueOf(readField(caller, "opPkg"));
            String reason = String.valueOf(readField(caller, "reason"));

            final TuningConfig fcfg = cfg;
            final int fused = usage;
            CombinedVibration changed = effect.transform(new VibrationEffect.Transformation<Integer>() {
                @Override
                public VibrationEffect transform(VibrationEffect vibrationEffect, Integer usageHint) {
                    try {
                        return tuneEffect(vibrationEffect, fused, fcfg);
                    } catch (Throwable t) {
                        return vibrationEffect;
                    }
                }
            }, Integer.valueOf(usage));

            if (changed != null && !changed.equals(effect)) {
                writeField(halVibration, "mEffectToPlay", changed);
                if (cfg.debug) {
                    long n = ++sLogged;
                    if (n <= LOG_LIMIT) {
                        Log.i(TAG, "shaped usage=" + usage + " pkg=" + opPkg
                                + " reason=" + reason
                                + " -> " + changed.toDebugString());
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "tune skipped: " + t);
        }
    }

    static boolean isTouchLike(int usage) {
        switch (usage) {
            case VibrationAttributes.USAGE_TOUCH:             // 18
            case VibrationAttributes.USAGE_PHYSICAL_EMULATION: // 34
            case VibrationAttributes.USAGE_HARDWARE_FEEDBACK:  // 50
            case VibrationAttributes.USAGE_ACCESSIBILITY:      // 66
            case 82:                                            // USAGE_IME_FEEDBACK (hidden in SDK)
            case VibrationAttributes.USAGE_GESTURE_INPUT:      // 98
                return true;
            default:
                return false;
        }
    }

    static VibrationEffect tuneEffect(VibrationEffect effect, int usage, TuningConfig cfg) {
        if (effect instanceof VibrationEffect.Composed) {
            return tuneComposed((VibrationEffect.Composed) effect, usage, cfg);
        }
        if (effect instanceof RichTapVibrationEffect.ExtPrebaked) {
            RichTapVibrationEffect.ExtPrebaked rt = (RichTapVibrationEffect.ExtPrebaked) effect;
            float gain = isTouchLike(usage) ? cfg.touchPrimGain : cfg.otherGain;
            int oldStrength = rt.getScale();
            int newStrength = clampInt(Math.round(oldStrength * gain), 1, 100);
            if (newStrength != oldStrength) {
                return new RichTapVibrationEffect.ExtPrebaked(rt.getId(), newStrength);
            }
        }
        return effect;
    }

    private static VibrationEffect tuneComposed(VibrationEffect.Composed composed, int usage, TuningConfig cfg) {
        List<VibrationEffectSegment> oldSegments = composed.getSegments();
        if (oldSegments == null || oldSegments.isEmpty()) {
            return composed;
        }
        boolean touch = isTouchLike(usage);
        // This layer stays inside the official 0..1.0 range so every Composed object remains
        // valid for vivo's adapters.  Opt-in overdrive is applied later at the HAL bridge,
        // after all validation/adaptation has finished (see MotorModule).
        float primGain = touch ? cfg.touchPrimGain : cfg.otherGain;
        float stepGain = touch ? cfg.touchStepGain : cfg.otherGain;
        float prebakedGain = cfg.liftPrebaked ? (touch ? cfg.touchPrimGain : cfg.otherGain) : 1.0f;

        ArrayList<VibrationEffectSegment> out = null;
        for (int i = 0, n = oldSegments.size(); i < n; i++) {
            VibrationEffectSegment old = oldSegments.get(i);
            VibrationEffectSegment neu = old;

            if (old instanceof PrimitiveSegment) {
                PrimitiveSegment p = (PrimitiveSegment) old;
                float s = p.getScale();
                if (Math.abs(primGain - 1.0f) > 0.001f && s > 0f) {
                    float ns = clampFloat(s * primGain, 0f, 1f);
                    if (Math.abs(ns - s) > 0.0001f) {
                        neu = new PrimitiveSegment(p.getPrimitiveId(), ns, p.getDelay(), p.getDelayType());
                    }
                }
            } else if (old instanceof StepSegment) {
                StepSegment s = (StepSegment) old;
                float a = s.getAmplitude();
                if (Math.abs(stepGain - 1.0f) > 0.001f && a > 0f) {
                    float na = clampFloat(a * stepGain, 0f, 1f);
                    if (Math.abs(na - a) > 0.0001f) {
                        StepSegment ns = new StepSegment(na, (int) s.getDuration(), s.getStartTimeMillis());
                        try {
                            // These two transient fields are consumed by vivo's
                            // StepToPrebakeAdapter. A bare new StepSegment() resets them to
                            // -1 / STRONG, which would weaken a converted short tap from HAL
                            // strength 59 to enum 2. Copy them exactly.
                            ns.applyEffectStrength(s.getEffectStrength());
                            if (s.getStepless() > 0f) {
                                writeField(ns, "mStepless", s.getStepless());
                            }
                        } catch (Throwable ignored) {
                        }
                        neu = ns;
                    }
                }
            } else if (old instanceof ExtPrebakedSegment) {
                ExtPrebakedSegment e = (ExtPrebakedSegment) old;
                if (Math.abs(prebakedGain - 1.0f) > 0.001f) {
                    // When a stepless factor is present the vendor ignores the enum strength and
                    // uses ExtPrebakedSegment.getStepless() (11..59).  Stay inside the vendor's
                    // existing [0.3, 1.0] window and never send the "invalid stepless" 0 back.
                    float stepless = e.getSteplessFloat();
                    if (stepless > 0f) {
                        float ns = clampFloat(stepless * prebakedGain, 0.3f, 1.0f);
                        if (Math.abs(ns - stepless) > 0.0001f) {
                            neu = e.applyAdaptiveScale(ns);
                        }
                    } else if (!e.getFixEffectStrengthFlag()) {
                        int oldStrength = e.getEffectStrength();
                        int newStrength = stepStrength(oldStrength, prebakedGain);
                        if (newStrength != oldStrength) {
                            neu = e.applyEffectStrength(newStrength);
                        }
                    }
                }
            } else if (old instanceof PrebakedSegment) {
                PrebakedSegment p = (PrebakedSegment) old;
                if (Math.abs(prebakedGain - 1.0f) > 0.001f) {
                    int oldLevel = p.getStepless(); // 0 or 11..59
                    if (oldLevel > 0) {
                        int newLevel = clampInt(Math.round(oldLevel * prebakedGain), 11, 59);
                        if (newLevel != oldLevel) {
                            float nf = 0.3f + (newLevel - 10) * 0.7f / 49f;
                            neu = p.applyAdaptiveScale(nf);
                        }
                    } else {
                        int oldStrength = p.getEffectStrength();
                        int newStrength = stepStrength(oldStrength, prebakedGain);
                        if (newStrength != oldStrength) {
                            neu = p.applyEffectStrength(newStrength);
                        }
                    }
                }
            }

            if (neu != old && !neu.equals(old)) {
                if (out == null) {
                    out = new ArrayList<>(oldSegments);
                }
                out.set(i, neu);
            }
        }

        if (out == null) {
            return composed;
        }
        try {
            VibrationEffect.Composed updated = new VibrationEffect.Composed(out, composed.getRepeatIndex());
            updated.validate();
            return updated;
        } catch (Throwable t) {
            Log.w(TAG, "rebuilt effect invalid; keeping original: " + t);
            return composed;
        }
    }

    private static Object readField(Object target, String name) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name + " on " + target.getClass().getName());
    }

    private static void writeField(Object target, String name, Object value) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name + " on " + target.getClass().getName());
    }

    private static float clampFloat(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static int clampInt(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    /** Strength enums have three steps: LOW(0), MEDIUM(1), STRONG(2). */
    private static int stepStrength(int oldStrength, float gain) {
        if (gain > 1.0f) {
            return Math.min(2, oldStrength + 1);
        }
        if (gain < 1.0f) {
            return Math.max(0, oldStrength - 1);
        }
        return oldStrength;
    }
}
