package dev.dsh.vivomotor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.util.Locale

private const val TEST_WAVE_MS = 60L
private const val TEST_WAVE_RAW_AMP = 80
private const val TEST_WAVE_CONFIRM_ABOVE = 0.60f
private const val AUTHOR_URL = "https://www.coolapk.com/u/2055748"

/**
 * v1.4.0 UI.  The visual layer is Jetpack Compose with COUI-Kit 17.0.2
 * (ColorOS 17-style groups, rows, switches, sliders, buttons and dialogs).
 * All settings still live in Settings.Secure so the LSPosed hook picks them up
 * on the very next vibration without a restart.
 */
class MainActivity : ComponentActivity() {
    private var uiState by mutableStateOf(UiState())
    private var actionMessage by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        uiState = loadUi()
        setContent {
            CouiTheme(darkTheme = isSystemInDarkTheme()) {
                MotorScreen(
                    state = uiState,
                    actionMessage = actionMessage,
                    onEnabled = { setEnabled(it) },
                    onLift = { setLift(it) },
                    onPrim = { setGain(TuningConfig.K_TOUCH_PRIM, it) },
                    onStep = { setGain(TuningConfig.K_TOUCH_STEP, it) },
                    onOther = { setGain(TuningConfig.K_OTHER, it) },
                    onOverdriveOn = { setOverdrive(true) },
                    onOverdriveOff = { setOverdrive(false) },
                    onOverdrivePct = { setGain(TuningConfig.K_OVERDRIVE_PCT, it) },
                    onBreakOne = { setBreakOne(it) },
                    onPreset = { name, p, s, o, lift -> applyPreset(name, p, s, o, lift) },
                    onResetDefaults = { resetDefaults() },
                    onRestoreStock = { restoreStockPreset() },
                    onRefresh = { refresh() },
                    onPrimTest = { testPrimitive() },
                    onWaveTest = { playWaveformTest(it) },
                    onAuthor = { openAuthor() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        uiState = loadUi()
    }

    private fun loadUi(): UiState {
        val enabled = getInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED) != 0
        val prim = clamp(getInt(TuningConfig.K_TOUCH_PRIM, TuningConfig.DEFAULT_TOUCH_PRIM), TuningConfig.MIN_TOUCH_PRIM, TuningConfig.MAX_TOUCH_PRIM)
        val step = clamp(getInt(TuningConfig.K_TOUCH_STEP, TuningConfig.DEFAULT_TOUCH_STEP), TuningConfig.MIN_TOUCH_STEP, TuningConfig.MAX_TOUCH_STEP)
        val other = clamp(getInt(TuningConfig.K_OTHER, TuningConfig.DEFAULT_OTHER), TuningConfig.MIN_OTHER, TuningConfig.MAX_OTHER)
        val lift = getInt(TuningConfig.K_LIFT_PREBAKED, TuningConfig.DEFAULT_LIFT_PREBAKED) != 0
        val overdrive = getInt(TuningConfig.K_OVERDRIVE, TuningConfig.DEFAULT_OVERDRIVE) != 0
        val pct = clamp(getInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT), TuningConfig.MIN_OVERDRIVE_PCT, TuningConfig.MAX_OVERDRIVE_PCT)
        val breakOne = getInt(TuningConfig.K_RAW_COMPOSITE, 0) != 0
        val granted = checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        return UiState(enabled, prim, step, other, lift, overdrive, pct, breakOne, granted)
    }

    private fun getInt(key: String, def: Int): Int = try {
        Settings.Secure.getInt(contentResolver, key, def)
    } catch (t: Throwable) {
        def
    }

    private fun putInt(key: String, value: Int) {
        try {
            Settings.Secure.putInt(contentResolver, key, value)
            actionMessage = "已保存并即时生效"
        } catch (t: Throwable) {
            actionMessage = "写入失败：${t.message}"
            Toast.makeText(this, "写入设置失败：${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun setEnabled(value: Boolean) { putInt(TuningConfig.K_ENABLED, if (value) 1 else 0); uiState = loadUi() }
    private fun setLift(value: Boolean) { putInt(TuningConfig.K_LIFT_PREBAKED, if (value) 1 else 0); uiState = loadUi() }
    private fun setGain(key: String, value: Int) { putInt(key, value); uiState = loadUi() }
    private fun setBreakOne(value: Boolean) { putInt(TuningConfig.K_RAW_COMPOSITE, if (value) 1 else 0); uiState = loadUi() }

    private fun setOverdrive(on: Boolean) {
        if (on) {
            putInt(TuningConfig.K_OVERDRIVE, 1)
        } else {
            putInt(TuningConfig.K_OVERDRIVE, 0)
            // The KSU >1.0 path is only meaningful together with overdrive.
            // Turning overdrive off also drops the break-1.0 switch to a safe state.
            putInt(TuningConfig.K_RAW_COMPOSITE, 0)
        }
        uiState = loadUi()
    }

    private fun applyPreset(name: String, p: Int, s: Int, o: Int, lift: Boolean) {
        putInt(TuningConfig.K_ENABLED, 1)
        putInt(TuningConfig.K_TOUCH_PRIM, p)
        putInt(TuningConfig.K_TOUCH_STEP, s)
        putInt(TuningConfig.K_OTHER, o)
        putInt(TuningConfig.K_LIFT_PREBAKED, if (lift) 1 else 0)
        putInt(TuningConfig.K_OVERDRIVE, 0)
        putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT)
        putInt(TuningConfig.K_RAW_COMPOSITE, 0)
        uiState = loadUi()
        actionMessage = "已套用档位：$name"
        Toast.makeText(this, "已套用档位：$name", Toast.LENGTH_SHORT).show()
    }

    private fun resetDefaults() {
        putInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED)
        putInt(TuningConfig.K_TOUCH_PRIM, TuningConfig.DEFAULT_TOUCH_PRIM)
        putInt(TuningConfig.K_TOUCH_STEP, TuningConfig.DEFAULT_TOUCH_STEP)
        putInt(TuningConfig.K_OTHER, TuningConfig.DEFAULT_OTHER)
        putInt(TuningConfig.K_LIFT_PREBAKED, TuningConfig.DEFAULT_LIFT_PREBAKED)
        putInt(TuningConfig.K_OVERDRIVE, TuningConfig.DEFAULT_OVERDRIVE)
        putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT)
        putInt(TuningConfig.K_RAW_COMPOSITE, 0)
        uiState = loadUi()
        actionMessage = "已恢复模块推荐默认值：原语 ×1.30 / 波形 ×1.15 / 其他 ×1.00"
    }

    private fun restoreStockPreset() {
        putInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED)
        putInt(TuningConfig.K_TOUCH_PRIM, 100)
        putInt(TuningConfig.K_TOUCH_STEP, 100)
        putInt(TuningConfig.K_OTHER, 100)
        putInt(TuningConfig.K_LIFT_PREBAKED, 0)
        putInt(TuningConfig.K_OVERDRIVE, 0)
        putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT)
        putInt(TuningConfig.K_RAW_COMPOSITE, 0)
        uiState = loadUi()
        actionMessage = "已恢复原厂参数：所有增益 100%，预置调节/过驱关闭（模块保持启用但不再改变震动）"
    }

    private fun refresh() {
        uiState = loadUi()
        actionMessage = "已重新读取当前设置"
    }

    private fun vibrator(): Vibrator =
        (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator

    private fun testPrimitive() {
        try {
            val v = vibrator()
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.45f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.54f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.76f, 35)
                .compose()
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            actionMessage = "已触发原语试听 · 当前设置下 scale ≈ " +
                fmt2(effectivePrimitive(0.45f, uiState)) + " / " +
                fmt2(effectivePrimitive(0.54f, uiState)) + " / " +
                fmt2(effectivePrimitive(0.76f, uiState))
        } catch (t: Throwable) {
            actionMessage = "试听失败：$t"
        }
    }

    private fun playWaveformTest(target: Float) {
        try {
            val v = vibrator()
            val effect = VibrationEffect.createOneShot(TEST_WAVE_MS, TEST_WAVE_RAW_AMP)
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            actionMessage = "已触发 60 ms 柔和波形试听 · 当前设置下 amplitude ≈ " + fmt2(target)
        } catch (t: Throwable) {
            actionMessage = "试听失败：$t"
        }
    }

    private fun openAuthor() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AUTHOR_URL)))
        } catch (t: Throwable) {
            Toast.makeText(this, "没有可用浏览器，主页：$AUTHOR_URL", Toast.LENGTH_LONG).show()
        }
    }

    private fun clamp(v: Int, min: Int, max: Int): Int = when {
        v < min -> min
        v > max -> max
        else -> v
    }

}

