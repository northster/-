package com.northster.pebblerelay

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var masterSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Relayer(this).ensureChannels()

        val root = vertical()
        root.heading(getString(R.string.app_name))
        status = root.label("")

        masterSwitch = Switch(this).apply {
            text = "알림 중계 켜기"
            textSize = 17f
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, checked -> prefs.enabled = checked }
        }
        root.addView(masterSwitch)

        root.button("알림 접근 권한 설정 열기") { openListenerSettings() }
        if (Build.VERSION.SDK_INT >= 33) {
            root.button("알림 표시 권한 허용 (Android 13+)") {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        }
        root.button("테스트 알림 보내기") {
            if (!canPostNotifications()) toast("먼저 알림 표시 권한을 허용하세요")
            else {
                // The Pebble app drops notifications while the phone screen is on and
                // unlocked (unless "always send" is on), so give time to lock the phone.
                toast("5초 뒤에 보냅니다. 지금 화면을 끄세요")
                val app = applicationContext
                Handler(Looper.getMainLooper()).postDelayed({ Relayer(app).postTest() }, 5000)
            }
        }
        root.button("진단 로그 보기") { startActivity(Intent(this, LogActivity::class.java)) }
        root.button("설정 · 규칙") { startActivity(Intent(this, RulesActivity::class.java)) }

        root.heading("처음 설정하는 방법")
        root.label(
            """
            1. 위의 '알림 접근 권한 설정 열기'를 눌러 '페블 알림 중계'를 허용합니다.
               (Android 13 이상에서 APK로 직접 설치했다면 허용 버튼이 막혀 있을 수 있습니다. 그럴 땐 설정 → 애플리케이션 → 페블 알림 중계 → 오른쪽 위 ⋮ → '제한된 설정 허용'을 먼저 누르세요.)
            2. Android 13 이상이면 '알림 표시 권한 허용'도 눌러 주세요.
            3. Pebble 앱 → 알림 설정에서 카카오톡 끄기, 이 앱(페블 알림 중계)은 켜기.
            4. '테스트 알림 보내기'를 눌러 워치에 알림이 오는지 확인합니다.
            5. 알림 끈 대화방과 켠 대화방에서 각각 메시지를 받아 본 뒤 '진단 로그'에서 결과를 비교하세요.
            """.trimIndent()
        )

        root.heading("워치로 안 오면")
        root.label(
            "Pebble 앱이 중요도 '낮음' 알림을 무시하는 경우가 있을 수 있습니다. 그럴 땐 '설정 · 규칙'에서 " +
                "복사본 중요도를 '기본'으로 바꿔 보세요(휴대폰도 한 번 더 울릴 수 있음)."
        )
        root.heading("배터리 최적화")
        root.label(
            "일부 휴대폰(특히 삼성)은 배터리 절약을 위해 백그라운드 앱을 멈춥니다. 알림이 가끔 빠지면 " +
                "이 앱을 배터리 최적화 대상에서 빼 주세요."
        )
        root.button("배터리 최적화 설정 열기") {
            tryStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        setScrollingContent(root)
    }

    override fun onResume() {
        super.onResume()
        masterSwitch.isChecked = prefs.enabled
        val access = isListenerEnabled()
        val lines = mutableListOf<String>()
        lines += if (access) "✔ 알림 접근 권한: 허용됨" else "✘ 알림 접근 권한: 없음 — 아래 버튼으로 허용하세요"
        if (access) lines += if (RelayListenerService.connected) "✔ 알림 감시 서비스: 연결됨" else "… 알림 감시 서비스: 연결 대기 중"
        lines += if (canPostNotifications()) "✔ 알림 표시 권한: 허용됨" else "✘ 알림 표시 권한: 없음"
        val pm = getSystemService(PowerManager::class.java)
        lines += if (pm.isIgnoringBatteryOptimizations(packageName)) "✔ 배터리 최적화: 제외됨" else "· 배터리 최적화: 적용 중 (아래 안내 참고)"
        lines += "감시 중인 앱: " + prefs.watchedPackages.joinToString(", ")
        lines += "복사본 중요도: " + when (prefs.relayLevel) { Prefs.LEVEL_DEFAULT -> "기본"; Prefs.LEVEL_LOW -> "낮음"; else -> "최소" }
        status.text = lines.joinToString("\n")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && Build.VERSION.SDK_INT >= 33 &&
            grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            // Permanently denied → send the user to the app's notification settings.
            tryStart(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        onResume()
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, RelayListenerService::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun openListenerSettings() {
        if (Build.VERSION.SDK_INT >= 30) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(this, RelayListenerService::class.java).flattenToString(),
                )
            if (tryStart(detail, quiet = true)) return
        }
        tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun tryStart(intent: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        if (!quiet) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                toast("설정 화면을 열 수 없습니다")
            }
        }
        false
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_NOTIF = 1
    }
}
