package android.os.vibrator;

/** Compile-time-only shape of the hidden PrimitiveSegment. */
public final class PrimitiveSegment extends VibrationEffectSegment {
    public PrimitiveSegment(int id, float scale, int delay, int delayType) {}
    public int getPrimitiveId() { return 0; }
    public float getScale() { return 0f; }
    public int getDelay() { return 0; }
    public int getDelayType() { return 0; }
}
