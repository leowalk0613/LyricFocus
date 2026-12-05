package com.leowalk.LyricFocus.ui

import android.widget.TextView
import androidx.appcompat.widget.Toolbar

/**
 * 顶栏标题的交叉淡入：旧标题 90ms 淡出 → 换字 → 210ms 淡入。
 *
 * 只用于 MainActivity 的 tab 切换；二级页都是独立 Activity，标题由各自顶栏直接显示，
 * 不需要这里再做一层标题动画。
 */
object TitleMotion {

    private var generation = 0
    private var pendingTitle: CharSequence? = null

    fun set(toolbar: Toolbar, title: CharSequence, animate: Boolean = true) {
        val tv = findTitleView(toolbar)
        if (tv == null) {
            toolbar.title = title
            return
        }
        if (tv.text == title) return
        // showFragment 与 fragment onResume 可能各设一次同一个标题，别重启动画
        if (title == pendingTitle) return
        pendingTitle = title

        // 先推进 generation 再取消：取消会回调旧动画的 endAction，不能被当成新动画执行
        val token = ++generation
        tv.animate().cancel()

        if (!animate || !tv.isLaidOut) {
            pendingTitle = null
            toolbar.title = title
            tv.alpha = 1f
            return
        }

        tv.animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(Motion.accelerate(toolbar.context))
            .withEndAction {
                if (token != generation) return@withEndAction
                toolbar.title = title
                pendingTitle = null
                tv.alpha = 0f
                tv.animate()
                    .alpha(1f)
                    .setDuration(FADE_IN_MS)
                    .setInterpolator(Motion.decelerate(toolbar.context))
                    .start()
            }
            .start()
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

    private const val FADE_OUT_MS = 90L
    private const val FADE_IN_MS = 210L
}
