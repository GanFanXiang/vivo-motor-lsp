package android.os.vibrator;

/** Compile-time-only shape of the hidden vibration segment base class. */
public abstract class VibrationEffectSegment {
    public long getStartTimeMillis() { return 0L; }
}
