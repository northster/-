package com.northster.pebblerelay

/**
 * Pure-Kotlin decision logic (no Android imports) so it can be unit-tested on the JVM.
 * Constant values mirror android.app.Notification / NotificationManager.
 */
object NConst {
    const val IMPORTANCE_UNSPECIFIED = -1000
    const val IMPORTANCE_NONE = 0
    const val IMPORTANCE_MIN = 1
    const val IMPORTANCE_LOW = 2
    const val IMPORTANCE_DEFAULT = 3
    const val IMPORTANCE_HIGH = 4

    const val FLAG_ONGOING_EVENT = 0x00000002
    const val FLAG_ONLY_ALERT_ONCE = 0x00000008
    const val FLAG_FOREGROUND_SERVICE = 0x00000040
    const val FLAG_GROUP_SUMMARY = 0x00000200

    const val GROUP_ALERT_ALL = 0
    const val GROUP_ALERT_SUMMARY = 1
    const val GROUP_ALERT_CHILDREN = 2

    /** Group key NotificationCompat.Builder.setSilent(true) assigns when the app set no group. */
    const val GROUP_KEY_SILENT = "silent"

    fun flagsToString(flags: Int): String {
        val names = listOf(
            0x1 to "SHOW_LIGHTS", 0x2 to "ONGOING", 0x4 to "INSISTENT", 0x8 to "ONLY_ALERT_ONCE",
            0x10 to "AUTO_CANCEL", 0x20 to "NO_CLEAR", 0x40 to "FOREGROUND_SERVICE",
            0x80 to "HIGH_PRIORITY", 0x100 to "LOCAL_ONLY", 0x200 to "GROUP_SUMMARY",
            0x400 to "AUTOGROUP_SUMMARY", 0x1000 to "BUBBLE",
        )
        val set = names.filter { flags and it.first != 0 }.map { it.second }
        return "0x" + Integer.toHexString(flags) + if (set.isEmpty()) "" else " (" + set.joinToString("|") + ")"
    }

    fun groupAlertToString(v: Int) = when (v) {
        GROUP_ALERT_ALL -> "ALL"
        GROUP_ALERT_SUMMARY -> "SUMMARY"
        GROUP_ALERT_CHILDREN -> "CHILDREN"
        else -> v.toString()
    }
}

/** Everything we know about one posted notification. Also the diagnostic log record. */
data class NotificationFacts(
    val postTime: Long,
    val packageName: String,
    val key: String,
    val channelId: String? = null,
    val channelName: String? = null,
    /** Ranking.getImportance(); IMPORTANCE_UNSPECIFIED when the ranking was unavailable. */
    val importance: Int = NConst.IMPORTANCE_UNSPECIFIED,
    /** NotificationChannel.getSound() != null; null = unknown. */
    val channelHasSound: Boolean? = null,
    /** NotificationChannel.shouldVibrate(); null = unknown. */
    val channelVibrates: Boolean? = null,
    /** Pre-O style notification.sound / vibrate / defaults (ignored by the system on O+, logged only). */
    val legacySoundOrVibrate: Boolean = false,
    val isAmbient: Boolean? = null,
    val matchesInterruptionFilter: Boolean? = null,
    val rankingAvailable: Boolean = true,
    val flags: Int = 0,
    val group: String? = null,
    val groupKey: String? = null,
    val groupAlertBehavior: Int = NConst.GROUP_ALERT_ALL,
    /** For a group summary: whether other (child) notifications of the same group are active. */
    val summaryHasActiveChildren: Boolean = false,
    /** True when a notification with the same key was already showing (i.e. this is an update). */
    val isUpdate: Boolean = false,
    val category: String? = null,
    val title: String? = null,
    val conversationTitle: String? = null,
    val isGroupConversation: Boolean? = null,
    val subText: String? = null,
    val text: String? = null,
    val messageCount: Int = 0,
    val actionCount: Int = 0,
    val extrasSummary: String? = null,
) {
    val isOngoing get() = flags and NConst.FLAG_ONGOING_EVENT != 0 || flags and NConst.FLAG_FOREGROUND_SERVICE != 0
    val isGroupSummary get() = flags and NConst.FLAG_GROUP_SUMMARY != 0
    val onlyAlertOnce get() = flags and NConst.FLAG_ONLY_ALERT_ONCE != 0
}

enum class ChannelRule { BLOCK, FORWARD }

data class Rules(
    val enabled: Boolean = true,
    /** Conversation / room titles that are always blocked (compared trimmed, exact). */
    val blockedTitles: Set<String> = emptySet(),
    /** key = channelRuleKey(pkg, channelId). */
    val channelRules: Map<String, ChannelRule> = emptyMap(),
) {
    companion object {
        fun channelRuleKey(pkg: String, channelId: String?) = pkg + "|" + (channelId ?: "")
    }
}

enum class Outcome {
    /** Post / update the relay copy normally (it may alert). */
    FORWARD,
    /** Update an existing relay copy without alerting again; skip if no copy exists. */
    UPDATE_SILENTLY,
    SKIP,
}

data class Decision(val outcome: Outcome, val reason: String, val byRule: Boolean = false) {
    val forwards get() = outcome != Outcome.SKIP
}

object RuleEngine {

