# vivo 马达调校（LSPosed 模块）

**简体中文（默认）** · [English](README.en.md)

面向 **vivo X Fold3 Pro（V2337A / PD2337，OriginOS 7，Android 17，API 37）** 的线性马达震动优化模块。
在当前机器的 LSPosed 2.2.3（LibXposed API 102）上验证通过。

作者：**FuXiang** · 酷安主页：<https://www.coolapk.com/u/2055748>（App 内标题下方也有可点击署名）

开源地址：<https://github.com/GanFanXiang/vivo-motor-lsp> · 开源协议：[MIT](LICENSE)

> ⚠ **仅在 vivo X Fold3 Pro（V2337A / PD2337）OriginOS 7 上测试**；其他机型/ROM 未验证（App 内也有同样的提示）。

> 这台机器是越狱模式：**不要整机重启**（会丢临时 root）。更新 LSPosed 模块的 hook 代码后只需软重启：
> `adb shell su -c 'setprop ctl.restart zygote'`。本项目不写任何系统分区：LSPosed 模块只 hook `system_server`；
> 「突破 1.0」由独立的 KSU 模块用 ptrace 内存补丁实现，同样不写 `/vendor` 或任何分区，HAL 重启/整机重启后自然消失。

> ⚠ **v1.6.0 的「突破 1.0（KSU）」必须搭配 `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip`**。只装 APK、不开 KSU 模块时，
> 原语 `scale > 1.0` 会被厂商 HAL 拒收（该次震动整段不播），波形 `setAmplitude > 1.0` 也会被拒。不要在没有 KSU 模块时勾选它。

## 当前版本

- 包名：`dev.dsh.vivomotor`
- 版本：`1.6.0`（versionCode 20）
- 交付 APK：`dist/vivo-motor-lsp-v1.6.0.apk`
- 配套 KSU 模块：`dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip`
- 作用域：仅 `system`（LSPosed 管理器里的「系统框架」）

## 它改了什么

普通整形/过驱的 LSPosed 改动都发生在 `system_server` 内存里。v1.6.0 的「突破 1.0」另需安装 KSU 模块：
KSU 模块用 ptrace 只在运行中的厂商 HAL 进程代码页里写三条 NOP（详见下文），不替换磁盘上的系统文件。

### 1）安全整形层（默认开启，严格在官方 0–1.0 范围内）

Hook `com.android.server.vibrator.HalVibration.scaleEffects(VibrationScaler)`：在 OriginOS 自己完成强度档位/stepless 缩放之后，再对最终效果做轻量整形。

| 项目 | 可调范围 | 默认 | 作用 |
|---|---:|---:|---|
| 原语增益（原语 `PrimitiveSegment.scale`） | 50%–400% | 130% | CLICK / TICK / THUD 等触感原语；最终封顶 1.0 |
| 波形增益（`StepSegment.amplitude`） | 50%–300% | 115% | 未被 vivo 转换的较长 Step 波形；最终封顶 1.0 |
| 其他场景增益 | 50%–250% | 100% | 通知 / 铃声 / 媒体等非触感反馈 usage，默认完全不改 |
| 调节预置效果强度（开关） | 跟随上面的百分比 | 开 | 对 `ExtPrebakedSegment` / `PrebakedSegment` 的 stepless（1.0 / HAL 强度 11..59）做同向缩放；已满的键盘 150 号保持满值，不会过驱 |

触感类 usage：TOUCH(18)、PHYSICAL_EMULATION(34)、HARDWARE_FEEDBACK(50)、ACCESSIBILITY(66)、IME_FEEDBACK(82)、GESTURE_INPUT(98)。其余 usage 走「其他场景增益」。

注意：vivo 的 `StepToPrebakeAdapter` 会把 1–51 ms 的短 Step 波形自动转成预置效果
（例如 25 ms 会变成 `Prebaked=CLICK`），这些短波形不受「波形增益」控制；120 ms 等较长波形才生效。
重建 `StepSegment` 时会保留 `mStepless` / `mStrengthLevel` 两个 transient 字段，避免把 vivo 的转换结果从 HAL 强度 59 意外降到 2。

### 2）实验性过驱 + v1.6.0「突破 1.0（KSU）」

UI 里一张「实验性过驱」卡片，包含：

- **实验性过驱**总开关 + 过驱倍率 100%–300%（默认 150%）
- **突破 1.0（需 KSU 原生补丁）**开关（默认关），打开也会弹出确认框

只开「实验性过驱」、不开「突破 1.0」时，LSPosed 层仍保证普通路径（原语 scale / 波形 amplitude）最多 1.0；
只有同时打开两个开关、并且 KSU 模块已成功打补丁时，才允许超过 1.0（最高 3.0×）：

