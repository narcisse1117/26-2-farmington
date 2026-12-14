package com.meonjeobom.app.data

import com.meonjeobom.app.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

data class ParentStatus(val seniorId: Long, val name: String, val status: String, val updatedAt: String)

interface MeonjeobomService {
    @POST("api/senior/{seniorId}/sos")
    suspend fun sos(@Path("seniorId") seniorId: Long): Map<String, Any>

    @GET("api/guardian/parents/{seniorId}/status")
    suspend fun parentStatus(@Path("seniorId") seniorId: Long): ParentStatus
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
