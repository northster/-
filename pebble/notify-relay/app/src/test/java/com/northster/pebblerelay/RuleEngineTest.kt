package com.northster.pebblerelay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private val kakao = "com.kakao.talk"

    /** A typical alerting KakaoTalk message notification. */
    private fun alerting(
        importance: Int = NConst.IMPORTANCE_HIGH,
        sound: Boolean? = true,
        vibrate: Boolean? = true,
        flags: Int = 0x10, // AUTO_CANCEL
    ) = NotificationFacts(
        postTime = 0L,
        packageName = kakao,
        key = "0|com.kakao.talk|2|null|10123",
        channelId = "notification",
        channelName = "메시지 알림",
        importance = importance,
        channelHasSound = sound,
        channelVibrates = vibrate,
        isAmbient = false,
        matchesInterruptionFilter = true,
        flags = flags,
        group = "kakao_chat",
        groupAlertBehavior = NConst.GROUP_ALERT_ALL,
        title = "홍길동",
        conversationTitle = "가족방",
        text = "안녕",
    )

    private val rules = Rules()

    @Test fun alertingMessageIsForwarded() {
        val d = RuleEngine.decide(alerting(), rules)
        assertEquals(Outcome.FORWARD, d.outcome)
        assertFalse(d.byRule)
    }

    @Test fun lowImportanceIsSkipped() {
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting(importance = NConst.IMPORTANCE_LOW), rules).outcome)
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting(importance = NConst.IMPORTANCE_MIN), rules).outcome)
    }

    @Test fun defaultImportanceIsEnough() {
        assertEquals(Outcome.FORWARD, RuleEngine.decide(alerting(importance = NConst.IMPORTANCE_DEFAULT), rules).outcome)
    }

    @Test fun noSoundNoVibrationIsSkipped() {
        val d = RuleEngine.decide(alerting(sound = false, vibrate = false), rules)
        assertEquals(Outcome.SKIP, d.outcome)
    }

    @Test fun vibrationOnlyIsForwarded() {
        assertEquals(Outcome.FORWARD, RuleEngine.decide(alerting(sound = false, vibrate = true), rules).outcome)
    }

    @Test fun unknownChannelFallsBackToLegacyFlags() {
        val f = alerting(sound = null, vibrate = null)
        assertEquals(Outcome.SKIP, RuleEngine.decide(f, rules).outcome)
        assertEquals(Outcome.FORWARD, RuleEngine.decide(f.copy(legacySoundOrVibrate = true), rules).outcome)
    }

    @Test fun ambientIsSkipped() {
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting().copy(isAmbient = true), rules).outcome)
    }

    @Test fun dndBlockedIsSkipped() {
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting().copy(matchesInterruptionFilter = false), rules).outcome)
    }

    @Test fun missingRankingIsForwardedToAvoidLoss() {
        val f = alerting().copy(rankingAvailable = false, importance = NConst.IMPORTANCE_UNSPECIFIED)
        assertEquals(Outcome.FORWARD, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun ongoingIsSkippedEvenWithForwardRule() {
        val f = alerting(flags = NConst.FLAG_ONGOING_EVENT)
        val r = Rules(channelRules = mapOf(Rules.channelRuleKey(kakao, "notification") to ChannelRule.FORWARD))
        assertEquals(Outcome.SKIP, RuleEngine.decide(f, r).outcome)
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting(flags = NConst.FLAG_FOREGROUND_SERVICE), rules).outcome)
    }

    @Test fun summaryWithChildrenIsSkipped() {
        val f = alerting(flags = NConst.FLAG_GROUP_SUMMARY).copy(summaryHasActiveChildren = true)
        assertEquals(Outcome.SKIP, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun lonelySummaryIsForwardedSoNothingIsLost() {
        val f = alerting(flags = NConst.FLAG_GROUP_SUMMARY).copy(summaryHasActiveChildren = false)
        assertEquals(Outcome.FORWARD, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun summaryWithGroupAlertChildrenIsSilent() {
        val f = alerting(flags = NConst.FLAG_GROUP_SUMMARY)
            .copy(summaryHasActiveChildren = false, groupAlertBehavior = NConst.GROUP_ALERT_CHILDREN)
        assertEquals(Outcome.SKIP, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun setSilentMarkerIsSkipped() {
        val f = alerting().copy(group = NConst.GROUP_KEY_SILENT, groupAlertBehavior = NConst.GROUP_ALERT_SUMMARY)
        assertEquals(Outcome.SKIP, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun childWithGroupAlertSummaryInRealGroupIsForwarded() {
        val f = alerting().copy(groupAlertBehavior = NConst.GROUP_ALERT_SUMMARY)
        assertEquals(Outcome.FORWARD, RuleEngine.decide(f, rules).outcome)
    }

    @Test fun updateWithOnlyAlertOnceUpdatesSilently() {
        val f = alerting(flags = NConst.FLAG_ONLY_ALERT_ONCE).copy(isUpdate = true)
        assertEquals(Outcome.UPDATE_SILENTLY, RuleEngine.decide(f, rules).outcome)
        // First post with ONLY_ALERT_ONCE still alerts.
        assertEquals(Outcome.FORWARD, RuleEngine.decide(f.copy(isUpdate = false), rules).outcome)
        // Update without the flag alerts again.
        assertEquals(Outcome.FORWARD, RuleEngine.decide(alerting().copy(isUpdate = true), rules).outcome)
    }

    @Test fun disabledSkipsEverything() {
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting(), Rules(enabled = false)).outcome)
    }

    @Test fun blockedTitleOverridesHeuristic() {
        val r = Rules(blockedTitles = setOf("가족방"))
        val d = RuleEngine.decide(alerting(), r)
        assertEquals(Outcome.SKIP, d.outcome)
        assertTrue(d.byRule)
        // matches the plain title too (1:1 chats often have no conversation title)
        val oneToOne = alerting().copy(conversationTitle = null, title = " 홍길동 ")
        assertEquals(Outcome.SKIP, RuleEngine.decide(oneToOne, Rules(blockedTitles = setOf("홍길동"))).outcome)
    }

    @Test fun blockedTitleBeatsChannelForwardRule() {
        val r = Rules(
            blockedTitles = setOf("가족방"),
            channelRules = mapOf(Rules.channelRuleKey(kakao, "notification") to ChannelRule.FORWARD),
        )
        assertEquals(Outcome.SKIP, RuleEngine.decide(alerting(), r).outcome)
    }

    @Test fun channelBlockRuleOverridesAlerting() {
        val r = Rules(channelRules = mapOf(Rules.channelRuleKey(kakao, "notification") to ChannelRule.BLOCK))
        val d = RuleEngine.decide(alerting(), r)
        assertEquals(Outcome.SKIP, d.outcome)
        assertTrue(d.byRule)
    }

    @Test fun channelForwardRuleOverridesSilentHeuristic() {
        val r = Rules(channelRules = mapOf(Rules.channelRuleKey(kakao, "notification") to ChannelRule.FORWARD))
        val d = RuleEngine.decide(alerting(importance = NConst.IMPORTANCE_LOW, sound = false, vibrate = false), r)
        assertEquals(Outcome.FORWARD, d.outcome)
        assertTrue(d.byRule)
    }

    @Test fun channelRuleIsPerPackage() {
        val r = Rules(channelRules = mapOf(Rules.channelRuleKey("other.app", "notification") to ChannelRule.BLOCK))
        assertEquals(Outcome.FORWARD, RuleEngine.decide(alerting(), r).outcome)
    }

    @Test fun logEntryTextContainsKeyFields() {
        val e = LogEntry(0L, alerting(), RuleEngine.decide(alerting(), rules))
        val t = e.toText { "T" }
        assertTrue(t, t.contains("전달함"))
        assertTrue(t, t.contains("channel=notification"))
        assertTrue(t, t.contains("convTitle=가족방"))
        assertTrue(t, t.contains("importance=4"))
        val skipped = LogEntry(0L, alerting(), Decision(Outcome.UPDATE_SILENTLY, "x"), note = "보낸 복사본이 없어 건너뜀")
        assertFalse(skipped.forwarded)
    }

    @Test fun flagsAreReadable() {
        assertEquals("0x218 (ONLY_ALERT_ONCE|AUTO_CANCEL|GROUP_SUMMARY)", NConst.flagsToString(0x218))
    }
}
