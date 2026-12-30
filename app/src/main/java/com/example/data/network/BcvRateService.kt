package com.example.data.network

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class BcvRates(
    val usdToVes: Double,
    val eurToVes: Double,
    val lastUpdatedLabel: String,
    val isLive: Boolean,
    val isManualOverride: Boolean = false,
)

/**
 * Lightweight local cache for the last successfully fetched official rate so the app
 * never reverts to an outdated hardcoded number on cold start or temporary outages.
 */
class BcvRateCache(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(rates: BcvRates, savedAtMillis: Long = System.currentTimeMillis()) {
        if (!rates.usdToVes.isFinite() || rates.usdToVes <= 0.0) return
        val safeEur = if (rates.eurToVes.isFinite() && rates.eurToVes > 0.0) {
            rates.eurToVes
        } else {
            rates.usdToVes * EUR_FALLBACK_RATIO
        }
        prefs.edit()
            .putString(KEY_USD, rates.usdToVes.toString())
            .putString(KEY_EUR, safeEur.toString())
            .putString(KEY_LABEL, rates.lastUpdatedLabel)
            .putLong(KEY_SAVED_AT, savedAtMillis)
            .apply()
    }

    fun load(): CachedBcvRate? {
        val usd = prefs.getString(KEY_USD, null)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            ?: return null
        val eur = prefs.getString(KEY_EUR, null)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            ?: (usd * EUR_FALLBACK_RATIO)
        val rawDate = prefs.getString(KEY_LABEL, null).orEmpty().ifBlank { "Ref." }
        val savedAt = prefs.getLong(KEY_SAVED_AT, 0L)
        return CachedBcvRate(
            rates = BcvRates(
                usdToVes = usd,
                eurToVes = eur,
                lastUpdatedLabel = rawDate,
                isLive = false,
                isManualOverride = false,
            ),
            savedAtMillis = savedAt,
        )
    }

    data class CachedBcvRate(
        val rates: BcvRates,
        val savedAtMillis: Long,
    )

    private companion object {
        const val PREFS_NAME = "idve_bcv_cache"
        const val KEY_USD = "usd_to_ves"
        const val KEY_EUR = "eur_to_ves"
        const val KEY_LABEL = "last_updated_label"
        const val KEY_SAVED_AT = "saved_at_millis"
        const val EUR_FALLBACK_RATIO = 1.07
    }
}

open class BcvRateService(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    open suspend fun fetchLiveRates(): Result<BcvRates> = withContext(Dispatchers.IO) {
        val attempts: List<Pair<String, () -> BcvRates?>> = listOf(
            "dolarapi" to ::fetchFromDolarApi,
            "dolarvzla" to ::fetchFromDolarVzla,
            "dolarbeta" to ::fetchFromDolarBeta,
        )

        var lastError: Throwable? = null
        for ((sourceName, fetcher) in attempts) {
            try {
                val parsed = fetcher()
                if (parsed != null && parsed.usdToVes.isFinite() && parsed.usdToVes > 0.0) {
                    return@withContext Result.success(parsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Rate fetch failed from $sourceName: ${e.javaClass.simpleName}")
            }
        }
        Result.failure(lastError ?: IOException("No BCV rate source available"))
    }

    private fun fetchFromDolarApi(): BcvRates? {
        val usdBody = executeGet(URL_DOLARAPI_USD)
        val eurBody = try {
            executeGet(URL_DOLARAPI_EUR)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "EUR fetch failed from dolarapi: ${e.javaClass.simpleName}")
            null
        }
        return parseDolarApi(usdBody, eurBody)
    }

    private fun fetchFromDolarVzla(): BcvRates? {
        val body = executeGet(URL_DOLARVZLA)
        return parseDolarVzla(body)
    }

    private fun fetchFromDolarBeta(): BcvRates? {
        val body = executeGet(URL_DOLARBETA)
        return parseDolarBeta(body)
    }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "iDve-Android")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body?.string()
            if (body.isNullOrBlank()) {
                throw IOException("Empty response body")
            }
            return body
        }
    }

    companion object {
        private const val TAG = "BcvRateService"
        private const val EUR_FALLBACK_RATIO = 1.07

        const val URL_DOLARAPI_USD = "https://ve.dolarapi.com/v1/dolares/oficial"
        const val URL_DOLARAPI_EUR = "https://ve.dolarapi.com/v1/euros/oficial"
        const val URL_DOLARVZLA = "https://rates.dolarvzla.com/bcv/current.json"
        const val URL_DOLARBETA = "https://dolarbeta.com/api/rates.json"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        internal fun parseDolarApi(usdJson: String, eurJson: String?): BcvRates? {
            val usdObj = JSONObject(usdJson)
            val usdRate = usdObj.optPositiveDouble("promedio")
                ?: usdObj.optPositiveDouble("venta")
                ?: usdObj.optPositiveDouble("compra")
                ?: return null
            val eurRate = eurJson?.let {
                runCatching {
                    val eurObj = JSONObject(it)
                    eurObj.optPositiveDouble("promedio")
                        ?: eurObj.optPositiveDouble("venta")
                        ?: eurObj.optPositiveDouble("compra")
                }.getOrNull()
            } ?: (usdRate * EUR_FALLBACK_RATIO)
            val dateLabel = usdObj.optCleanDate("fechaActualizacion")
            return BcvRates(
                usdToVes = usdRate,
                eurToVes = eurRate,
                lastUpdatedLabel = dateLabel,
                isLive = true,
            )
        }

        internal fun parseDolarVzla(json: String): BcvRates? {
            val root = JSONObject(json)
            val current = root.optJSONObject("current") ?: return null
            val usdRate = current.optPositiveDouble("usd") ?: return null
            val eurRate = current.optPositiveDouble("eur") ?: (usdRate * EUR_FALLBACK_RATIO)
            val dateLabel = current.optCleanDate("date")
            return BcvRates(
                usdToVes = usdRate,
                eurToVes = eurRate,
                lastUpdatedLabel = dateLabel,
                isLive = true,
            )
        }

        internal fun parseDolarBeta(json: String): BcvRates? {
            val root = JSONObject(json)
            val usdBcv = root.optJSONObject("usd")?.optJSONObject("bcv") ?: return null
            val usdRate = usdBcv.optPositiveDouble("price")
                ?: usdBcv.optPositiveDouble("sell")
                ?: return null
            val eurBcv = root.optJSONObject("eur")?.optJSONObject("bcv")
            val eurRate = eurBcv?.optPositiveDouble("price")
                ?: eurBcv?.optPositiveDouble("sell")
                ?: (usdRate * EUR_FALLBACK_RATIO)
            val dateLabel = usdBcv.optCleanDate("fecha_valor")
                .takeIf { it != "Hoy" }
                ?: root.optCleanDate("updated_at")
            return BcvRates(
                usdToVes = usdRate,
                eurToVes = eurRate,
                lastUpdatedLabel = dateLabel,
                isLive = true,
            )
        }

        private fun JSONObject.optPositiveDouble(key: String): Double? {
            if (!has(key) || isNull(key)) return null
            val value = optDouble(key, Double.NaN)
            return value.takeIf { it.isFinite() && it > 0.0 }
        }

        private fun JSONObject.optCleanDate(key: String): String {
            if (!has(key) || isNull(key)) return "Hoy"
            val raw = optString(key, "").trim()
            return if (raw.length >= 10) raw.take(10) else raw.ifBlank { "Hoy" }
        }
    }
}
