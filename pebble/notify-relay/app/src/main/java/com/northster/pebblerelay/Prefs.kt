package com.northster.pebblerelay

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Settings and manual rules, stored in SharedPreferences. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(K_ENABLED, true)
        set(v) = sp.edit().putBoolean(K_ENABLED, v).apply()

    /** Importance of the relay copies: LEVEL_MIN (default), LEVEL_LOW or LEVEL_DEFAULT. */
    var relayLevel: Int
        get() = when {
            sp.contains(K_RELAY_LEVEL) -> sp.getInt(K_RELAY_LEVEL, LEVEL_MIN)
            // 0.1.0/0.1.1 stored a boolean: true meant DEFAULT, false LOW
            sp.contains(K_RELAY_DEFAULT) -> if (sp.getBoolean(K_RELAY_DEFAULT, false)) LEVEL_DEFAULT else LEVEL_LOW
            else -> LEVEL_MIN
        }
        set(v) = sp.edit().putInt(K_RELAY_LEVEL, v).remove(K_RELAY_DEFAULT).apply()

    var watchedPackages: List<String>
        get() = splitLines(sp.getString(K_PACKAGES, null) ?: DEFAULT_PACKAGE).ifEmpty { listOf(DEFAULT_PACKAGE) }
        set(v) = sp.edit().putString(K_PACKAGES, v.joinToString("\n")).apply()

    var blockedTitles: List<String>
        get() = splitLines(sp.getString(K_TITLES, "") ?: "", allowComma = false)
        set(v) = sp.edit().putString(K_TITLES, v.distinct().joinToString("\n")).apply()

    var channelRules: Map<String, ChannelRule>
        get() {
            val raw = sp.getString(K_CHANNEL_RULES, null) ?: return emptyMap()
            return try {
                val o = JSONObject(raw)
                o.keys().asSequence().mapNotNull { k ->
                    runCatching { k to ChannelRule.valueOf(o.getString(k)) }.getOrNull()
                }.toMap()
            } catch (e: Exception) {
                emptyMap()
            }
        }
        set(v) {
            val o = JSONObject()
            v.forEach { (k, r) -> o.put(k, r.name) }
            sp.edit().putString(K_CHANNEL_RULES, o.toString()).apply()
        }

    fun setChannelRule(pkg: String, channelId: String?, rule: ChannelRule?) {
        val m = channelRules.toMutableMap()
        val k = Rules.channelRuleKey(pkg, channelId)
        if (rule == null) m.remove(k) else m[k] = rule
        channelRules = m
    }

    fun addBlockedTitle(title: String) {
        val t = title.trim()
        if (t.isNotEmpty()) blockedTitles = blockedTitles + t
    }

    fun rules() = Rules(enabled, blockedTitles.toSet(), channelRules)

    companion object {
        const val DEFAULT_PACKAGE = "com.kakao.talk"
        private const val K_ENABLED = "enabled"
        const val LEVEL_MIN = 0
        const val LEVEL_LOW = 1
        const val LEVEL_DEFAULT = 2
        private const val K_RELAY_DEFAULT = "relay_importance_default"
        private const val K_RELAY_LEVEL = "relay_level"
        private const val K_PACKAGES = "watched_packages"
        private const val K_TITLES = "blocked_titles"
        private const val K_CHANNEL_RULES = "channel_rules"

        fun splitLines(s: String, allowComma: Boolean = true) =
            (if (allowComma) s.split('\n', ',') else s.split('\n')).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}
