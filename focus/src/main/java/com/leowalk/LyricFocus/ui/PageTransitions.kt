package com.leowalk.LyricFocus.ui

import android.app.Activity
import android.os.Build
import androidx.fragment.app.FragmentTransaction
import com.leowalk.LyricFocus.R

/**
 * 页面过渡：
 *
 * - 一级 tab 之间 = M3 fade through（MaterialFadeThrough）
 *   旧页 90ms 淡出，新页延迟 90ms 淡入并 0.92→1 缩放，共 300ms，不做位移。
 * - 二级页 = Activity 窗口动画（shared axis X）
 *   「歌词获取源 / 白名单 / 权限与兼容 / 三个样式子页」都是 Activity，统一 30dp 位移 + 300ms，
 *   进入 emphasized decelerate、离开 emphasized accelerate；主题里配了 windowAnimationStyle，
 *   API 34+ 再显式 override 一次，避免 OEM 默认动画盖掉。
 */
object PageTransitions {

    /** 底部 tab 之间切换：M3 fade through。 */
    fun tab(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(R.anim.frag_tab_in, R.anim.frag_tab_out)

    fun openActivity(from: Activity) {
        if (Build.VERSION.SDK_INT < 34) return
        from.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.act_open_enter,
            R.anim.act_open_exit
        )
    }

    /** Activity 页关闭前调用，保证返回动画和进入时同一套。 */
    fun prepareClose(activity: Activity) {
        if (Build.VERSION.SDK_INT < 34) return
        activity.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.act_close_enter,
            R.anim.act_close_exit
        )
    }
}
