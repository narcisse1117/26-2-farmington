package com.meonjeobom.app.ui.v2

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.meonjeobom.app.MainActivity
import com.meonjeobom.app.data.Incident

/*
 * 사고 알림: 새 사고가 열리면 (부모님 '도와주세요', 안부전화 무응답, 가족이 연 사고) 휴대폰 알림을 한 번 띄운다.
 * 앱 안의 긴급 화면(AlarmScreen)은 GuardianShell이 따로 띄운다. 이건 앱을 내려 둔 자녀도 알게 하려는 것.
 *
 * 앱을 켜 둔 동안은 IncidentStore가 2초마다 서버에 묻고, 앱을 꺼 두면 서버 푸시(FCM, PushService)가 온다.
 */

private const val CHANNEL_ID = "incident"
private const val PREFS = "alerts"

/** Android 13부터는 알림 권한을 물어야 한다. 자녀 앱에 처음 들어올 때 한 번 묻는다. */
@Composable
fun AskNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** 왜 알리는지 한 문장 */
private fun reason(i: Incident): String = when {
    i.openedBy == "부모님 앱" -> "${i.seniorName}님이 '도와주세요'를 누르셨어요."
    i.openedBy == "안부전화 에이전트" -> "${if (i.warning?.via == "말벗 봄이 대화") "봄이와 대화하다" else "AI 안부전화에서"} 위험 신호를 들었어요. " + when (i.type) {
        "MISSING" -> "길을 잃으셨을 수 있어요. 지금 전화해 계신 곳을 확인해 주세요."
        "COGNITIVE" -> "기억·판단 변화가 보여요. 오늘 연락드려 주세요."
        "ISOLATION" -> "마음이 힘드신 것 같아요. 오늘 꼭 연락드려 주세요."
        else -> "${i.seniorName}님께 119를 먼저 안내했어요."
    }
    i.openedBy == "AI 안부전화" -> "${i.seniorName}님이 안부전화를 계속 받지 않으세요."
    else -> "${i.openedBy ?: "가족"}님이 사고 대응을 시작했어요 · ${i.typeLabel}"
}

/** 같은 사고는 한 번만 알린다. 서버를 다시 켜면 번호가 다시 시작하므로 열린 시각까지 같이 본다. */
fun notifyIncidentOnce(context: Context, i: Incident) {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val key = "incident_${i.seniorId}"
    val mark = "${i.incidentId}@${i.openedAt}"
    if (prefs.getString(key, null) == mark) return
    if (!com.meonjeobom.app.data.Session.notify) return // 설정에서 알림을 끔

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) return // 권한이 없으면 앱 안 화면으로만 보인다. 나중에 권한을 주면 그때 알린다.

    val manager = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "사고 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "부모님이 '도와주세요'를 누르시거나 안부전화를 계속 받지 않으실 때"
            },
        )
    }
    val open = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val text = reason(i)
    val n = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_notify_error)
        .setContentTitle(if (i.type == "ACUTE") "긴급: ${i.typeLabel}" else i.typeLabel)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    runCatching { NotificationManagerCompat.from(context).notify(i.seniorId.toInt(), n) }
    prefs.edit().putString(key, mark).apply()
}
