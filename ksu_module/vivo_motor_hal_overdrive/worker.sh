#!/system/bin/sh
# Watches the vivo vibrator HAL and applies three ARM64 NOP patches in its
# *running* code pages via ptrace POKETEXT.  Nothing is written to /vendor;
# a HAL restart or a real reboot restores the original code.
#
# Patched checks (only valid for the exact OriginOS 7 build tested here):
#   bb34  setAmplitude: reject amplitude > 1.0
#   cb94  compose validation loop 1: reject scale > 1.0
#   ccb0  compose validation loop 2 (supported primitives path): reject scale > 1.0
MODDIR=${0%/*}
LOG=/data/adb/vivo_motor_hal_overdrive.log
PIDFILE=/data/adb/vivo_motor_hal_overdrive.pid
HAL=vendor.vivo.hardware.vibrator.custom.service
BIN="$MODDIR/vibpatch"

echo $$ > "$PIDFILE"
echo "$(date '+%Y-%m-%d %H:%M:%S') worker start pid=$$" >> "$LOG"
last=""

while true; do
    # A KSU disable creates this file in the module directory.
    if [ -f "$MODDIR/disable" ] || [ -f "$MODDIR/remove" ]; then
        set -- $(pidof "$HAL" 2>/dev/null)
        if [ -n "$1" ]; then
            "$BIN" "$1" bb34 5400012c >> "$LOG" 2>&1
            "$BIN" "$1" cb94 54000b2c >> "$LOG" 2>&1
            "$BIN" "$1" ccb0 5400024c >> "$LOG" 2>&1
            echo "$(date '+%H:%M:%S') restored original checks (pid $1)" >> "$LOG"
        fi
        rm -f "$PIDFILE"
        exit 0
    fi

    set -- $(pidof "$HAL" 2>/dev/null)
    p="$1"
    if [ -n "$p" ] && [ "$p" != "$last" ]; then
        ok=1
        "$BIN" "$p" bb34 d503201f >> "$LOG" 2>&1 || ok=0
        "$BIN" "$p" cb94 d503201f >> "$LOG" 2>&1 || ok=0
        "$BIN" "$p" ccb0 d503201f >> "$LOG" 2>&1 || ok=0
        if [ "$ok" = "1" ]; then
            last="$p"
            echo "$(date '+%Y-%m-%d %H:%M:%S') patched HAL pid=$p" >> "$LOG"
        else
            echo "$(date '+%H:%M:%S') patch failed pid=$p (will retry)" >> "$LOG"
        fi
    fi
    sleep 2
done
