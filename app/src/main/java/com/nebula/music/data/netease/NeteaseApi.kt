package com.nebula.music.data.netease

import com.nebula.music.data.lyrics.LyricParser
import com.nebula.music.data.model.Album
import com.nebula.music.data.model.Artist
import com.nebula.music.data.model.ChorusRange
import com.nebula.music.data.model.Lyrics
import com.nebula.music.data.model.Playlist
import com.nebula.music.data.model.Song
import com.nebula.music.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

sealed interface QrState {
    data object Waiting : QrState
    data class Scanned(val nickname: String?, val avatar: String?) : QrState
    data object Success : QrState
    data object Expired : QrState
    data class Error(val message: String) : QrState
}

data class SongStream(val url: String, val isTrial: Boolean)

/**
 * Direct client for the (unofficial) NetEase Cloud Music API — no proxy server needed.
 */
class NeteaseApi(private val cookies: CookieStore) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun captureCookies(resp: Response) {
        resp.headers("Set-Cookie").forEach { raw ->
            val pair = raw.substringBefore(';')
            val name = pair.substringBefore('=').trim()
            val value = pair.substringAfter('=', "").trim()
            if (name.isNotEmpty()) cookies.put(name, value)
        }
    }

    private suspend fun weapi(path: String, data: JsonObject = JsonObject(emptyMap()), checkCode: Boolean = true): JsonObject =
        withContext(Dispatchers.IO) {
            val payload = JsonObject(data + ("csrf_token" to JsonPrimitive(cookies.csrf)))
            val form = FormBody.Builder().apply {
                NeteaseCrypto.weapi(payload.toString()).forEach { (k, v) -> add(k, v) }
            }.build()
            val sep = if (path.contains('?')) '&' else '?'
            val req = Request.Builder()
                .url("https://music.163.com/weapi$path${sep}csrf_token=${cookies.csrf}")
                .post(form)
                .header("User-Agent", WEB_UA)
                .header("Referer", "https://music.163.com")
                .header("Origin", "https://music.163.com")
                .header("Cookie", cookies.header())
                .build()
            http.newCall(req).execute().use { resp ->
                captureCookies(resp)
                val body = resp.body?.string().orEmpty()
                val obj = runCatching { json.parseToJsonElement(body).obj() }.getOrNull()
                    ?: throw ApiException(resp.code, "服务器返回异常 (${resp.code})")
                if (checkCode) ensureOk(obj)
                obj
            }
        }

    private suspend fun eapi(path: String, data: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val header = buildJsonObject {
            put("os", "pc"); put("appver", "3.0.18.203152"); put("deviceId", cookies.deviceId)
            put("requestId", "${System.currentTimeMillis()}_${(1000..9999).random()}")
            put("__csrf", cookies.csrf)
            cookies.get("MUSIC_U")?.let { put("MUSIC_U", it) }
        }
        val payload = JsonObject(data + ("header" to header)).toString()
        val form = FormBody.Builder().apply {
            NeteaseCrypto.eapi("/api$path", payload).forEach { (k, v) -> add(k, v) }
        }.build()
        val req = Request.Builder()
            .url("https://interface3.music.163.com/eapi$path")
            .post(form)
            .header("User-Agent", WEB_UA)
            .header("Cookie", cookies.header())
            .build()
        http.newCall(req).execute().use { resp ->
            captureCookies(resp)
            val body = resp.body?.string().orEmpty()
            val obj = runCatching { json.parseToJsonElement(body).obj() }.getOrNull()
                ?: throw ApiException(resp.code, "服务器返回异常 (${resp.code})")
            ensureOk(obj)
            obj
        }
    }

    private fun ensureOk(obj: JsonObject) {
        val code = obj.int("code", 200)
        if (code != 200) {
            val msg = obj.str("message") ?: obj.str("msg") ?: when (code) {
                301 -> "需要登录"
                8821 -> "触发网易云风控，请改用扫码登录"
                else -> "请求失败 ($code)"
            }
            throw ApiException(code, msg)
        }
    }

    private fun data(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject(block)

    // ───────────────────────── Login ─────────────────────────

    suspend fun qrKey(): String = weapi("/login/qrcode/unikey", data { put("type", 3) }).str("unikey")
        ?: throw ApiException(-1, "获取二维码失败")

    fun qrUrl(key: String) = "https://music.163.com/login?codekey=$key"

    suspend fun qrCheck(key: String): QrState {
        val r = weapi("/login/qrcode/client/login", data { put("key", key); put("type", 3) }, checkCode = false)
        return when (r.int("code")) {
            801 -> QrState.Waiting
            802 -> QrState.Scanned(r.str("nickname"), r.str("avatarUrl"))
            803 -> QrState.Success
            800 -> QrState.Expired
            else -> QrState.Error(r.str("message") ?: "登录失败 (${r.int("code")})")
        }
    }

    suspend fun sendCaptcha(phone: String, ctcode: String = "86") {
        weapi("/sms/captcha/sent", data { put("cellphone", phone); put("ctcode", ctcode) })
    }

    suspend fun loginCellphone(phone: String, captcha: String? = null, password: String? = null, countryCode: String = "86") {
        weapi("/login/cellphone", data {
            put("phone", phone)
            put("countrycode", countryCode)
            put("rememberLogin", "true")
            if (captcha != null) put("captcha", captcha)
            if (password != null) put("password", NeteaseCrypto.md5(password))
        })
    }

    suspend fun loginEmail(email: String, password: String) {
        weapi("/login", data {
            put("username", email)
            put("password", NeteaseCrypto.md5(password))
            put("rememberLogin", "true")
        })
    }

    suspend fun account(): UserProfile? {
        val r = weapi("/w/nuser/account/get")
        val p = r.o("profile") ?: return null
        return parseProfile(p)
    }

    suspend fun logout() {
        runCatching { weapi("/logout", checkCode = false) }
        cookies.clearLogin()
    }

    // ───────────────────────── Library ─────────────────────────

    suspend fun userPlaylists(uid: Long): List<Playlist> =
        weapi("/user/playlist", data {
            put("uid", uid); put("limit", 1000); put("offset", 0); put("includeVideo", true)
        }).a("playlist").objects().map(::parsePlaylist)

    suspend fun likedIds(uid: Long): Set<Long> =
        weapi("/song/like/get", data { put("uid", uid) }).a("ids")
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.toLongOrNull() }?.toSet() ?: emptySet()

    suspend fun like(songId: Long, like: Boolean) {
        weapi("/radio/like?alg=itembased&trackId=$songId&like=$like&time=3", data {
            put("alg", "itembased"); put("trackId", songId); put("like", like); put("time", "3")
        })
    }

    suspend fun playlistDetail(id: Long): Pair<Playlist, List<Song>> {
        val r = weapi("/v6/playlist/detail", data { put("id", id); put("n", 100000); put("s", 8) })
        val pl = r.o("playlist") ?: throw ApiException(-1, "歌单不存在")
        val playlist = parsePlaylist(pl)
        val ids = pl.a("trackIds").objects().map { it.long("id") }
        val inline = pl.a("tracks").objects().map(::parseSong)
        val songs = if (ids.isNotEmpty() && inline.size < ids.size) songDetails(ids.take(1000)) else inline
        return playlist to songs
    }

    suspend fun songDetails(ids: List<Long>): List<Song> {
        val result = ArrayList<Song>(ids.size)
        ids.chunked(400).forEach { chunk ->
            val c = buildJsonArray { chunk.forEach { add(buildJsonObject { put("id", it) }) } }
            result += weapi("/v3/song/detail", data { put("c", c.toString()) }).a("songs").objects().map(::parseSong)
        }
        return result
    }

    // ───────────────────────── Discover ─────────────────────────

    suspend fun recommendPlaylists(): List<Playlist> =
        weapi("/personalized/playlist", data { put("limit", 30); put("total", true); put("n", 1000) })
            .a("result").objects().map(::parsePlaylist)

    suspend fun dailySongs(): List<Song> =
        weapi("/v3/discovery/recommend/songs").o("data").a("dailySongs").objects().map(::parseSong)

    suspend fun toplists(): List<Playlist> = weapi("/toplist").a("list").objects().map(::parsePlaylist)

    suspend fun personalFm(): List<Song> = weapi("/v1/radio/get").a("data").objects().map(::parseSong)

    suspend fun search(keyword: String, offset: Int = 0, limit: Int = 30): List<Song> =
        weapi("/cloudsearch/pc", data {
            put("s", keyword); put("type", 1); put("limit", limit); put("offset", offset); put("total", true)
        }).o("result").a("songs").objects().map(::parseSong)

    suspend fun searchPlaylists(keyword: String): List<Playlist> =
        weapi("/cloudsearch/pc", data {
            put("s", keyword); put("type", 1000); put("limit", 20); put("offset", 0); put("total", true)
        }).o("result").a("playlists").objects().map(::parsePlaylist)

    suspend fun hotSearch(): List<String> =
        weapi("/search/hot", data { put("type", 1111) }).o("result").a("hots").objects().mapNotNull { it.str("first") }

    // ───────────────────────── Playback ─────────────────────────

    /** Returns stream URL + trial flag, or null if unavailable (copyright / VIP restrictions). */
    suspend fun songStream(id: Long, level: String): SongStream? {
        val r = weapi("/song/enhance/player/url/v1", data {
            put("ids", "[$id]"); put("level", level); put("encodeType", "flac")
        })
        val item = r.a("data").objects().firstOrNull() ?: return null
        val url = item.str("url") ?: return null
        val isTrial = item.o("freeTrialInfo") != null
        return SongStream(url, isTrial)
    }

    fun songStreamBlocking(id: Long, level: String): SongStream? =
        kotlinx.coroutines.runBlocking { songStream(id, level) }

    /** Returns the stream URL or null if unavailable (copyright / VIP restrictions). */
    suspend fun songUrl(id: Long, level: String): String? = songStream(id, level)?.url

    fun songUrlBlocking(id: Long, level: String): String? = songStreamBlocking(id, level)?.url

    suspend fun lyrics(id: Long): Lyrics {
        val r = runCatching {
            eapi("/song/lyric/v1", data {
                put("id", id); put("cp", false)
                listOf("tv", "lv", "rv", "kv", "yv", "ytv", "yrv").forEach { put(it, 0) }
            })
        }.getOrElse {
            weapi("/song/lyric?lv=-1&kv=-1&tv=-1&rv=-1", data { put("id", id); put("lv", -1); put("kv", -1); put("tv", -1); put("rv", -1) })
        }
        val yrc = r.o("yrc").str("lyric")
        return LyricParser.parse(
            lrc = r.o("lrc").str("lyric"),
            yrc = yrc,
            translation = if (!yrc.isNullOrBlank()) r.o("ytlrc").str("lyric") ?: r.o("tlyric").str("lyric") else r.o("tlyric").str("lyric"),
            romanization = if (!yrc.isNullOrBlank()) r.o("yromalrc").str("lyric") ?: r.o("romalrc").str("lyric") else r.o("romalrc").str("lyric"),
        )
    }

    /** Official NetEase chorus climax intervals (ms) for seekbar markers & chorus overdrive FX. */
    suspend fun songChorus(id: Long): List<ChorusRange> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://music.163.com/api/song/chorus?ids=%5B$id%5D")
            .get()
            .header("User-Agent", WEB_UA)
            .header("Referer", "https://music.163.com")
            .build()
        http.newCall(req).execute().use { resp ->
            val obj = runCatching { json.parseToJsonElement(resp.body?.string().orEmpty()).obj() }.getOrNull()
                ?: return@withContext emptyList()
            val arr = (obj.a("chorus") ?: obj.a("data")).objects()
            arr.mapNotNull { item ->
                val s = item.long("startTime", -1L)
                val e = item.long("endTime", -1L)
                if (s >= 0L && e > s) ChorusRange(s, e) else null
            }.sortedBy { it.startMs }
        }
    }

    // ───────────────────────── Parsing ─────────────────────────

    private fun parseSong(o: JsonObject): Song {
        val artists = (o.a("ar") ?: o.a("artists")).objects().map { Artist(it.long("id"), it.str("name") ?: "") }
        val al = o.o("al") ?: o.o("album")
        val album = Album(al.long("id"), al.str("name") ?: "", al.str("picUrl"))
        val alias = (o.a("alia") ?: o.a("alias"))?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
        return Song(
            id = o.long("id"),
            name = o.str("name") ?: "",
            artists = artists,
            album = album,
            durationMs = if (o.containsKey("dt")) o.long("dt") else o.long("duration"),
            fee = o.int("fee"),
            alias = alias,
        )
    }

    private fun parsePlaylist(o: JsonObject) = Playlist(
        id = o.long("id"),
        name = o.str("name") ?: "",
        coverUrl = o.str("coverImgUrl") ?: o.str("picUrl"),
        trackCount = o.int("trackCount"),
        playCount = o.long("playCount"),
        creatorName = o.o("creator").str("nickname"),
        description = o.str("description") ?: o.str("copywriter") ?: o.str("updateFrequency"),
        creatorId = o.o("creator").long("userId"),
        specialType = o.int("specialType"),
    )

    private fun parseProfile(p: JsonObject) = UserProfile(
        userId = p.long("userId"),
        nickname = p.str("nickname") ?: "",
        avatarUrl = p.str("avatarUrl"),
        backgroundUrl = p.str("backgroundUrl"),
        signature = p.str("signature"),
        vipType = p.int("vipType"),
    )

    @Suppress("unused")
    private fun JsonElement.asArray() = this as? JsonArray

    companion object {
        const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
    }
}
