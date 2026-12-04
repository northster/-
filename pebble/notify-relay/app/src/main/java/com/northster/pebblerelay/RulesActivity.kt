package com.northster.pebblerelay

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast

/** Settings: watched packages, relay importance, blocked room titles, per-channel rules. */
class RulesActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var packages: EditText
    private lateinit var titles: EditText
    private lateinit var channelBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = vertical()

        root.heading("복사본 알림 중요도")
        root.label(
            "• 최소(권장): 휴대폰에서는 소리도, 상태 표시줄 아이콘도 없이 알림창 맨 아래 '무음 알림'에 접혀 있고, " +
                "Pebble 앱이 워치로 보냅니다. 복사본을 휴대폰에서 아예 없앨 수는 없습니다: Pebble 앱은 휴대폰에 " +
                "떠 있는 알림만 읽고, 지우면 워치에서도 지웁니다.\n" +
                "• 낮음: 소리 없이, 상태 표시줄 아이콘과 함께 표시됩니다.\n" +
                "• 기본: Pebble 앱이 '낮음' 알림을 워치로 보내지 않는 경우에 선택하세요. " +
                "대신 휴대폰이 원래 알림과 복사본으로 두 번 울릴 수 있습니다(시스템 설정에서 이 앱의 " +
                "'워치로 보낼 알림 (기본 중요도)' 채널 소리를 끄면 다시 '낮음'이 되니 주의).",
            13f,
        )
        val group = RadioGroup(this)
        val min = RadioButton(this).apply { text = "최소 (휴대폰에서 거의 안 보임)"; id = View.generateViewId() }
        val low = RadioButton(this).apply { text = "낮음 (휴대폰은 조용히)"; id = View.generateViewId() }
        val def = RadioButton(this).apply { text = "기본 (Pebble 앱이 낮음을 무시할 때)"; id = View.generateViewId() }
        group.addView(min); group.addView(low); group.addView(def)
        group.check(when (prefs.relayLevel) { Prefs.LEVEL_DEFAULT -> def.id; Prefs.LEVEL_LOW -> low.id; else -> min.id })
        group.setOnCheckedChangeListener { _, checked ->
            prefs.relayLevel = when (checked) { def.id -> Prefs.LEVEL_DEFAULT; low.id -> Prefs.LEVEL_LOW; else -> Prefs.LEVEL_MIN }
        }
        root.addView(group)

        root.heading("감시할 앱 (패키지 이름)")
        root.label("한 줄에 하나씩. 기본값은 카카오톡(${Prefs.DEFAULT_PACKAGE}).", 13f)
        packages = multiline(prefs.watchedPackages.joinToString("\n"))
        root.addView(packages)

        root.heading("항상 차단할 대화방 제목")
        root.label(
            "한 줄에 하나씩, 정확히 같은 제목만 차단합니다(대화방 제목·알림 제목·부제목과 비교). " +
                "진단 로그에서 항목을 눌러 추가할 수도 있습니다.", 13f
        )
        titles = multiline(prefs.blockedTitles.joinToString("\n"))
        root.addView(titles)

        root.button("저장") { save() }

        root.heading("채널 규칙")
        root.label("진단 로그에서 항목을 눌러 '이 채널은 항상 차단/항상 전달'을 정할 수 있습니다. 규칙이 자동 판단보다 우선합니다.", 13f)
        channelBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(channelBox)

        root.heading("자동 판단 기준")
        root.label(
            "규칙이 없으면 다음을 모두 만족할 때만 워치로 보냅니다:\n" +
                "• 진행 중 알림이나(대화방별 알림이 따로 있는) 그룹 요약이 아님\n" +
                "• 채널 중요도가 '기본' 이상\n" +
                "• 무음(ambient)이 아니고 방해 금지 모드에 걸리지 않음\n" +
                "• 채널에 소리나 진동이 있음\n" +
                "• 같은 알림의 업데이트에 '한 번만 알림'이 붙어 있으면 이미 보낸 복사본만 조용히 갱신",
            13f,
        )
        setScrollingContent(root)
    }

    override fun onResume() {
        super.onResume()
        renderChannelRules()
    }

    override fun onPause() {
        save(quiet = true)
        super.onPause()
    }

    private fun multiline(value: String) = EditText(this).apply {
        setText(value)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        minLines = 2
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun save(quiet: Boolean = false) {
        prefs.watchedPackages = Prefs.splitLines(packages.text.toString()).ifEmpty { listOf(Prefs.DEFAULT_PACKAGE) }
        prefs.blockedTitles = Prefs.splitLines(titles.text.toString(), allowComma = false)
        if (!quiet) Toast.makeText(this, "저장했습니다", Toast.LENGTH_SHORT).show()
    }

    private fun renderChannelRules() {
        channelBox.removeAllViews()
        val rules = prefs.channelRules
        if (rules.isEmpty()) {
            channelBox.label("(없음)", 13f)
            return
        }
        for ((key, rule) in rules.toSortedMap()) {
            val pkg = key.substringBefore('|')
            val channel = key.substringAfter('|')
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val tv = TextView(this).apply {
                text = "$channel ($pkg)\n→ " + if (rule == ChannelRule.BLOCK) "항상 차단" else "항상 전달"
                textSize = 14f
            }
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(android.widget.Button(this).apply {
                text = "삭제"; isAllCaps = false
                setOnClickListener {
                    prefs.setChannelRule(pkg, channel.ifEmpty { null }, null)
                    renderChannelRules()
                }
            })
            channelBox.addView(row)
        }
    }
}
