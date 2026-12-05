package com.leowalk.LyricFocus.ui

import android.app.Activity
import android.os.Build
import androidx.fragment.app.FragmentTransaction
import com.leowalk.LyricFocus.R

/**
 * 全应用统一的页面过渡，按 Material 3 的 transition pattern 选择：
 *
 * - 底部 tab 之间 = fade through（MaterialFadeThrough）
 *   tab 之间没有前后层级，只做「旧页淡出 90ms → 新页淡入 + 0.92 缩放 210ms」，
 *   不做任何位移，避免和底栏胶囊的横向滑动打架。
 * - 二级页 / Activity = shared axis X（MaterialSharedAxis.X）
 *   新页从右侧 30dp 滑入、旧页向左 30dp 让位，300ms，方向与「返回」严格相反。
 *
 * 两条曲线：进入 emphasized decelerate、离开 emphasized accelerate，
 * 与 res/anim 下的 XML 用同一套 interpolator。
 */
object PageTransitions {

    /** 底部 tab 之间切换：M3 fade through。 */
    fun tab(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(R.anim.frag_tab_in, R.anim.frag_tab_out)

    /** 进入二级页：M3 shared axis X；返回时由 pop 动画反向播放。 */
    fun push(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(
            R.anim.frag_push_in,
            R.anim.frag_push_out,
            R.anim.frag_pop_in,
            R.anim.frag_pop_out
        )

    /**
     * Activity 页（歌词获取源 / 白名单）打开时也用同一套 shared axis X。
     * 主题里已经配了 windowAnimationStyle，这里在 API 34+ 再显式覆盖一次，
     * 避免 OEM 的默认窗口动画盖掉，导致「fragment 二级页一种、Activity 页另一种」。
     */
    fun openActivity(from: Activity) {
        if (Build.VERSION.SDK_INT < 34) return
        from.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.act_open_enter,
            R.anim.act_open_exit
        )
    }

    /** Activity 页关闭前调用，保证返回动画和 fragment 二级页一致。 */
    fun prepareClose(activity: Activity) {
        if (Build.VERSION.SDK_INT < 34) return
        activity.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.act_close_enter,
            R.anim.act_close_exit
        )
    }
}
