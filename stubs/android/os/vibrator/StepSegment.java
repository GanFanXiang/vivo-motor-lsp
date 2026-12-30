package android.os.vibrator;

/** Compile-time-only shape of the hidden StepSegment. */
public final class StepSegment extends VibrationEffectSegment {
    public StepSegment(float amplitude, int duration, long startTimeMillis) {}
    public float getAmplitude() { return 0f; }
    public long getDuration() { return 0L; }
    public float getStepless() { return -1f; }
    public int getEffectStrength() { return 2; }
    public StepSegment applyEffectStrength(int effectStrength) { return this; }
}
