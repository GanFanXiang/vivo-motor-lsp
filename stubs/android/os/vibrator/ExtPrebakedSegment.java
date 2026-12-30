package android.os.vibrator;

/** Compile-time-only shape of the hidden ExtPrebakedSegment. */
public final class ExtPrebakedSegment extends VibrationEffectSegment {
    public float getSteplessFloat() { return 0f; }
    public int getEffectStrength() { return 0; }
    public boolean getFixEffectStrengthFlag() { return false; }
    public ExtPrebakedSegment applyAdaptiveScale(float scaleFactor) { return this; }
    public ExtPrebakedSegment applyEffectStrength(int effectStrength) { return this; }
}