data class UiState(
    val enabled: Boolean = true,
    val prim: Int = TuningConfig.DEFAULT_TOUCH_PRIM,
    val step: Int = TuningConfig.DEFAULT_TOUCH_STEP,
    val other: Int = TuningConfig.DEFAULT_OTHER,
    val lift: Boolean = TuningConfig.DEFAULT_LIFT_PREBAKED != 0,
    val overdrive: Boolean = false,
    val overdrivePct: Int = TuningConfig.DEFAULT_OVERDRIVE_PCT,
    val breakOne: Boolean = false,
    val granted: Boolean = false,
)

private fun clampFloat(v: Float, min: Float, max: Float): Float = if (v < min) min else if (v > max) max else v
private fun fmt2(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

private fun effectivePrimitive(raw: Float, s: UiState): Float {
    if (!s.enabled) return raw
    var tuned = clampFloat(raw * s.prim / 100f, 0f, 1f)
    if (s.overdrive) {
        val boosted = tuned * (s.overdrivePct / 100f)
        tuned = if (s.breakOne) clampFloat(boosted, 0f, 3f) else clampFloat(boosted, 0f, 1f)
    }
    return tuned
}

private fun effectiveStep(rawAmplitude: Float, s: UiState): Float {
    if (!s.enabled) return rawAmplitude
    var tuned = clampFloat(rawAmplitude * s.step / 100f, 0f, 1f)
    if (s.overdrive) {
        tuned = Math.min(s.overdrivePct / 100f, tuned * (s.overdrivePct / 100f))
        tuned = if (s.breakOne) Math.min(3f, tuned) else Math.min(1f, tuned)
    }
    return tuned
}

private fun presetKey(s: UiState): String {
    if (!s.enabled) return "暂停"
    if (s.overdrive) return "自定义"
    if (s.prim == 100 && s.step == 100 && s.other == 100 && !s.lift) return "原厂"
    if (s.prim == 85 && s.step == 90 && s.other == 100 && s.lift) return "轻柔"
    if (s.prim == 130 && s.step == 115 && s.other == 100 && s.lift) return "均衡"
    if (s.prim == 180 && s.step == 140 && s.other == 105 && s.lift) return "清脆"
    if (s.prim == 260 && s.step == 180 && s.other == 110 && s.lift) return "强劲"
    return "自定义"
}

private fun presetDisplay(s: UiState): String {
    val key = presetKey(s)
    return when (key) {
        "暂停" -> "已暂停"
        "均衡" -> "均衡（推荐）"
        "原厂" -> "原厂"
        "自定义" -> if (s.overdrive) "自定义（过驱开启）" else "自定义"
        else -> key
    }
}

@Composable
private fun MotorScreen(
    state: UiState,
    actionMessage: String,
    onEnabled: (Boolean) -> Unit,
    onLift: (Boolean) -> Unit,
    onPrim: (Int) -> Unit,
    onStep: (Int) -> Unit,
    onOther: (Int) -> Unit,
    onOverdriveOn: () -> Unit,
    onOverdriveOff: () -> Unit,
    onOverdrivePct: (Int) -> Unit,
    onBreakOne: (Boolean) -> Unit,
    onPreset: (String, Int, Int, Int, Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onRestoreStock: () -> Unit,
    onRefresh: () -> Unit,
    onPrimTest: () -> Unit,
    onWaveTest: (Float) -> Unit,
    onAuthor: () -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val page = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val warning = if (dark) Color(0xFFFFB74D) else Color(0xFFB45309)
    val good = if (dark) Color(0xFF7BE0A8) else Color(0xFF18794E)

    var showOverdriveConfirm by remember { mutableStateOf(false) }
    var showBreakConfirm by remember { mutableStateOf(false) }
    var showWaveConfirm by remember { mutableStateOf(false) }
    var pendingWaveTarget by remember { mutableStateOf(0f) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp),
            ) {
                Text(
                    text = "vivo X Fold3 Pro  ·  V2337A  ·  LSPosed",
                    kind = CouiTextKind.GroupTitle,
                    color = colors.controlAccent,
                )
                Text(
                    text = "马达手感调校",
                    kind = CouiTextKind.HomeTitle,
                    color = page.title,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = "把震动最后一道整形留在 system_server 内存里：原语、波形与预置强度都可以按你的手感调。",
                    kind = CouiTextKind.ItemSummary,
                    color = page.summary,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = "by FuXiang  ·  酷安主页：$AUTHOR_URL",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.controlAccent,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAuthor)
                        .padding(vertical = 3.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.outlineVariant.copy(alpha = 0.32f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = "⚠ 仅在 vivo X Fold3 Pro（V2337A / PD2337）· OriginOS 7 上测试；其他机型 / ROM 未验证。",
                        kind = CouiTextKind.GroupFooter,
                        color = warning,
                    )
                }
                if (!state.granted) {
                    Text(
                        text = "⚠ 尚未授予 WRITE_SECURE_SETTINGS，设置无法修改。请执行：\nadb shell pm grant ${BuildConfigLike.packageName} android.permission.WRITE_SECURE_SETTINGS",
                        kind = CouiTextKind.GroupFooter,
                        color = warning,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "当前档位：${presetDisplay(state)}",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.controlAccent,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (state.enabled) "增强中" else "已暂停",
                        kind = CouiTextKind.ItemSummary,
                        color = if (state.enabled) good else page.summary,
                    )
                }
            }

            // ---- 快速档位 ----
            Group(
                title = "快速档位",
                footer = "点一下套用整套参数并关闭过驱，下一次震动立即生效。原厂一键恢复在下方「试听与恢复」里。",
                colors = page,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PresetButton("轻柔", "轻柔", state, onPreset, Modifier.weight(1f))
                    PresetButton("均衡", "均衡", state, onPreset, Modifier.weight(1f))
                    PresetButton("清脆", "清脆", state, onPreset, Modifier.weight(1f))
                    PresetButton("强劲", "强劲", state, onPreset, Modifier.weight(1f))
                }
            }

            // ---- 主开关与预置 ----
            Group(title = "触感增强", colors = page) {
                Item(
                    title = { Text(text = "启用触感增强", kind = CouiTextKind.ItemTitle, color = page.title) },
                    summary = { Text(text = "开关直接写入设置；下一次震动即按新参数执行。", kind = CouiTextKind.ItemSummary, color = page.summary) },
                    trailing = { Switch(checked = state.enabled, onCheckedChange = onEnabled) },
                )
                Divider(color = page.divider)
                Item(
                    title = { Text(text = "调节预置效果强度", kind = CouiTextKind.ItemTitle, color = page.title) },
                    summary = { Text(text = "在厂商 stepless ≤1.0 / HAL 强度 ≤59 内随增益缩放；已满幅的 150 号键盘预置保持不变。", kind = CouiTextKind.ItemSummary, color = page.summary) },
                    trailing = { Switch(checked = state.lift, onCheckedChange = onLift) },
                )
            }

            // ---- 触感整形 ----
            Group(
                title = "触感整形",
                footer = "原语 / 波形默认在官方 0–1.0 范围内整形。50%–400% 可减弱，也可把偏小的触感补到满幅；越过 1.0 需开启下方过驱（以及 KSU 原生补丁）。",
                colors = page,
            ) {
                SliderRow(
                    title = "原语增益",
                    summary = "CLICK / TICK / THUD 等基础原语的 scale",
                    value = state.prim,
                    min = TuningConfig.MIN_TOUCH_PRIM,
                    max = TuningConfig.MAX_TOUCH_PRIM,
                    unit = "%",
                    enabled = true,
                    onValue = onPrim,
                )
                Divider(color = page.divider)
                SliderRow(
                    title = "波形增益",
                    summary = "较长 StepSegment 的 amplitude（1–51 ms 短波形会被 vivo 自动转为预置效果）",
                    value = state.step,
                    min = TuningConfig.MIN_TOUCH_STEP,
                    max = TuningConfig.MAX_TOUCH_STEP,
                    unit = "%",
                    enabled = true,
                    onValue = onStep,
                )
                Divider(color = page.divider)
                SliderRow(
                    title = "其他场景增益",
                    summary = "通知、铃声、媒体等非触感反馈场景；默认 100% 保持原厂",
                    value = state.other,
                    min = TuningConfig.MIN_OTHER,
                    max = TuningConfig.MAX_OTHER,
                    unit = "%",
                    enabled = true,
                    onValue = onOther,
                )
            }

            // ---- 实验性过驱 ----
            Group(
                title = "实验性过驱",
                colors = page,
            ) {
                Item(
                    title = { Text(text = "允许突破官方上限", kind = CouiTextKind.ItemTitle, color = warning) },
                    summary = { Text(text = "按倍率放大：预置 HAL 强度 59 → 最高 127；默认原语 scale / 波形 amplitude 仍封顶 1.0。", kind = CouiTextKind.ItemSummary, color = page.summary) },
                    trailing = {
                        Switch(
                            checked = state.overdrive,
                            onCheckedChange = { checked ->
                                if (checked) showOverdriveConfirm = true else onOverdriveOff()
                            },
                        )
                    },
                )
                Divider(color = page.divider)
                SliderRow(
                    title = "过驱倍率",
                    summary = "仅在上方开关开启时生效（100%–300%）；原语/波形是否真的超过 1.0 还取决于「突破 1.0（KSU）」与 KSU 模块。",
                    value = state.overdrivePct,
                    min = TuningConfig.MIN_OVERDRIVE_PCT,
                    max = TuningConfig.MAX_OVERDRIVE_PCT,
                    unit = "%",
                    enabled = state.overdrive,
                    onValue = onOverdrivePct,
                )
                Divider(color = page.divider)
                Item(
                    title = { Text(text = "突破 1.0（需 KSU 原生补丁）", kind = CouiTextKind.ItemTitle, color = warning) },
                    summary = { Text(text = "原语 scale 与波形 amplitude 最高 3.0×。必须先安装并启用 KSU 模块 vivo_motor_hal_overdrive；否则 >1.0 会被厂商 HAL 拒收，原语可能整段不播。", kind = CouiTextKind.ItemSummary, color = page.summary) },
                    trailing = {
                        Switch(
                            checked = state.breakOne,
                            onCheckedChange = { checked ->
                                if (checked) showBreakConfirm = true else onBreakOne(false)
                            },
                        )
                    },
                )
                Text(
                    text = "⚠ 过驱可能造成削波、失真、异响、发热、耗电增加、触发驱动保护，极端情况损坏马达。默认关闭，后果自负。\nKSU 补丁只在内存里改 HAL 且只适用于这台机器的这个 HAL 版本；HAL 重启或整机重启后补丁会消失。",
                    kind = CouiTextKind.GroupFooter,
                    color = warning,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                )
            }

            // ---- 试听与恢复 ----
            Group(
                title = "试听与恢复",
                footer = "试听按当前设置实时计算目标值；柔和波形样本为 60 ms / 80。目标幅度超过 0.60 时会先确认。",
                colors = page,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        text = "试听：原语轻点 → ${fmt2(effectivePrimitive(0.45f, state))} / ${fmt2(effectivePrimitive(0.54f, state))} / ${fmt2(effectivePrimitive(0.76f, state))}",
                        onClick = onPrimTest,
                        style = CouiButtonStyle.Primary,
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        text = "试听：柔和波形 60 ms → amp ${fmt2(effectiveStep(TEST_WAVE_RAW_AMP / 255f, state))}",
                        onClick = {
                            val target = effectiveStep(TEST_WAVE_RAW_AMP / 255f, state)
                            if (target > TEST_WAVE_CONFIRM_ABOVE) {
                                pendingWaveTarget = target
                                showWaveConfirm = true
                            } else onWaveTest(target)
                        },
                        style = CouiButtonStyle.Secondary,
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        text = "原厂参数 · 一键恢复",
                        onClick = onRestoreStock,
                        style = CouiButtonStyle.Secondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            text = "模块默认",
                            onClick = onResetDefaults,
                            style = CouiButtonStyle.Secondary,
                        )
                        Button(
                            modifier = Modifier.weight(1f),
                            text = "刷新",
                            onClick = onRefresh,
                            style = CouiButtonStyle.Secondary,
                        )
                    }
                    if (actionMessage.isNotEmpty()) {
                        Text(
                            text = actionMessage,
                            kind = CouiTextKind.GroupFooter,
                            color = good,
                            modifier = Modifier,
                        )
                    }
                }
            }

            // ---- 当前生效配置 ----
            Group(title = "当前生效配置", colors = page) {
                Text(
                    text = buildString {
                        append("触感原语 ×").append(fmt2(state.prim / 100f))
                        append("  ·  触感波形 ×").append(fmt2(state.step / 100f))
                        append("  ·  其他场景 ×").append(fmt2(state.other / 100f))
                        if (state.overdrive) append("  ·  过驱 ×").append(fmt2(state.overdrivePct / 100f)).append("（实验性）")
                        if (state.overdrive && state.breakOne) append("  ·  突破 1.0（KSU）")
                        if (!state.enabled) append("  ·  已暂停")
                        if (!state.lift) append("  ·  预置强度提升关闭")
                    },
                    kind = CouiTextKind.ItemSummary,
                    color = page.title,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }

            Text(
                text = "默认限制在系统 1.0 满幅 / HAL 强度 59；只有手动开启「实验性过驱」或「突破 1.0（KSU）」才会突破官方上限，风险自负。\nLSPosed 模块本身不写分区；突破 1.0 需要另装独立 KSU 模块，它只在内存里改厂商 HAL 进程，不写 /vendor。",
                kind = CouiTextKind.GroupFooter,
                color = page.summary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 8.dp),
            )
            Spacer(Modifier.height(30.dp))
        }
    }

    if (showOverdriveConfirm) {
        Dialog(
            onDismissRequest = { showOverdriveConfirm = false },
            title = "开启实验性过驱？",
            message = "这会故意突破官方 1.0 振幅 / 59 HAL 强度上限：\n\n" +
                "• 可能造成削波、失真、异响\n" +
                "• 发热与耗电增加\n" +
                "• 可能触发驱动保护，极端情况损坏马达\n\n" +
                "只开过驱时，原语 / 波形仍封顶 1.0；要超过 1.0 还需打开「突破 1.0（KSU）」并已安装 KSU 模块。\n\n" +
                "后果由你自行承担。此开关默认关闭。",
            confirmAction = CouiDialogAction(text = "风险自负，开启", onClick = {
                showOverdriveConfirm = false
                onOverdriveOn()
            }, style = CouiButtonStyle.Primary),
            dismissAction = CouiDialogAction(text = "取消", onClick = { showOverdriveConfirm = false }),
            placement = CouiDialogPlacement.Center,
        )
    }

    if (showBreakConfirm) {
        Dialog(
            onDismissRequest = { showBreakConfirm = false },
            title = "开启「突破 1.0（KSU）」？",
            message = "这会把原语 CompositeEffect.scale 和波形 amplitude 放大到 1.0 以上（最高 3.0×）。\n\n" +
                "• 必须先安装并启用 KSU 模块 vivo_motor_hal_overdrive，它用内存补丁去掉厂商 HAL 的校验\n" +
                "• 没有该补丁时，原语 >1.0 会被 HAL 拒收，原语震动可能整段不播；波形 >1.0 也不会生效\n" +
                "• HAL 重启或整机重启后补丁会消失，KSU worker 会自动重打；若模块未运行请先关闭本开关\n" +
                "• 可能造成失真、异响、发热、耗电增加，极端情况损坏马达\n\n" +
                "后果由你自行承担。",
            confirmAction = CouiDialogAction(text = "我确认已装 KSU，开启", onClick = {
                showBreakConfirm = false
                onBreakOne(true)
            }, style = CouiButtonStyle.Primary),
            dismissAction = CouiDialogAction(text = "取消", onClick = { showBreakConfirm = false }),
            placement = CouiDialogPlacement.Center,
        )
    }

    if (showWaveConfirm) {
        Dialog(
            onDismissRequest = { showWaveConfirm = false },
            title = "波形试听震感较强",
            message = "当前设置下 60 ms 柔和波形的 amplitude ≈ ${fmt2(pendingWaveTarget)}（超过 0.60 的提示线）。\n\n" +
                "继续试听可能偏强 / 发麻；这是当前增益的真实结果。",
            confirmAction = CouiDialogAction(text = "继续试听", onClick = {
                showWaveConfirm = false
                onWaveTest(pendingWaveTarget)
            }, style = CouiButtonStyle.Primary),
            dismissAction = CouiDialogAction(text = "取消", onClick = { showWaveConfirm = false }),
            placement = CouiDialogPlacement.Center,
        )
    }
}

