package com.leowalk.LyricFocus

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.leowalk.LyricFocus.lyric.AiLyricCacheStore
import com.leowalk.LyricFocus.ui.PageTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AI 歌词缓存管理：列出每首歌、搜索（含歌词内容）、删除所选或全部删除。
 * 按需求只展示元数据，不提供歌词预览；搜索命中只过滤列表。
 */
class AiCacheActivity : AppCompatActivity() {

    private lateinit var store: AiLyricCacheStore
    private lateinit var adapter: CacheAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var tvSummary: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var etSearch: TextInputEditText
    private lateinit var btnDeleteSelected: MaterialButton
    private lateinit var btnDeleteAll: MaterialButton
    private lateinit var chipGroup: ChipGroup
    private lateinit var chipTranslate: Chip
    private lateinit var chipPurify: Chip
    private lateinit var chipUnchanged: Chip

    private var allEntries: List<AiLyricCacheStore.Entry> = emptyList()
    private val selectedFiles = mutableSetOf<String>()
    private var query: String = ""
    private val selectedCategories = mutableSetOf(
        CacheCategory.TRANSLATE,
        CacheCategory.PURIFY_CHANGED,
        CacheCategory.PURIFY_UNCHANGED
    )

    private enum class CacheCategory { TRANSLATE, PURIFY_CHANGED, PURIFY_UNCHANGED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_ai_cache)
        setupWindowInsets()

        store = AiLyricCacheStore(this)
        recycler = findViewById(R.id.recycler_ai_cache)
        tvSummary = findViewById(R.id.tv_ai_cache_summary)
        tvEmpty = findViewById(R.id.tv_ai_cache_empty)
        etSearch = findViewById(R.id.et_ai_cache_search)
        btnDeleteSelected = findViewById(R.id.btn_ai_cache_delete_selected)
        btnDeleteAll = findViewById(R.id.btn_ai_cache_delete_all)
        chipGroup = findViewById(R.id.chip_group_ai_cache)
        chipTranslate = findViewById(R.id.chip_ai_cache_translate)
        chipPurify = findViewById(R.id.chip_ai_cache_purify)
        chipUnchanged = findViewById(R.id.chip_ai_cache_unchanged)

        findViewById<MaterialToolbar>(R.id.ai_cache_toolbar).setNavigationOnClickListener { finish() }

        recycler.layoutManager = LinearLayoutManager(this)
        adapter = CacheAdapter()
        recycler.adapter = adapter

        etSearch.doAfterTextChanged {
            query = it?.toString().orEmpty()
            // 过滤后隐藏的行不应还处于隐藏选中状态。
            selectedFiles.clear()
            applyFilter()
        }
        btnDeleteSelected.setOnClickListener { confirmDeleteSelected() }
        btnDeleteAll.setOnClickListener { confirmDeleteAll() }

        chipGroup.check(R.id.chip_ai_cache_translate)
        chipGroup.check(R.id.chip_ai_cache_purify)
        chipGroup.check(R.id.chip_ai_cache_unchanged)
        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val next = mutableSetOf<CacheCategory>()
            if (checkedIds.contains(R.id.chip_ai_cache_translate)) {
                next.add(CacheCategory.TRANSLATE)
            }
            if (checkedIds.contains(R.id.chip_ai_cache_purify)) {
                next.add(CacheCategory.PURIFY_CHANGED)
            }
            if (checkedIds.contains(R.id.chip_ai_cache_unchanged)) {
                next.add(CacheCategory.PURIFY_UNCHANGED)
            }
            if (next != selectedCategories) {
                selectedCategories.clear()
                selectedCategories.addAll(next)
                selectedFiles.clear()
                applyFilter()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun finish() {
        PageTransitions.prepareClose(this)
        super.finish()
    }

    private fun setupWindowInsets() {
        val appBar = findViewById<View>(R.id.ai_cache_app_bar)
        ViewCompat.setOnApplyWindowInsetsListener(appBar) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, view.paddingBottom)
            insets
        }
        ViewCompat.requestApplyInsets(appBar)
        val content = findViewById<View>(R.id.ai_cache_content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }

