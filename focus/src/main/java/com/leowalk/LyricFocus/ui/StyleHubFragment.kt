package com.leowalk.LyricFocus.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.R
import kotlin.math.roundToInt

/**
 * 样式首页：通用样式直接铺在这里（取色 / 背景 / 内容开关），
 * 下面三个入口进入 焦点通知与锁屏、多行模式、万象息屏。
 */
class StyleHubFragment : Fragment(R.layout.fragment_style_hub) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindCommon(view)
        view.findViewById<View>(R.id.hub_lock).setOnClickListener {
            open("焦点通知与锁屏") { StyleLockFragment() }
        }
        view.findViewById<View>(R.id.hub_multi).setOnClickListener {
            open("多行模式") { StyleMultiFragment() }
        }
        view.findViewById<View>(R.id.hub_aod).setOnClickListener {
            open("万象息屏") { StyleAodFragment() }
        }
        view.findViewById<View>(R.id.hub_reset)?.setOnClickListener { resetAll() }
    }

    /** 恢复默认：把三个子页面涉及的 prefs 全部写回默认值。 */
    private fun resetAll() {
        val ctx = requireContext()
        FocusPreferences.setSwapLyricTranslation(ctx, false)
        FocusPreferences.setSingleLineOnly(ctx, false)
        FocusPreferences.setMonetDynamicColorEnabled(ctx, false)
        FocusPreferences.setMonetBgOnly(ctx, false)
        FocusPreferences.setTextColorExtractionEnabled(ctx, false)
        FocusPreferences.setFocusBackground(ctx, FocusPreferences.BACKGROUND_DEFAULT)
        FocusPreferences.setExtractedColorOpacity(ctx, 100)
        FocusPreferences.setLyricTextColor(ctx, FocusPreferences.TEXT_COLOR_WHITE)
        FocusPreferences.setLyricTextSize(ctx, FocusPreferences.DEFAULT_LYRIC_TEXT_SIZE_SP)
        FocusPreferences.setLyricGravity(ctx, FocusPreferences.GRAVITY_CENTER)
        FocusPreferences.setLyricMaxLines(ctx, 2)
        FocusPreferences.setTranslationMaxLines(ctx, 1)
        FocusPreferences.setMultiLineLyrics(ctx, false)
        FocusPreferences.setMultiLineHeightDp(ctx, FocusPreferences.DEFAULT_MULTI_LINE_HEIGHT_DP)
        FocusPreferences.setMultiLineLineSpacingDp(ctx, FocusPreferences.DEFAULT_MULTI_LINE_LINE_SPACING_DP)
        FocusPreferences.setMultiLineTextSize(ctx, FocusPreferences.DEFAULT_MULTI_LINE_TEXT_SIZE_SP)
        FocusPreferences.setMultiLineShowTranslation(ctx, true)
        FocusPreferences.setMultiLineCurrentTranslationOnly(ctx, false)
        FocusPreferences.setAodMultiLineOnly(ctx, false)
        FocusPreferences.setCustomAodTextSize(ctx, FocusPreferences.DEFAULT_LYRIC_TEXT_SIZE_SP)
        FocusPreferences.setCustomAodLyricWidth(ctx, FocusPreferences.DEFAULT_CUSTOM_AOD_LYRIC_WIDTH)
        FocusPreferences.setCustomAodSongInfo(ctx, FocusPreferences.CUSTOM_AOD_SONG_INFO_ALL)
        FocusPreferences.setCustomAodLyricMaxLines(ctx, 2)
        FocusPreferences.setCustomAodTranslationMaxLines(ctx, 1)
        FocusPreferences.setCustomAodTitleIconEnabled(ctx, false)
        FocusPreferences.setCustomAodTitleIconSize(ctx, FocusPreferences.DEFAULT_CUSTOM_AOD_TITLE_ICON_SIZE)
        FocusPreferences.setCustomAodGravity(ctx, FocusPreferences.GRAVITY_CENTER)
        FocusPreferences.setCustomAodColorMode(ctx, FocusPreferences.CUSTOM_AOD_COLOR_WHITE)
        notifyStyle(ctx)
        android.widget.Toast.makeText(ctx, "样式已恢复默认", android.widget.Toast.LENGTH_SHORT).show()
        parentFragmentManager.beginTransaction().detach(this).attach(this).commit()
    }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.setDisplayHomeAsUpEnabled(false)
        (activity as? AppCompatActivity)?.let { TitleMotion.set(it, "样式") }
        val v = view ?: return
        val ctx = requireContext()
        val customAod = FocusPreferences.isCustomAodLayout(ctx)
        val multiLine = FocusPreferences.isMultiLineLyrics(ctx)
        v.findViewById<TextView>(R.id.hub_lock_value).text = when {
            customAod -> "已被万象接管"
            multiLine -> "多行已接管字号"
            else -> "单行"
        }
        v.findViewById<TextView>(R.id.hub_multi_value).text =
            if (multiLine) "${FocusPreferences.getMultiLineHeightDp(ctx)}dp" else "未启用"
        v.findViewById<TextView>(R.id.hub_aod_value).text =
            if (customAod) "已启用" else "未启用"
        val mode = when {
            !FocusPreferences.isFocusEnabled(ctx) -> "未启用"
            FocusPreferences.isAodchangeEnabled(ctx) -> "外部渲染"
            customAod -> "万象息屏"
            else -> "焦点通知"
        }
        val monet = FocusPreferences.isMonetDynamicColorEnabled(ctx) ||
            FocusPreferences.isTextColorExtractionEnabled(ctx)
        v.findViewById<TextView>(R.id.tv_style_hub_summary).text =
            "当前生效：$mode · ${if (multiLine) "多行" else "单行"} · ${if (monet) "封面取色" else "手动配色"}"
    }

    /* ---------------- 通用设置（原「通用」卡片） ---------------- */

    private fun bindCommon(view: View) {
        val ctx = requireContext()
        if (FocusPreferences.isAodchangeEnabled(ctx)) return

        val swSwap = view.findViewById<MaterialSwitch>(R.id.switch_swap_lyric_translation)
        val swSingle = view.findViewById<MaterialSwitch>(R.id.switch_single_line_only)
        val bgGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.background_group)
        val bgGroup2 = view.findViewById<MaterialButtonToggleGroup>(R.id.background_group_row2)
        val bgPick = view.findViewById<MaterialButton>(R.id.btn_background_pick_color)
        val opacitySection = view.findViewById<View>(R.id.extracted_opacity_section)
        val sliderOpacity = view.findViewById<Slider>(R.id.slider_extracted_opacity)
        val tvOpacity = view.findViewById<TextView>(R.id.extracted_opacity_label)

        swSwap.isChecked = FocusPreferences.isSwapLyricTranslation(ctx)
        swSingle.isChecked = FocusPreferences.isSingleLineOnly(ctx)
        sliderOpacity.value = FocusPreferences.getExtractedColorOpacity(ctx).toFloat()
        tvOpacity.text = "${sliderOpacity.value.roundToInt()}%"

        var bindingBg = false
        fun bindBackground() {
            val bg = FocusPreferences.getFocusBackground(ctx)
            bindingBg = true
            bgGroup.clearChecked()
            bgGroup2.clearChecked()
            val target = when (bg) {
                FocusPreferences.BACKGROUND_BLACK -> R.id.background_black
                FocusPreferences.BACKGROUND_ALBUM -> R.id.background_album
                FocusPreferences.BACKGROUND_WHITE -> R.id.background_white
                FocusPreferences.BACKGROUND_CUSTOM -> R.id.background_custom
                else -> R.id.background_default
            }
            listOf(bgGroup, bgGroup2).forEach { g ->
                runCatching {
                    if (g.findViewById<View>(target) != null) g.check(target)
                }
            }
            bindingBg = false
            Motion.setExpanded(bgPick, bg == FocusPreferences.BACKGROUND_CUSTOM)
        }

        fun refresh() {
            val monet = FocusPreferences.isMonetDynamicColorEnabled(ctx)
            val text = FocusPreferences.isTextColorExtractionEnabled(ctx)
            val bg = FocusPreferences.getFocusBackground(ctx)
            Motion.setExpanded(
                opacitySection,
                monet || text || bg == FocusPreferences.BACKGROUND_CUSTOM ||
                    bg == FocusPreferences.BACKGROUND_ALBUM
            )
        }

        swSwap.setOnCheckedChangeListener { _, c ->
            FocusPreferences.setSwapLyricTranslation(ctx, c); notifyStyle(ctx)
        }
        swSingle.setOnCheckedChangeListener { _, c ->
            if (FocusPreferences.isMultiLineLyrics(ctx)) {
                swSingle.isChecked = FocusPreferences.isSingleLineOnly(ctx)
                return@setOnCheckedChangeListener
            }
            FocusPreferences.setSingleLineOnly(ctx, c); notifyStyle(ctx)
        }
        swSingle.isEnabled = !FocusPreferences.isMultiLineLyrics(ctx)
        swSingle.alpha = if (swSingle.isEnabled) 1f else 0.38f
        val bgListener = listener@{ id: Int ->
            if (bindingBg) return@listener
            val value = when (id) {
                R.id.background_black -> FocusPreferences.BACKGROUND_BLACK
                R.id.background_album -> FocusPreferences.BACKGROUND_ALBUM
                R.id.background_white -> FocusPreferences.BACKGROUND_WHITE
                R.id.background_custom -> FocusPreferences.BACKGROUND_CUSTOM
                else -> FocusPreferences.BACKGROUND_DEFAULT
            }
            FocusPreferences.setFocusBackground(ctx, value)
            // 背景变了要重算文字/背景的取色归属，避免「文字跟随封面 + 背景默认」仍走背景取色
            val albumText = FocusPreferences.isTextColorExtractionEnabled(ctx) ||
                (FocusPreferences.isMonetDynamicColorEnabled(ctx) && !FocusPreferences.isMonetBgOnly(ctx))
            if (value == FocusPreferences.BACKGROUND_ALBUM) {
                FocusPreferences.setMonetDynamicColorEnabled(ctx, true)
                FocusPreferences.setMonetBgOnly(ctx, !albumText)
                FocusPreferences.setTextColorExtractionEnabled(ctx, false)
            } else {
                FocusPreferences.setMonetDynamicColorEnabled(ctx, false)
                FocusPreferences.setMonetBgOnly(ctx, false)
                FocusPreferences.setTextColorExtractionEnabled(ctx, albumText)
            }
            bindBackground(); refresh(); notifyStyle(ctx)
        }
        bgGroup.addOnButtonCheckedListener { _, id, checked -> if (checked) bgListener(id) }
        bgGroup2.addOnButtonCheckedListener { _, id, checked -> if (checked) bgListener(id) }
        bgPick.setOnClickListener { showBgColorPicker() }
        sliderOpacity.addOnChangeListener { _, v, _ -> tvOpacity.text = "${v.roundToInt()}%" }
        sliderOpacity.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) {
                FocusPreferences.setExtractedColorOpacity(ctx, slider.value.roundToInt()); notifyStyle(ctx)
            }
        })

        // 文字颜色（与背景颜色相互独立）
        val textSource = view.findViewById<MaterialButtonToggleGroup>(R.id.hub_text_source)
        val textManualBox = view.findViewById<View>(R.id.hub_text_manual_box)
        val textColorGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.hub_text_color_group)
        val textPalette = view.findViewById<android.widget.GridLayout>(R.id.hub_text_palette)
        val textPick = view.findViewById<MaterialButton>(R.id.hub_text_pick)

        fun textFromAlbum(): Boolean {
            val monet = FocusPreferences.isMonetDynamicColorEnabled(ctx)
            val bgOnly = FocusPreferences.isMonetBgOnly(ctx)
            return FocusPreferences.isTextColorExtractionEnabled(ctx) || (monet && !bgOnly)
        }

        var bindingText = false
        fun bindText() {
            bindingText = true
            val album = textFromAlbum()
            runCatching {
                textSource.clearChecked()
                textSource.check(if (album) R.id.hub_text_album else R.id.hub_text_manual)
            }
            textColorGroup.clearChecked()
            val target = when (FocusPreferences.getLyricTextColor(ctx)) {
                FocusPreferences.TEXT_COLOR_BLACK -> R.id.hub_text_black
                FocusPreferences.TEXT_COLOR_PRESET -> R.id.hub_text_preset
                else -> R.id.hub_text_white
            }
            runCatching { textColorGroup.check(target) }
            val preset = FocusPreferences.getLyricTextColor(ctx) == FocusPreferences.TEXT_COLOR_PRESET
            if (preset) {
                fillPalette(textPalette, ctx, FocusPreferences.getLyricTextPresetColor(ctx), true) { c ->
                    FocusPreferences.setLyricTextPresetColor(ctx, c)
                    FocusPreferences.setLyricTextColor(ctx, FocusPreferences.TEXT_COLOR_PRESET)
                    bindText(); notifyStyle(ctx)
                }
            }
            // 先填内容再收放，量高度时才拿得到真实尺寸；
            // 手动区自己要做显隐时，子区域直接落位，避免两级高度动画互相裁剪
            val boxVisible = !album
            val boxAnimating = (textManualBox.visibility == View.VISIBLE) != boxVisible
            Motion.setExpanded(textPalette, preset, animate = !boxAnimating)
            Motion.setExpanded(textPick, preset, animate = !boxAnimating)
            Motion.setExpanded(textManualBox, boxVisible)
            bindingText = false
        }

        fun applyColorSource() {
            val albumText = textSource.checkedButtonId == R.id.hub_text_album
            val albumBg = FocusPreferences.getFocusBackground(ctx) == FocusPreferences.BACKGROUND_ALBUM
            when {
                albumText && albumBg -> {
                    FocusPreferences.setMonetDynamicColorEnabled(ctx, true)
                    FocusPreferences.setMonetBgOnly(ctx, false)
                    FocusPreferences.setTextColorExtractionEnabled(ctx, false)
                }
                albumText -> {
                    FocusPreferences.setMonetDynamicColorEnabled(ctx, false)
                    FocusPreferences.setTextColorExtractionEnabled(ctx, true)
                }
                albumBg -> {
                    FocusPreferences.setMonetDynamicColorEnabled(ctx, true)
                    FocusPreferences.setMonetBgOnly(ctx, true)
                    FocusPreferences.setTextColorExtractionEnabled(ctx, false)
                }
                else -> {
                    FocusPreferences.setMonetDynamicColorEnabled(ctx, false)
                    FocusPreferences.setTextColorExtractionEnabled(ctx, false)
                }
            }
        }

        textSource.addOnButtonCheckedListener { _, _, checked ->
            if (!checked || bindingText) return@addOnButtonCheckedListener
            applyColorSource(); bindText(); refresh(); notifyStyle(ctx)
        }
        textColorGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked || bindingText) return@addOnButtonCheckedListener
            FocusPreferences.setLyricTextColor(
                ctx,
                when (id) {
                    R.id.hub_text_black -> FocusPreferences.TEXT_COLOR_BLACK
                    R.id.hub_text_preset -> FocusPreferences.TEXT_COLOR_PRESET
                    else -> FocusPreferences.TEXT_COLOR_WHITE
                }
            )
            bindText(); notifyStyle(ctx)
        }
        textPick.setOnClickListener {
            showColorPicker(this, "自定义文字颜色", FocusPreferences.getLyricTextPresetColor(ctx)) { c ->
                FocusPreferences.setLyricTextPresetColor(ctx, c)
                FocusPreferences.setLyricTextColor(ctx, FocusPreferences.TEXT_COLOR_PRESET)
                bindText(); notifyStyle(ctx)
            }
        }
        bindText()

        bindBackground()
        refresh()
    }

    private fun showBgColorPicker() {
        val ctx = requireContext()
        val content = layoutInflater.inflate(R.layout.dialog_custom_color_picker, null)
        val preview = content.findViewById<View>(R.id.color_preview)
        val r = content.findViewById<Slider>(R.id.slider_color_r)
        val g = content.findViewById<Slider>(R.id.slider_color_g)
        val b = content.findViewById<Slider>(R.id.slider_color_b)
        val a = content.findViewById<Slider>(R.id.slider_color_a)
        val hex = content.findViewById<android.widget.EditText>(R.id.hex_color_input)
        val initial = FocusPreferences.getFocusBgCustomColor(ctx)
        r.value = Color.red(initial).toFloat()
        g.value = Color.green(initial).toFloat()
        b.value = Color.blue(initial).toFloat()
        a.value = 255f
        fun argb() = Color.argb(255, r.value.toInt(), g.value.toInt(), b.value.toInt())
        fun refresh() {
            val c = argb()
            preview.setBackgroundColor(c)
            hex.setText(String.format("#%08X", c))
        }
        refresh()
        val listener = Slider.OnChangeListener { _, _, _ -> refresh() }
        listOf(r, g, b, a).forEach { it.addOnChangeListener(listener) }
        MaterialAlertDialogBuilder(ctx)
            .setTitle("自定义背景颜色")
            .setView(content)
            .setPositiveButton("确定") { _, _ ->
                FocusPreferences.setFocusBgCustomColor(ctx, argb())
                FocusPreferences.setFocusBackground(ctx, FocusPreferences.BACKGROUND_CUSTOM)
                notifyStyle(ctx)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun notifyStyle(ctx: android.content.Context) = notifyStyleDebounced(ctx)

    private inline fun open(title: String, page: () -> Fragment) {
        val activity = activity as? AppCompatActivity ?: return
        activity.supportActionBar?.let {
            TitleMotion.set(activity, title)
            it.setDisplayHomeAsUpEnabled(true)
            it.setHomeAsUpIndicator(R.drawable.ic_arrow_back)
        }
        PageTransitions.push(parentFragmentManager.beginTransaction())
            .replace(R.id.nav_host_fragment, page())
            .addToBackStack(title)
            .commit()
    }
}