@Composable
private fun PresetButton(
    label: String,
    key: String,
    state: UiState,
    onPreset: (String, Int, Int, Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = if (presetKey(state) == key) CouiButtonStyle.Primary else CouiButtonStyle.Secondary
    val onClick: () -> Unit = when (key) {
        "轻柔" -> { { onPreset("轻柔", 85, 90, 100, true) } }
        "均衡" -> { { onPreset("均衡（推荐）", 130, 115, 100, true) } }
        "清脆" -> { { onPreset("清脆", 180, 140, 105, true) } }
        else -> { { onPreset("强劲", 260, 180, 110, true) } }
    }
    Button(modifier = modifier, text = label, onClick = onClick, style = style)
}

@Composable
private fun SliderRow(
    title: String,
    summary: String,
    value: Int,
    min: Int,
    max: Int,
    unit: String,
    enabled: Boolean,
    onValue: (Int) -> Unit,
) {
    val page = CouiPageDefaults.themeColors()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, kind = CouiTextKind.ItemTitle, color = page.title)
                Text(
                    text = summary,
                    kind = CouiTextKind.ItemSummary,
                    color = page.summary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = "$value$unit",
                kind = CouiTextKind.ItemValue,
                color = if (enabled) page.accent else page.disabled,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Slider(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            value = value.toFloat(),
            onValueChange = { onValue(it.coerceIn(min.toFloat(), max.toFloat()).toInt()) },
            enabled = enabled,
            valueRange = min.toFloat()..max.toFloat(),
            steps = 0,
            showTickMarks = false,
            hapticEnabled = false,
        )
    }
}

/** Only used for the permission hint; avoids referencing the generated BuildConfig. */
private object BuildConfigLike {
    const val packageName = "dev.dsh.vivomotor"
}
