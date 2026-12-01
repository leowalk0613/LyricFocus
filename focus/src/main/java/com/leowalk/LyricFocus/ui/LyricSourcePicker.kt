package com.leowalk.LyricFocus.ui

import android.view.Menu
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import com.leowalk.LyricFocus.FocusPreferences

/**
 * 首页与歌词源设置页共用的「歌词源下拉条」：点开单选列表，选中即回调。
 * 两处入口共用这一份逻辑，避免切换行为不一致。
 */
object LyricSourcePicker {

    fun render(chip: TextView) {
        val ctx = chip.context
        chip.text = FocusPreferences.formatLyricSourceLabel(FocusPreferences.getLyricSource(ctx))
    }

    fun bind(chip: TextView, onPicked: (String) -> Unit) {
        chip.setOnClickListener { show(chip, onPicked) }
    }

    private fun show(chip: TextView, onPicked: (String) -> Unit) {
        val ctx = chip.context
        val options = FocusPreferences.lyricSourceOptions()
        val current = FocusPreferences.getLyricSource(ctx)
        val popup = PopupMenu(ctx, chip)
        options.forEachIndexed { index, (key, label) ->
            val item = popup.menu.add(Menu.NONE, index, index, label)
            item.isCheckable = true
            item.isChecked = key == current
        }
        // 单选语义：条目加完之后设置，才会渲染成单选圆点
        popup.menu.setGroupCheckable(Menu.NONE, true, true)
        popup.setOnMenuItemClickListener { item ->
            options.getOrNull(item.itemId)?.let { onPicked(it.first) }
            true
        }
        popup.show()
    }
}
