package com.leowalk.LyricFocus.ui

import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import com.google.android.material.appbar.MaterialToolbar
import com.leowalk.LyricFocus.R

/**
 * 顶栏（标题 + up 图标）跟随页面过渡。
 *
 * 两个问题一起处理：
 * 1) `setDisplayHomeAsUpEnabled(true)` 会给导航图标腾位置，标题会被整体往右挤；
 *    所以切图标放在标题不可见的那一刻，横跳看不到。
 * 2) 二级页的页面内容是「30dp 位移 + 淡入淡出」，如果标题只原地淡入淡出，
 *    会像另一套动画；所以标题和 up 图标也按同样方向和位移走：
 *    进入时旧标题左移、新标题从右 30dp 滑回；返回时方向相反。
 *
 * 一级 tab 切换没有层级方向，传 forward = null 只做淡入淡出。
 */
object TitleMotion {

    /** 连续切页时只让最后一次标题生效。 */
    private var generation = 0
    private var fading = false
    private var pendingTitle: CharSequence? = null
    private var pendingNavigation: Boolean? = null
    private var navigationApplier: ((Boolean) -> Unit)? = null

    /** 由 MainActivity 注册：真正切换 up 图标的动作。 */
    fun bindNavigation(applier: (Boolean) -> Unit) {
        navigationApplier = applier
    }

    /** 切换 up 图标：正赶上标题淡出时先挂起，等标题不可见再切。 */
    fun setNavigation(showUp: Boolean) {
        if (fading) {
            pendingNavigation = showUp
            return
        }
        navigationApplier?.invoke(showUp)
    }

    /** 从 Activity 找到同一套 Toolbar；没有就退回 supportActionBar。 */
    fun set(
        activity: AppCompatActivity,
        title: CharSequence,
        animate: Boolean = true,
        forward: Boolean? = null
    ) {
        val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
        if (toolbar == null) {
            activity.supportActionBar?.title = title
            return
        }
        set(toolbar, title, animate, forward)
    }

    fun set(
        toolbar: Toolbar,
        title: CharSequence,
        animate: Boolean = true,
        forward: Boolean? = null
    ) {
        val tv = findTitleView(toolbar)
        if (tv == null) {
            flushNavigation()
            toolbar.title = title
            return
        }
        if (tv.text == title) {
            flushNavigation()
            return
        }
        // 同一个标题在一次淡出过程中被重复请求（比如 showFragment 和 onResume 各设一次），别重启动画
        if (title == pendingTitle) return
        pendingTitle = title

        // 先推进 generation 再取消：取消会回调旧动画的 endAction，不能被当成新动画执行
        val token = ++generation
        tv.animate().cancel()
        navButton(toolbar)?.animate()?.cancel()
        val slide = 30f * toolbar.resources.displayMetrics.density
        val outX = when (forward) {
            true -> -slide
            false -> slide
            null -> 0f
        }
        val inX = when (forward) {
            true -> slide
            false -> -slide
            null -> 0f
        }

        if (!animate || !tv.isLaidOut) {
            fading = false
            pendingTitle = null
            flushNavigation()
            toolbar.title = title
            tv.alpha = 1f
            tv.translationX = 0f
            navButton(toolbar)?.alpha = 1f
            navButton(toolbar)?.translationX = 0f
            return
        }

        fading = true
        fadeNavigation(toolbar, 0f, outX, FADE_OUT_MS, out = true)
        tv.animate()
            .alpha(0f)
            .translationX(outX)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(Motion.accelerate(toolbar.context))
            .withEndAction {
                if (token != generation) return@withEndAction
                // 标题不可见时切 up 图标 + 换字，位移和换字都不会被看到
                flushNavigation()
                toolbar.title = title
                pendingTitle = null
                tv.alpha = 0f
                tv.translationX = inX
                val nav = navButton(toolbar)
                nav?.alpha = 0f
                nav?.translationX = inX
                fadeNavigation(toolbar, 1f, 0f, FADE_IN_MS, out = false)
                tv.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(FADE_IN_MS)
                    .setInterpolator(Motion.decelerate(toolbar.context))
                    .withEndAction { fading = false }
                    .start()
            }
            .start()
    }

    private fun fadeNavigation(
        toolbar: Toolbar,
        alpha: Float,
        translationX: Float,
        duration: Long,
        out: Boolean
    ) {
        val nav = navButton(toolbar) ?: return
        nav.animate()
            .alpha(alpha)
            .translationX(translationX)
            .setDuration(duration)
            .setInterpolator(
                if (out) Motion.accelerate(toolbar.context) else Motion.decelerate(toolbar.context)
            )
            .start()
    }

    private fun flushNavigation() {
        val pending = pendingNavigation ?: return
        pendingNavigation = null
        navigationApplier?.invoke(pending)
    }

    /** Toolbar 没有公开标题 View：找「文字等于当前标题」的 TextView。 */
    private fun findTitleView(toolbar: Toolbar): TextView? {
        val current = toolbar.title?.toString() ?: return null
        if (current.isEmpty()) return null
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is TextView && child.text?.toString() == current) return child
        }
        return null
    }

    /** 导航按钮是 Toolbar 里唯一的 ImageButton 子 View。 */
    private fun navButton(toolbar: Toolbar): ImageButton? {
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is ImageButton) return child
        }
        return null
    }

    private const val FADE_OUT_MS = 90L
    private const val FADE_IN_MS = 210L
}
