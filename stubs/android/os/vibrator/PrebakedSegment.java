package android.os.vibrator;

/** Compile-time-only shape of the hidden PrebakedSegment. */
public final class PrebakedSegment extends VibrationEffectSegment {
    public int getStepless() { return 0; }
    public int getEffectStrength() { return 0; }
    public PrebakedSegment applyAdaptiveScale(float scaleFactor) { return this; }
    public PrebakedSegment applyEffectStrength(int effectStrength) { return this; }
}
