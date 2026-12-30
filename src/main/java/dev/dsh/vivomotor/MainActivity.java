package dev.dsh.vivomotor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Small configuration + audition screen.  There are no layout XMLs on purpose; the whole
 * UI is a handful of native views so the APK stays tiny and works on any OriginOS theme.
 */
public final class MainActivity extends Activity {
    // Gentle raw-Step sample: 60 ms stays above vivo's 1..51 ms StepToPrebake conversion
    // window, while 80/255 (~0.31 raw, ~0.36 at the default 115% gain) is a soft hum
    // instead of the harsh 120 ms / 160 amplitude buzz that was too strong in v1.1.5.
    private static final int TEST_WAVE_MS = 60;
    private static final int TEST_WAVE_RAW_AMP = 80;
    private static final float TEST_WAVE_CONFIRM_ABOVE = 0.60f;
    private static final String AUTHOR_URL = "https://www.coolapk.com/u/2055748";
    // Palette resolved in onCreate from the system light/dark state and the system accent
    // (Android 12+ dynamic sampled color), so the screen follows the phone's theme.
    private int BG;
    private int CARD;
    private int CARD_EDGE;
    private int TEXT;
    private int MUTED;
    private int ACCENT;
    private int GOOD;
    private int WARN;
    private int SECONDARY;
    private int ON_ACCENT;

