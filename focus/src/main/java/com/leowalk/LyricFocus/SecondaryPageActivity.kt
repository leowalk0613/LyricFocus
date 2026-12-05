package com.leowalk.LyricFocus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.leowalk.LyricFocus.ui.PageTransitions
import com.leowalk.LyricFocus.ui.PermissionsFragment
import com.leowalk.LyricFocus.ui.StyleAodFragment
import com.leowalk.LyricFocus.ui.StyleLockFragment
import com.leowalk.LyricFocus.ui.StyleMultiFragment

/**
 * 二级设置页（权限与兼容 / 焦点通知与锁屏 / 多行模式 / 万象息屏）的统一宿主。
 *
 * 这四个页面原本是 MainActivity 里的 fragment，进出走自定义视图动画；
 * 而「歌词获取源 / 应用白名单」是独立 Activity，走系统窗口动画，两边观感始终对不齐。
 * 现在把它们也做成 Activity（内容仍是原来的 fragment）：
 * 顶栏、返回、窗口动画与那两个页面完全一致，整个应用只剩两级——
 * 一级 = MainActivity 里的 tab（fade through），二级 = Activity 窗口动画。
 */
class SecondaryPageActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_secondary_page)
        setupWindowInsets()

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        toolbar.setNavigationOnClickListener { finish() }

        // 重建时 FragmentManager 会自行恢复已添加的页面，不重复添加
        if (savedInstanceState == null) {
            val fragment = createFragment(intent.getStringExtra(EXTRA_PAGE))
            if (fragment == null) {
                finish()
                return
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.secondary_host, fragment)
                .commit()
        }
    }

    override fun finish() {
        PageTransitions.prepareClose(this)
        super.finish()
    }

    private fun createFragment(page: String?): Fragment? = when (page) {
        PAGE_PERMISSIONS -> PermissionsFragment()
        PAGE_STYLE_LOCK -> StyleLockFragment()
        PAGE_STYLE_MULTI -> StyleMultiFragment()
        PAGE_STYLE_AOD -> StyleAodFragment()
        else -> null
    }

    private fun setupWindowInsets() {
        val appBar = findViewById<View>(R.id.app_bar)
        ViewCompat.setOnApplyWindowInsetsListener(appBar) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, view.paddingBottom)
            insets
        }
        ViewCompat.requestApplyInsets(appBar)

        val host = findViewById<View>(R.id.secondary_host)
        ViewCompat.setOnApplyWindowInsetsListener(host) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(host)
    }

    companion object {
        const val PAGE_PERMISSIONS = "permissions"
        const val PAGE_STYLE_LOCK = "style_lock"
        const val PAGE_STYLE_MULTI = "style_multi"
        const val PAGE_STYLE_AOD = "style_aod"

        private const val EXTRA_PAGE = "secondary_page"
        private const val EXTRA_TITLE = "secondary_title"

        /** 从一级页打开二级设置页，窗口动画与「歌词获取源 / 白名单」同一套。 */
        fun start(context: Context, page: String, title: String) {
            val activity = context as? android.app.Activity ?: return
            PageTransitions.openActivity(activity)
            context.startActivity(
                Intent(context, SecondaryPageActivity::class.java)
                    .putExtra(EXTRA_PAGE, page)
                    .putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
