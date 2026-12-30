# Vivo X Fold3 Pro 震动 HAL 过驱补丁 (KSU 模块)

仅适用于 **vivo X Fold3 Pro / V2337A / PD2337 / OriginOS 7** 这个实测版本。
其它版本/机型偏移不同，**不要安装**。

- 通过 ptrace `POKETEXT` 改运行中 `vendor.vivo.hardware.vibrator.custom.service`
  进程的三条指令（`bb34`、`cb94`、`ccb0`），去掉 amplitude/scale > 1.0 的范围校验。
- **不写 /vendor、不写系统分区**；HAL 重启或整机重启后补丁自然消失。
- `service.sh` 启动 `worker.sh`，每 2 秒检查 HAL；HAL 重启后自动重新补丁。
- 日志：`/data/adb/vivo_motor_hal_overdrive.log`

配套 LSPosed 模块：v1.3.0 的「突破 1.0（KSU）」开关。
两个都开启时：原语可到 3.0x，波形 amplitude 可到 3.0，预置强度可到 127。
只开 LSPosed、不开本 KSU 模块时不要启用「突破 1.0」：原语 >1.0 会被 HAL 拒收。

禁用模块（KSU Manager 中点禁用会创建 `disable` 文件）：worker 会把原指令写回并退出。
禁用后建议在 KSU Manager 里重启或软重启 zygote / HAL，再确认恢复。
