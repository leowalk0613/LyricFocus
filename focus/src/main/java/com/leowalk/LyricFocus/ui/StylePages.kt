package com.leowalk.LyricFocus.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.R
import com.leowalk.LyricFocus.util.AodColorPresets
import kotlin.math.roundToInt

/* ============================================================
   样式页：通用 / 焦点通知与锁屏 / 万象息屏
   每个页面独立布局、独立绑定；写入仍走 FocusPreferences 原键
   ============================================================ */

private fun View.f(id: Int) = findViewById<View>(id)
private fun View.sw(id: Int) = findViewById<MaterialSwitch>(id)
private fun View.sl(id: Int) = findViewById<Slider>(id)
private fun View.tv(id: Int) = findViewById<TextView>(id)
private fun View.grp(id: Int) = findViewById<MaterialButtonToggleGroup>(id)

/** 样式变更广播：150ms 防抖，避免连续开关/滑块把 SystemUI 刷爆。 */
private val styleHandler = android.os.Handler(android.os.Looper.getMainLooper())
private var stylePending: Runnable? = null

internal fun notifyStyleDebounced(ctx: Context) {
    stylePending?.let { styleHandler.removeCallbacks(it) }
    val r = Runnable { FocusPreferences.notifyStyleSettingsChanged(ctx.applicationContext, true) }
    stylePending = r
    styleHandler.postDelayed(r, 150)
}

internal fun notifyStyle(ctx: Context) = notifyStyleDebounced(ctx)

/**
 * 推荐色色板（万象与锁屏文字共用）。
 *
 * 用「行 + 等大色块」的 LinearLayout，而不是 GridLayout：GridLayout 的测量在色块多时很慢，
 * 外面套高度的展开动画会每帧重新测量，观感就是卡顿。
 */
internal fun fillPalette(
    container: LinearLayout,
    ctx: Context,
    selected: Int,
    enabled: Boolean,
    onPick: (Int) -> Unit
) {
    container.removeAllViews()
    val density = ctx.resources.displayMetrics.density
    val size = (density * 34).toInt()
    val margin = (density * 4).toInt()
    val cell = size + margin * 2
    val available = if (container.width > 0) container.width
    else ctx.resources.displayMetrics.widthPixels - (64 * density).toInt()
    val columns = (available / cell).coerceIn(1, 12)

    var row: LinearLayout? = null
    AodColorPresets.presets.forEachIndexed { index, preset ->
        if (index % columns == 0) {
            val newRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            row = newRow
            container.addView(newRow)
        }
        val chip = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                setMargins(margin, margin, margin, margin)
            }
            background = chipDrawable(preset.color, preset.color == selected)
            contentDescription = preset.name
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.38f
            setOnClickListener { onPick(preset.color) }
        }
        row?.addView(chip)
    }
}

private fun chipDrawable(color: Int, selected: Boolean) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
    setStroke(if (selected) 6 else 2, if (selected) Color.WHITE else 0x55FFFFFF)
}

/** 只在该 group 真的包含这个按钮时才 check，避免 Button is not a child of this group。 */
private fun checkIn(id: Int, vararg groups: MaterialButtonToggleGroup) {
    groups.forEach { g ->
        runCatching {
            if (g.findViewById<View>(id) != null) {
                g.check(id)
                return
            }
        }
    }
}

/** 颜色选择对话框（复用 dialog_custom_color_picker.xml）。 */
internal fun showColorPicker(
    fragment: Fragment,
    title: String,
    initial: Int,
    onConfirm: (Int) -> Unit
) {
    val ctx = fragment.requireContext()
    val content = fragment.layoutInflater.inflate(R.layout.dialog_custom_color_picker, null)
    val preview = content.f(R.id.color_preview)
    val r = content.findViewById<Slider>(R.id.slider_color_r)
    val g = content.findViewById<Slider>(R.id.slider_color_g)
    val b = content.findViewById<Slider>(R.id.slider_color_b)
    val a = content.findViewById<Slider>(R.id.slider_color_a)
    val hex = content.findViewById<EditText>(R.id.hex_color_input)
    val labelR = content.tv(R.id.label_color_r)
    val labelG = content.tv(R.id.label_color_g)
    val labelB = content.tv(R.id.label_color_b)
    val labelA = content.tv(R.id.label_color_a)

    r.value = Color.red(initial).toFloat()
    g.value = Color.green(initial).toFloat()
    b.value = Color.blue(initial).toFloat()
    a.value = Color.alpha(initial).toFloat()

    fun argb() = Color.argb(a.value.toInt(), r.value.toInt(), g.value.toInt(), b.value.toInt())
    fun refresh() {
        val c = argb()
        preview.setBackgroundColor(c)
        labelR.text = "R ${r.value.toInt()}"
        labelG.text = "G ${g.value.toInt()}"
        labelB.text = "B ${b.value.toInt()}"
        labelA.text = "A ${a.value.toInt()}"
        hex.setText(String.format("#%08X", c))
    }
    refresh()
    val listener = Slider.OnChangeListener { _, _, _ -> refresh() }
    listOf(r, g, b, a).forEach { it.addOnChangeListener(listener) }

    MaterialAlertDialogBuilder(ctx)
        .setTitle(title)
        .setView(content)
        .setPositiveButton("确定") { _, _ -> onConfirm(argb()) }
        .setNegativeButton("取消", null)
        .show()
}

