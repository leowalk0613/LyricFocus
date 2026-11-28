package com.leowalk.LyricFocus

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.MenuItemCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.leowalk.LyricFocus.ui.AboutFragment
import com.leowalk.LyricFocus.ui.HomeFragment
import com.leowalk.LyricFocus.ui.StyleHubFragment
import com.leowalk.LyricFocus.util.RootHelper
import com.leowalk.LyricFocus.util.UpdateChecker

class MainActivity : AppCompatActivity(), HomeFragment.UpdateCallback {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var navItems: android.widget.LinearLayout
    private var currentTab = 0
    private var isCheckingRoot = false
    private var hasRootAccess = false
    private var pendingUpdateInfo: UpdateChecker.UpdateInfo? = null
    private var updateDialog: AlertDialog? = null
    private var updateMenuItem: MenuItem? = null
    private var restartMenuItem: MenuItem? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var suppressDialogTouchUntil = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!FocusPreferences.isWelcomeCompleted(this)) {
            startActivity(Intent(this, WelcomeActivity::class.java))
            finish()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        toolbar = findViewById(R.id.toolbar)
        navItems = findViewById(R.id.nav_items)
        setSupportActionBar(toolbar)
        setupWindowInsets()

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: androidx.fragment.app.FragmentManager,
                    f: Fragment,
                    v: android.view.View,
                    savedInstanceState: Bundle?
                ) {
                    v.post { padScrollForNav(v) }
                }
            },
            true
        )

        setupNavItems()

        if (savedInstanceState == null) {
            selectTab(0)
        } else {
            selectTab(currentTab)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        restartMenuItem = menu.findItem(R.id.action_restart_systemui)
        updateMenuItem = menu.findItem(R.id.action_update)
        applyRestartMenuState()
        applyUpdateMenuState()
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        applyRestartMenuState()
        applyUpdateMenuState()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                supportFragmentManager.popBackStack()
                true
            }
            R.id.action_restart_systemui -> {
                mainHandler.postDelayed({
                    if (!isFinishing && !isDestroyed) confirmRestartSystemUi()
                }, 280L)
                true
            }
            R.id.action_update -> {
                val info = pendingUpdateInfo
                if (info == null) {
                    Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show()
                } else {
                    // 等工具栏图标的抬起事件结束后再弹，避免同一次 touch 点到弹窗按钮
                    mainHandler.removeCallbacksAndMessages(SHOW_UPDATE_TOKEN)
                    mainHandler.postAtTime(
                        { if (!isFinishing && !isDestroyed) showUpdateDialog(info) },
                        SHOW_UPDATE_TOKEN,
                        android.os.SystemClock.uptimeMillis() + 320L
                    )
                }
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onResume() {
        super.onResume()
        checkRootAccessAsync()
    }

    private fun showFragment(fragment: Fragment, title: String): Boolean {
        toolbar.title = title
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.nav_host_fragment, fragment)
        }
        return true
    }

    private fun setupWindowInsets() {
        val appBar = findViewById<android.view.View>(R.id.app_bar)
        ViewCompat.setOnApplyWindowInsetsListener(appBar) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, view.paddingBottom)
            insets
        }
        ViewCompat.requestApplyInsets(appBar)

        val navHost = findViewById<android.view.View>(R.id.nav_host_fragment)
        ViewCompat.setOnApplyWindowInsetsListener(navHost) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // 悬浮底栏：内容延伸到胶囊下方，只留系统手势区
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bars.bottom)
            insets
        }
        findViewById<android.view.View>(R.id.bottom_nav_wrap).post { ViewCompat.requestApplyInsets(navHost) }

        val navWrap = findViewById<android.view.View>(R.id.bottom_nav_wrap)
        ViewCompat.setOnApplyWindowInsetsListener(navWrap) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val lp = view.layoutParams as android.view.ViewGroup.MarginLayoutParams
            lp.bottomMargin = dpInt(16) + bars.bottom
            view.layoutParams = lp
            insets
        }
    }

    /** 悬浮胶囊会盖住内容：给滚动区补底部留白，滚到底也能露出最后一项。 */
    private fun padScrollForNav(root: android.view.View) {
        val sv = findScrollable(root) as? androidx.core.widget.NestedScrollView ?: return
        val card = findViewById<android.view.View>(R.id.bottom_nav_card) ?: return
        val barH = card.height.takeIf { it > 0 } ?: dpInt(56)
        sv.clipToPadding = false
        sv.setPadding(sv.paddingLeft, sv.paddingTop, sv.paddingRight, barH + dpInt(40))
    }

    private fun findScrollable(v: android.view.View): android.view.View? {
        if (v is androidx.core.widget.NestedScrollView || v is androidx.recyclerview.widget.RecyclerView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) {
                findScrollable(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }


    /* ---------------- 自绘底栏（HyperLight 式） ---------------- */

    private val navItemIcons = intArrayOf(R.drawable.ic_home, R.drawable.ic_palette, R.drawable.ic_info)

    private fun setupNavItems() {
        navItems.removeAllViews()
        for (i in navItemIcons.indices) {
            val holder = android.widget.FrameLayout(this).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(dpInt(64), dpInt(48))
                isClickable = true
                isFocusable = true
            }
            val indicator = android.view.View(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(dpInt(34), dpInt(32), android.view.Gravity.CENTER)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dpInt(16).toFloat()
                    setColor(com.google.android.material.color.MaterialColors.getColor(this@MainActivity, com.google.android.material.R.attr.colorSecondaryContainer, 0))
                }
                visibility = android.view.View.INVISIBLE
            }
            val icon = android.widget.ImageView(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(dpInt(22), dpInt(22), android.view.Gravity.CENTER)
                setImageResource(navItemIcons[i])
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            }
            holder.addView(indicator)
            holder.addView(icon)
            holder.setOnClickListener { selectTab(i) }
            navItems.addView(holder)
        }
    }

    private fun selectTab(index: Int) {
        currentTab = index
        val onColor = com.google.android.material.color.MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSecondaryContainer, 0
        )
        val offColor = com.google.android.material.color.MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
        )
        for (i in 0 until navItems.childCount) {
            val holder = navItems.getChildAt(i) as android.view.ViewGroup
            val indicator = holder.getChildAt(0)
            val icon = holder.getChildAt(1) as android.widget.ImageView
            val selected = i == currentTab
            indicator.visibility = if (selected) android.view.View.VISIBLE else android.view.View.INVISIBLE
            icon.imageTintList = android.content.res.ColorStateList.valueOf(if (selected) onColor else offColor)
        }
        when (index) {
            0 -> showFragment(HomeFragment(), getString(R.string.app_name))
            1 -> showFragment(StyleHubFragment(), "样式")
            else -> showFragment(AboutFragment(), "关于")
        }
    }

    private fun dpInt(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun checkRootAccessAsync() {
        if (isCheckingRoot) return
        isCheckingRoot = true
        applyRestartMenuState(enabled = false)
        Thread {
            val granted = RootHelper.checkRootAccess()
            runOnUiThread {
                isCheckingRoot = false
                hasRootAccess = granted
                applyRestartMenuState()
            }
        }.start()
    }

    private fun applyRestartMenuState(enabled: Boolean = hasRootAccess && !isCheckingRoot) {
        restartMenuItem?.isEnabled = enabled
        restartMenuItem?.icon?.mutate()?.alpha = if (enabled) 255 else 97
    }

    private fun resolveColorOnSurface(): Int {
        val typed = theme.obtainStyledAttributes(
            intArrayOf(com.google.android.material.R.attr.colorOnSurface)
        )
        return try {
            typed.getColor(0, Color.GRAY)
        } finally {
            typed.recycle()
        }
    }

    private fun applyUpdateMenuState() {
        val item = updateMenuItem ?: return
        val hasUpdate = pendingUpdateInfo?.hasUpdate == true
        val tint = if (hasUpdate) getColor(R.color.red) else resolveColorOnSurface()
        MenuItemCompat.setIconTintList(item, ColorStateList.valueOf(tint))
    }

    private fun confirmRestartSystemUi() {
        MaterialAlertDialogBuilder(this)
            .setTitle("重启系统界面")
            .setMessage("将结束 SystemUI 进程并自动恢复，屏幕可能短暂黑屏或闪烁。需要 Root 权限。")
            .setPositiveButton("重启") { _, _ -> restartSystemUi() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun restartSystemUi() {
        applyRestartMenuState(enabled = false)
        RootHelper.restartSystemUiAsync { success, message ->
            runOnUiThread {
                checkRootAccessAsync()
                if (success) {
                    Toast.makeText(this, "已发送重启指令，系统界面即将恢复", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, message ?: "重启失败", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onUpdateChecked(info: UpdateChecker.UpdateInfo) {
        pendingUpdateInfo = info
        applyUpdateMenuState()
        invalidateOptionsMenu()
    }

    private fun showUpdateDialog(info: UpdateChecker.UpdateInfo) {
        if (isFinishing || isDestroyed) return
        if (updateDialog?.isShowing == true) return

        val checker = UpdateChecker(this)
        val currentVersion = checker.getCurrentVersion(this)
        val hasUpdate = info.hasUpdate
        val versionBlock = if (hasUpdate) {
            "当前版本：$currentVersion\n最新版本：${info.latestVersion}"
        } else {
            "当前版本：$currentVersion"
        }

        val content = LayoutInflater.from(this).inflate(R.layout.dialog_update, null, false)
        val tvVersion = content.findViewById<TextView>(R.id.tv_version_info)
        val tvNotes = content.findViewById<TextView>(R.id.tv_release_notes)
        val btnClose = content.findViewById<MaterialButton>(R.id.btn_update_close)

        tvVersion.text = versionBlock
        tvNotes.text = "正在加载更新日志…"

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (hasUpdate) "发现新版本" else "当前版本")
            .setView(content)
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.setCancelable(false)
        dialog.setOnDismissListener {
            if (updateDialog === dialog) updateDialog = null
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        content.findViewById<TextView>(R.id.tv_dl_github).setOnClickListener {
            dialog.dismiss()
            openUrl(info.githubUrl ?: "https://github.com/leowalk0613/LyricFocus/releases")
        }
        content.findViewById<TextView>(R.id.tv_dl_gitee).setOnClickListener {
            dialog.dismiss()
            openUrl(info.giteeUrl ?: "https://gitee.com/leowalk0613/LyricFocus/releases")
        }
        content.findViewById<TextView>(R.id.tv_dl_123pan).setOnClickListener {
            dialog.dismiss()
            openUrl("https://1825191091.share.123pan.cn/123pan/jNBsjv-vZrV?pwd=Ifn3")
        }

        updateDialog = dialog
        suppressDialogTouchUntil = android.os.SystemClock.uptimeMillis() + 500L
        dialog.setOnShowListener {
            dialog.window?.decorView?.setOnTouchListener { _, event ->
                if (android.os.SystemClock.uptimeMillis() < suppressDialogTouchUntil) {
                    // 吞掉刚弹窗时残留的抬起/取消事件
                    event.action == MotionEvent.ACTION_UP ||
                        event.action == MotionEvent.ACTION_CANCEL ||
                        event.action == MotionEvent.ACTION_OUTSIDE
                } else {
                    false
                }
            }
            btnClose.isEnabled = false
            mainHandler.postDelayed({
                if (dialog.isShowing) {
                    btnClose.isEnabled = true
                }
            }, 520L)
        }
        dialog.show()

        Thread {
            val notes = try {
                checker.fetchReleaseNotes(info)
            } catch (_: Exception) {
                "加载更新日志失败"
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (updateDialog !== dialog || !dialog.isShowing) return@runOnUiThread
                tvNotes.text = notes
            }
        }.start()
    }

    private fun showDownloadChannels(info: UpdateChecker.UpdateInfo) {
        if (isFinishing || isDestroyed) return
        val labels = arrayOf("GitHub", "Gitee", "123网盘")
        MaterialAlertDialogBuilder(this)
            .setTitle("下载渠道")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> openUrl(
                        info.githubUrl
                            ?: "https://github.com/leowalk0613/LyricFocus/releases"
                    )
                    1 -> openUrl(
                        info.giteeUrl
                            ?: "https://gitee.com/leowalk0613/LyricFocus/releases"
                    )
                    2 -> openUrl("https://1825191091.share.123pan.cn/123pan/jNBsjv-vZrV?pwd=Ifn3")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        updateDialog?.setOnDismissListener(null)
        updateDialog?.dismiss()
        updateDialog = null
        super.onDestroy()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    companion object {
        private val SHOW_UPDATE_TOKEN = Any()
    }
}
