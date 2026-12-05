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
 * 关键点：`setDisplayHomeAsUpEnabled(true)` 会给导航图标腾位置，标题会被整体往右挤。
 * 如果图标在标题可见时出现，用户看到的就是「标题先横跳、字再变」。
 * 所以这里把「切换 up 图标」也放在标题淡出的那一刻执行，标题在不可见状态下完成换字与位移，
 * 再和图标一起淡入；节奏与页面过渡一致：淡出 90ms、淡入 210ms。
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
    fun set(activity: AppCompatActivity, title: CharSequence, animate: Boolean = true) {
        val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
        if (toolbar == null) {
            activity.supportActionBar?.title = title
            return
        }
        set(toolbar, title, animate)
    }

    fun set(toolbar: Toolbar, title: CharSequence, animate: Boolean = true) {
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

        if (!animate || !tv.isLaidOut) {
            fading = false
            pendingTitle = null
            flushNavigation()
            toolbar.title = title
            tv.alpha = 1f
            navButton(toolbar)?.alpha = 1f
            return
        }

        fading = true
        fadeNavigationOut(toolbar)
        tv.animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(Motion.accelerate(toolbar.context))
            .withEndAction {
                if (token != generation) return@withEndAction
                // 标题不可见时切 up 图标 + 换字，位移和换字都不会被看到
                flushNavigation()
                toolbar.title = title
                pendingTitle = null
                tv.alpha = 0f
                val nav = navButton(toolbar)
                nav?.alpha = 0f
                fadeNavigationIn(toolbar, nav)
                tv.animate()
                    .alpha(1f)
                    .setDuration(FADE_IN_MS)
                    .setInterpolator(Motion.decelerate(toolbar.context))
                    .withEndAction { fading = false }
                    .start()
            }
            .start()
    }

    private fun fadeNavigationOut(toolbar: Toolbar) {
        navButton(toolbar)?.animate()
            ?.alpha(0f)
            ?.setDuration(FADE_OUT_MS)
            ?.setInterpolator(Motion.accelerate(toolbar.context))
            ?.start()
    }

    private fun fadeNavigationIn(toolbar: Toolbar, nav: ImageButton?) {
        nav?.animate()
            ?.alpha(1f)
            ?.setDuration(FADE_IN_MS)
            ?.setInterpolator(Motion.decelerate(toolbar.context))
            ?.start()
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