| 路径 | 无 KSU 补丁 | 有 KSU 补丁 + 打开「突破 1.0」 |
|---|---|---|
| 预置/扩展预置 HAL 强度（`NativeHandler.vibrateWithCallback(..., effectId, strength)`） | 150% 时 59 → 89，HAL 接受且 `finished`；代码封顶 **127**（有符号 byte 正数上限） | 同样封顶 127；与 KSU 补丁无关 |
| 原语 `CompositeEffect.scale` | 厂商 HAL 范围校验拒绝 >1.0（`ignored_error_dispatching`，整段不播）；代码在 1.0 封顶 | 去掉 HAL 校验后 1.0 → 1.50（「强劲」档 + 150%）实测 `finished`，代码最高 3.0 |
| 较长 Step 波形 `setAmplitude(float)` | **厂商 HAL 明确拒绝 >1.0**（此前 v1.2.0 的 `finished` 只说明框架任务结束，不可当作生效证据；现已纠正）；代码在 1.0 封顶 | 300% 时 0.5647 → 1.694 实测 `finished`，代码最高 3.0 |

**KSU 补丁做了什么（只有这个实测的 OriginOS 7 版本适用）：**

- 目标进程：`/vendor/bin/hw/vendor.vivo.hardware.vibrator.custom.service`（`vendor.vibrator-default`）
- 去掉三处上限检查（NOP）：`setAmplitude` 的 `>1.0` 分支（ELF 偏移 `0xbb34`）、`compose` 的两个校验循环里的 `>1.0` 分支（`0xcb94`、`0xccb0`）
- 由 `worker.sh` 每 2 秒检查 HAL pid；HAL 重启后自动重打。日志：`/data/adb/vivo_motor_hal_overdrive.log`
- **不写 /vendor**；HAL 重启或整机重启后补丁消失。KSU 模块目录：`/data/adb/modules/vivo_motor_hal_overdrive/`
- 禁用 KSU 模块（创建 `disable` 文件）时，worker 会把三条原指令写回并退出，已实测恢复后直调 `compose(scale=1.5)` 再次被拒绝。

已知边界与风险：过驱故意越过官方范围，可能造成削波、失真、异响、发热、耗电增加、触发驱动保护，极端情况损坏马达。
HAL 补丁偏移只对这台机器的这个 HAL 二进制有效；系统升级/换 ROM 后不要沿用。**默认关闭，风险自负。**

### 3）界面

- **v1.6.0 原生 View UI：排版 / 显示优化**（约 50 KB，`Activity` + `ScrollView`）：
  - 顶部增加常驻「当前生效配置」胶囊卡（原语 / 波形 / 其他，有过驱时追加过驱与突破状态），不用滚到最后就能看到当前值
  - 每张卡片统一带 4dp 强调色竖条 + 标题 + 一行短说明；卡片圆角 22dp、内边距 18dp，根边距收窄为 18dp，整体更紧凑
  - 滑条当前值改成强调色胶囊；过驱滑条关闭时数值胶囊自动半透明
  - 快速档位当前选中的按钮用强调色高亮（不再只有一行「当前档位」文字），其它保持描边按钮
  - 原来的「未授予权限，请执行 adb pm grant」提示改为「设置自动保存 · 无需 ADB / 手动授权」；测试范围提示保留并改为浅色警示底纹；页脚压缩到 11.5sp
  - 文案精简去重（重复的「立即生效」说明、试听/过驱提示），提示文字行距加大，更容易读

### 4）试听与实时生效

