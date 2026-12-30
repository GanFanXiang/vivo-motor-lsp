# vivo Motor Tuning (LSPosed module)

[简体中文（默认）](README.md) · **English**

Linear-actuator haptic tuning for **vivo X Fold3 Pro (V2337A / PD2337, OriginOS 7, Android 17, API 37)**.
Verified on this device with LSPosed 2.2.3 (LibXposed API 102).

Author: **FuXiang** · Coolapk: <https://www.coolapk.com/u/2055748> (the app also shows a clickable credit).

Source: <https://github.com/GanFanXiang/vivo-motor-lsp> · License: [MIT](LICENSE)

> ⚠ **Tested only on vivo X Fold3 Pro (V2337A / PD2337) with OriginOS 7.** Other models/ROMs are untested; the app shows the same notice.

> This device uses a late-loaded jailbreak: **do not do a full reboot** (it would lose temporary root). To reload the LSPosed hook code, soft-restart zygote only:
> `adb shell su -c 'setprop ctl.restart zygote'`. Nothing here writes to system partitions: the LSPosed module only hooks `system_server`, and the optional KSU module applies an in-memory ptrace patch to the vendor vibrator HAL (no `/vendor` writes; the patch disappears on a HAL or system restart).

> ⚠ **The v1.6.0 "Break 1.0 (KSU)" switch requires `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip`.** With only the APK, primitive `scale > 1.0` is rejected by the vendor HAL (the whole primitive vibration may be dropped), and waveform `setAmplitude > 1.0` is rejected too. Do not enable that switch without the KSU module.

## Current version

- Package: `dev.dsh.vivomotor`
- Version: `1.6.0` (versionCode 20)
- APK: `dist/vivo-motor-lsp-v1.6.0.apk`
- Compatible KSU module: `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip`
- LSPosed scope: `system` only (System Framework)

## What it changes

Normal shaping and overdrive run in `system_server` memory. The v1.6.0 "Break 1.0" feature additionally needs the KSU module; it only patches code pages of the running vendor HAL through ptrace and does not replace files on disk.

### 1) Safe shaping (on by default, strictly inside the official 0–1.0 range)

Hook point: `com.android.server.vibrator.HalVibration.scaleEffects(VibrationScaler)` — after OriginOS applies its own strength scaling, a light amount of final shaping is applied.

| Item | Range | Default | Effect |
|---|---:|---:|---|
| Primitive gain (`PrimitiveSegment.scale`) | 50%–400% | 130% | CLICK / TICK / THUD etc.; final value capped at 1.0 |
| Waveform gain (`StepSegment.amplitude`) | 50%–300% | 115% | Longer Step waveforms not converted by vivo; final value capped at 1.0 |
| Other-scene gain | 50%–250% | 100% | Notifications, ringtone, media etc.; default leaves them untouched |
| Tune prebaked strength (switch) | follows the percentages above | on | Scales stepless `ExtPrebakedSegment` / `PrebakedSegment` within the vendor's 1.0 / HAL strength 11..59 range; already-full keyboard effect 150 stays at full |

Haptic usages: TOUCH(18), PHYSICAL_EMULATION(34), HARDWARE_FEEDBACK(50), ACCESSIBILITY(66), IME_FEEDBACK(82), GESTURE_INPUT(98). Other usages use the "other-scene" gain.

vivo's `StepToPrebakeAdapter` converts 1–51 ms short Step waveforms into prebaked effects (e.g. 25 ms becomes `Prebaked=CLICK`), so those are not controlled by the waveform gain. Rebuilding `StepSegment` preserves the `mStepless` / `mStrengthLevel` transient fields, avoiding an accidental drop from HAL strength 59 to 2.

### 2) Experimental overdrive + v1.6.0 "Break 1.0 (KSU)"

The app has an "Experimental overdrive" card with:

- an **Experimental overdrive** master switch and a 100%–300% gain slider (default 150%);
- a **Break 1.0 (KSU native patch required)** switch (off by default), also behind a confirmation dialog.

With only "Experimental overdrive" enabled, primitive scale and waveform amplitude are still capped at 1.0. Values above 1.0 (up to 3.0×) require both switches and a successfully patched vendor HAL:

| Path | Without KSU patch | With KSU patch + "Break 1.0" |
|---|---|---|
| Prebaked / ExtPrebaked HAL strength (`NativeHandler.vibrateWithCallback(..., effectId, strength)`) | 59 → 89 at 150%; HAL accepts and reports `finished`; code caps at **127** (positive signed-byte max) | Same cap of 127; independent of the KSU patch |
| Primitive `CompositeEffect.scale` | Vendor HAL rejects >1.0 (`ignored_error_dispatching`, the whole effect is dropped); code caps at 1.0 | With the HAL check removed: 1.0 → 1.50 at the "Strong" preset + 150% overdrive reports `finished`; code caps at 3.0 |
| Longer Step waveform `setAmplitude(float)` | **Vendor HAL rejects >1.0.** Earlier v1.2.0 "finished" output only meant the framework task ended; that claim has been corrected. Code caps at 1.0 | At 300% overdrive: 0.5647 → 1.694 reports `finished`; code caps at 3.0 |