    private Switch enableSwitch;
    private Switch liftSwitch;
    private Switch overdriveSwitch;
    private Switch breakSwitch;
    private final java.util.HashMap<String, Button> presetButtons = new java.util.HashMap<>();
    // Values the user just changed, so the UI can reflect them before the asynchronous
    // module/root write reaches Settings.Secure.
    private static final java.util.HashMap<String, Integer> PENDING = new java.util.HashMap<>();
    private final android.os.Handler settingHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable settingsVerify;
    private SeekBar primBar;
    private SeekBar stepBar;
    private SeekBar otherBar;
    private SeekBar overdriveBar;
    private TextView primValue;
    private TextView stepValue;
    private TextView otherValue;
    private TextView overdriveValue;
    private TextView summaryView;
    private TextView presetStatusView;
    private TextView permView;
    private TextView actionView;
    private Button testPrimButton;
    private Button testWaveButton;
    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            BG = Color.parseColor("#0B0D12");
            CARD = Color.parseColor("#151920");
            CARD_EDGE = Color.parseColor("#252B36");
            TEXT = Color.parseColor("#F3F6FA");
            MUTED = Color.parseColor("#96A0B2");
            ACCENT = getColor(android.R.color.system_accent1_200);
            GOOD = Color.parseColor("#63E6A8");
            WARN = Color.parseColor("#FFD166");
            SECONDARY = Color.parseColor("#1D2430");
        } else {
            BG = Color.parseColor("#F4F6FA");
            CARD = Color.parseColor("#FFFFFF");
            CARD_EDGE = Color.parseColor("#DCE2EB");
            TEXT = Color.parseColor("#171B23");
            MUTED = Color.parseColor("#5F6B7A");
            ACCENT = getColor(android.R.color.system_accent1_600);
            GOOD = Color.parseColor("#18794E");
            WARN = Color.parseColor("#9A5B00");
            SECONDARY = Color.parseColor("#E8ECF2");
        }
        ON_ACCENT = isDark(ACCENT) ? Color.WHITE : Color.parseColor("#11151C");
        Window window = getWindow();
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(32));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        // getInsetsController() needs the decor view, which exists only after setContentView().
        WindowInsetsController bars = window.getInsetsController();
        if (bars != null) {
            int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            bars.setSystemBarsAppearance(night ? 0 : lightBars, lightBars);
        }

        TextView kicker = text("vivo X Fold3 Pro  ·  V2337A  ·  LSPosed", 12, ACCENT, true);
        kicker.setLetterSpacing(0.06f);
        root.addView(kicker);

        TextView title = text("马达手感调校", 30, TEXT, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(6);
        root.addView(title, titleLp);

        TextView subtitle = text("只在 system_server 内存里整形震动效果；不改 /system、vendor 或 boot。", 13, MUTED, false);
        subtitle.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subLp.bottomMargin = dp(2);
        root.addView(subtitle, subLp);

        TextView credit = text("by FuXiang  ·  酷安主页：https://www.coolapk.com/u/2055748", 12, ACCENT, true);
        credit.setPaintFlags(credit.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        credit.setLineSpacing(dp(1), 1f);
        credit.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AUTHOR_URL)));
            } catch (Throwable t) {
                Toast.makeText(this, "没有可用浏览器，主页：" + AUTHOR_URL, Toast.LENGTH_LONG).show();
            }
        });
        credit.setContentDescription("打开 FuXiang 的酷安主页 " + AUTHOR_URL);
        LinearLayout.LayoutParams creditLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        creditLp.topMargin = dp(2);
        creditLp.bottomMargin = dp(10);
        root.addView(credit, creditLp);

        TextView scopeNote = text("⚠ 仅在 vivo X Fold3 Pro（V2337A / PD2337）· OriginOS 7 上测试；其他机型/ROM 未验证。", 11.5f, WARN, false);
        scopeNote.setLineSpacing(dp(1), 1f);
        scopeNote.setPadding(dp(10), dp(7), dp(10), dp(7));
        scopeNote.setBackground(rounded(withAlpha(WARN, 0.11f), 12, 0));
        LinearLayout.LayoutParams scopeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scopeLp.bottomMargin = dp(6);
        root.addView(scopeNote, scopeLp);

        permView = text("", 11.5f, WARN, false);
        root.addView(permView);

        // Compact always-visible status strip.  Moving it above the controls makes the current
        // configuration readable without scrolling to the bottom of the page.
        summaryView = text("", 12.5f, MUTED, false);
        summaryView.setLineSpacing(dp(2), 1f);
        summaryView.setPadding(dp(12), dp(9), dp(12), dp(9));
        summaryView.setBackground(rounded(SECONDARY, 14, 0));
        LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sumLp.topMargin = dp(8);
        root.addView(summaryView, sumLp);

        LinearLayout master = card(root);
        sectionHeader(master, "触感增强", "总开关与预置强度调节，改完即生效。", ACCENT);
        LinearLayout masterRow = row(master);
        LinearLayout masterText = new LinearLayout(this);
        masterText.setOrientation(LinearLayout.VERTICAL);
        masterText.addView(text("启用触感增强", 17, TEXT, true));
        TextView masterHint = text("开关立即写入设置，下一次震动即生效。", 12, MUTED, false);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(4);
        masterText.addView(masterHint, hintLp);
        masterRow.addView(masterText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enableSwitch = new Switch(this);
        enableSwitch.setTextColor(TEXT);
        masterRow.addView(enableSwitch);

        LinearLayout presetCard = card(root);
        sectionHeader(presetCard, "快速档位", "点一下立即套用整套参数；原厂一键恢复在下方。", ACCENT);
        presetStatusView = text("", 13, ACCENT, true);
        addWithTop(presetCard, presetStatusView, dp(8));
        LinearLayout presetRow1 = row(presetCard);
        ((LinearLayout.LayoutParams) presetRow1.getLayoutParams()).topMargin = dp(10);
        addPresetButton(presetRow1, "轻柔", 85, 90, 100, true);
        addPresetButton(presetRow1, "均衡", 130, 115, 100, true);
        LinearLayout presetRow2 = row(presetCard);
        ((LinearLayout.LayoutParams) presetRow2.getLayoutParams()).topMargin = dp(8);
        addPresetButton(presetRow2, "清脆", 180, 140, 105, true);
        addPresetButton(presetRow2, "强劲", 260, 180, 110, true);

        LinearLayout shape = card(root);
        sectionHeader(shape, "触感整形", "50%–400% 可减弱或补满；默认在官方 0–1.0 内。", ACCENT);

        primValue = text("", 13, ACCENT, true);
        buildSlider(shape, "原语增益", "CLICK / TICK / THUD 等基础原语的 scale；可减弱，也可补到满幅", primValue,
                TuningConfig.K_TOUCH_PRIM, TuningConfig.MIN_TOUCH_PRIM, TuningConfig.MAX_TOUCH_PRIM,
                TuningConfig.DEFAULT_TOUCH_PRIM);
        stepValue = text("", 13, ACCENT, true);
        buildSlider(shape, "波形增益", "较长 StepSegment 波形的 amplitude（1–51 ms 短波形会被 vivo 自动转成预置效果，不受本项控制）", stepValue,
                TuningConfig.K_TOUCH_STEP, TuningConfig.MIN_TOUCH_STEP, TuningConfig.MAX_TOUCH_STEP,
                TuningConfig.DEFAULT_TOUCH_STEP);
        otherValue = text("", 13, ACCENT, true);
        buildSlider(shape, "其他场景增益", "通知、铃声、媒体等非触感反馈场景；默认 100% 保持原厂，可调低或调高", otherValue,
                TuningConfig.K_OTHER, TuningConfig.MIN_OTHER, TuningConfig.MAX_OTHER,
                TuningConfig.DEFAULT_OTHER);

        LinearLayout prebaked = card(root);
        sectionHeader(prebaked, "预置效果", "厂商预置效果；随增益在官方强度范围内缩放。", ACCENT);
        LinearLayout liftRow = row(prebaked);
        LinearLayout liftText = new LinearLayout(this);
        liftText.setOrientation(LinearLayout.VERTICAL);
        liftText.addView(text("调节预置效果强度", 15, TEXT, true));
        TextView liftHint = text("随“原语/其他场景”百分比在 stepless ≤1.0 / HAL 强度 ≤59 内缩放；已满幅的 150 号键盘预置保持在顶，不会过驱。", 12, MUTED, false);
        liftHint.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams liftHintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        liftHintLp.topMargin = dp(4);
        liftText.addView(liftHint, liftHintLp);
        liftRow.addView(liftText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.82f));
        liftSwitch = new Switch(this);
        liftSwitch.setTextColor(TEXT);
        liftRow.addView(liftSwitch);

        LinearLayout overdriveCard = card(root);
        sectionHeader(overdriveCard, "实验性过驱", "默认关闭；开启即表示你接受风险。", WARN);
        LinearLayout odRow = row(overdriveCard);
        LinearLayout odText = new LinearLayout(this);
        odText.setOrientation(LinearLayout.VERTICAL);
        odText.addView(text("允许突破官方上限（后果自负）", 15, WARN, true));
        odText.addView(text("开启后按倍率放大：预置 HAL 强度 59 → 最高 127；原语 scale / 波形 amplitude 默认仍封顶 1.0。要超过 1.0，还需下方「突破 1.0（KSU）」。", 12, MUTED, false));
        odRow.addView(odText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.82f));
        overdriveSwitch = new Switch(this);
        overdriveSwitch.setTextColor(TEXT);
        odRow.addView(overdriveSwitch);
        TextView odHint = text("⚠ 过驱可能造成削波、失真、异响、发热、耗电增加、触发驱动保护，极端情况损坏马达。默认关闭；只有你确认后果自负时才开启。", 12, WARN, false);
        addWithTop(overdriveCard, odHint, dp(4));
        overdriveValue = text("", 13, ACCENT, true);
        buildSlider(overdriveCard, "过驱倍率", "仅在上方开关开启时生效（100%–300%）；未安装 KSU 原生补丁时，原语和波形的结果仍封顶 1.0。", overdriveValue,
                TuningConfig.K_OVERDRIVE_PCT, TuningConfig.MIN_OVERDRIVE_PCT, TuningConfig.MAX_OVERDRIVE_PCT,
                TuningConfig.DEFAULT_OVERDRIVE_PCT);
        LinearLayout breakRow = row(overdriveCard);
        LinearLayout breakText = new LinearLayout(this);
        breakText.setOrientation(LinearLayout.VERTICAL);
        breakText.addView(text("突破 1.0（需 KSU 原生补丁）", 15, WARN, true));
        breakText.addView(text("打开后原语 CompositeEffect.scale 与波形 amplitude 最高可到 3.0×。必须先在 KSU 装好并启用 vivo_motor_hal_overdrive 模块；否则 >1.0 会被厂商 HAL 拒收，原语震动可能整段不播。", 12, MUTED, false));
        breakRow.addView(breakText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.82f));
        breakSwitch = new Switch(this);
        breakSwitch.setTextColor(TEXT);
        breakRow.addView(breakSwitch);

        LinearLayout audition = card(root);
        sectionHeader(audition, "试听与恢复", "按当前设置立即试听；按钮上的目标值随滑条实时更新。", ACCENT);
        TextView auditionHint = text("柔和波形样本为 60 ms / 80；目标幅度超过 0.60 时会先弹出确认。", 12, MUTED, false);
        addWithTop(audition, auditionHint, dp(4));

        testPrimButton = button("试听：原语轻点", true);
        testPrimButton.setOnClickListener(v -> testPrimitive());
        addWithTop(audition, testPrimButton, dp(12));
        testWaveButton = button("试听：柔和波形 60 ms", false);
        testWaveButton.setOnClickListener(v -> testWaveform());
        addWithTop(audition, testWaveButton, dp(10));
        Button stockButton = button("原厂参数 · 一键恢复", false);
        stockButton.setOnClickListener(v -> restoreStockPreset());
        addWithTop(audition, stockButton, dp(10));

        LinearLayout utilityRow = new LinearLayout(this);
        utilityRow.setOrientation(LinearLayout.HORIZONTAL);
        Button reset = button("模块默认", false);
        reset.setOnClickListener(v -> resetDefaults());
        utilityRow.addView(reset, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button reload = button("刷新", false);
        reload.setOnClickListener(v -> loadUi());
        LinearLayout.LayoutParams reloadLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        reloadLp.leftMargin = dp(10);
        utilityRow.addView(reload, reloadLp);
        addWithTop(audition, utilityRow, dp(10));

        actionView = text("", 12, GOOD, false);
        addWithTop(audition, actionView, dp(10));

        TextView footer = text("默认限制在系统 1.0 满幅 / HAL 强度 59；手动开启“实验性过驱”或“突破 1.0（KSU）”才会突破官方上限，风险自负。LSPosed 模块不写分区；突破 1.0 的 KSU 模块只在内存里改 HAL，重启后自然恢复。", 11.5f, MUTED, false);
        footer.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(10);
        root.addView(footer, footLp);

        bindListeners();
        loadUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (enableSwitch != null) {
            loadUi();
        }
    }

    private void bindListeners() {
        enableSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loading) return;
            putInt(TuningConfig.K_ENABLED, isChecked ? 1 : 0);
            updateSummary();
        });
        liftSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loading) return;
            putInt(TuningConfig.K_LIFT_PREBAKED, isChecked ? 1 : 0);
            updateSummary();
        });
        overdriveSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loading) return;
            if (!isChecked) {
                putInt(TuningConfig.K_OVERDRIVE, 0);
                overdriveBar.setEnabled(false);
                updateSummary();
            } else {
                confirmOverdrive();
            }
        });
        breakSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loading) return;
            if (!isChecked) {
                putInt(TuningConfig.K_RAW_COMPOSITE, 0);
                updateSummary();
            } else {
                confirmBreakOne();
            }
        });
        primBar.setOnSeekBarChangeListener(sliderListener(TuningConfig.K_TOUCH_PRIM,
                TuningConfig.MIN_TOUCH_PRIM, primValue, "%"));
        stepBar.setOnSeekBarChangeListener(sliderListener(TuningConfig.K_TOUCH_STEP,
                TuningConfig.MIN_TOUCH_STEP, stepValue, "%"));
        otherBar.setOnSeekBarChangeListener(sliderListener(TuningConfig.K_OTHER,
                TuningConfig.MIN_OTHER, otherValue, "%"));
        overdriveBar.setOnSeekBarChangeListener(sliderListener(TuningConfig.K_OVERDRIVE_PCT,
                TuningConfig.MIN_OVERDRIVE_PCT, overdriveValue, "%"));
    }

    private void confirmOverdrive() {
        new AlertDialog.Builder(this)
                .setTitle("开启实验性过驱？")
                .setMessage("这会故意突破官方 1.0 振幅 / 59 HAL 强度上限：\n\n"
                        + "• 可能造成削波、失真、异响\n"
                        + "• 发热与耗电增加\n"
                        + "• 可能触发驱动保护，极端情况损坏马达\n\n"
                        + "后果由你自行承担。此开关默认关闭。")
                .setPositiveButton("风险自负，开启", (d, w) -> {
                    putInt(TuningConfig.K_OVERDRIVE, 1);
                    overdriveBar.setEnabled(true);
                    updateSummary();
                })
                .setNegativeButton("取消", (d, w) -> revertOverdriveSwitch())
                .setOnCancelListener(d -> revertOverdriveSwitch())
                .show();
    }

    private void revertOverdriveSwitch() {
        loading = true;
        try {
            overdriveSwitch.setChecked(false);
            overdriveBar.setEnabled(false);
        } finally {
            loading = false;
        }
        updateSummary();
    }

    private void confirmBreakOne() {
        new AlertDialog.Builder(this)
                .setTitle("开启「突破 1.0（KSU）」？")
                .setMessage("这会把原语 CompositeEffect.scale 和波形 amplitude 放大到 1.0 以上（最高 3.0×）。\n\n"
                        + "• 必须先安装并启用 KSU 模块 vivo_motor_hal_overdrive，它会用内存补丁去掉厂商 HAL 的校验\n"
                        + "• 没有该补丁时，原语 >1.0 会被 HAL 拒收，原语震动可能整段不播；波形 >1.0 也不会生效\n"
                        + "• HAL 重启或整机重启后补丁会消失，KSU 模块会自动重打；若模块未运行请先关闭本开关\n"
                        + "• 可能造成失真、异响、发热、耗电增加，极端情况损坏马达\n\n"
                        + "后果由你自行承担。")
                .setPositiveButton("我确认已装 KSU，开启", (d, w) -> {
                    putInt(TuningConfig.K_RAW_COMPOSITE, 1);
                    updateSummary();
                })
                .setNegativeButton("取消", (d, w) -> {
                    loading = true;
                    try { breakSwitch.setChecked(false); } finally { loading = false; }
                    updateSummary();
                })
                .setOnCancelListener(d -> {
                    loading = true;
                    try { breakSwitch.setChecked(false); } finally { loading = false; }
                    updateSummary();
                })
                .show();
    }

    private SeekBar.OnSeekBarChangeListener sliderListener(String key, int min, TextView valueView, String suffix) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress + min;
                valueView.setText(value + suffix);
                if (fromUser && !loading) {
                    putInt(key, value);
                    updateSummary();
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
    }

    private void buildSlider(LinearLayout parent, String title, String hint, TextView valueView,
                             String key, int min, int max, int def) {
        View divider = new View(this);
        divider.setBackgroundColor(CARD_EDGE);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(10);
        divLp.bottomMargin = dp(10);
        parent.addView(divider, divLp);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(text(title, 15, TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        valueView.setGravity(Gravity.CENTER);
        valueView.setPadding(dp(9), dp(3), dp(9), dp(3));
        valueView.setBackground(rounded(withAlpha(ACCENT, 0.14f), 11, 0));
        titleRow.addView(valueView);
        parent.addView(titleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hintView = text(hint, 12, MUTED, false);
        hintView.setLineSpacing(dp(1), 1f);
        addWithTop(parent, hintView, dp(3));

        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(def - min);
        valueView.setText(def + "%");
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(6);
        barLp.bottomMargin = dp(2);
        parent.addView(bar, barLp);
        if (TuningConfig.K_TOUCH_PRIM.equals(key)) primBar = bar;
        else if (TuningConfig.K_TOUCH_STEP.equals(key)) stepBar = bar;
        else if (TuningConfig.K_OTHER.equals(key)) otherBar = bar;
        else if (TuningConfig.K_OVERDRIVE_PCT.equals(key)) overdriveBar = bar;
    }

    private void loadUi() {
        loading = true;
        try {
            TuningConfig cfg = TuningConfig.read(this);
            int prim = getInt(TuningConfig.K_TOUCH_PRIM, TuningConfig.DEFAULT_TOUCH_PRIM);
            int step = getInt(TuningConfig.K_TOUCH_STEP, TuningConfig.DEFAULT_TOUCH_STEP);
            int other = getInt(TuningConfig.K_OTHER, TuningConfig.DEFAULT_OTHER);
            int lift = getInt(TuningConfig.K_LIFT_PREBAKED, TuningConfig.DEFAULT_LIFT_PREBAKED);
            int enabled = getInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED);
            int od = getInt(TuningConfig.K_OVERDRIVE, TuningConfig.DEFAULT_OVERDRIVE);
            int brk = getInt(TuningConfig.K_RAW_COMPOSITE, 0);
            int odPct = clamp(getInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT),
                    TuningConfig.MIN_OVERDRIVE_PCT, TuningConfig.MAX_OVERDRIVE_PCT);
            enableSwitch.setChecked(enabled != 0);
            liftSwitch.setChecked(lift != 0);
            overdriveSwitch.setChecked(od != 0);
            breakSwitch.setChecked(brk != 0);
            primBar.setProgress(clamp(prim, TuningConfig.MIN_TOUCH_PRIM, TuningConfig.MAX_TOUCH_PRIM) - TuningConfig.MIN_TOUCH_PRIM);
            stepBar.setProgress(clamp(step, TuningConfig.MIN_TOUCH_STEP, TuningConfig.MAX_TOUCH_STEP) - TuningConfig.MIN_TOUCH_STEP);
            otherBar.setProgress(clamp(other, TuningConfig.MIN_OTHER, TuningConfig.MAX_OTHER) - TuningConfig.MIN_OTHER);
            overdriveBar.setProgress(odPct - TuningConfig.MIN_OVERDRIVE_PCT);
            overdriveBar.setEnabled(od != 0);
            primValue.setText(clamp(prim, TuningConfig.MIN_TOUCH_PRIM, TuningConfig.MAX_TOUCH_PRIM) + "%");
            stepValue.setText(clamp(step, TuningConfig.MIN_TOUCH_STEP, TuningConfig.MAX_TOUCH_STEP) + "%");
            otherValue.setText(clamp(other, TuningConfig.MIN_OTHER, TuningConfig.MAX_OTHER) + "%");
            overdriveValue.setText(odPct + "%");
            permView.setText("✓ 设置自动保存 · 无需 ADB / 手动授权");
            permView.setTextColor(GOOD);
        } finally {
            loading = false;
        }
        updateSummary();
    }

    private void resetDefaults() {
        loading = true;
        try {
            putInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED);
            putInt(TuningConfig.K_TOUCH_PRIM, TuningConfig.DEFAULT_TOUCH_PRIM);
            putInt(TuningConfig.K_TOUCH_STEP, TuningConfig.DEFAULT_TOUCH_STEP);
            putInt(TuningConfig.K_OTHER, TuningConfig.DEFAULT_OTHER);
            putInt(TuningConfig.K_LIFT_PREBAKED, TuningConfig.DEFAULT_LIFT_PREBAKED);
            putInt(TuningConfig.K_OVERDRIVE, TuningConfig.DEFAULT_OVERDRIVE);
            putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT);
            putInt(TuningConfig.K_RAW_COMPOSITE, 0);
        } finally {
            loading = false;
        }
        loadUi();
        actionView.setText("已恢复模块推荐默认值：原语 ×1.30 / 波形 ×1.15 / 其他 ×1.00");
    }

    /**
     * Stock preset: all gains are identity (100%), prebaked and overdrive adjustments are off.
     * The module stays enabled, but every hook becomes a no-op, so the played effect is
     * bit-for-bit the effect stock OriginOS generates.  This is intentionally different from
     * resetDefaults(), which restores the module's own tuned recommendation (130/115/100).
     */
    private void restoreStockPreset() {
        loading = true;
        try {
            putInt(TuningConfig.K_ENABLED, TuningConfig.DEFAULT_ENABLED);
            putInt(TuningConfig.K_TOUCH_PRIM, 100);
            putInt(TuningConfig.K_TOUCH_STEP, 100);
            putInt(TuningConfig.K_OTHER, 100);
            putInt(TuningConfig.K_LIFT_PREBAKED, 0);
            putInt(TuningConfig.K_OVERDRIVE, 0);
            putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT);
            putInt(TuningConfig.K_RAW_COMPOSITE, 0);
        } finally {
            loading = false;
        }
        loadUi();
        actionView.setText("已恢复原厂参数：所有增益 100%，预置调节/过驱关闭（模块保持启用但不再改变震动）");
    }

    private void updateSummary() {
        if (summaryView == null) return;
        if (presetStatusView != null) {
            presetStatusView.setText("当前档位：" + currentPresetName());
        }
        refreshPresetStyles();
        if (overdriveValue != null) {
            overdriveValue.setAlpha(overdriveSwitch.isChecked() ? 1f : 0.42f);
        }
        String summary = "当前生效配置\n原语 ×" + String.format(java.util.Locale.ROOT, "%.2f",
                (primBar.getProgress() + TuningConfig.MIN_TOUCH_PRIM) / 100f)
                + "   ·   波形 ×" + String.format(java.util.Locale.ROOT, "%.2f",
                (stepBar.getProgress() + TuningConfig.MIN_TOUCH_STEP) / 100f)
                + "   ·   其他 ×" + String.format(java.util.Locale.ROOT, "%.2f",
                (otherBar.getProgress() + TuningConfig.MIN_OTHER) / 100f);
        if (overdriveSwitch.isChecked()) {
            summary += "\n过驱 ×" + String.format(java.util.Locale.ROOT, "%.2f",
                    (overdriveBar.getProgress() + TuningConfig.MIN_OVERDRIVE_PCT) / 100f)
                    + (breakSwitch.isChecked() ? "  ·  突破 1.0（KSU）" : "（实验性）");
        }
        if (!enableSwitch.isChecked()) summary += "\n已暂停 · 开启后下一次震动生效";
        if (!liftSwitch.isChecked()) summary += "\n预置强度提升已关闭";
        summaryView.setText(summary);
        updatePreviewLabels();
    }

    private void refreshPresetStyles() {
        String current = currentPresetName();
        for (java.util.Map.Entry<String, Button> entry : presetButtons.entrySet()) {
            String label = entry.getKey();
            boolean active = current.equals(label) || current.startsWith(label + "（");
            Button b = entry.getValue();
            b.setTextColor(active ? ON_ACCENT : TEXT);
            b.setBackground(rounded(active ? ACCENT : SECONDARY, 16, active ? 0 : CARD_EDGE));
        }
    }

    private String currentPresetName() {
        if (!enableSwitch.isChecked()) return "已暂停";
        if (overdriveSwitch.isChecked()) return "自定义（过驱开启）";
        int p = primBar.getProgress() + TuningConfig.MIN_TOUCH_PRIM;
        int s = stepBar.getProgress() + TuningConfig.MIN_TOUCH_STEP;
        int o = otherBar.getProgress() + TuningConfig.MIN_OTHER;
        boolean lift = liftSwitch.isChecked();
        if (p == 100 && s == 100 && o == 100 && !lift) return "原厂";
        if (p == 85 && s == 90 && o == 100 && lift) return "轻柔";
        if (p == 130 && s == 115 && o == 100 && lift) return "均衡（推荐）";
        if (p == 180 && s == 140 && o == 105 && lift) return "清脆";
        if (p == 260 && s == 180 && o == 110 && lift) return "强劲";
        return "自定义";
    }

    private void addPresetButton(LinearLayout row, final String label, final int prim,
                                 final int step, final int other, final boolean lift) {
        Button b = button(label, false);
        presetButtons.put(label, b);
        b.setOnClickListener(v -> applyPreset(label, prim, step, other, lift));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) {
            lp.leftMargin = dp(8);
        }
        row.addView(b, lp);
    }

    private void applyPreset(String name, int prim, int step, int other, boolean lift) {
        loading = true;
        try {
            putInt(TuningConfig.K_ENABLED, 1);
            putInt(TuningConfig.K_TOUCH_PRIM, prim);
            putInt(TuningConfig.K_TOUCH_STEP, step);
            putInt(TuningConfig.K_OTHER, other);
            putInt(TuningConfig.K_LIFT_PREBAKED, lift ? 1 : 0);
            putInt(TuningConfig.K_OVERDRIVE, 0);
            putInt(TuningConfig.K_OVERDRIVE_PCT, TuningConfig.DEFAULT_OVERDRIVE_PCT);
            putInt(TuningConfig.K_RAW_COMPOSITE, 0);
        } finally {
            loading = false;
        }
        loadUi();
        Toast.makeText(this, "已套用档位：" + name, Toast.LENGTH_SHORT).show();
    }

    private float primGainNow() {
        return (primBar.getProgress() + TuningConfig.MIN_TOUCH_PRIM) / 100f;
    }

    private float stepGainNow() {
        return (stepBar.getProgress() + TuningConfig.MIN_TOUCH_STEP) / 100f;
    }

    private float overdriveGainNow() {
        return (overdriveBar.getProgress() + TuningConfig.MIN_OVERDRIVE_PCT) / 100f;
    }

    /**
     * Mirrors EffectTuner.tuneComposed() + MotorModule's overdrive bridges for the preview
     * button labels.  Raw primitive scale and raw Step amplitude are scaled here exactly the
     * way the next real vibration will be shaped under the current UI values.
     */
    private float effectivePrimitive(float raw) {
        if (!enableSwitch.isChecked()) return raw;
        float tuned = clampFloat(raw * primGainNow(), 0f, 1f);
        if (overdriveSwitch.isChecked()) {
            float boosted = tuned * overdriveGainNow();
            // CompositeEffect.scale > 1.0 is rejected by stock HAL on this ROM.
            tuned = breakSwitch.isChecked() ? clampFloat(boosted, 0f, 3f) : clampFloat(boosted, 0f, 1f);
        }
        return tuned;
    }

    private float effectiveStep(float rawAmplitude) {
        if (!enableSwitch.isChecked()) return rawAmplitude;
        float tuned = clampFloat(rawAmplitude * stepGainNow(), 0f, 1f);
        if (overdriveSwitch.isChecked()) {
            tuned = Math.min(overdriveGainNow(), tuned * overdriveGainNow());
            tuned = breakSwitch.isChecked() ? Math.min(3f, tuned) : Math.min(1f, tuned);
        }
        return tuned;
    }

    private void updatePreviewLabels() {
        if (testPrimButton == null || testWaveButton == null) return;
        float rawAmplitude = TEST_WAVE_RAW_AMP / 255f;
        testPrimButton.setText("试听：原语轻点 → " + fmt2(effectivePrimitive(0.45f))
                + " / " + fmt2(effectivePrimitive(0.54f))
                + " / " + fmt2(effectivePrimitive(0.76f)));
        testWaveButton.setText("试听：柔和波形 60 ms → amp " + fmt2(effectiveStep(rawAmplitude)));
    }

    private static float clampFloat(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static String fmt2(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private void testPrimitive() {
        try {
            Vibrator v = ((VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator();
            VibrationEffect effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.45f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.54f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.76f, 35)
                    .compose();
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
            actionView.setText("已触发原语试听 · 当前设置下 scale ≈ "
                    + fmt2(effectivePrimitive(0.45f)) + " / "
                    + fmt2(effectivePrimitive(0.54f)) + " / "
                    + fmt2(effectivePrimitive(0.76f)));
        } catch (Throwable t) {
            actionView.setText("试听失败：" + t);
        }
    }

    private void testWaveform() {
        float target = effectiveStep(TEST_WAVE_RAW_AMP / 255f);
        if (target > TEST_WAVE_CONFIRM_ABOVE) {
            new AlertDialog.Builder(this)
                    .setTitle("波形试听震感较强")
                    .setMessage("当前设置下 60 ms 柔和波形的 amplitude ≈ " + fmt2(target)
                            + "（超过 0.60 的提示线）。\n\n继续试听可能偏强/发麻；这是当前增益的真实结果。")
                    .setPositiveButton("继续试听", (d, w) -> playWaveformTest(target))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        playWaveformTest(target);
    }

    private void playWaveformTest(float target) {
        try {
            Vibrator v = ((VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator();
            VibrationEffect effect = VibrationEffect.createOneShot(TEST_WAVE_MS, TEST_WAVE_RAW_AMP);
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
            actionView.setText("已触发 60 ms 柔和波形试听 · 当前设置下 amplitude ≈ " + fmt2(target));
        } catch (Throwable t) {
            actionView.setText("试听失败：" + t);
        }
    }

    private int getInt(String key, int def) {
        Integer pending = PENDING.get(key);
        if (pending != null) return pending;
        try {
            return Settings.Secure.getInt(getContentResolver(), key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    private void putInt(String key, int value) {
        PENDING.put(key, value);
        boolean ok = false;
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                ok = Settings.Secure.putInt(getContentResolver(), key, value);
            } catch (Throwable t) {
                ok = false;
            }
        }
        if (!ok) {
            ok = sendSettingBroadcast(key, value);
        }
        if (actionView != null) {
            actionView.setText(ok ? "已保存并即时生效" : "已排队保存，正在等待模块处理…");
        }
        // If the broadcast receiver in system_server is ready it applies the value in a few
        // milliseconds.  If it is not, fall back to a single automatic root write, so the
        // user never has to type an adb command.
        scheduleSettingsVerify();
    }

    private boolean sendSettingBroadcast(String key, int value) {
        try {
            Intent intent = new Intent(MotorModule.ACTION_UPDATE_SETTING);
            intent.setPackage("android");
            intent.putExtra(MotorModule.EXTRA_SETTING_KEY, key);
            intent.putExtra(MotorModule.EXTRA_SETTING_VALUE, value);
            sendBroadcast(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void scheduleSettingsVerify() {
        if (settingsVerify != null) settingHandler.removeCallbacks(settingsVerify);
        settingsVerify = new Runnable() {
            @Override
            public void run() {
                if (PENDING.isEmpty()) return;
                boolean allApplied = true;
                for (java.util.Map.Entry<String, Integer> e : PENDING.entrySet()) {
                    try {
                        int actual = Settings.Secure.getInt(getContentResolver(), e.getKey(), Integer.MIN_VALUE);
                        if (actual != e.getValue()) {
                            allApplied = false;
                            break;
                        }
                    } catch (Throwable t) {
                        allApplied = false;
                        break;
                    }
                }
                if (!allApplied) applySettingsViaRoot();
            }
        };
        settingHandler.postDelayed(settingsVerify, 700L);
    }

    /** Last-resort automatic path for devices where the LSPosed receiver is not reachable. */
    private void applySettingsViaRoot() {
        final StringBuilder command = new StringBuilder("pm grant ")
                .append(getPackageName())
                .append(" android.permission.WRITE_SECURE_SETTINGS");
        for (java.util.Map.Entry<String, Integer> e : PENDING.entrySet()) {
            command.append("; settings put secure ").append(e.getKey()).append(' ').append(e.getValue());
        }
        new Thread(() -> {
            int rc = -1;
            try {
                ProcessBuilder pb = new ProcessBuilder("su", "-c", command.toString());
                pb.redirectErrorStream(true);
                Process p = pb.start();
                try (java.io.BufferedReader br = new java.io.BufferedReader(
                        new java.io.InputStreamReader(p.getInputStream()))) {
                    while (br.readLine() != null) {
                        // drain output so the root process cannot block on a full pipe
                    }
                }
                rc = p.waitFor();
            } catch (Throwable ignored) {
            }
            final boolean ok = rc == 0;
            runOnUiThread(() -> {
                if (actionView != null) {
                    actionView.setText(ok ? "已保存并即时生效" : "自动保存失败，请确认 root 管理器允许本 App 后重试");
                }
            });
        }, "vivomotor-save").start();
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(rounded(CARD, 22, CARD_EDGE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        parent.addView(card, lp);
        return card;
    }

    /** Consistent card heading: a small accent bar, a title and an optional one-line hint. */
    private void sectionHeader(LinearLayout card, String title, String hint, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View bar = new View(this);
        bar.setBackground(rounded(accent, 2, 0));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(4), dp(17));
        barLp.rightMargin = dp(9);
        row.addView(bar, barLp);
        row.addView(text(title, 17, accent == WARN ? WARN : TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        if (hint != null && !hint.isEmpty()) {
            TextView hintView = text(hint, 12, MUTED, false);
            hintView.setLineSpacing(dp(1), 1f);
            addWithTop(card, hintView, dp(3));
        }
    }

    private static int withAlpha(int color, float alpha) {
        return Color.argb(Math.round(alpha * 255),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private static LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return tv;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(primary ? ON_ACCENT : TEXT);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(rounded(primary ? ACCENT : SECONDARY, 16,
                primary ? 0 : CARD_EDGE));
        b.setMinHeight(dp(46));
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.setStateListAnimator(null);
        return b;
    }

    private GradientDrawable rounded(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private void addWithTop(LinearLayout parent, View child, int topPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topPx;
        parent.addView(child, lp);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static boolean isDark(int color) {
        double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color)
                + 0.114 * Color.blue(color)) / 255.0;
        return luminance < 0.55;
    }
}