- **v1.6.0 起不需要安装后敲 adb 授权**：App 仍优先在已授权时直接写 `Settings.Secure`；没有 `WRITE_SECURE_SETTINGS` 时，改为发送一条带**同签名自定义权限**保护的广播给 `system_server` 里的模块接收器，由系统身份写入设置。若广播接收器不可用（例如更新 hook 后还没软重启），App 会自动用一次 `su` 兜底（执行 `pm grant` 并写入设置），只需在 root 管理器允许弹窗。设置仍存在 `Settings.Secure`，对下一次震动立即生效，重启后也不会丢。
- 每次震动（包括点「试听」）时，`system_server` 的 hook 都会重新读取 `Settings.Secure`；设好后**下一次震动立即用新参数**，不需要重启或软重启。只有安装新 APK 修改 hook 代码/改 LSPosed 作用域才需要软重启。
- 试听按钮会按当前滑条/过驱开关实际走完整 hook 链路播放。按钮文字与点击后的提示也改成**实时计算目标值**（v1.1.5 起）：默认 `原语轻点 → 0.58 / 0.70 / 0.99`；改任意滑条，标签立刻重算。
- v1.1.6 起，波形试听从原先过猛的 120 ms / 160（≈0.72）改为 **60 ms / 80 的柔和样本**：默认 amplitude ≈ 0.36，仍在 vivo 1–51 ms 转换窗口之外、会真实经过「波形增益」。当当前设置算出的目标幅度 > 0.60（例如把波形增益拉高或开过驱）时，会先弹出确认框，不会一点就震得发麻。
- 注意 vivo 会把 1–51 ms 的短 Step 波形自动转成预置效果；这些短波形不受「波形增益」直接控制（试听样本特意取 60 ms 以进入 Step 路径）。
- **原厂参数 · 一键恢复**：把启用保持为开、原语/波形/其他全部设为 100%、预置强度调节关闭、过驱关闭。此时模块仍加载，但每个 hook 都是恒等变换，震动效果与出厂原厂一致。旁边「模块默认」才是恢复本模块的推荐值（130/115/100、预置调节开、过驱关）。
- **快速档位（v1.1.7）**：顶部新增一键档位，套用整套参数并自动启用模块、关闭过驱；界面显示“当前档位”，改任意滑条即显示“自定义”。四档如下：

| 档位 | 原语 | 波形 | 其他场景 | 预置调节 | 适合 |
|---|---:|---:|---:|---|---|
| 轻柔 | 85% | 90% | 100% | 开 | 想更安静、减弱触感 |
| 均衡（推荐，默认） | 130% | 115% | 100% | 开 | 日常默认，更清脆跟手 |
| 清脆 | 180% | 140% | 105% | 开 | 弱原语补到接近/达到满幅 |
| 强劲 | 260% | 180% | 110% | 开 | 官方范围内尽量拉满（可能偏重） |

## 安装状态

- 手机上最后一次已安装并加载的是 **v1.3.0**（04:30:46 软重启后，`system_server` pid 31752），LSPosed 已启用该模块，作用域只添加 `system`。
- **v1.6.0 已成功构建但尚未安装到手机**：手机仍断开充电，自动保存通道与排版未做真机验证。v1.6.0 修改了 hook（新增设置广播接收器），更新 APK 后需要软重启 zygote 一次让新 hook 生效。
- KSU 模块 **vivo_motor_hal_overdrive v1.0.0** 已安装在 `/data/adb/modules/vivo_motor_hal_overdrive/`，worker 已运行并自动补丁当前 HAL（pid 25787，04:32:51 重启用后验证）；手动重启 HAL 后 worker 自动重打也已验证。
- 最终读取的手机状态：`touch_prim=130`、`touch_step=115`、`other=100`、`lift_prebaked=1`（模块默认，界面中已从「强劲」恢复为默认）；`overdrive=0`、`overdrive_pct=150`、`raw_composite=0`（两个过驱开关都关着，安全默认）。要体验突破 1.0，在 App 里打开「实验性过驱」后，再打开「突破 1.0（KSU）」并确认即可，设置立即生效。
- 交付默认（点「模块默认」后）：启用=1，原语=130%，波形=115%，其他=100%，预置调节=开，**过驱=关**，过驱倍率=150%，**突破 1.0=关**。之后可以点顶部快速档位或拖滑条即时切档；以 App 界面显示为当前值。

## 重新安装 / 更新

```powershell
$adb = 'adb'   # 改成你的 adb 实际路径
& $adb install -r .\dist\vivo-motor-lsp-v1.6.0.apk
# 不需要 pm grant / WRITE_SECURE_SETTINGS 授权。
# v1.6.0 更新了 hook 代码，首次升级后只做软重启（不要用 adb reboot）：
& $adb shell su -c "setprop ctl.restart zygote"
```

在 LSPosed 管理器打开模块并只勾选「系统框架」；如果在管理器中改了启用/作用域，同样用软重启让 `system_server` 重新加载。

**KSU 模块安装**：在 KSU 管理器中选择 `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip` 安装（正常流程是安装到 `modules_update`，下次开机会激活）。
本机因为越狱模式不能整机重启，安装后把 `modules_update/vivo_motor_hal_overdrive/` 的内容复制到
`/data/adb/modules/vivo_motor_hal_overdrive/`、删掉 `update` 标记、`chmod 755` 后执行 `sh .../service.sh` 启动 worker。
以后重新越狱 / KSU 服务阶段会再次执行 `service.sh`（它只负责拉起 worker；若没运行，也可在 KSU 管理器点本模块 Action 或手动执行同一条命令）。
查看是否已打上：`su -c 'tail -20 /data/adb/vivo_motor_hal_overdrive.log'`。

