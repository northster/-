package com.northster.pebblerelay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.StatusBarNotification

/** Builds and posts the relay copies that the Pebble app forwards to the watch. */
class Relayer(private val context: Context) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MIN, "워치로 보낼 알림 (최소)", NotificationManager.IMPORTANCE_MIN).apply {
                description = "카카오톡 알림의 복사본. 휴대폰에서는 상태 표시줄 아이콘도 없이 알림창 맨 아래 접힌 곳에만 있고, " +
                    "Pebble 앱이 워치로 보냅니다."
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LOW, "워치로 보낼 알림", NotificationManager.IMPORTANCE_LOW).apply {
                description = "카카오톡 알림의 복사본. 휴대폰에서는 소리 없이 표시되고 Pebble 앱이 워치로 보냅니다."
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DEFAULT, "워치로 보낼 알림 (기본 중요도)", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Pebble 앱이 '낮음' 중요도 알림을 무시할 때 사용. 휴대폰도 한 번 더 울릴 수 있습니다."
                setShowBadge(false)
            }
        )
    }

    private fun channelId() = when (Prefs(context).relayLevel) {
        Prefs.LEVEL_DEFAULT -> CHANNEL_DEFAULT
        Prefs.LEVEL_LOW -> CHANNEL_LOW
        else -> CHANNEL_MIN
    }

    /** Whether a relay copy for [originalKey] is currently showing. */
    fun hasCopy(originalKey: String): Boolean = try {
        nm.activeNotifications.any { it.id == NOTIFICATION_ID && it.tag == originalKey }
    } catch (_: Exception) {
        false
    }

    fun cancelCopy(originalKey: String) = nm.cancel(originalKey, NOTIFICATION_ID)

    fun post(sbn: StatusBarNotification, silentUpdate: Boolean) {
        ensureChannels()
        val n = sbn.notification
        val copy = buildCopy(n, channelId(), sbn.packageName, silentUpdate)
        nm.notify(sbn.key, NOTIFICATION_ID, copy)
    }

    fun postTest() {
        ensureChannels()
        val b = Notification.Builder(context, channelId())
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("페블 알림 중계 테스트")
            .setContentText("이 알림이 워치에 오면 설정이 끝났습니다.")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        @Suppress("DEPRECATION")
        val style = if (Build.VERSION.SDK_INT >= 28) {
            Notification.MessagingStyle(Person.Builder().setName("나").build())
                .addMessage("테스트 메시지입니다", System.currentTimeMillis(), Person.Builder().setName("페블").build())
        } else {
            Notification.MessagingStyle("나").addMessage("테스트 메시지입니다", System.currentTimeMillis(), "페블")
        }
        style.conversationTitle = "테스트 대화방"
        b.setStyle(style)
        nm.notify("test", NOTIFICATION_ID, b.build())
    }

    private fun buildCopy(n: Notification, channel: String, sourcePkg: String, silentUpdate: Boolean): Notification {
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)
        val subText = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)
        val bigText = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)

        val b = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(subText)
            .setWhen(if (n.`when` != 0L) n.`when` else System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(silentUpdate)
            .setCategory(n.category ?: Notification.CATEGORY_MESSAGE)
            .setColor(n.color)
        n.getLargeIcon()?.let { b.setLargeIcon(it) }
        n.contentIntent?.let { b.setContentIntent(it) }
        // Deliberately no deleteIntent: dismissing the copy must not mark the chat as read.

        val style = rebuildMessagingStyle(ex)
        when {
            style != null -> b.setStyle(style)
            bigText != null -> b.setStyle(Notification.BigTextStyle().bigText(bigText))
        }

        n.actions?.forEach { a -> copyAction(a)?.let { b.addAction(it) } }

        val extras = Bundle()
        ex.getBundle(EXTRA_WEARABLE)?.let { extras.putBundle(EXTRA_WEARABLE, it) }
        extras.putString(EXTRA_SOURCE_PACKAGE, sourcePkg)
        b.addExtras(extras)
        return b.build()
    }

    private fun copyAction(a: Notification.Action): Notification.Action? {
        val intent = a.actionIntent ?: return null
        // Our own icon: the original may reference a resource id that only exists in the source app.
        val ab = Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notify), a.title, intent)
        a.remoteInputs?.forEach { ab.addRemoteInput(it) }
        ab.addExtras(a.extras)
        ab.setAllowGeneratedReplies(a.allowGeneratedReplies)
        if (Build.VERSION.SDK_INT >= 28) ab.setSemanticAction(a.semanticAction)
        if (Build.VERSION.SDK_INT >= 29) ab.setContextual(a.isContextual)
        if (Build.VERSION.SDK_INT >= 31) ab.setAuthenticationRequired(a.isAuthenticationRequired)
        return try {
            ab.build()
        } catch (_: Exception) {
            null
        }
    }

    /** Framework equivalent of NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification. */
    @Suppress("DEPRECATION")
    private fun rebuildMessagingStyle(ex: Bundle): Notification.MessagingStyle? {
        val raw: Array<Parcelable> = ex.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
        val bundles = raw.filterIsInstance<Bundle>()
        if (bundles.isEmpty()) return null
        val convTitle = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)

        val style: Notification.MessagingStyle = if (Build.VERSION.SDK_INT >= 28) {
            val user = ex.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
                ?: Person.Builder().setName(ex.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME) ?: "나").build()
            Notification.MessagingStyle(user).also {
                it.isGroupConversation = ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, convTitle != null)
            }
        } else {
            Notification.MessagingStyle(ex.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME) ?: "나")
        }
        if (convTitle != null) style.conversationTitle = convTitle

        for (m in bundles) {
            val text = m.getCharSequence(KEY_TEXT) ?: continue
            val time = m.getLong(KEY_TIMESTAMP, System.currentTimeMillis())
            val senderName = m.getCharSequence(KEY_SENDER)
            if (Build.VERSION.SDK_INT >= 28) {
                val person = m.getParcelable<Person>(KEY_SENDER_PERSON)
                    ?: senderName?.let { Person.Builder().setName(it).build() }
                style.addMessage(Notification.MessagingStyle.Message(text, time, person))
            } else {
                style.addMessage(text, time, senderName)
            }
        }
        return if (style.messages.isEmpty()) null else style
    }

    companion object {
        const val CHANNEL_MIN = "relay_min"
        const val CHANNEL_LOW = "relay"
        const val CHANNEL_DEFAULT = "relay_default"
        const val NOTIFICATION_ID = 1
        const val EXTRA_SOURCE_PACKAGE = "com.northster.pebblerelay.SOURCE_PACKAGE"
        private const val EXTRA_WEARABLE = "android.wearable.EXTENSIONS"

        // Keys used inside each EXTRA_MESSAGES bundle (Notification.MessagingStyle.Message).
        private const val KEY_TEXT = "text"
        private const val KEY_TIMESTAMP = "time"
        private const val KEY_SENDER = "sender"
        private const val KEY_SENDER_PERSON = "sender_person"
    }
}
