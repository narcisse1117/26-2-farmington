package com.meonjeobom.app.data

import com.meonjeobom.app.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

data class ParentStatus(val seniorId: Long, val name: String, val status: String, val updatedAt: String)

/** AI 안부전화 한 건 (서버 CheckAgent.CallView). 요약·기록은 통화가 끝나고 몇 초 뒤에 채워진다. */
data class CallRecord(
    val callId: String,
    val startedAt: String,
    val status: String,
    val statusLabel: String,
    val durationSec: Int?,
    /** 기상·컨디션·식사·약·난방·내일 계획. 서버에 Claude 키가 없으면 빈 목록 */
    val items: List<CallItem>?,
    val summary: String?,
    val followUps: List<String>?,
    val sentiment: String?,
    val emergency: Boolean,
    val emergencyWords: List<String>?,
    val transcript: List<CallLine>?,
    val done: Boolean,
)

data class CallLine(val who: String, val text: String)

data class CallItem(val label: String, val value: String)

interface MeonjeobomService {
    @POST("api/senior/{seniorId}/sos")
    suspend fun sos(@Path("seniorId") seniorId: Long): Map<String, Any>

    @GET("api/guardian/parents/{seniorId}/status")
    suspend fun parentStatus(@Path("seniorId") seniorId: Long): ParentStatus

    @GET("api/guardian/parents/{seniorId}/calls")
    suspend fun calls(@Path("seniorId") seniorId: Long): List<CallRecord>

    /** 시연용: 서버가 부모님께 AI 안부전화를 건다 (앱은 전화를 걸지 않는다) */
    @POST("api/guardian/parents/{seniorId}/calls")
    suspend fun callNow(@Path("seniorId") seniorId: Long): CallRecord
}

object Api {
    val service: MeonjeobomService by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MeonjeobomService::class.java)
    }
}