## 卸载 / 恢复

1. 先把 App 里「突破 1.0（KSU）」和「实验性过驱」都关掉（避免 HAL 补丁没了之后原语 >1.0 被拒导致不震）。
2. KSU 管理器禁用 `vivo_motor_hal_overdrive` 模块（等价于创建 `/data/adb/modules/vivo_motor_hal_overdrive/disable`）：
   worker 会在 2 秒内把三条原指令写回并退出，已实测恢复后 `compose(scale=1.5)` 重新被 HAL 拒绝。
   不需要额外重启 HAL：worker 自己会在内存中还原。没有 KSU 管理器时，也可用 `su -c 'touch /data/adb/modules/vivo_motor_hal_overdrive/disable'` 触发同一流程。
3. LSPosed 管理器里停用模块，软重启即可完全恢复原厂 `system_server` 行为。
4. 可选清除设置键：`adb shell settings delete secure vivo_motor_lsp_enabled` 等（共 8 个 `vivo_motor_lsp_*` 键，含 `raw_composite`）。
5. 本项目从未改写 `/system`、vendor、boot 分区，卸载不需要刷任何镜像。

## 文件

| 路径 | 说明 |
|---|---|
| `dist/vivo-motor-lsp-v1.6.0.apk` | 最终 APK（原生 View UI + 排版优化，含「突破 1.0（KSU）」开关；已构建，未真机安装） |
| `dist/vivo-motor-lsp-v1.6.0-src.zip` | 可复现源码包（含 build.ps1 / src / stubs / libs / ksu_module / tools） |
| `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip` | KSU 模块：内存补丁 HAL，去掉 1.0 上限校验（只适用于这台机器的 HAL 版本） |
| `ksu_module/vivo_motor_hal_overdrive/` | KSU 模块源码：`module.prop`、`service.sh`、`worker.sh`、`action.sh`、`vibpatch`、`README.md` |
| `tools/poke_text.c` | ARM64 ptrace POKETEXT 补丁工具源码（KSU 模块里的 `vibpatch` 就是它编译的） |
| `tools/DirectComposeTest.java` | 绕过 framework 直调厂商 `IVibrator` 的验证工具 |
| `src/main/java/dev/dsh/vivomotor/MotorModule.java` | LibXposed 入口 + 4 个 hook（整形 + 3 个过驱桥接） |
| `src/main/java/dev/dsh/vivomotor/EffectTuner.java` | 安全整形逻辑（原语 / Step / ExtPrebaked / Prebaked / RichTap） |
| `src/main/java/dev/dsh/vivomotor/TuningConfig.java` | 设置键、范围、默认值 |
| `src/main/java/dev/dsh/vivomotor/MainActivity.java` | v1.6.0 原生 View 设置界面（排版优化）+ 试听 + 过驱/突破确认框 |
| `stubs/` | 仅编译期的隐藏 API 桩，**不会打进 APK** |
| `research/VERIFICATION.md` | 本机 dumpsys / 过驱日志验证记录 |
| `research/ui_v115_preview.png` | v1.1.5 实时目标值试听按钮截图（旧 120 ms 标签） |
| `research/ui_v116_stock.png` | v1.1.6 点「原厂参数 · 一键恢复」后的 100% / 预置关 / 过驱关界面 |
| `research/ui_v117_presets_top.png` | v1.1.7 顶部「快速档位」卡片与已套用档位提示 |
| `research/ui_v114_top.png`、`ui_v114_overdrive.png`、`ui_v114_dark.png` | 浅色/过驱卡片/深色截图 |

## 从源码构建

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File D:\DeepSeek\vivo-motor-lsp\build.ps1
```

需要 `D:\DeepSeek\toolchain\jdk25`、Android SDK build-tools 37.0.0、platform android-37.0、`libs/` 内的 LibXposed API 102 jar，以及 `tools/vivomotor.jks`（测试签名）。构建无需 Gradle，也不依赖 /system 或设备。

## 兼容性说明

只在这台 **vivo X Fold3 Pro（V2337A / PD2337）OriginOS 7 / Android 17 / LSPosed 2.2.3** 上测试。Hook 目标
`HalVibration.scaleEffects`、`VibratorScaler` 的字段/签名和 `VibratorManagerService$NativeHandler` 均为这台机器
`services.jar` 的实现；其他 OriginOS 版本/机型如方法有差异，模块会记录安装失败而不会改任何分区。
