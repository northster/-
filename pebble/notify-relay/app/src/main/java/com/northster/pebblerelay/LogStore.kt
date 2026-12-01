package com.northster.pebblerelay

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Diagnostic log: last [MAX] entries, kept in memory and persisted as JSON in filesDir. */
object LogStore {
    const val MAX = 200
    private const val FILE = "relay_log.json"

    private val io = Executors.newSingleThreadExecutor()
    private val lock = Any()
    private var entries: ArrayList<LogEntry>? = null // oldest first
    private var file: File? = null
    private val listeners = ArrayList<() -> Unit>()

    private fun ensureLoaded(context: Context): ArrayList<LogEntry> = synchronized(lock) {
        entries?.let { return it }
        val f = File(context.applicationContext.filesDir, FILE)
        file = f
        val list = ArrayList<LogEntry>()
        try {
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) runCatching { list.add(fromJson(arr.getJSONObject(i))) }
            }
        } catch (_: Exception) {
            // corrupted file: start over
        }
        entries = list
        list
    }

    fun add(context: Context, entry: LogEntry) {
        val snapshot: List<LogEntry>
        synchronized(lock) {
            val list = ensureLoaded(context)
            list.add(entry)
            while (list.size > MAX) list.removeAt(0)
            snapshot = ArrayList(list)
        }
        persist(snapshot)
        notifyListeners()
    }

    /** Newest first. */
    fun all(context: Context): List<LogEntry> = synchronized(lock) { ensureLoaded(context).reversed() }

    fun clear(context: Context) {
        synchronized(lock) { ensureLoaded(context).clear() }
        persist(emptyList())
        notifyListeners()
    }

    fun addListener(l: () -> Unit) = synchronized(listeners) { listeners.add(l) }
    fun removeListener(l: () -> Unit) = synchronized(listeners) { listeners.remove(l) }
    private fun notifyListeners() = synchronized(listeners) { listeners.toList() }.forEach { it() }

    private fun persist(snapshot: List<LogEntry>) {
        val f = file ?: return
        io.execute {
            try {
                val arr = JSONArray()
                snapshot.forEach { arr.put(toJson(it)) }
                val tmp = File(f.parentFile, "$FILE.tmp")
                tmp.writeText(arr.toString())
                tmp.renameTo(f)
            } catch (_: Exception) {
            }
        }
    }

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm:ss", Locale.KOREA) }
    fun formatTime(t: Long): String = timeFormat.get()!!.format(Date(t))

    fun exportText(context: Context, header: String, maxChars: Int = 400_000): String {
        val sb = StringBuilder(header).append("\n\n")
        for (e in all(context)) {
            val t = e.toText(::formatTime)
            if (sb.length + t.length > maxChars) {
                sb.append("... (이후 생략)\n")
                break
            }
            sb.append(t).append("\n\n")
        }
        return sb.toString()
    }

    // ---- JSON ----

    private fun JSONObject.putOpt2(k: String, v: Any?) = apply { if (v != null) put(k, v) }
    private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) getString(k) else null
    private fun JSONObject.bool(k: String): Boolean? = if (has(k) && !isNull(k)) getBoolean(k) else null

    private fun toJson(e: LogEntry): JSONObject {
        val f = e.facts
        return JSONObject()
            .put("loggedAt", e.loggedAt)
            .put("outcome", e.decision.outcome.name)
            .put("reason", e.decision.reason)
            .put("byRule", e.decision.byRule)
            .putOpt2("note", e.note)
            .put("postTime", f.postTime)
            .put("pkg", f.packageName)
            .put("key", f.key)
            .putOpt2("channelId", f.channelId)
            .putOpt2("channelName", f.channelName)
            .put("importance", f.importance)
            .putOpt2("sound", f.channelHasSound)
            .putOpt2("vibrate", f.channelVibrates)
            .put("legacySoundVib", f.legacySoundOrVibrate)
            .putOpt2("ambient", f.isAmbient)
            .putOpt2("matchesFilter", f.matchesInterruptionFilter)
            .put("rankingAvailable", f.rankingAvailable)
            .put("flags", f.flags)
            .putOpt2("group", f.group)
            .putOpt2("groupKey", f.groupKey)
            .put("groupAlert", f.groupAlertBehavior)
            .put("summaryHasChildren", f.summaryHasActiveChildren)
            .put("isUpdate", f.isUpdate)
            .putOpt2("category", f.category)
            .putOpt2("title", f.title)
            .putOpt2("convTitle", f.conversationTitle)
            .putOpt2("isGroupConv", f.isGroupConversation)
            .putOpt2("subText", f.subText)
            .putOpt2("text", f.text)
            .put("messageCount", f.messageCount)
            .put("actionCount", f.actionCount)
            .putOpt2("extras", f.extrasSummary)
    }

    private fun fromJson(o: JSONObject): LogEntry {
        val facts = NotificationFacts(
            postTime = o.optLong("postTime"),
            packageName = o.optString("pkg"),
            key = o.optString("key"),
            channelId = o.str("channelId"),
            channelName = o.str("channelName"),
            importance = o.optInt("importance", NConst.IMPORTANCE_UNSPECIFIED),
            channelHasSound = o.bool("sound"),
            channelVibrates = o.bool("vibrate"),
            legacySoundOrVibrate = o.optBoolean("legacySoundVib"),
            isAmbient = o.bool("ambient"),
            matchesInterruptionFilter = o.bool("matchesFilter"),
            rankingAvailable = o.optBoolean("rankingAvailable", true),
            flags = o.optInt("flags"),
            group = o.str("group"),
            groupKey = o.str("groupKey"),
            groupAlertBehavior = o.optInt("groupAlert"),
            summaryHasActiveChildren = o.optBoolean("summaryHasChildren"),
            isUpdate = o.optBoolean("isUpdate"),
            category = o.str("category"),
            title = o.str("title"),
            conversationTitle = o.str("convTitle"),
            isGroupConversation = o.bool("isGroupConv"),
            subText = o.str("subText"),
            text = o.str("text"),
            messageCount = o.optInt("messageCount"),
            actionCount = o.optInt("actionCount"),
            extrasSummary = o.str("extras"),
        )
        val decision = Decision(
            runCatching { Outcome.valueOf(o.getString("outcome")) }.getOrDefault(Outcome.SKIP),
            o.optString("reason"),
            o.optBoolean("byRule"),
        )
        return LogEntry(o.optLong("loggedAt"), facts, decision, o.str("note"))
    }
}
