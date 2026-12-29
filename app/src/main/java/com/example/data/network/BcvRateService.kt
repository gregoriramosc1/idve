package com.example.data.network

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class DolarApiRate(
    val fuente: String? = null,
    val nombre: String? = null,
    val compra: Double? = null,
    val venta: Double? = null,
    val promedio: Double? = null,
    val fechaActualizacion: String? = null,
)

interface BcvApi {
    @GET("v1/dolares/oficial")
    suspend fun getOfficialUsd(): DolarApiRate

    @GET("v1/euros/oficial")
    suspend fun getOfficialEur(): DolarApiRate
}

data class BcvRates(
    val usdToVes: Double,
    val eurToVes: Double,
    val lastUpdatedLabel: String,
    val isLive: Boolean,
    val isManualOverride: Boolean = false,
)

class BcvRateService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: BcvApi = Retrofit.Builder()
        .baseUrl("https://ve.dolarapi.com/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(BcvApi::class.java)

    suspend fun fetchLiveRates(): Result<BcvRates> = withContext(Dispatchers.IO) {
        try {
            val usd = api.getOfficialUsd()
            val eur = try { api.getOfficialEur() } catch (_: Exception) { null }
            val usdRate = usd.promedio ?: usd.venta ?: usd.compra
            if (usdRate != null && usdRate > 0.0) {
                val eurRate = eur?.promedio ?: eur?.venta ?: eur?.compra ?: (usdRate * 1.08)
                val label = usd.fechaActualizacion?.take(10) ?: "Hoy"
                Result.success(
                    BcvRates(
                        usdToVes = usdRate,
                        eurToVes = eurRate,
                        lastUpdatedLabel = label,
                        isLive = true,
                    )
                )
            } else {
                Result.failure(IllegalStateException("Tasa BCV vacía"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