    fun decide(f: NotificationFacts, rules: Rules): Decision {
        // 1. Structural filters: these are never message notifications.
        if (f.isOngoing) return Decision(Outcome.SKIP, "진행 중(ongoing/foreground) 알림")
        if (f.isGroupSummary && f.summaryHasActiveChildren) {
            return Decision(Outcome.SKIP, "그룹 요약 알림 (대화방별 알림이 따로 있음)")
        }
        if (!rules.enabled) return Decision(Outcome.SKIP, "중계 꺼짐 (메인 화면 스위치)")

        // 2. Manual rules override the heuristic.
        val blockedTitle = listOf(f.conversationTitle, f.title, f.subText)
            .mapNotNull { it?.trim() }
            .firstOrNull { it.isNotEmpty() && it in rules.blockedTitles }
        if (blockedTitle != null) {
            return Decision(Outcome.SKIP, "규칙: 차단한 대화방 '$blockedTitle'", byRule = true)
        }
        when (rules.channelRules[Rules.channelRuleKey(f.packageName, f.channelId)]) {
            ChannelRule.BLOCK -> return Decision(Outcome.SKIP, "규칙: 이 채널 항상 차단", byRule = true)
            ChannelRule.FORWARD -> return forward(f, "규칙: 이 채널 항상 전달", byRule = true)
            null -> Unit
        }

        // 3. Heuristic: would the phone itself make a sound or vibrate for this?
        if (!f.rankingAvailable) return forward(f, "랭킹 정보 없음 → 놓치지 않도록 전달")
        if (f.matchesInterruptionFilter == false) {
            return Decision(Outcome.SKIP, "방해 금지 모드에서 차단되는 알림 (matchesInterruptionFilter=false)")
        }
        if (f.isAmbient == true) return Decision(Outcome.SKIP, "무음(ambient) 알림")
        if (f.importance != NConst.IMPORTANCE_UNSPECIFIED && f.importance < NConst.IMPORTANCE_DEFAULT) {
            return Decision(Outcome.SKIP, "중요도 낮음 (importance=${f.importance}) → 휴대폰도 무음")
        }
        val sound = f.channelHasSound ?: f.legacySoundOrVibrate
        val vibrate = f.channelVibrates ?: f.legacySoundOrVibrate
        if (!sound && !vibrate) return Decision(Outcome.SKIP, "채널에 소리·진동 모두 없음")
        if (f.group != null) {
            if (f.isGroupSummary && f.groupAlertBehavior == NConst.GROUP_ALERT_CHILDREN) {
                return Decision(Outcome.SKIP, "그룹 요약이지만 groupAlertBehavior=CHILDREN → 요약은 무음")
            }
            if (!f.isGroupSummary && f.groupAlertBehavior == NConst.GROUP_ALERT_SUMMARY &&
                f.group == NConst.GROUP_KEY_SILENT
            ) {
                return Decision(Outcome.SKIP, "setSilent 표시 (group='silent', groupAlertBehavior=SUMMARY)")
            }
        }
        return forward(f, "자동 판단: 소리/진동 알림 (중요도 ${f.importance})")
    }

    private fun forward(f: NotificationFacts, reason: String, byRule: Boolean = false): Decision =
        if (f.isUpdate && f.onlyAlertOnce) {
            Decision(Outcome.UPDATE_SILENTLY, "$reason; 단 업데이트+ONLY_ALERT_ONCE → 조용히 갱신만", byRule)
        } else {
            Decision(Outcome.FORWARD, reason, byRule)
        }
}

/** One line of the diagnostic log. */
data class LogEntry(
    val loggedAt: Long,
    val facts: NotificationFacts,
    val decision: Decision,
    /** Extra note from the relayer, e.g. "복사본 없음 → 건너뜀" or an error. */
    val note: String? = null,
) {
    val forwarded get() = decision.forwards && note == null

    fun toText(formatTime: (Long) -> String): String {
        val f = facts
        fun b(v: Boolean?) = v?.toString() ?: "?"
        return buildString {
            append("[").append(formatTime(loggedAt)).append("] ")
            append(if (forwarded) "전달함" else "안 보냄").append(" — ").append(decision.reason)
            if (note != null) append(" / ").append(note)
            append('\n')
            append("  pkg=").append(f.packageName).append(" channel=").append(f.channelId)
            append(" (").append(f.channelName).append(")\n")
            append("  importance=").append(f.importance)
            append(" sound=").append(b(f.channelHasSound)).append(" vibrate=").append(b(f.channelVibrates))
            append(" legacySoundVib=").append(f.legacySoundOrVibrate)
            append(" ambient=").append(b(f.isAmbient))
            append(" matchesFilter=").append(b(f.matchesInterruptionFilter))
            if (!f.rankingAvailable) append(" ranking=없음")
            append('\n')
            append("  flags=").append(NConst.flagsToString(f.flags))
            append(" update=").append(f.isUpdate)
            append(" category=").append(f.category).append('\n')
            append("  group=").append(f.group).append(" groupKey=").append(f.groupKey)
            append(" summary=").append(f.isGroupSummary)
            if (f.isGroupSummary) append(" hasChildren=").append(f.summaryHasActiveChildren)
            append(" groupAlert=").append(NConst.groupAlertToString(f.groupAlertBehavior)).append('\n')
            append("  title=").append(f.title).append(" | convTitle=").append(f.conversationTitle)
            append(" | isGroupConv=").append(b(f.isGroupConversation)).append(" | subText=").append(f.subText).append('\n')
            append("  text=").append(f.text?.replace('\n', ' ')?.take(200))
            append(" | messages=").append(f.messageCount).append(" actions=").append(f.actionCount)
            if (!f.extrasSummary.isNullOrEmpty()) append("\n  extras: ").append(f.extrasSummary)
        }
    }
}
