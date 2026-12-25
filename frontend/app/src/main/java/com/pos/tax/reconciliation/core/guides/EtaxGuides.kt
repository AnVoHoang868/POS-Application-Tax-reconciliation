package com.pos.tax.reconciliation.core.guides

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.pos.tax.reconciliation.BuildConfig
import org.json.JSONObject
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

/** One how-to article about filing a form on eTax Mobile. [forms] are the form codes it serves (e.g. "01/CNKD"). */
data class EtaxGuide(val id: String, val forms: List<String>, val title: String, val url: String)

/** Parses and validates the `etax_guides` Remote Config value. Pure, so it can be unit tested. */
object EtaxGuideParser {
    /** Only these hosts may be opened: the link comes from a remote config, so it is never trusted blindly. */
    private val ALLOWED_HOSTS = listOf("thuvienphapluat.vn")

    fun isAllowed(url: String): Boolean = runCatching {
        val uri = URI(url)
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && ALLOWED_HOSTS.any { host == it || host.endsWith(".$it") }
    }.getOrDefault(false)

    /** Returns the valid guides in the JSON; malformed JSON or entries are skipped, never thrown. */
    fun parse(json: String): List<EtaxGuide> = runCatching {
        val arr = JSONObject(json).getJSONArray("guides")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title").trim()
            val url = o.optString("url").trim()
            if (title.isEmpty() || !isAllowed(url)) return@mapNotNull null
            val forms = o.optJSONArray("forms")?.let { f -> (0 until f.length()).map { f.optString(it) } } ?: emptyList()
            EtaxGuide(o.optString("id", url), forms, title, url)
        }
    }.getOrDefault(emptyList())

    /** Guides serving [formCode] come first; the rest keep their order. */
    fun sortedFor(guides: List<EtaxGuide>, formCode: String): List<EtaxGuide> =
        guides.sortedByDescending { formCode in it.forms }
}

/**
 * Supplies the eTax Mobile how-to links. They live in Firebase Remote Config (key `etax_guides`) so they can be
 * changed without a release. Remote Config persists the last fetched value on the device, so a second cache is not
 * needed; the in-app default below is used until the first fetch succeeds.
 */
@Singleton
class EtaxGuideProvider @Inject constructor() {

    /** Call once at app start. Fetches in the background; every failure is ignored and the cached value stays. */
    fun start() {
        runCatching {
            val config = FirebaseRemoteConfig.getInstance()
            config.setConfigSettingsAsync(
                FirebaseRemoteConfigSettings.Builder()
                    .setMinimumFetchIntervalInSeconds(if (BuildConfig.DEBUG) 0 else 3_600)
                    .build()
            )
            config.setDefaultsAsync(mapOf(KEY to DEFAULT_JSON))
            config.fetchAndActivate()
        }
    }

    /** Valid guides, those for [formCode] first. Falls back to the built-in default when remote data has none. */
    fun guidesFor(formCode: String): List<EtaxGuide> {
        val remote = runCatching { FirebaseRemoteConfig.getInstance().getString(KEY) }.getOrDefault("")
        val guides = EtaxGuideParser.parse(remote).ifEmpty { EtaxGuideParser.parse(DEFAULT_JSON) }
        return EtaxGuideParser.sortedFor(guides, formCode)
    }

    private companion object {
        const val KEY = "etax_guides"
        const val DEFAULT_JSON = """{"version":1,"guides":[
            {"id":"quarterly","forms":["01/CNKD"],"title":"Hướng dẫn kê khai thuế quý trên eTax Mobile","url":"https://thuvienphapluat.vn/ma-so-thue/bai-viet/huong-dan-ho-kinh-doanh-nhom-2-ke-khai-thue-quy-42026-tren-etax-mobile-240989.html"},
            {"id":"annual_notice","forms":["01/TKN-CNKD"],"title":"Hướng dẫn kê khai doanh thu năm trên eTax Mobile","url":"https://thuvienphapluat.vn/ma-so-thue/bai-viet/huong-dan-ke-khai-doanh-thu-nam-2026-cho-ho-kinh-doanh-duoi-1-ty-ten-etax-mobile-240784.html"}
        ]}"""
    }
}
