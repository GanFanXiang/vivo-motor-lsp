# 验证记录（vivo X Fold3 Pro / V2337A / PD2337，OriginOS 7 / Android 17）

模块：`dev.dsh.vivomotor` v1.3.0（v1.1.4→v1.1.8 为 UI：实时目标值标签、柔和波形试听/高幅度确认、原厂一键恢复、快速档位、FuXiang 署名与可点击酷安主页；v1.2.0 扩展过驱范围；v1.3.0 新增「突破 1.0（KSU）」开关并纠正了未打 HAL 补丁时 amplitude>1 实际被拒的误判；KSU HAL 补丁模块 `vivo_motor_hal_overdrive v1.0.0` 已安装运行）。

## LSPosed 加载

`/data/adb/lspd/log/modules_2026-12-30T03:16:20.508827.log`：

```
03:43:47.851  (system) module loaded in system
03:43:48.100  hooked HalVibration.scaleEffects on api=102 framework=LSPosed 2.2.3
03:43:48.100  hooked overdrive bridges: strength, CompositeEffect.scale, setAmplitude
03:43:48.100  system context ready: android
```

之前 v1.0.1 的 `NoSuchMethodError: getSystemContext()Landroid/content/Context;`（该 ROM 返回类型是协变
`ContextImpl`）已通过反射按方法名调用修复；v1.1.1 之后 context 获取成功，UI 设置能实时被 hook 读到。

## 安全层实测（过驱关闭，默认 130% / 115%）

用 `cmd vibrator_manager synced -u 18 primitives -s 0.45 1 -s 0.54 7 -w 35 -s 0.76 7`
触发 shell 的 `USAGE_TOUCH`：

```
dumpsys vibrator_manager (12-30 03:44:21.073, finished):
played:   [Primitive=CLICK(scale=0.58, pause=0ms), Primitive=TICK(scale=0.70, pause=0ms), Primitive=TICK(scale=0.99, pause=35ms)]
original: [Primitive=CLICK(scale=0.45, pause=0ms), Primitive=TICK(scale=0.54, pause=0ms), Primitive=TICK(scale=0.76, pause=35ms)]
```

`cmd vibrator_manager synced -u 18 oneshot -a 120 160`：

```
12-30 03:44:24.012 finished:
played:   Step=120ms(amplitude=0.72, startTime=-1)
original: Step=120ms(amplitude=0.63, startTime=-1)
```

安全层测试期间 `system_server` 仍为同一 pid；v1.0.1 曾出现直接字节码调用 `getSystemContext()` 的
`NoSuchMethodError`，v1.0.2 已修复并 soft reboot 验证。

## 过驱开关实测（150%，测试后已恢复为关闭）

`settings put secure vivo_motor_lsp_overdrive 1`、`..._overdrive_pct 150` 后通过 shell 触发，LSPosed 日志：

```
03:44:16.254 overdrive strength effectId=51 59 -> 89
03:44:21.077 overdrive composite n=3: 0.58->0.88, 0.70->1.00, 0.99->1.00
03:44:24.142 overdrive amplitude 0.72156864 -> 1.082353
03:44:27.858 overdrive strength effectId=0 59 -> 89
03:44:02.321 overdrive amplitude 1.0 -> 1.5   （vivo.daemonService 的 100ms 波形，ACCESSIBILITY）
```

对应 `dumpsys vibrator_manager` 的结果全部是 `finished`（03:44:21.073、03:44:24.012、03:44:27.856），
没有 `ignored_error_dispatching`，`system_server` pid 16115 保持存活。

### 重要硬件边界（v1.1.1 的失败实验与修复）

- 把 `CompositeEffect.scale` 乘到 >1.0（例如 0.70→1.05、0.98→1.47）时，系统记录
  `ignored_error_dispatching`：原生 dispatcher 拒绝了越界 scale。v1.1.2 起在原语过驱桥接里
  `min(1.0, oldScale × factor)`；v1.1.2+ 同样输入下全部 `finished`，但原语最多只能补到 1.0 满幅。