**What the KSU patch does (only for the tested OriginOS 7 build):**

- Target process: `/vendor/bin/hw/vendor.vivo.hardware.vibrator.custom.service` (`vendor.vibrator-default`)
- Removes three upper-bound checks (NOP): `setAmplitude`'s `>1.0` branch (ELF offset `0xbb34`) and the `>1.0` branches in both `compose` validation loops (`0xcb94`, `0xccb0`)
- `worker.sh` checks the HAL PID every 2 seconds and re-applies the patch after a HAL restart. Log: `/data/adb/vivo_motor_hal_overdrive.log`
- **No `/vendor` writes.** The patch is lost on a HAL or system restart. KSU module directory: `/data/adb/modules/vivo_motor_hal_overdrive/`
- Disabling the KSU module (creating `disable`) makes the worker write the three original instructions back and exit. Verified: after restoring, a direct `compose(scale=1.5)` is rejected again.

Risks: overdrive deliberately exceeds official limits and may cause clipping, distortion, buzzing, heat, extra battery drain, driver protection, or in extreme cases actuator damage. The HAL patch offsets are valid only for this specific vendor HAL binary; do not use them after a system update or on another ROM. **Off by default; use at your own risk.**

### 3) UI

- v1.6.0 uses the tiny native View UI (an `Activity` + `ScrollView`, about 50 KB) and improves layout and readability:
  - A compact "current effective configuration" pill card at the top shows primitive / waveform / other values and overdrive / Break 1.0 state without scrolling to the bottom.
  - Every card has a 4dp accent bar, a title and a short one-line hint; cards use 22dp corners and 18dp padding, with 18dp root margins for a tighter layout.
  - Slider values are shown in an accent-tinted capsule; the overdrive value becomes semi-transparent while overdrive is off.
  - The active quick-preset button is highlighted with the accent color; other presets stay outlined.
  - The test-scope notice uses a soft warning-tinted rounded banner; footer text is 11.5sp and some repetitive copy was shortened.

### 4) Audition and live settings

- **v1.6.0 no longer requires an adb grant after installation**: if it already holds `WRITE_SECURE_SETTINGS`, the app writes `Settings.Secure` directly as before. Otherwise it sends a broadcast protected by a same-signature custom permission to a small receiver inside the `system_server` module, which writes the values with system identity. If that receiver is not available yet (for example right after updating the hook without a soft restart), the app falls back to one automatic `su` command (`pm grant` plus the writes); just allow the root-manager prompt. Settings still live in `Settings.Secure`, apply on the next vibration, and survive a reboot.
- Every vibration (including the audition buttons) re-reads `Settings.Secure`, so **the next vibration uses new settings immediately**; only new hook code / LSPosed scope changes need a soft zygote restart.
- Audition buttons show their real target values and are computed from the current sliders/switches. The primitive sample is CLICK .45 / TICK .54 / TICK .76 (last has a 35 ms delay).
- The gentle waveform sample is **60 ms / 80** raw (about 0.31 raw; ~0.36 at default gain). Targets above 0.60 ask for confirmation first.
- **Restore stock** sets enabled=1, all gains=100%, prebaked tuning off, overdrive off and Break 1.0 off. **Module defaults** restores 130/115/100 with prebaked tuning on.
- **Quick presets** (buttons at the top): Light 85/90/100, Balanced (recommended default) 130/115/100, Crisp 180/140/105, Strong 260/180/110. All set lift=1 and disable overdrive; the current preset is highlighted. Moving a slider shows "Custom".

## Installation status

- Last device-installed/loaded version: **v1.3.0** (after the 04:30:46 soft restart; `system_server` pid 31752); LSPosed enabled with scope `system` only.
- **v1.6.0 builds successfully but has not been installed on the phone yet**: the phone is still disconnected for charging, so the automatic-save channel and the new layout have not been tested on the device. v1.6.0 changed the hooks (new settings broadcast receiver); after installing the APK, soft-restart zygote once so the new hook is loaded.
- KSU module **vivo_motor_hal_overdrive v1.0.0** is installed under `/data/adb/modules/vivo_motor_hal_overdrive/`; its worker is running and patched current HAL pid 25787. After manually restarting the HAL worker automatically re-patched the new PID.
- On the device, the final observed settings were module defaults 130/115/100 with overdrive off and Break 1.0 off (the safe defaults). Turn on "Experimental overdrive" first, then "Break 1.0 (KSU)" to try values above 1.0.

