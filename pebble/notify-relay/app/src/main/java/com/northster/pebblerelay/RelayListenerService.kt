package com.northster.pebblerelay

import android.app.Notification
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class RelayListenerService : NotificationListenerService() {

    /** Keys of watched notifications currently showing, to tell new posts from updates. */
    private val activeKeys = HashSet<String>()
    private lateinit var prefs: Prefs
    private lateinit var relayer: Relayer

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        relayer = Relayer(this)
    }

    override fun onListenerConnected() {
        connected = true
        relayer.ensureChannels()
        val watched = prefs.watchedPackages.toSet()
        activeKeys.clear()
        safeActive().filter { it.packageName in watched }.forEach { activeKeys.add(it.key) }
    }

    override fun onListenerDisconnected() {
        connected = false
        // Ask the system to bind us again (e.g. after the process was killed or an update).
        try {
            requestRebind(ComponentName(this, RelayListenerService::class.java))
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        if (sbn.packageName == packageName) return
        if (sbn.packageName !in prefs.watchedPackages) return
        val isUpdate = !activeKeys.add(sbn.key)
        val facts = collectFacts(sbn, rankingMap ?: safeRanking(), isUpdate)
        val decision = RuleEngine.decide(facts, prefs.rules())
        var note: String? = null
        try {
            when (decision.outcome) {
                Outcome.FORWARD -> relayer.post(sbn, silentUpdate = false)
                Outcome.UPDATE_SILENTLY ->
                    if (relayer.hasCopy(sbn.key)) relayer.post(sbn, silentUpdate = true)
                    else note = "보낸 복사본이 없어 건너뜀"
                Outcome.SKIP -> Unit
            }
        } catch (e: Exception) {
            note = "복사본 게시 실패: ${e.javaClass.simpleName}: ${e.message}"
        }
        LogStore.add(this, LogEntry(System.currentTimeMillis(), facts, decision, note))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = onNotificationPosted(sbn, null)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        activeKeys.remove(sbn.key)
        // Original removed (read in KakaoTalk, dismissed, ...) → remove the copy so the watch clears too.
        try {
            relayer.cancelCopy(sbn.key)
        } catch (_: Exception) {
        }
    }

    private fun safeActive(): Array<StatusBarNotification> = try {
        activeNotifications ?: emptyArray()
    } catch (_: Exception) {
        emptyArray()
    }

    private fun safeRanking(): RankingMap? = try {
        currentRanking
    } catch (_: Exception) {
        null
    }

    private fun collectFacts(sbn: StatusBarNotification, rankingMap: RankingMap?, isUpdate: Boolean): NotificationFacts {
        val n = sbn.notification
        val ex = n.extras
        val ranking = Ranking()
        val haveRanking = rankingMap?.getRanking(sbn.key, ranking) == true
        val channel = if (haveRanking) ranking.channel else null

        val isSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val hasChildren = isSummary && safeActive().any {
            it.packageName == sbn.packageName && it.key != sbn.key && it.groupKey == sbn.groupKey &&
                it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }

        @Suppress("DEPRECATION")
        val legacy = n.sound != null || n.vibrate != null ||
            n.defaults and (Notification.DEFAULT_SOUND or Notification.DEFAULT_VIBRATE) != 0

        @Suppress("DEPRECATION")
        val messages = ex.getParcelableArray(Notification.EXTRA_MESSAGES)

        return NotificationFacts(
            postTime = sbn.postTime,
            packageName = sbn.packageName,
            key = sbn.key,
            channelId = n.channelId,
            channelName = channel?.name?.toString(),
            importance = if (haveRanking) ranking.importance else NConst.IMPORTANCE_UNSPECIFIED,
            channelHasSound = channel?.let { it.sound != null },
            channelVibrates = channel?.shouldVibrate(),
            legacySoundOrVibrate = legacy,
            isAmbient = if (haveRanking) ranking.isAmbient else null,
            matchesInterruptionFilter = if (haveRanking) ranking.matchesInterruptionFilter() else null,
            rankingAvailable = haveRanking,
            flags = n.flags,
            group = n.group,
            groupKey = sbn.groupKey,
            groupAlertBehavior = n.groupAlertBehavior,
            summaryHasActiveChildren = hasChildren,
            isUpdate = isUpdate,
            category = n.category,
            title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            conversationTitle = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            // the key string only appears on Android 9+, so reading it is safe everywhere
            isGroupConversation = if (ex.containsKey(EXTRA_IS_GROUP_CONVERSATION))
                ex.getBoolean(EXTRA_IS_GROUP_CONVERSATION) else null,
            subText = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            messageCount = messages?.size ?: 0,
            actionCount = n.actions?.size ?: 0,
            extrasSummary = summarizeExtras(ex) + extraRankingInfo(ranking, haveRanking),
        )
    }

    private fun extraRankingInfo(r: Ranking, have: Boolean): String {
        if (!have) return ""
        val sb = StringBuilder(" | ranking: suppressedEffects=").append(r.suppressedVisualEffects)
        if (Build.VERSION.SDK_INT >= 28) sb.append(" suspended=").append(r.isSuspended)
        if (Build.VERSION.SDK_INT >= 29) sb.append(" lastAudiblyAlerted=").append(r.lastAudiblyAlertedMillis)
        if (Build.VERSION.SDK_INT >= 31) sb.append(" conversation=").append(r.isConversation)
        r.channel?.let { sb.append(" channelImportance=").append(it.importance) }
        return sb.toString()
    }

    companion object {
        private const val EXTRA_IS_GROUP_CONVERSATION = "android.isGroupConversation"
        @Volatile
        var connected = false
            private set

        /** Short "key=value" list of all extras, to spot app-specific markers (e.g. muted rooms). */
        fun summarizeExtras(ex: Bundle, max: Int = 600): String {
            val parts = ex.keySet().sorted().map { k ->
                @Suppress("DEPRECATION")
                val v = try { ex.get(k) } catch (_: Exception) { "?" }
                val s = when (v) {
                    null -> "null"
                    is CharSequence -> "\"" + v.toString().replace('\n', ' ').take(40) + "\""
                    is Number, is Boolean -> v.toString()
                    is Array<*> -> "[${v.size}]"
                    is IntArray -> "int[${v.size}]"
                    is LongArray -> "long[${v.size}]"
                    is Bundle -> "Bundle{" + v.keySet().sorted().joinToString(",") + "}"
                    else -> v.javaClass.simpleName
                }
                "$k=$s"
            }
            val all = parts.joinToString(", ")
            return if (all.length > max) all.take(max) + "…" else all
        }
    }
}