- 把 HAL 预置强度从 59 提到 89：状态 `finished`，HAL 接受；代码上限 120。
- `VintfHalVibrator$DefaultHalVibrator.setAmplitude(float)` 接收 1.082353 并 `finished`；
  实际振感受厂商驱动限制，不能保证线性增益。
- 早期把 `VibratorController.setAmplitude` 当 hook 点是错的：该机型 HAL 路径是
  `DefaultHalVibrator.setAmplitude → IVibrator.setAmplitude`，不经过 VibratorController。
  v1.1.2 已改 hook 点到 `VintfHalVibrator$DefaultHalVibrator.setAmplitude`。
- 早期重建 `StepSegment` 没复制 `mStepless`/`mStrengthLevel`，会把 vivo 的
  短波形→预置效果转换从 HAL 强度 59 降到 enum 2；v1.0.4 起用反射保留这两个字段。

## UI 验证

- 浅色截图：`research/ui_v114_top.png`、`research/ui_v114_overdrive.png`（跟随系统 light 状态与系统动态取色）
- 深色截图：`research/ui_v114_dark.png`（临时 `cmd uimode night yes` 后自动重建，随后已恢复 `cmd uimode night no`）
- 试听实时标签截图：`research/ui_v115_preview.png`（v1.1.5 显示旧 120 ms 波形标签）。v1.1.6 用 uiautomator dump 确认默认标签为 `试听：原语轻点 → 0.58 / 0.70 / 0.99`、`试听：柔和波形 60 ms → amp 0.36`。
- v1.1.6 UI：120 ms / 160 波形试听在默认/高增益下震感过猛（实测它在增益 115% 时是 0.72、滑条拉高时到 1.0，容易“炸”），因此改为 60 ms / 80 柔和样本（默认目标 ≈ 0.36）；目标 > 0.60 时先弹确认框。
- v1.1.6 原厂恢复实测：点「原厂参数 · 一键恢复」后 `settings list secure` 显示 prim=100、step=100、other=100、lift_prebaked=0、overdrive=0；同一瞬间 dumpsys 的 played 为原值 `CLICK(0.45) / TICK(0.54) / TICK(0.76)`（没有放大），界面见 `research/ui_v116_stock.png`。之后已恢复模块默认 130/115/100、lift=1、overdrive=0。
- v1.1.7 快速档位：轻柔 85/90/100、均衡 130/115/100、清脆 180/140/105、强劲 260/180/110（均 lift=1、overdrive=0）；点档位会同时把 enabled 置 1，当前档位名称实时显示。真机界面验证：`ui_v117_presets_top.png` 拍到「当前档位：强劲」、原语 260%、波形 180% 及「已套用档位：强劲」Toast；随后 `settings list secure` 读到 85/90/100（轻柔档），说明档位按钮可即刻切换（当前值以手机 UI 为准）。
- v1.2.0 扩展过驱实测（04:13，system_server pid 28555，测试时 strong 档 260/180/110，overdrive=1、pct=300）：
  - `overdrive strength effectId=0 59 -> 127`，dumpsys 状态 `finished`；即预置效果 HAL 强度推到有符号 byte 上限 127 被接受。
  - `overdrive amplitude 0.5647059 -> 1.6941178`，dumpsys 状态 `finished`（60ms/80 柔和波形）——**后来证明这是误判**：厂商 HAL 的 `setAmplitude` 对 >1.0 明确返回 `EX_ILLEGAL_ARGUMENT`；dumpsys 的 `finished` 只代表框架任务结束，不代表 HAL 接受了超范围振幅。v1.3.0 去掉补丁时已把 amplitude 限制回 1.0，只有 KSU 补丁后才真正接受 >1.0。
  - 原语 `CompositeEffect.scale` 仍封顶 1.0（>1 会被原生层 `ignored_error_dispatching`，见下）。
  - 测试后已恢复 overdrive=0、overdrive_pct=150；用户选中的「强劲」档（260/180/110）保留。
