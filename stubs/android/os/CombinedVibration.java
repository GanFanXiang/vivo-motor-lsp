package android.os;

/** Compile-time-only shape of the hidden transform API used inside system_server. */
public abstract class CombinedVibration {
    public abstract <ParamT> CombinedVibration transform(VibrationEffect.Transformation<ParamT> transformation, ParamT param);
    public abstract String toDebugString();
}