    private fun reload() {
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) { store.listEntries() }
            allEntries = entries
            selectedFiles.retainAll(entries.map { selectionId(it) }.toSet())
            updateCategoryCounts()
            applyFilter()
        }
    }

    private fun applyFilter() {
        val filtered = allEntries.filter { entry ->
            matchesCategory(entry) && (query.isBlank() || entry.matches(query))
        }
        adapter.submit(filtered)
        val empty = filtered.isEmpty()
        recycler.visibility = if (empty) View.GONE else View.VISIBLE
        tvEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        tvEmpty.text = when {
            allEntries.isEmpty() ->
                "暂无缓存歌词\n开启 AI 翻译或歌词净化并播放歌曲后会自动缓存"
            selectedCategories.isEmpty() ->
                "请至少选择一个分类标签"
            else -> "没有匹配的缓存"
        }
        updateSummary()
    }

    private fun updateCategoryCounts() {
        chipTranslate.text = "AI 翻译 ${allEntries.count { isTranslationEntry(it) }}"
        chipPurify.text = "歌词净化 ${allEntries.count { isPurifierChanged(it) }}"
        chipUnchanged.text = "无需净化 ${allEntries.count { isPurifierUnchanged(it) }}"
    }

    private fun isTranslationEntry(entry: AiLyricCacheStore.Entry): Boolean =
        entry.type == AiLyricCacheStore.TYPE_TRANSLATE

    private fun isPurifierChanged(entry: AiLyricCacheStore.Entry): Boolean =
        (entry.type == AiLyricCacheStore.TYPE_PURIFY || entry.type == "polish") && entry.changed

    private fun isPurifierUnchanged(entry: AiLyricCacheStore.Entry): Boolean =
        entry.type == AiLyricCacheStore.TYPE_PURIFY && !entry.changed

    private fun matchesCategory(entry: AiLyricCacheStore.Entry): Boolean {
        return when {
            CacheCategory.TRANSLATE in selectedCategories && isTranslationEntry(entry) -> true
            CacheCategory.PURIFY_CHANGED in selectedCategories && isPurifierChanged(entry) -> true
            CacheCategory.PURIFY_UNCHANGED in selectedCategories && isPurifierUnchanged(entry) -> true
            else -> false
        }
    }

    private fun updateSummary() {
        val totalBytes = allEntries.sumOf { it.sizeBytes }
        val text = buildString {
            append("共 ${allEntries.size} 条缓存 · ${formatSize(totalBytes)}")
            if (selectedFiles.isNotEmpty()) append(" · 已选 ${selectedFiles.size} 条")
        }
        tvSummary.text = text
        btnDeleteSelected.isEnabled = selectedFiles.isNotEmpty()
        btnDeleteSelected.text = if (selectedFiles.isEmpty()) "删除所选" else "删除所选 (${selectedFiles.size})"
        btnDeleteAll.isEnabled = allEntries.isNotEmpty()
    }

    private fun confirmDeleteSelected() {
        val entries = allEntries.filter { selectionId(it) in selectedFiles }
        if (entries.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle("删除所选缓存")
            .setMessage("将删除 ${entries.size} 条缓存，之后播放相关歌曲会重新请求 AI。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ -> deleteEntries(entries) }
            .show()
    }

    private fun confirmDeleteAll() {
        if (allEntries.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle("删除全部缓存")
            .setMessage("将删除全部 ${allEntries.size} 条 AI 缓存，之后播放相关歌曲会重新请求 AI。")
            .setNegativeButton("取消", null)
            .setPositiveButton("全部删除") { _, _ -> deleteAll() }
            .show()
    }

    private fun deleteEntries(entries: List<AiLyricCacheStore.Entry>) {
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) { store.deleteEntries(entries) }
            entries.forEach { selectedFiles.remove(selectionId(it)) }
            Toast.makeText(
                this@AiCacheActivity,
                if (deleted > 0) "已删除 $deleted 条缓存" else "缓存已不存在",
                Toast.LENGTH_SHORT
            ).show()
            reload()
        }
    }

    private fun deleteAll() {
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) { store.clearAll() }
            selectedFiles.clear()
            Toast.makeText(
                this@AiCacheActivity,
                if (deleted > 0) "已删除 $deleted 条缓存" else "缓存已不存在",
                Toast.LENGTH_SHORT
            ).show()
            reload()
        }
    }

    private fun selectionId(entry: AiLyricCacheStore.Entry): String = entry.file.name

    private fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "${bytes}B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.1fMB", bytes / (1024.0 * 1024.0))
        }
    }

    private fun buildMeta(entry: AiLyricCacheStore.Entry): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(entry.timestamp))
        return buildString {
            if (entry.legacy && entry.type != "polish") append("旧版 · ")
            append(entry.typeLabel)
            if (entry.model.isNotBlank()) append(" · ").append(entry.model)
            append(" · ").append(entry.lineCount).append(" 行")
            append(" · ").append(formatSize(entry.sizeBytes))
            append(" · ").append(time)
            if (entry.source.isNotBlank()) append(" · ").append(entry.source)
        }
    }

    private inner class CacheAdapter : RecyclerView.Adapter<CacheAdapter.Holder>() {

        private var items: List<AiLyricCacheStore.Entry> = emptyList()

        fun submit(newItems: List<AiLyricCacheStore.Entry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_ai_cache, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            private val checkbox: MaterialCheckBox = view.findViewById(R.id.checkbox_ai_cache_item)
            private val tvTitle: TextView = view.findViewById(R.id.tv_ai_cache_item_title)
            private val tvArtist: TextView = view.findViewById(R.id.tv_ai_cache_item_artist)
            private val tvMeta: TextView = view.findViewById(R.id.tv_ai_cache_item_meta)

            fun bind(entry: AiLyricCacheStore.Entry) {
                tvTitle.text = entry.title.ifBlank { "未知歌曲" }
                tvArtist.text = entry.artist.ifBlank { "未知歌手" }
                tvMeta.text = buildMeta(entry)
                checkbox.setOnCheckedChangeListener(null)
                checkbox.isChecked = selectionId(entry) in selectedFiles
                checkbox.setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        selectedFiles.add(selectionId(entry))
                    } else {
                        selectedFiles.remove(selectionId(entry))
                    }
                    updateSummary()
                }
            }
        }
    }
}
