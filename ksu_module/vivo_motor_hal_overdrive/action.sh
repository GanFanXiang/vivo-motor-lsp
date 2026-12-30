#!/system/bin/sh
# Optional KSU Manager "Action" button: restart/check the patcher worker.
MODDIR=${0%/*}
LOG=/data/adb/vivo_motor_hal_overdrive.log
sh "$MODDIR/service.sh"
sleep 3
echo "=== vivo motor HAL patcher ==="
tail -n 12 "$LOG" 2>/dev/null
echo "HAL pid: $(pidof vendor.vivo.hardware.vibrator.custom.service 2>/dev/null)"