private fun dimAll(root: View, dimmed: Boolean) {
    fun walk(v: View) {
        if (v is MaterialSwitch || v is Slider || v is MaterialButton || v is MaterialButtonToggleGroup) {
            v.isEnabled = !dimmed
            v.alpha = if (dimmed) 0.38f else 1f
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(root)
}

/* ------------------------- 焦点通知与锁屏 ------------------------- */

class StyleLockFragment : Fragment(R.layout.fragment_style_lock) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val dimmed = FocusPreferences.isAodchangeEnabled(ctx)
        val customAod = FocusPreferences.isCustomAodLayout(ctx)
        val multiLine = FocusPreferences.isMultiLineLyrics(ctx)

        val sliderSize = view.sl(R.id.slider_text_size)
        val tvSize = view.tv(R.id.text_size_label)
        val linesGroup = view.grp(R.id.lyric_lines_group)
        val transGroup = view.grp(R.id.translation_lines_group)
        val gravityGroup = view.grp(R.id.gravity_group)

        sliderSize.value = FocusPreferences.getLyricTextSize(ctx)
        tvSize.text = "${sliderSize.value.roundToInt()} sp"
        linesGroup.clearChecked()
        linesGroup.check(if (FocusPreferences.getLyricMaxLines(ctx) == 1) R.id.lyric_lines_1 else R.id.lyric_lines_2)
        transGroup.clearChecked()
        transGroup.check(
            if (FocusPreferences.getTranslationMaxLines(ctx) == 1) R.id.translation_lines_1
            else R.id.translation_lines_2
        )
        gravityGroup.clearChecked()
        gravityGroup.check(
            when (FocusPreferences.getLyricGravity(ctx)) {
                FocusPreferences.GRAVITY_LEFT -> R.id.gravity_left
                FocusPreferences.GRAVITY_RIGHT -> R.id.gravity_right
                else -> R.id.gravity_center
            }
        )

        val lockedByMulti = multiLine || customAod || dimmed
        sliderSize.isEnabled = !lockedByMulti
        linesGroup.isEnabled = !lockedByMulti
        transGroup.isEnabled = !lockedByMulti
        if (lockedByMulti) {
            listOf<View>(sliderSize, linesGroup, transGroup).forEach { it.alpha = 0.38f }
        }
        if (customAod || dimmed) dimAll(view, true)

        sliderSize.addOnChangeListener { _, v, _ -> tvSize.text = "${v.roundToInt()} sp" }
        sliderSize.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) {
                FocusPreferences.setLyricTextSize(ctx, slider.value); notifyStyle(ctx)
            }
        })
        linesGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            FocusPreferences.setLyricMaxLines(ctx, if (id == R.id.lyric_lines_1) 1 else 2); notifyStyle(ctx)
        }
        transGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            FocusPreferences.setTranslationMaxLines(ctx, if (id == R.id.translation_lines_1) 1 else 2); notifyStyle(ctx)
        }
        gravityGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            FocusPreferences.setLyricGravity(
                ctx,
                when (id) {
                    R.id.gravity_left -> FocusPreferences.GRAVITY_LEFT
                    R.id.gravity_right -> FocusPreferences.GRAVITY_RIGHT
                    else -> FocusPreferences.GRAVITY_CENTER
                }
            )
            notifyStyle(ctx)
        }
    }
}

/* ------------------------- 万象息屏 ------------------------- */

