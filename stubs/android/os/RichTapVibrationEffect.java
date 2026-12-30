package android.os;

/** Compile-time-only shape of vivo's RichTap ExtPrebaked effect. Never packaged. */
public class RichTapVibrationEffect {
    public static final class ExtPrebaked extends VibrationEffect {
        public ExtPrebaked(int effectId, int strength) {}
        public int getId() { return 0; }
        public int getScale() { return 0; }
    }
}
