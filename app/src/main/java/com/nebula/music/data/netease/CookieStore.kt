package com.nebula.music.data.netease

import android.content.Context
import androidx.core.content.edit

/**
 * Persists NetEase cookies (MUSIC_U, __csrf, ...) plus a stable pseudo device identity.
 */
class CookieStore(context: Context) {
    private val prefs = context.getSharedPreferences("ncm_cookies", Context.MODE_PRIVATE)
    private val cookies = LinkedHashMap<String, String>()

    init {
        prefs.all.forEach { (k, v) -> if (k.startsWith("c_") && v is String) cookies[k.removePrefix("c_")] = v }
        if (prefs.getString("device_id", null) == null) {
            prefs.edit {
                putString("device_id", NeteaseCrypto.randomHex(32).uppercase())
                putString("nmtid", "00O" + NeteaseCrypto.randomHex(28))
                putString("nuid", NeteaseCrypto.randomHex(32))
            }
        }
    }

    val deviceId: String get() = prefs.getString("device_id", "")!!
    private val nmtid: String get() = prefs.getString("nmtid", "")!!
    private val nuid: String get() = prefs.getString("nuid", "")!!

    @Synchronized
    fun put(name: String, value: String) {
        if (value.isEmpty() || value == "deleted") {
            cookies.remove(name); prefs.edit { remove("c_$name") }
        } else {
            cookies[name] = value; prefs.edit { putString("c_$name", value) }
        }
    }

    @Synchronized
    fun get(name: String): String? = cookies[name]

    val csrf: String get() = get("__csrf") ?: ""
    val isLoggedIn: Boolean get() = !get("MUSIC_U").isNullOrEmpty()

    @Synchronized
    fun clearLogin() {
        cookies.clear()
        prefs.edit { prefs.all.keys.filter { it.startsWith("c_") }.forEach { remove(it) } }
    }

    /** Cookie header for web (weapi) requests. */
    @Synchronized
    fun header(os: String = "pc", appver: String = "3.0.18.203152"): String {
        val base = linkedMapOf(
            "os" to os,
            "appver" to appver,
            "__remember_me" to "true",
            "NMTID" to nmtid,
            "_ntes_nuid" to nuid,
            "deviceId" to deviceId,
            "channel" to "netease",
        )
        base.putAll(cookies)
        return base.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
}