class StyleAodFragment : Fragment(R.layout.fragment_style_aod) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val enabled = FocusPreferences.isCustomAodLayout(ctx) && !FocusPreferences.isAodchangeEnabled(ctx)
        dimAll(view, !enabled)

        val sliderSize = view.sl(R.id.slider_custom_aod_text_size)
        val tvSize = view.tv(R.id.custom_aod_text_size_label)
        val sliderWidth = view.sl(R.id.slider_custom_aod_width)
        val tvWidth = view.tv(R.id.custom_aod_width_label)
        val sliderIcon = view.sl(R.id.slider_custom_aod_title_icon_size)
        val tvIcon = view.tv(R.id.custom_aod_title_icon_size_label)
        val songGroup = view.grp(R.id.custom_aod_song_info_group)
        val songGroup2 = view.grp(R.id.custom_aod_song_info_group_row2)
        val linesGroup = view.grp(R.id.custom_aod_lyric_lines_group)
        val transGroup = view.grp(R.id.custom_aod_translation_lines_group)
        val gravityGroup = view.grp(R.id.custom_aod_gravity_group)
        val colorGroup = view.grp(R.id.custom_aod_color_mode_group)
        val paletteSection = view.f(R.id.custom_aod_color_palette_section)
        val palette = view.findViewById<LinearLayout>(R.id.custom_aod_color_palette)
        val iconSwitch = view.sw(R.id.custom_aod_title_icon_switch)
        val iconSection = view.f(R.id.custom_aod_title_icon_preset_section)

        sliderSize.value = FocusPreferences.getCustomAodTextSize(ctx)
        tvSize.text = "${sliderSize.value.roundToInt()} sp"
        sliderWidth.value = FocusPreferences.getCustomAodLyricWidth(ctx).toFloat()
        tvWidth.text = FocusPreferences.formatCustomAodLyricWidthLabel(sliderWidth.value.roundToInt())
        sliderIcon.value = FocusPreferences.getCustomAodTitleIconSize(ctx).toFloat()
        tvIcon.text = FocusPreferences.formatCustomAodTitleIconSizeLabel(sliderIcon.value.roundToInt())
        iconSwitch.isChecked = FocusPreferences.isCustomAodTitleIconEnabled(ctx)
        Motion.setExpanded(iconSection, iconSwitch.isChecked)

        songGroup.clearChecked(); songGroup2.clearChecked()
        val songTarget = when (FocusPreferences.getCustomAodSongInfo(ctx)) {
            FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_TITLE -> R.id.custom_aod_song_info_hide_title
            FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_ARTIST -> R.id.custom_aod_song_info_hide_artist
            FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_ALL -> R.id.custom_aod_song_info_hide_all
            else -> R.id.custom_aod_song_info_all
        }
        checkIn(songTarget, songGroup, songGroup2)
        linesGroup.clearChecked()
        linesGroup.check(
            if (FocusPreferences.getCustomAodLyricMaxLines(ctx) == 1) R.id.custom_aod_lyric_lines_1
            else R.id.custom_aod_lyric_lines_2
        )
        transGroup.clearChecked()
        transGroup.check(
            if (FocusPreferences.getCustomAodTranslationMaxLines(ctx) == 1) R.id.custom_aod_translation_lines_1
            else R.id.custom_aod_translation_lines_2
        )
        gravityGroup.clearChecked()
        gravityGroup.check(
            when (FocusPreferences.getCustomAodGravity(ctx)) {
                FocusPreferences.GRAVITY_LEFT -> R.id.custom_aod_gravity_left
                FocusPreferences.GRAVITY_RIGHT -> R.id.custom_aod_gravity_right
                else -> R.id.custom_aod_gravity_center
            }
        )
        colorGroup.clearChecked()
        colorGroup.check(
            when (FocusPreferences.getCustomAodColorMode(ctx)) {
                FocusPreferences.CUSTOM_AOD_COLOR_ALBUM -> R.id.custom_aod_color_album
                FocusPreferences.CUSTOM_AOD_COLOR_PRESET -> R.id.custom_aod_color_preset
                else -> R.id.custom_aod_color_white
            }
        )

        fun refreshColor() {
            val preset = FocusPreferences.getCustomAodColorMode(ctx) == FocusPreferences.CUSTOM_AOD_COLOR_PRESET
            if (preset) {
                fillPalette(palette, ctx, FocusPreferences.getCustomAodPresetColor(ctx), enabled) { c ->
                    FocusPreferences.setCustomAodPresetColor(ctx, c)
                    FocusPreferences.setCustomAodColorMode(ctx, FocusPreferences.CUSTOM_AOD_COLOR_PRESET)
                    refreshColor(); notifyStyle(ctx)
                }
            }
            // 先填好色板再展开，高度才按真实内容量
            Motion.setExpanded(paletteSection, preset)
        }
        refreshColor()

        val realtime = FocusPreferences.getLyricSource(ctx) == FocusPreferences.LYRIC_SOURCE_SUPERLYRIC
        if (realtime) {
            transGroup.isEnabled = false
            transGroup.alpha = 0.38f
        }

        sliderSize.addOnChangeListener { _, v, _ -> tvSize.text = "${v.roundToInt()} sp" }
        sliderSize.addOnSliderTouchListener(stop { FocusPreferences.setCustomAodTextSize(ctx, it); notifyStyle(ctx) })
        sliderWidth.addOnChangeListener { _, v, _ -> tvWidth.text = FocusPreferences.formatCustomAodLyricWidthLabel(v.roundToInt()) }
        sliderWidth.addOnSliderTouchListener(stop {
            FocusPreferences.setCustomAodLyricWidth(ctx, it.roundToInt()); notifyStyle(ctx)
        })
        sliderIcon.addOnChangeListener { _, v, _ ->
            tvIcon.text = FocusPreferences.formatCustomAodTitleIconSizeLabel(v.roundToInt())
        }
        sliderIcon.addOnSliderTouchListener(stop {
            FocusPreferences.setCustomAodTitleIconSize(ctx, it.roundToInt()); notifyStyle(ctx)
        })
        iconSwitch.setOnCheckedChangeListener { _, c ->
            FocusPreferences.setCustomAodTitleIconEnabled(ctx, c)
            Motion.setExpanded(iconSection, c)
            notifyStyle(ctx)
        }
        val songListener = { id: Int ->
            val mode = when (id) {
                R.id.custom_aod_song_info_hide_title -> FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_TITLE
                R.id.custom_aod_song_info_hide_artist -> FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_ARTIST
                R.id.custom_aod_song_info_hide_all -> FocusPreferences.CUSTOM_AOD_SONG_INFO_HIDE_ALL
                else -> FocusPreferences.CUSTOM_AOD_SONG_INFO_ALL
            }
            FocusPreferences.setCustomAodSongInfo(ctx, mode); notifyStyle(ctx)
        }
        songGroup.addOnButtonCheckedListener { _, id, c -> if (c) songListener(id) }
        songGroup2.addOnButtonCheckedListener { _, id, c -> if (c) songListener(id) }
        linesGroup.addOnButtonCheckedListener { _, id, c ->
            if (!c) return@addOnButtonCheckedListener
            FocusPreferences.setCustomAodLyricMaxLines(ctx, if (id == R.id.custom_aod_lyric_lines_1) 1 else 2)
            notifyStyle(ctx)
        }
        transGroup.addOnButtonCheckedListener { _, id, c ->
            if (!c) return@addOnButtonCheckedListener
            FocusPreferences.setCustomAodTranslationMaxLines(
                ctx, if (id == R.id.custom_aod_translation_lines_1) 1 else 2
            )
            notifyStyle(ctx)
        }
        gravityGroup.addOnButtonCheckedListener { _, id, c ->
            if (!c) return@addOnButtonCheckedListener
            FocusPreferences.setCustomAodGravity(
                ctx,
                when (id) {
                    R.id.custom_aod_gravity_left -> FocusPreferences.GRAVITY_LEFT
                    R.id.custom_aod_gravity_right -> FocusPreferences.GRAVITY_RIGHT
                    else -> FocusPreferences.GRAVITY_CENTER
                }
            )
            notifyStyle(ctx)
        }
        colorGroup.addOnButtonCheckedListener { _, id, c ->
            if (!c) return@addOnButtonCheckedListener
            FocusPreferences.setCustomAodColorMode(
                ctx,
                when (id) {
                    R.id.custom_aod_color_album -> FocusPreferences.CUSTOM_AOD_COLOR_ALBUM
                    R.id.custom_aod_color_preset -> FocusPreferences.CUSTOM_AOD_COLOR_PRESET
                    else -> FocusPreferences.CUSTOM_AOD_COLOR_WHITE
                }
            )
            refreshColor(); notifyStyle(ctx)
        }
        view.findViewById<MaterialButton>(R.id.btn_custom_aod_pick_color).setOnClickListener {
            showColorPicker(this, "万象歌词颜色", FocusPreferences.getCustomAodPresetColor(ctx)) { c ->
                FocusPreferences.setCustomAodPresetColor(ctx, c)
                FocusPreferences.setCustomAodColorMode(ctx, FocusPreferences.CUSTOM_AOD_COLOR_PRESET)
                refreshColor(); notifyStyle(ctx)
            }
        }
    }

    private fun stop(persist: (Float) -> Unit) = object : Slider.OnSliderTouchListener {
        override fun onStartTrackingTouch(slider: Slider) = Unit
        override fun onStopTrackingTouch(slider: Slider) = persist(slider.value)
    }
}