- 曾修复两次 UI 崩溃：`window.getInsetsController()` 在 `setContentView` 前调用（v1.0.2），
  以及过驱 SeekBar 未赋值导致 `bindListeners` NPE（v1.1.4）。v1.1.4 冷启动后已正常返回 topResumedActivity。
- v1.1.5 UI 验证：冷启动正常，topResumedActivity=dev.dsh.vivomotor/.MainActivity，实拍见 `ui_v115_preview.png`。

## v1.3.0：KSU HAL 内存补丁突破 1.0（2026-12-30 04:24–04:33）

### 定位

- 从设备拉取 `/vendor/bin/hw/vendor.vivo.hardware.vibrator.custom.service`（81600 字节）和 `libVibratorTool.so`。
- `libVibratorTool.so` 的 `VibratorUint::getPrimitiveCombinedData`（0xd14c）把 `CompositeEffect.scale * 100.0f` 写入 event（没有自己拒绝 >1.0）；`VibratorUint::setAmplitude`（0xdb58）把 float * 32767 写内核。
- 真正拒绝在 **vendor 服务的原始 ARM64 代码**里：
  - `0xbb24..0xbb34`：`setAmplitude` 检查 `s8 <=0` 或 `>1.0`，超界走 `AStatus_fromExceptionCode(-3)`（EX_ILLEGAL_ARGUMENT）；把 `0xbb34` 的 `b.gt` NOP 后，直调 `setAmplitude(1.5)` 成功。
  - `0xcb7c..0xcb94` 与 `0xcc98..0xccb0`：`compose` 两个校验循环各自检查 delay/scale 范围；实际走的是第二个循环（`w10=0` 表示有 supported primitives 列表）。**只改 `0xcb94` 不够**；把 **`0xccb0`** 的 `b.gt` 也 NOP 后，直调 `IVibrator.compose(scale=1.5, primitive=CLICK)` 成功；改前抛 `IllegalArgumentException`，`scale=0.8` 改前后都成功。
  - 内存词：`0xbb34` 原 `0x5400012c`；`0xcb94` 原 `0x54000b2c`；`0xccb0` 原 `0x5400024c`；NOP 为 `0xd503201f`。
- 试过 `mount --bind` 原样复制/打过补丁的服务到 `/vendor/bin/hw/...`，init 无法把服务拉起（`init.svc` 停在 `restarting`，连**未修改**的副本也一样），已卸载并恢复原服务；所以最终方案是 **ptrace POKETEXT 改运行中进程的文本页**，而不是文件覆盖。`poke_text.c`（编译为模块内 `vibpatch`）用 `PTRACE_ATTACH` + `PEEKTEXT/POKETEXT`（内核 flush i-cache）+ `PTRACE_DETACH`；`/proc/pid/mem` 写入曾不生效（i-cache 未刷新），PTRACE 才生效。
- 未改 `/vendor` 或任何分区；`/sdcard/viblib` 临时副本已删（`research/viblib` 仅本机分析留档）。

### KSU 模块与实际效果

