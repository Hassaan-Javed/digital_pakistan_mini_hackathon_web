package com.hxh.besafe.data.remote

import com.hxh.besafe.BuildConfig
import com.hxh.besafe.data.local.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ApiResponse(
    val code: Int,
    val body: String,
    val isSuccess: Boolean,
    val urlUsed: String = "",
)

class ApiClient(
    private val authRepository: AuthRepository,
    private val settingsStore: SettingsStore,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun currentBaseUrl(): String {
        val saved = runCatching { settingsStore.settings.first().apiBaseUrl }.getOrNull().orEmpty()
        return saved.ifBlank { BuildConfig.API_BASE_URL }.trimEnd('/')
    }

    suspend fun postJson(path: String, jsonBody: JSONObject? = null): ApiResponse =
        withContext(Dispatchers.IO) {
            val baseUrl = currentBaseUrl()
            val token = authRepository.getIdToken(false)
                ?: return@withContext ApiResponse(401, """{"error":"no_token"}""", false, baseUrl)
            val first = execute(baseUrl, path, jsonBody, token)
            if (first.code == 401) {
                val refreshed = authRepository.getIdToken(true) ?: return@withContext first
                return@withContext execute(baseUrl, path, jsonBody, refreshed)
            }
            first
        }

    private fun execute(baseUrl: String, path: String, jsonBody: JSONObject?, token: String): ApiResponse {
        val url = "$baseUrl/${path.trimStart('/')}"
        val body = (jsonBody?.toString() ?: "{}").toRequestBody(jsonType)
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                ApiResponse(
                    code = resp.code,
                    body = resp.body?.string().orEmpty(),
                    isSuccess = resp.isSuccessful,
                    urlUsed = url,
                )
            }
        }.getOrElse {
            ApiResponse(0, it.message ?: "network_error", false, url)
        }
    }
}
