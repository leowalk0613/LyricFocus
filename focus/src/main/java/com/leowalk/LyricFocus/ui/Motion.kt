package com.leowalk.LyricFocus.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import com.leowalk.LyricFocus.R
import java.util.WeakHashMap

/**
 * 应用内统一的 M3 动效令牌与「展开 / 收起」动画。
 *
 * 时长与曲线都取自 Material 3 的 motion tokens：
 * - 页面级过渡 300ms（M3 medium2），进入用 emphasized decelerate、离开用 emphasized accelerate
 * - 小控件（底栏胶囊、图标着色）200ms，用 emphasized
 * - 折叠区块展开 260ms / 收起 200ms，让位移和透明度同一条曲线走完
 *
 * 曲线资源见 res/interpolator/motion_emphasized*.xml，数值与 Material 的
 * m3_sys_motion_easing_emphasized(_accelerate/_decelerate) 一致。
 */
object Motion {

    /** 小控件动效（胶囊滑动、颜色渐变、箭头旋转）。 */
    const val DURATION_CONTROL = 200L

    /** 页面 / Activity 过渡，与 res/anim 下的时长保持一致。 */
    const val DURATION_PAGE = 300L

    private const val DURATION_EXPAND = 260L
    private const val DURATION_COLLAPSE = 200L

    private val interpolators = HashMap<Int, Interpolator>()
    private val running = WeakHashMap<View, ValueAnimator>()
    private val originalHeights = WeakHashMap<View, Int>()

    fun emphasized(context: Context): Interpolator =
        load(context, R.interpolator.motion_emphasized)

    fun decelerate(context: Context): Interpolator =
        load(context, R.interpolator.motion_emphasized_decelerate)

    fun accelerate(context: Context): Interpolator =
        load(context, R.interpolator.motion_emphasized_accelerate)

    private fun load(context: Context, res: Int): Interpolator =
        interpolators.getOrPut(res) {
            AnimationUtils.loadInterpolator(context.applicationContext, res)
        }

    /** 箭头/图标旋转，走同一条 emphasized 曲线。 */
    fun rotate(view: View, degrees: Float, duration: Long = DURATION_CONTROL) {
        if (view.rotation == degrees) return
        view.animate()
            .rotation(degrees)
            .setDuration(duration)
            .setInterpolator(emphasized(view.context))
            .start()
    }

    /**
     * 折叠区块展开 / 收起：高度 + 透明度一起走，收起结束才置 GONE。
     *
     * 直接切 visibility 会让下方内容瞬间跳一段，这是设置页里最「反人类」的一类跳变。
     * 首次绑定（还没 layout）或 animate=false 时直接落到终态，避免进页面时整体抖一下。
     */
    fun setExpanded(view: View, expanded: Boolean, animate: Boolean = true) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp == null) {
            view.visibility = if (expanded) View.VISIBLE else View.GONE
            return
        }
        running.remove(view)?.cancel()
        rememberOriginalHeight(view, lp)

        if (!animate || !view.isLaidOut) {
            settle(view, lp, expanded)
            return
        }

        val fromHeight = if (view.visibility == View.VISIBLE) view.height else 0
        val toHeight = if (expanded) naturalHeight(view, lp) else 0
        val targetVisibility = if (expanded) View.VISIBLE else View.GONE
        if (fromHeight == toHeight && view.visibility == targetVisibility) {
            settle(view, lp, expanded)
            return
        }

        val startAlpha = view.alpha
        val endAlpha = if (expanded) 1f else 0f
        view.visibility = View.VISIBLE
        // 先落到起始高度再开动画，避免第一帧露出一整块内容
        lp.height = fromHeight
        view.layoutParams = lp

        val animator = ValueAnimator.ofInt(fromHeight, toHeight).apply {
            duration = if (expanded) DURATION_EXPAND else DURATION_COLLAPSE
            interpolator = if (expanded) decelerate(view.context) else accelerate(view.context)
            addUpdateListener { anim ->
                lp.height = anim.animatedValue as Int
                view.layoutParams = lp
                view.alpha = startAlpha + (endAlpha - startAlpha) * anim.animatedFraction
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (running[view] === animation) running.remove(view)
                    if (!cancelled) settle(view, lp, expanded)
                }
            })
        }
        running[view] = animator
        animator.start()
    }

    private fun settle(view: View, lp: ViewGroup.MarginLayoutParams, expanded: Boolean) {
        lp.height = originalHeights[view] ?: ViewGroup.LayoutParams.WRAP_CONTENT
        view.layoutParams = lp
        view.visibility = if (expanded) View.VISIBLE else View.GONE
        view.alpha = 1f
    }

    private fun rememberOriginalHeight(view: View, lp: ViewGroup.MarginLayoutParams) {
        if (!originalHeights.containsKey(view)) originalHeights[view] = lp.height
    }

    /** 量出「完全展开时」的高度：宽度按父容器给死，高度不设限。 */
    private fun naturalHeight(view: View, lp: ViewGroup.MarginLayoutParams): Int {
        val original = originalHeights[view]
        if (original != null && original > 0) return original
        var width = view.measuredWidth
        val parent = view.parent as? ViewGroup
        if (parent != null && parent.width > 0) {
            width = parent.width - parent.paddingLeft - parent.paddingRight -
                lp.leftMargin - lp.rightMargin
        }
        if (width <= 0) return view.measuredHeight.coerceAtLeast(1)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(widthSpec, heightSpec)
        return view.measuredHeight.coerceAtLeast(1)
    }
}
