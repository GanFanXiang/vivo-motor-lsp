package android.os;

import android.os.vibrator.VibrationEffectSegment;
import java.util.List;

/** Compile-time-only shape of the hidden API18 pieces used by EffectTuner. Never packaged. */
public abstract class VibrationEffect {
    public interface Transformation<P> {
        VibrationEffect transform(VibrationEffect effect, P param);
    }

    public static class Composed extends VibrationEffect {
        public Composed(List<? extends VibrationEffectSegment> segments, int repeatIndex) {}
        public List<VibrationEffectSegment> getSegments() { return null; }
        public int getRepeatIndex() { return -1; }
        public void validate() {}
    }
}
