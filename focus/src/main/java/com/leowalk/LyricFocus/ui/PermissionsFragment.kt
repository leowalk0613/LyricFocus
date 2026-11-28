package com.leowalk.LyricFocus.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.NotificationPermissionHelper
import com.leowalk.LyricFocus.R
import com.leowalk.LyricFocus.util.AutostartHelper
import com.leowalk.LyricFocus.util.InstalledAppsHelper
import com.leowalk.LyricFocus.util.RootHelper

/** 权限与兼容（从主页拆出的独立页）。 */
class PermissionsFragment : Fragment(R.layout.fragment_permissions) {

    private lateinit var ivNotification: ImageView
    private lateinit var ivPostNotification: ImageView
    private lateinit var ivRoot: ImageView
    private lateinit var ivAppList: ImageView
    private lateinit var ivAutostart: ImageView
    private lateinit var ivBattery: ImageView

    private val requestPostNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { updateStatus() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ivNotification = view.findViewById(R.id.iv_notification_permission_status)
        ivPostNotification = view.findViewById(R.id.iv_post_notification_permission_status)
        ivRoot = view.findViewById(R.id.iv_root_permission_status)
        ivAppList = view.findViewById(R.id.iv_app_list_permission_status)
        ivAutostart = view.findViewById(R.id.iv_autostart_permission_status)
        ivBattery = view.findViewById(R.id.iv_battery_permission_status)

        // M3 规范：子页面用顶栏 up 箭头（+ 系统返回手势），内容区不再放「返回」文字
        (requireActivity() as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar?.let { bar ->
            bar.setDisplayHomeAsUpEnabled(true)
            bar.setHomeAsUpIndicator(R.drawable.ic_arrow_back)
        }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    parentFragmentManager.popBackStack()
                }
            }
        )
        view.findViewById<MaterialButton>(R.id.btn_grant_notification).setOnClickListener {
            openNotificationAccessSettings()
        }
        view.findViewById<MaterialButton>(R.id.btn_grant_post_notification).setOnClickListener {
            val ctx = requireContext()
            if (NotificationPermissionHelper.needsPostNotificationsPermission()) {
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    maybeShowPostNotificationSettingsDialog()
                } else {
                    requestPostNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                NotificationPermissionHelper.openAppNotificationSettings(ctx)
            }
        }
        view.findViewById<MaterialButton>(R.id.btn_grant_app_list).setOnClickListener {
            InstalledAppsHelper.openAppListPermissionSettings(requireContext())
        }
        view.findViewById<MaterialButton>(R.id.btn_grant_autostart).setOnClickListener {
            AutostartHelper.openAutostartSettings(requireContext())
        }
        view.findViewById<MaterialButton>(R.id.btn_grant_battery).setOnClickListener {
            openBatteryOptimizationSettings()
        }
        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::ivNotification.isInitialized) updateStatus()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar
            ?.setDisplayHomeAsUpEnabled(false)
    }

    private fun updateStatus() {
        val ctx = requireContext()
        setPermissionStatusIcon(ivNotification, isNotificationServiceEnabled())
        setPermissionStatusIcon(
            ivPostNotification,
            !NotificationPermissionHelper.needsPostNotificationsPermission() ||
                NotificationPermissionHelper.hasPostNotificationsPermission(ctx)
        )
        setPermissionStatusIcon(ivAppList, !InstalledAppsHelper.hasLimitedPackageVisibility(ctx))
        setPermissionStatusIcon(ivAutostart, AutostartHelper.isAutostartEnabled(ctx) == true)
        setPermissionStatusIcon(ivBattery, isIgnoringBatteryOptimizations(ctx))
        refreshRootPermissionStatus()
    }

    private fun refreshRootPermissionStatus() {
        if (!::ivRoot.isInitialized) return
        setPermissionStatusIcon(ivRoot, null)
        Thread {
            val granted = RootHelper.checkRootAccess()
            activity?.runOnUiThread {
                if (isAdded && ::ivRoot.isInitialized) setPermissionStatusIcon(ivRoot, granted)
            }
        }.start()
    }

    private fun setPermissionStatusIcon(view: ImageView, granted: Boolean?) {
        val ctx = requireContext()
        when (granted) {
            true -> {
                view.setImageResource(R.drawable.ic_status_ok)
                ImageViewCompat.setImageTintList(
                    view,
                    android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.green)
                    )
                )
            }
            false -> {
                view.setImageResource(R.drawable.ic_status_fail)
                ImageViewCompat.setImageTintList(
                    view,
                    android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.red)
                    )
                )
            }
            null -> {
                view.setImageResource(R.drawable.ic_status_ok)
                ImageViewCompat.setImageTintList(
                    view,
                    android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.grey)
                    )
                )
            }
        }
    }

    private fun isNotificationServiceEnabled(): Boolean = try {
        val ctx = requireContext()
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?: return false
        flat.split(":").any { part ->
            ComponentName.unflattenFromString(part)?.packageName == ctx.packageName
        }
    } catch (_: Exception) {
        false
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    private fun maybeShowPostNotificationSettingsDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("允许发送通知")
            .setMessage("拉取歌词与前台服务需要「发送通知」权限。")
            .setPositiveButton("去开启") { _, _ ->
                NotificationPermissionHelper.openAppNotificationSettings(requireContext())
            }
            .setNegativeButton("稍后", null)
            .show()
    }

    private fun isIgnoringBatteryOptimizations(ctx: android.content.Context): Boolean = try {
        val pm = ctx.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    } catch (_: Exception) {
        false
    }

    private fun openBatteryOptimizationSettings() {
        val ctx = requireContext()
        val candidates = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${ctx.packageName}")
            },
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
            }
        )
        for (intent in candidates) {
            try {
                if (intent.resolveActivity(ctx.packageManager) != null) {
                    startActivity(intent)
                    return
                }
            } catch (_: Exception) {
            }
        }
    }
}
