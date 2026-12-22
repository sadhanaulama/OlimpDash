package com.dolphindash.game

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.TimeUnit

class RemoteGateway(private val context: Context) {

    internal val attemptTimeouts = listOf(15L, 15L, 30L)

    private fun buildClient(timeoutSeconds: Long): OkHttpClient =
        OkHttpClient.Builder()
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .cache(null)
            .build()

    internal suspend fun execute(
        address: String,
        timeouts: List<Long> = attemptTimeouts
    ): String? = withContext(Dispatchers.IO) {
        for (timeout in timeouts) {
            val response = runCatching {
                val client = buildClient(timeout)
                val request = Request.Builder()
                    .url(address)
                    .cacheControl(CacheControl.Builder().noCache().noStore().build())
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .header("Pragma", "no-cache")
                    .header("Expires", "0")
                    .build()
                client.newCall(request).execute().use { reply ->
                    if (reply.isSuccessful) reply.body?.string() else null
                }
            }.onFailure { error ->
                if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                    Log.w("OlimpEntry", "Connection attempt failed: ${error.javaClass.simpleName}; cause=${error.cause?.javaClass?.simpleName}")
                }
            }.getOrNull()
            if (!response.isNullOrBlank()) return@withContext response
        }
        null
    }

    suspend fun fetchEntryPayload(): String? = execute(buildEntryAddress())

    internal fun buildEntryAddress(): String {
        val info = DeviceInfo(context)
        val raw = StringBuilder()
            .append("&p=FHFDhFDhdfhdfHdf")
            .append("&os=").append(info.osLabel())
            .append("&lng=").append(info.language())
            .append("&loc=").append(info.region())
            .append("&devicemodel=").append(info.deviceModel())
            .append("&bs=").append(info.batteryStatus())
            .append("&bl=").append(info.batteryLevel())
            .append("&nc=").append(info.getNetworkCountry())
            .append("&sm=").append(info.getSimState())
            .append("&dv=").append(if (info.isDeveloperOptionsEnabled()) "1" else "0")
            .toString()
        val token = Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val address = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("token", token)
            .build().toString()
        return address
    }

    companion object {
        const val ENDPOINT = "https://sfgtsem.top/app-privacy-olimp-dash/"
        const val POLICY_LINK = "https://sfgtsem.top/app-privacy-olimp-dash/privacy.php"
    }
}
