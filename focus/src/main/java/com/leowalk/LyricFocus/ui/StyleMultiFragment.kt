package com.leowalk.LyricFocus.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.R
import kotlin.math.roundToInt

/** 多行模式（从样式页拆出的独立页）。 */
class StyleMultiFragment : Fragment(R.layout.fragment_style_multi) {

    private lateinit var switchMulti: MaterialSwitch
    private lateinit var switchShowTrans: MaterialSwitch
    private lateinit var switchCurOnly: MaterialSwitch
    private lateinit var switchAodOnly: MaterialSwitch
    private lateinit var sliderHeight: Slider
    private lateinit var tvHeight: TextView
    private lateinit var sliderSpacing: Slider
    private lateinit var tvSpacing: TextView
    private lateinit var sliderSize: Slider
    private lateinit var tvSize: TextView
    private lateinit var rowHeight: View
    private lateinit var rowSpacing: View
    private lateinit var rowTranslation: View
    private lateinit var rowCurOnly: View
    private lateinit var rowAodOnly: View
    private lateinit var rowSize: View
    private lateinit var tvCurrentTranslationTitle: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        switchMulti = view.findViewById(R.id.switch_multi_line_lyrics)
        switchShowTrans = view.findViewById(R.id.switch_multi_line_show_translation)
        switchCurOnly = view.findViewById(R.id.switch_multi_line_current_translation_only)
        switchAodOnly = view.findViewById(R.id.switch_aod_multi_line_only)
        sliderHeight = view.findViewById(R.id.slider_multi_line_height)
        tvHeight = view.findViewById(R.id.multi_line_height_label)
        sliderSpacing = view.findViewById(R.id.slider_multi_line_line_spacing)
        tvSpacing = view.findViewById(R.id.multi_line_line_spacing_label)
        sliderSize = view.findViewById(R.id.slider_multi_line_text_size)
        tvSize = view.findViewById(R.id.multi_line_text_size_label)
        rowHeight = view.findViewById(R.id.multi_line_height_row)
        rowSpacing = view.findViewById(R.id.multi_line_line_spacing_row)
        rowTranslation = view.findViewById(R.id.multi_line_translation_row)
        rowCurOnly = view.findViewById(R.id.multi_line_current_translation_only_row)
        rowAodOnly = view.findViewById(R.id.aod_multi_line_only_row)
        rowSize = view.findViewById(R.id.multi_line_text_size_row)
        tvCurrentTranslationTitle = view.findViewById(R.id.multi_line_current_translation_title)

        val ctx = requireContext()
        tvCurrentTranslationTitle.text = if (FocusPreferences.isSwapLyricTranslation(ctx))
            "仅当前行显示第一行" else "仅当前行显示翻译"
        switchMulti.isChecked = FocusPreferences.isMultiLineLyrics(ctx)
        switchShowTrans.isChecked = FocusPreferences.isMultiLineShowTranslation(ctx)
        switchCurOnly.isChecked = FocusPreferences.isMultiLineCurrentTranslationOnly(ctx)
        switchAodOnly.isChecked = FocusPreferences.isAodMultiLineOnly(ctx)
        sliderHeight.value = FocusPreferences.getMultiLineHeightDp(ctx).toFloat()
        tvHeight.text = "${sliderHeight.value.roundToInt()} dp"
        sliderSpacing.value = FocusPreferences.getMultiLineLineSpacingDp(ctx).toFloat()
        tvSpacing.text = "${sliderSpacing.value.roundToInt()} dp"
        sliderSize.value = FocusPreferences.getMultiLineTextSize(ctx)
        tvSize.text = "${sliderSize.value.roundToInt()} sp"

        switchMulti.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setMultiLineLyrics(ctx, checked)
            val swap = FocusPreferences.isSwapLyricTranslation(ctx)
            // 标题放在行内 TextView 上；开关本身不显示文字，避免和行标题重复
            tvCurrentTranslationTitle.text = if (swap) "仅当前行显示第一行" else "仅当前行显示翻译"
            applyEnabled()
            notifyStyle()
        }
        switchShowTrans.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setMultiLineShowTranslation(ctx, checked)
            applyEnabled()
            notifyStyle()
        }
        switchCurOnly.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setMultiLineCurrentTranslationOnly(ctx, checked)
            notifyStyle()
        }
        switchAodOnly.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setAodMultiLineOnly(ctx, checked)
            notifyStyle()
        }
        sliderHeight.addOnChangeListener { _, v, _ -> tvHeight.text = "${v.roundToInt()} dp" }
        sliderHeight.addOnSliderTouchListener(finish { FocusPreferences.setMultiLineHeightDp(ctx, it.roundToInt()) })
        sliderSpacing.addOnChangeListener { _, v, _ -> tvSpacing.text = "${v.roundToInt()} dp" }
        sliderSpacing.addOnSliderTouchListener(finish { FocusPreferences.setMultiLineLineSpacingDp(ctx, it.roundToInt()) })
        sliderSize.addOnChangeListener { _, v, _ -> tvSize.text = "${v.roundToInt()} sp" }
        sliderSize.addOnSliderTouchListener(finish { FocusPreferences.setMultiLineTextSize(ctx, it) })

        applyEnabled()
    }

    private fun applyEnabled() {
        val ctx = requireContext()
        val aodchange = FocusPreferences.isAodchangeEnabled(ctx)
        val customAod = FocusPreferences.isCustomAodLayout(ctx)
        val on = switchMulti.isChecked && !aodchange && !customAod
        switchMulti.isEnabled = !aodchange && !customAod
        sliderHeight.isEnabled = on
        sliderSpacing.isEnabled = on
        sliderSize.isEnabled = on
        switchShowTrans.isEnabled = on
        switchAodOnly.isEnabled = on
        switchCurOnly.isEnabled = on && switchShowTrans.isChecked
        // 参数行：关闭时整行收起（高度 + 透明度），而不是一堆灰条瞬间消失
        Motion.setExpanded(rowHeight, on)
        Motion.setExpanded(rowSpacing, on)
        Motion.setExpanded(rowSize, on)
        Motion.setExpanded(rowTranslation, on)
        Motion.setExpanded(rowAodOnly, on)
        Motion.setExpanded(rowCurOnly, on && switchShowTrans.isChecked)
        val alpha = if (on) 1f else 0.38f
        listOf(sliderHeight, sliderSpacing, sliderSize, switchShowTrans, switchAodOnly, switchCurOnly)
            .forEach { it.alpha = if (it.isEnabled) 1f else alpha }
    }

    private fun finish(persist: (Float) -> Unit) = object : Slider.OnSliderTouchListener {
        override fun onStartTrackingTouch(slider: Slider) = Unit
        override fun onStopTrackingTouch(slider: Slider) {
            persist(slider.value)
            notifyStyle()
        }
    }

    private fun notifyStyle() {
        notifyStyleDebounced(requireContext())
    }
}
