package com.meonjeobom.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.meonjeobom.app.BuildConfig
import com.meonjeobom.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.PUT

/*
 * 푸시(FCM). 서버가 사고 진행에 맞춰 보낸다 (docs/api.md "푸시 알림").
 * google-services.json 없이 빌드한 앱에는 Firebase가 없으니 아무것도 하지 않는다 (2초 폴링 알림은 그대로).
 * 로그인 토큰을 아직 안 쓰는 시연이라 기기 토큰을 자녀 번호(또는 부모님 번호)와 함께 등록한다.
 */

private interface DeviceApi {
    @PUT("api/auth/device")
    suspend fun register(@Body body: Map<String, @JvmSuppressWildcards Any>): Map<String, @JvmSuppressWildcards Any>
}

object Push {
    const val CHANNEL = "incident"
    private const val TAG = "Push"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val api: DeviceApi by lazy {
        Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL).addConverterFactory(GsonConverterFactory.create()).build()
            .create(DeviceApi::class.java)
    }

    private fun ready(context: Context) = FirebaseApp.getApps(context).isNotEmpty()

    /** 서버가 보내는 알림이 이 채널로 온다 (중요도 높음) */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "사고 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "부모님이 '도와주세요'를 누르시거나, AI 안부전화에서 위험 신호를 들었을 때"
            },
        )
    }

    /** 앱을 켤 때·가입을 마칠 때·자녀를 바꿀 때 부른다. 가입 전이면 건너뛴다 */
    fun register(context: Context) {
        ensureChannel(context)
        if (!ready(context)) return
        val role = Session.role() ?: return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token -> send(token, role) }
        }.onFailure { Log.w(TAG, "FCM 토큰을 받지 못함: ${it.javaClass.simpleName}") }
    }

    internal fun send(token: String, role: String) {
        val body: Map<String, Any> = if (role == "parent") mapOf("token" to token, "seniorId" to Session.seniorId)
        else mapOf("token" to token, "guardianId" to Session.guardianId.value)
        scope.launch {
            runCatching { api.register(body) }.onFailure { Log.w(TAG, "기기 등록 실패: ${it.javaClass.simpleName}") }
        }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val role = Session.role() ?: return
        Push.send(token, role)
    }

    /** 앱을 켜 둔 동안 온 알림은 시스템이 띄우지 않으니 직접 띄운다 (꺼 두면 시스템이 채널 incident 로 띄움) */
    override fun onMessageReceived(message: RemoteMessage) {
        val n = message.notification ?: return
        if (!Session.notify) return
        Push.ensureChannel(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = n.body ?: ""
        val built = NotificationCompat.Builder(this, Push.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(n.title ?: "함께이음")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // 같은 사고 알림도 덮어쓰지 않고 쌓는다 (서버도 tag 를 주지 않음). 번호는 알림마다 새로
        runCatching { NotificationManagerCompat.from(this).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), built) }
    }
}
