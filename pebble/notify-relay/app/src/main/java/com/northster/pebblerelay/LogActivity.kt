package com.northster.pebblerelay

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

/** Diagnostic log: every watched notification with the decision. Tap an entry to add a rule. */
class LogActivity : Activity() {
    private lateinit var prefs: Prefs
    private var items: List<LogEntry> = emptyList()
    private val adapter = Adapter()
    private lateinit var summary: TextView
    private val onChange: () -> Unit = { runOnUiThread { reload() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), 0)
        }
        root.heading("진단 로그")
        summary = root.label(
            "감시 중인 앱의 알림이 올 때마다 기록됩니다(최근 ${LogStore.MAX}개). " +
                "항목을 누르면 그 채널/대화방에 대한 규칙을 정할 수 있습니다.", 13f
        )
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun addBtn(t: String, f: () -> Unit) = android.widget.Button(this).apply {
            text = t; isAllCaps = false; setOnClickListener { f() }
        }.also { buttons.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        addBtn("로그 복사") { copyAll() }
        addBtn("새로고침") { reload() }
        addBtn("지우기") {
            AlertDialog.Builder(this).setMessage("로그를 모두 지울까요?")
                .setPositiveButton("지우기") { _, _ -> LogStore.clear(this) }
                .setNegativeButton("취소", null).show()
        }
        root.addView(buttons)

        val list = ListView(this).apply {
            adapter = this@LogActivity.adapter
            setOnItemClickListener { _, _, pos, _ -> showEntryMenu(items[pos]) }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        applySystemBarPadding(root)
    }

    override fun onResume() {
        super.onResume()
        LogStore.addListener(onChange)
        reload()
    }

    override fun onPause() {
        LogStore.removeListener(onChange)
        super.onPause()
    }

    private fun reload() {
        items = LogStore.all(this)
        adapter.notifyDataSetChanged()
    }

    private fun header(): String {
        val r = prefs.rules()
        return "페블 알림 중계 진단 로그 (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL})\n" +
            "중계=${r.enabled} 복사본중요도=${when (prefs.relayLevel) { Prefs.LEVEL_DEFAULT -> "DEFAULT"; Prefs.LEVEL_LOW -> "LOW"; else -> "MIN" }} " +
            "감시=${prefs.watchedPackages} 차단대화방=${r.blockedTitles} 채널규칙=${r.channelRules}"
    }

    private fun copy(text: String, what: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("페블 알림 중계 로그", text))
        Toast.makeText(this, "$what 복사했습니다", Toast.LENGTH_SHORT).show()
    }

    private fun copyAll() = copy(LogStore.exportText(this, header()), "로그 ${items.size}개를")

    private fun showEntryMenu(e: LogEntry) {
        val f = e.facts
        val roomTitle = (f.conversationTitle ?: f.title)?.trim().orEmpty()
        val current = prefs.channelRules[Rules.channelRuleKey(f.packageName, f.channelId)]
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "이 채널은 항상 차단 (${f.channelId})" to {
            prefs.setChannelRule(f.packageName, f.channelId, ChannelRule.BLOCK); toast("채널 규칙 저장: 항상 차단")
        }
        options += "이 채널은 항상 전달 (${f.channelId})" to {
            prefs.setChannelRule(f.packageName, f.channelId, ChannelRule.FORWARD); toast("채널 규칙 저장: 항상 전달")
        }
        if (current != null) options += "채널 규칙 해제 (자동 판단으로)" to {
            prefs.setChannelRule(f.packageName, f.channelId, null); toast("채널 규칙을 지웠습니다")
        }
        if (roomTitle.isNotEmpty()) {
            if (roomTitle in prefs.blockedTitles) options += "대화방 '$roomTitle' 차단 해제" to {
                prefs.blockedTitles = prefs.blockedTitles - roomTitle; toast("차단 해제했습니다")
            } else options += "대화방 '$roomTitle' 항상 차단" to {
                prefs.addBlockedTitle(roomTitle); toast("차단 대화방에 추가했습니다")
            }
        }
        options += "이 항목만 복사" to { copy(e.toText(LogStore::formatTime), "항목을") }

        AlertDialog.Builder(this)
            .setTitle(roomTitle.ifEmpty { f.packageName } + (current?.let { " — 현재 채널 규칙: ${ruleName(it)}" } ?: ""))
            .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun ruleName(r: ChannelRule) = if (r == ChannelRule.BLOCK) "항상 차단" else "항상 전달"
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(this@LogActivity).apply {
                textSize = 12f
                setPadding(dp(4), dp(8), dp(4), dp(8))
                typeface = android.graphics.Typeface.MONOSPACE
            }
            val e = items[position]
            tv.text = e.toText(LogStore::formatTime)
            tv.setTextColor(if (e.forwarded) Color.rgb(0x1B, 0x6E, 0x20) else Color.rgb(0x70, 0x70, 0x70))
            return tv
        }
    }
}
