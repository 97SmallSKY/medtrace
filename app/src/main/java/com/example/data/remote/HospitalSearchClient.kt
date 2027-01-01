package com.example.data.remote

import com.example.data.config.AppConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

data class HospitalPlaceResult(
  val name: String,
  val address: String,
  val city: String,
  val lat: Double?,
  val lon: Double?,
  val source: String,
)

class HospitalSearchClient(private val client: OkHttpClient = MedTraceHttpClient.apiClient) {
  suspend fun search(
    config: AppConfig?,
    query: String,
    city: String = "",
    lat: Double? = null,
    lon: Double? = null,
  ): List<HospitalPlaceResult> = withContext(Dispatchers.IO) {
    val server = config?.run {
      listOf(syncBaseUrl to syncBearerToken, imageBaseUrl to imageBearerToken, logUploadUrl to logBearerToken)
        .firstOrNull { it.first.isNotBlank() }
    }
    val request = Request.Builder().header("User-Agent", "MedTrace-Android/1.4")
    val url = if (server != null) {
      val base = server.first.toHttpUrlOrNull() ?: throw IOException("医院搜索地址无效")
      val token = server.second.trim()
      if (token.isNotEmpty()) request.header("Authorization", "Bearer $token")
      base.newBuilder().scheme("https").port(if (base.port == 80) 443 else base.port)
        .encodedPath("/medtrace/places/search").query(null).fragment(null)
        .addQueryParameter("q", query).addQueryParameter("city", city)
        .apply {
          if (lat != null && lon != null) {
            addQueryParameter("lat", lat.toString())
            addQueryParameter("lon", lon.toString())
          }
        }.build()
    } else {
      val keywords = if ("医院" in query) query else "$query 医院"
      "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
        .addQueryParameter("format", "jsonv2").addQueryParameter("accept-language", "zh-CN")
        .addQueryParameter("limit", "6").addQueryParameter("countrycodes", "cn")
        .addQueryParameter("q", "$city $keywords".trim()).build()
    }
    client.newCall(request.url(url).build()).execute().use { response ->
      if (!response.isSuccessful) throw IOException("医院搜索暂不可用")
      val json = JSONTokener(response.body?.string().orEmpty()).nextValue()
      val rows = when (json) {
        is JSONArray -> json
        is JSONObject -> json.optJSONArray("results") ?: json.optJSONArray("places")
          ?: json.optJSONArray("items") ?: json.getJSONArray("data")
        else -> throw JSONException("无法读取医院列表")
      }
      buildList {
        for (i in 0 until rows.length()) {
          val row = rows.getJSONObject(i)
          val display = row.optString("display_name")
          val name = row.optString("name").ifBlank { display.substringBefore(',') }.trim()
          if (name.isBlank()) continue
          add(HospitalPlaceResult(
            name, row.optString("address").ifBlank { display.substringAfter(',', "").trim() },
            row.optString("city", city), row.optDouble("lat").takeIf { it.isFinite() },
            row.optDouble("lon").takeIf { it.isFinite() },
            row.optString("source", if (server == null) "OpenStreetMap" else "AWS"),
          ))
        }
      }
    }
  }
}
