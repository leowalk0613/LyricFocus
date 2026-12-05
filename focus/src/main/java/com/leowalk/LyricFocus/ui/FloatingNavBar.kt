package com.leowalk.LyricFocus.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.Interpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.color.MaterialColors
import com.leowalk.LyricFocus.R

/**
 * 悬浮底栏：常驻图标 + 文字，选中态由一颗滑动胶囊指示。
 *
 * - 宽度固定，切页不改变栏体尺寸
 * - 胶囊在格子之间滑动（200ms，M3 emphasized），整块覆盖图标与文字
 * - 图标与文字的颜色用 ArgbEvaluator 渐变，与胶囊同一时长落位，不硬切换也不拖尾
 * - 没有涟漪：按压只有触感反馈，不给视觉
 */
class FloatingNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    data class Item(val iconRes: Int, val label: String)

    var items: List<Item> = emptyList()
        set(value) {
            field = value
            rebuild()
        }

    var onSelected: ((Int) -> Unit)? = null

    private val itemWidth = dp(72f)
    private val barHeight = dp(64f)
    private val indicatorWidth = dp(62f)
    private val indicatorHeight = dp(50f)
    private val indicatorTop = dp(7f)
    private val indicatorRadius = indicatorHeight / 2f
    private val iconSize = dp(24f)
    private val iconTop = dp(12f)
    private val labelTop = dp(38f)

    private val colorIndicator = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorSecondaryContainer, 0
    )
    private val colorIconSelected = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorOnSecondaryContainer, 0
    )
    private val colorIconNormal = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
    )
    private val colorLabelSelected = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorOnSurface, 0
    )
    private val colorLabelNormal = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
    )

    private val emphasized: Interpolator = Motion.emphasized(context)

    private var selectedIndex = 0
    private var indicator: View? = null
    private val icons = mutableListOf<ImageView>()
    private val labels = mutableListOf<TextView>()
    private val colorAnimators = mutableMapOf<String, ValueAnimator>()

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun setSelected(index: Int, animated: Boolean = true) {
        if (index !in items.indices) return
        val changed = index != selectedIndex
        selectedIndex = index
        applySelection(animated && changed)
    }

    private fun rebuild() {
        removeAllViews()
        icons.clear()
        labels.clear()
        colorAnimators.clear()

        val pill = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = indicatorRadius
                setColor(colorIndicator)
            }
            alpha = 0f
        }
        addView(
            pill,
            LayoutParams(
                indicatorWidth.toInt(),
                indicatorHeight.toInt(),
                Gravity.TOP or Gravity.START
            ).apply { topMargin = indicatorTop.toInt() }
        )
        indicator = pill

        val container = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        addView(
            container,
            LayoutParams(
                (itemWidth * items.size).toInt(),
                barHeight.toInt(),
                Gravity.TOP or Gravity.START
            )
        )

        items.forEachIndexed { index, item ->
            val holder = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(itemWidth.toInt(), barHeight.toInt())
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    // 同 tab 再点也回调：由宿主决定是回根部还是滚回顶部
                    onSelected?.invoke(index)
                }
            }

            val icon = ImageView(context).apply {
                setImageResource(item.iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                imageTintList = ColorStateList.valueOf(colorIconNormal)
                layoutParams = LayoutParams(
                    iconSize.toInt(),
                    iconSize.toInt(),
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply { topMargin = iconTop.toInt() }
            }
            holder.addView(icon)

            val label = TextView(context).apply {
                text = item.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                gravity = Gravity.CENTER
                setTextColor(colorLabelNormal)
                includeFontPadding = false
                layoutParams = LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply { topMargin = labelTop.toInt() }
            }
            holder.addView(label)

            icons.add(icon)
            labels.add(label)
            container.addView(holder)
        }

        post { applySelection(animated = false) }
    }

    private fun applySelection(animated: Boolean) {
        val pill = indicator ?: return
        val targetX = xFor(selectedIndex)

        if (!animated) {
            pill.animate().cancel()
            pill.alpha = 1f
            pill.x = targetX
            icons.forEachIndexed { index, icon ->
                val selected = index == selectedIndex
                icon.imageTintList = ColorStateList.valueOf(
                    if (selected) colorIconSelected else colorIconNormal
                )
                labels.getOrNull(index)?.setTextColor(
                    if (selected) colorLabelSelected else colorLabelNormal
                )
            }
            return
        }

        if (pill.alpha < 1f) {
            pill.alpha = 0f
            pill.animate()
                .alpha(1f)
                .setDuration(Motion.DURATION_CONTROL / 2)
                .setInterpolator(emphasized)
                .start()
        }
        pill.animate()
            .x(targetX)
            .setDuration(Motion.DURATION_CONTROL)
            .setInterpolator(emphasized)
            .withLayer()
            .start()

        icons.forEachIndexed { index, icon ->
            val selected = index == selectedIndex
            animateColor(
                key = "icon$index",
                current = icon.imageTintList?.defaultColor ?: colorIconNormal,
                target = if (selected) colorIconSelected else colorIconNormal
            ) { icon.imageTintList = ColorStateList.valueOf(it) }

            val label = labels.getOrNull(index) ?: return@forEachIndexed
            animateColor(
                key = "label$index",
                current = label.currentTextColor,
                target = if (selected) colorLabelSelected else colorLabelNormal
            ) { label.setTextColor(it) }
        }
    }

    private fun animateColor(key: String, current: Int, target: Int, apply: (Int) -> Unit) {
        if (current == target) return
        colorAnimators.remove(key)?.cancel()
        val animator = ValueAnimator.ofObject(ArgbEvaluator(), current, target).apply {
            duration = Motion.DURATION_CONTROL
            interpolator = emphasized
            addUpdateListener { apply(it.animatedValue as Int) }
            start()
        }
        colorAnimators[key] = animator
    }

    private fun xFor(index: Int): Float {
        return index * itemWidth + (itemWidth - indicatorWidth) / 2f
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun dp(value: Int): Float = dp(value.toFloat())
}
