package com.leowalk.LyricFocus.ui

import androidx.fragment.app.FragmentTransaction
import com.leowalk.LyricFocus.R

/**
 * 全应用统一的页面过渡：底部 tab 用淡入上浮，二级页用左右位移。
 * 曲线与底栏、折叠卡一致（fast_out_slow_in / fast_out_linear_in）。
 */
object PageTransitions {

    /** 底部 tab 之间切换：不做左右滑，避免像进出二级页 */
    fun tab(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(R.anim.frag_tab_in, R.anim.frag_tab_out)

    /** 进入二级页：新页从右侧滑入，旧页轻微左移淡出；返回时反向 */
    fun push(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(
            R.anim.frag_push_in,
            R.anim.frag_push_out,
            R.anim.frag_pop_in,
            R.anim.frag_pop_out
        )
}
