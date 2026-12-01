package com.leowalk.LyricFocus.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast

object ClipboardHelper {

    fun copy(context: Context, text: String, toast: String = "链接已复制") {
        try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("LyricFocus", text))
            // Android 13+ 系统自带复制提示，避免重复弹两次
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
        }
    }
}
