#!/system/bin/sh
# KSU service stage: start the one-shot patcher worker (only one instance).
MODDIR=${0%/*}
PIDFILE=/data/adb/vivo_motor_hal_overdrive.pid

if [ -f "$PIDFILE" ]; then
    old=$(cat "$PIDFILE" 2>/dev/null)
    if [ -n "$old" ] && kill -0 "$old" 2>/dev/null; then
        exit 0
    fi
fi

chmod 755 "$MODDIR/vibpatch" "$MODDIR/worker.sh" 2>/dev/null
"$MODDIR/worker.sh" >/dev/null 2>&1 &
