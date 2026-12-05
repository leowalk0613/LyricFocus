package com.leowalk.LyricFocus.ui

import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import com.google.android.material.appbar.MaterialToolbar
import com.leowalk.LyricFocus.R

/**
 * 顶栏标题跟随页面做交叉淡入淡出。
 *
 * 页面本身在 300ms 里滑入/淡出，如果标题直接 `title = "..."` 硬切，
 * 会出现「标题先跳、内容后到」的错位感，这是页面切换里最容易被感知到的瑕疵。
 *
 * Toolbar 没有公开的标题 View，这里在它的直接子 View 里找「文字等于当前标题」的 TextView；
 * 找不到就直接设置标题，不影响功能（也避免依赖 release 混淆后可能失效的反射字段）。
 */
object TitleMotion {

    /** 连续切页时只让最后一次标题生效（ViewPropertyAnimator 取消时也会走 endAction）。 */
    private var generation = 0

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
            toolbar.title = title
            return
        }
        if (tv.text == title) return
        if (!animate || !tv.isLaidOut) {
            tv.animate().cancel()
            toolbar.title = title
            tv.alpha = 1f
            return
        }
        tv.animate().cancel()
        val token = ++generation
        tv.animate()
            .alpha(0f)
            .setDuration(120L)
            .setInterpolator(Motion.accelerate(toolbar.context))
            .withEndAction {
                if (token != generation) return@withEndAction
                toolbar.title = title
                tv.alpha = 0f
                tv.animate()
                    .alpha(1f)
                    .setDuration(180L)
                    .setInterpolator(Motion.decelerate(toolbar.context))
                    .start()
            }
            .start()
    }

    private fun findTitleView(toolbar: Toolbar): TextView? {
        val current = toolbar.title?.toString() ?: return null
        if (current.isEmpty()) return null
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is TextView && child.text?.toString() == current) return child
        }
        return null
    }
}