## Reinstall / update

```powershell
$adb = 'adb'   # change to your adb path
& $adb install -r .\dist\vivo-motor-lsp-v1.6.0.apk
# No pm grant / WRITE_SECURE_SETTINGS needed.
# v1.6.0 changed the hook code; for this first upgrade soft-restart zygote (do not use adb reboot):
& $adb shell su -c "setprop ctl.restart zygote"
```

Enable the module in LSPosed Manager with only "System Framework" checked. After changing that enable state or scope, soft-restart zygote so `system_server` reloads the module.

**KSU module installation:** choose `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip` in KernelSU Manager (normal flow places it in `modules_update`; it activates on next boot). Because this jailbroken device cannot do full reboots, we copied its contents to `/data/adb/modules/vivo_motor_hal_overdrive/`, removed the `update` marker, `chmod 755`, then ran `sh .../service.sh` to start the worker. On a later re-jailbreak/KSU service stage `service.sh` starts the worker again; if not running, use the module's Action in KSU Manager or run the same command manually. Check status with `su -c 'tail -20 /data/adb/vivo_motor_hal_overdrive.log'`.

## Uninstall / restore

1. Turn off both "Break 1.0 (KSU)" and "Experimental overdrive" in the app first (so primitive values >1.0 are not rejected after the HAL patch is removed).
2. Disable `vivo_motor_hal_overdrive` in KSU Manager (equivalent to creating `/data/adb/modules/vivo_motor_hal_overdrive/disable`). The worker writes the three original instructions back and exits within 2 seconds; verified that `compose(scale=1.5)` is rejected again afterwards. Without KSU Manager you can run `su -c 'touch /data/adb/modules/vivo_motor_hal_overdrive/disable'` to trigger the same flow. No extra HAL restart is needed.
3. Disable the LSPosed module and soft-restart to fully restore stock `system_server` behaviour.
4. Optionally delete the secure settings: `adb shell settings delete secure vivo_motor_lsp_enabled` etc. (8 `vivo_motor_lsp_*` keys including `raw_composite`).
5. This project never modifies `/system`, vendor or boot partitions; uninstalling needs no image flashing.

## Files

| Path | Description |
|---|---|
| `dist/vivo-motor-lsp-v1.6.0.apk` | Final APK (native View UI with layout improvements, including Break 1.0) |
| `dist/vivo-motor-lsp-v1.6.0-src.zip` | Reproducible source archive |
| `dist/vivo-motor-hal-overdrive-v1.0.0-ksu.zip` | KSU module: in-memory HAL patch removing the 1.0 upper-bound checks |
| `ksu_module/vivo_motor_hal_overdrive/` | KSU module source: `module.prop`, `service.sh`, `worker.sh`, `action.sh`, `vibpatch`, `README.md` |
| `tools/poke_text.c` | ARM64 ptrace POKETEXT helper source (the module's `vibpatch` is compiled from it) |
| `tools/DirectComposeTest.java` | Verification helper that calls the vendor `IVibrator` directly, bypassing framework |
| `src/main/java/dev/dsh/vivomotor/MotorModule.java` | LibXposed entry + 4 hooks (shaping + 3 overdrive bridges) |
| `src/main/java/dev/dsh/vivomotor/EffectTuner.java` | Safe shaping logic |
| `src/main/java/dev/dsh/vivomotor/TuningConfig.java` | Settings keys, ranges, defaults |
| `src/main/java/dev/dsh/vivomotor/MainActivity.java` | v1.6.0 native View UI with layout improvements, audition and confirmation dialogs |
| `stubs/` | Compile-time hidden-API shims; **not packaged in the APK** |
| `research/VERIFICATION.md` | Device dumpsys / overdrive / KSU verification notes |
| `research/ui_*.png` | Screenshots of earlier UI versions |

## Build from source

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

Requires `D:\DeepSeek\toolchain\jdk25` (edit `build.ps1` paths), Android SDK build-tools 37.0.0, platform android-37.0, LibXposed API 102 jars under `libs/`, and the test signing key `tools/vivomotor.jks`. There is no Gradle dependency; `/system` and a device are not needed.

## Compatibility

Tested only on this **vivo X Fold3 Pro (V2337A / PD2337), OriginOS 7 / Android 17 / LSPosed 2.2.3**. Hook targets (`HalVibration.scaleEffects`, `VibratorScaler` fields and `VibratorManagerService$NativeHandler`) follow this device's `services.jar`; if another ROM lacks them, the module logs an install failure without modifying any partition. The KSU patch is tied to this exact HAL binary.