- 模块：`ksu_module/vivo_motor_hal_overdrive`（`module.prop`、`service.sh`、`worker.sh`、`action.sh`、`vibpatch`、`README.md`），zip `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip`。`ksud module install` 先 staged 到 `modules_update`；因不能整机重启，手动 cp 到 `/data/adb/modules/vivo_motor_hal_overdrive/`、去 `update`、chmod 755 并 `sh service.sh` 启动 worker。
- worker 每 2 秒轮询 `pidof vendor.vivo.hardware.vibrator.custom.service`，pid 变化就重新打三条补丁；日志 `/data/adb/vivo_motor_hal_overdrive.log`。
- 04:29:15 `setprop ctl.restart vendor.vibrator-default` 后新 HAL pid 25787（旧 15858）：worker 自动记录 `patched HAL pid=25787`；直调 `compose(scale=1.5)` 再次 OK。
- 04:32:36 禁用测试：`touch /data/adb/modules/vivo_motor_hal_overdrive/disable` → worker 写回 `5400012c`/`54000b2c`/`5400024c`、删 pidfile、退出；直调 `compose(scale=1.5)` 再次抛异常。04:32:51 移除 disable 并执行 service.sh → worker 重新打补丁，`compose(scale=1.5)` OK。**禁用可恢复已验证。**
- 04:30:46 软重启加载 v1.3.0：system_server pid 31752；worker 仍存活、HAL pid 25787 有补丁。
- 04:31:18 最终正常 framework 路径（v1.3.0，overdrive=1、pct=150、raw_composite=1，强劲档 260/180/110）：`overdrive composite n=1: 1.00->1.50`，dumpsys `finished`（duration 67ms）。补丁前同设置：`ignored_error_dispatching`（04:18:25 / 04:24:51 / 04:25:11）。
- 04:31:25 临时 pct=300：`overdrive amplitude 0.5647059 -> 1.6941178`，dumpsys `finished`（duration 206ms）；之后 pct 恢复 150。
- v1.3.0 UI 已通过 uiautomator dump 确认包含「突破 1.0（需 KSU 原生补丁）」及说明；打开 App 不会重置 overdrive/raw_composite 设置（已测：设置 1 后冷启动 MainActivity，settings 仍为 1）。
- 04:33 开启态测试时：强劲档 260/180/110、`overdrive=1`、`overdrive_pct=150`、`raw_composite=1`；`system_server` pid 31752；HAL pid 25787；worker 运行中。最后再次读取时界面已回到模块默认（130/115/100，overdrive=0，raw_composite=0）；HAL pid、system_server、worker 仍同上且 worker 存活。

## 设备状态（测试完成后）

```
vivo_motor_lsp_enabled=1
vivo_motor_lsp_touch_prim=130   ← 最后读取为模块默认（测试开启态时曾为 260/180/110）
vivo_motor_lsp_touch_step=115
vivo_motor_lsp_other=100
vivo_motor_lsp_lift_prebaked=1
vivo_motor_lsp_overdrive=0       ← 最后读取为关闭
vivo_motor_lsp_overdrive_pct=150
vivo_motor_lsp_raw_composite=0   ← 「突破 1.0（KSU）」最后读取为关闭
```

交付默认是原语 130 / 波形 115 / 其他 100；v1.1.7 的快速档位会一键覆盖这组值（当前以 App 顶部“当前档位”显示为准），所有更改对下一次震动立即生效。

`svc power stayon usb` 已恢复 false；`cmd uimode night` 已恢复 no；临时复制到 `/sdcard` 的 LSPosed DB 快照已删除。

## v1.5.0 排版优化 — 仅构建验证

- 2026-12-30 约 04:48–04:56；手机断开充电。
- 排版 / 显示修改（功能逻辑不变）：
  - 根内边距 20→18dp，卡片内边距 16→18dp、圆角 18→22dp、卡片间距 14→12dp
  - 新的 `summaryView` 胶囊卡移到页头 / 控件之前，文案改为紧凑的「当前生效配置 / 原语 × … · 波形 × … · 其他 × …」，有过驱时追加一行过驱 / 突破状态
  - 新增 `sectionHeader()`：每张卡片标题前加 4dp 强调色竖条（过驱卡用 WARN 色）+ 标题 + 简短说明；预置、整形、试听卡文案压缩去重
  - 滑条当前值改为强调色 14% 透明底的胶囊；过驱滑条关闭时数值透明度 0.42
  - 快速档位按钮：当前生效档位用实心强调色高亮（`refreshPresetStyles()` 随 `updateSummary` 刷新），未选中保持描边；均衡（推荐）/ 强劲等原样
  - 仅 X Fold3 Pro 测试提示改为 WARN 11% 透明底的圆角条；页脚 11.5sp、压缩文案；次级说明行距加大
