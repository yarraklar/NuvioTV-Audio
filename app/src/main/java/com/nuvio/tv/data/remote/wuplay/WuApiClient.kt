package com.nuvio.tv.data.remote.wuplay

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.nuvio.tv.LocaleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class WuApiClient @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("addonPermissive") private val okHttpClient: OkHttpClient
) {
    companion object {
        const val BASE_URL = "https://api.wuplay.app"
        const val PACKAGE_NAME = "app.wuplay.androidtv"
        const val SIGNING_CERT = "ae406f7d398ae1ae418238f83d07554e6aa6cf5855b66edb9c4c85995d435e7f"
        const val PLATFORM = "androidtv"
        const val APP_VERSION = "0.9.3-beta"
    }

    private var deviceToken: String? = null
    private val memoryCache = ConcurrentHashMap<String, Any>()

    private suspend fun ensureToken(): String = withContext(Dispatchers.IO) {
        val existing = deviceToken
        if (!existing.isNullOrBlank()) return@withContext existing

        val prefs = context.getSharedPreferences("wuplay_prefs", Context.MODE_PRIVATE)
        val savedToken = prefs.getString("device_token", null)
        if (!savedToken.isNullOrBlank()) {
            deviceToken = savedToken
            return@withContext savedToken
        }

        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        val body = JSONObject().apply {
            put("platform", PLATFORM)
            put("appVersion", APP_VERSION)
            put("androidId", androidId)
            put("deviceModel", Build.MODEL ?: "")
            put("deviceManufacturer", Build.MANUFACTURER ?: "")
            put("deviceBrand", Build.BRAND ?: "")
            put("androidVersion", Build.VERSION.RELEASE ?: "")
            put("sdkVersion", Build.VERSION.SDK_INT)
            put("securityPatch", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH ?: "" else "")
            if (Build.VERSION.SDK_INT >= 31) {
                put("socManufacturer", "")
                put("socModel", "")
            }
        }

        val request = Request.Builder()
            .url("$BASE_URL/devices/register")
            .header("User-Agent", "WuPlay/$APP_VERSION")
            .header("Accept", "application/json")
            .header("X-Wuplay-Package-Name", PACKAGE_NAME)
            .header("X-Wuplay-Signing-Cert", SIGNING_CERT)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Device register failed: HTTP ${response.code}")
            }
            val resText = response.body?.string().orEmpty()
            val token = JSONObject(resText).optString("token", "")
            if (token.isNotBlank()) {
                deviceToken = token
                prefs.edit().putString("device_token", token).apply()
            }
            token
        }
    }

    private suspend fun executeRequest(
        path: String,
        token: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url("$BASE_URL$path")
            .header("User-Agent", "WuPlay/$APP_VERSION")
            .header("Accept", "application/json")
            .header("X-Wuplay-Package-Name", PACKAGE_NAME)
            .header("X-Wuplay-Signing-Cert", SIGNING_CERT)

        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        okHttpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 401) {
                    deviceToken = null
                    context.getSharedPreferences("wuplay_prefs", Context.MODE_PRIVATE).edit().remove("device_token").apply()
                }
                throw IllegalStateException("WuPlay HTTP ${response.code} for $path")
            }
            val text = response.body?.string().orEmpty()
            JSONObject(text)
        }
    }

    suspend fun getHubItems(ref: String): List<WuHubItem> = withContext(Dispatchers.IO) {
        val cacheKey = "hubitems:$ref"
        @Suppress("UNCHECKED_CAST")
        (memoryCache[cacheKey] as? List<WuHubItem>)?.let { return@withContext it }

        val token = ensureToken()
        val root = executeRequest("/screens/hub/${enc(ref)}", token)
        val catalogs = root.optJSONArray("catalogs") ?: JSONArray()
        val items = mutableListOf<WuHubItem>()
        for (i in 0 until catalogs.length()) {
            val catalog = catalogs.getJSONObject(i)
            if (catalog.optString("source") != "hub") continue
            val sourceMeta = catalog.optJSONObject("sourceMeta") ?: continue
            val array = sourceMeta.optJSONArray("items") ?: continue
            for (g in 0 until array.length()) {
                val o = array.getJSONObject(g)
                items.add(
                    WuHubItem(
                        name = o.optString("name", ""),
                        slug = o.optString("slug", ""),
                        logoPath = o.optString("logoPath", "")
                    )
                )
            }
            break
        }
        memoryCache[cacheKey] = items
        items
    }

    suspend fun getHubItemScreen(hubRef: String, slug: String): WuScreenData = withContext(Dispatchers.IO) {
        val cacheKey = "hubitem:$hubRef:$slug"
        (memoryCache[cacheKey] as? WuScreenData)?.let { return@withContext it }

        val token = ensureToken()
        val root = executeRequest("/screens/hub-item/${enc(hubRef)}/${enc(slug)}", token)
        val screenObj = root.optJSONObject("screen")
        val screenName = screenObj?.optString("name", "") ?: ""
        val systemKey = screenObj?.optString("systemKey", "") ?: ""
        val viewType = screenObj?.optString("viewType", "") ?: ""

        val rows = mutableListOf<WuRow>()
        root.optJSONObject("layout")?.optJSONArray("rows")?.let { rowsArray ->
            for (i in 0 until rowsArray.length()) {
                val o = rowsArray.getJSONObject(i)
                rows.add(
                    WuRow(
                        catalogId = o.optInt("catalogId", -1),
                        position = o.optInt("position", i)
                    )
                )
            }
        }

        val catalogs = mutableListOf<WuCatalog>()
        root.optJSONArray("catalogs")?.let { catalogsArray ->
            for (i in 0 until catalogsArray.length()) {
                val o = catalogsArray.getJSONObject(i)
                catalogs.add(
                    WuCatalog(
                        id = o.optInt("id", -1),
                        source = o.optString("source", ""),
                        sourceId = o.optString("sourceId", ""),
                        mediaType = o.optString("mediaType", "mixed"),
                        name = o.optString("name", ""),
                        sort = o.optString("sort", "default")
                    )
                )
            }
        }

        val screenData = WuScreenData(
            name = screenName,
            systemKey = systemKey,
            viewType = viewType,
            rows = rows,
            catalogs = catalogs
        )
        memoryCache[cacheKey] = screenData
        screenData
    }

    suspend fun getCatalogItems(
        catalog: WuCatalog,
        mediaOverride: String?
    ): List<WuItem> = withContext(Dispatchers.IO) {
        val token = ensureToken()
        val mediaType = mediaOverride ?: catalog.mediaType
        val params = mutableListOf<String>()
        if (!mediaType.isNullOrBlank() && mediaType != "mixed" && mediaType != "all") {
            params.add("media_type=${enc(mediaType)}")
        }
        if (catalog.sort.isNotBlank() && catalog.sort != "default") {
            params.add("sort=${enc(catalog.sort)}")
        }
        val lang = resolveLanguageTag()
        if (lang.isNotBlank()) {
            params.add("language=${enc(lang)}")
        }

        val urlBuilder = StringBuilder("/api/catalog-results/${enc(catalog.source)}/${catalog.sourceId}/items")
        if (params.isNotEmpty()) {
            urlBuilder.append("?").append(params.joinToString("&"))
        }

        val cacheKey = "catalogitems:$urlBuilder"
        @Suppress("UNCHECKED_CAST")
        (memoryCache[cacheKey] as? List<WuItem>)?.let { return@withContext it }

        val res = executeRequest(urlBuilder.toString(), token)
        val array = res.optJSONArray("items") ?: JSONArray()
        val items = mutableListOf<WuItem>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val genresList = mutableListOf<String>()
            o.optJSONArray("genres")?.let { gArr ->
                for (g in 0 until gArr.length()) genresList.add(gArr.getString(g))
            }
            var tomatoesVal = ""
            o.optJSONArray("ratings")?.let { rArr ->
                for (r in 0 until rArr.length()) {
                    val rObj = rArr.getJSONObject(r)
                    if (rObj.optString("source") == "tomatoes") {
                        tomatoesVal = text(rObj, "value")
                    }
                }
            }
            items.add(
                WuItem(
                    imdbId = o.optString("imdbId", ""),
                    type = o.optString("type", ""),
                    name = o.optString("name", ""),
                    poster = text(o, "poster"),
                    background = text(o, "background"),
                    logo = text(o, "logo"),
                    description = text(o, "description"),
                    releaseInfo = text(o, "releaseInfo"),
                    imdbRating = text(o, "imdbRating"),
                    tomatoes = tomatoesVal,
                    runtime = text(o, "runtime"),
                    certification = text(o, "certification"),
                    genres = genresList
                )
            )
        }
        memoryCache[cacheKey] = items
        items
    }

    private fun text(o: JSONObject, key: String): String {
        if (o.isNull(key)) return ""
        return o.optString(key, "")
    }

    private fun enc(value: String?): String {
        return try {
            URLEncoder.encode(value.orEmpty(), "UTF-8")
        } catch (_: Exception) {
            value.orEmpty()
        }
    }

    private fun resolveLanguageTag(): String {
        val explicit = LocaleCache.localeTag.takeIf { it.isNotBlank() && it != LocaleCache.UNSET }
        val tag = explicit ?: Locale.getDefault().toLanguageTag()
        return if (tag == "und") "en" else tag
    }
}