- `build.ps1` 成功产出 `dist/vivo-motor-lsp-v1.5.0.apk`：versionCode19 / versionName1.5.0，49850 字节，SHA256 `8E4B43A2EB168BF4C243A7DF32975AE4B493E148C0FAD9DFA9BFFD26A1A15161`；v3 签名证书 SHA256 仍为 `99077f00c4c1896545fb39511c39d113594206f630ed2e1d268549664ccec0f9`（可覆盖安装）。
- 开源发布：`README.md` 简体中文为默认说明，`README.en.md` 为英文版，`LICENSE` 为 MIT；发布到 GitHub 前已移除 README 安装命令中的本机 ADB 序列号。
- **未做**：v1.5.0 的真机截图 / 点击回读。待手机连上后安装、打开检查排版；若显示异常，可覆盖安装 v1.3.0 / v1.5.0 由用户确认。

## v1.6.0 自动保存（去除安装后 adb 授权）— 仅构建验证

- 2026-12-30 约 12:40（UTC+8）；手机仍断开 ADB，**未做真机运行验证**。
- 需求：安装后不再需要 `adb shell pm grant ... WRITE_SECURE_SETTINGS`，普通用户只需安装 APK。
- 实现（UI -> system_server）：
  - `MotorModule` 注册动态 `BroadcastReceiver`（action `dev.dsh.vivomotor.action.UPDATE_SETTING`，只允许 `vivo_motor_lsp_*` 键），用 `Settings.Secure.putInt` 以系统身份写入；注册用 `Context.RECEIVER_EXPORTED` + 同签名自定义权限 `dev.dsh.vivomotor.permission.WRITE_TUNING` 保护，接收器只在 `system_server` 存在。
  - `MainActivity.putInt`：若已有旧 `WRITE_SECURE_SETTINGS` 授权则直接写；否则 `sendBroadcast` 到 `android` 包走接收器。`PENDING` 本地映射让 UI 在异步写入期间立即显示新值。
  - 若 700ms 后读回 `Settings.Secure` 与 `PENDING` 不一致（例如更新 hook 后还没软重启、接收器不可用），自动 `su -c "pm grant ...; settings put secure ..."` 兜底，由 root 管理器弹窗允许；仍失败则在界面显示「自动保存失败，请确认 root 管理器允许本 App 后重试」。
  - `AndroidManifest.xml` 增加 `<permission ... WRITE_TUNING protectionLevel=signature>` 与对应 `<uses-permission>`；旧 `WRITE_SECURE_SETTINGS` 声明保留，仅在已获授权时走直接写入路径，不再需要用户手动授予。
  - `loadUi` 的底部提示由 `⚠ 尚未授予 ... adb pm grant` 改为 `✓ 设置自动保存 · 无需 ADB / 手动授权`。
- 构建：`build.ps1` 成功，manifest versionCode20 / versionName1.6.0，`dist/vivo-motor-lsp-v1.6.0.apk` 53946 字节，SHA256 `FCDB76A88487C7B961D592DADC1BB6D8C922AC26413D27562245E940B970A93F`；签名证书 SHA256 不变。
- **待真机验证**：安装 v1.6.0 后软重启 zygote 一次（hook 新增了设置接收器，旧版 hook 没有它）；打开 App 改一个滑条，观察 `/data/adb/lspd/log/modules_*.log` 是否出现 `settings broadcast receiver registered` 与 `remote setting ...`，并确认不弹 adb/pm grant。若广播路径不通，预期 App 自动请求一次 root 权限并走 `su` 兜底；需要在真机上确认授权流程与 UI 状态。
