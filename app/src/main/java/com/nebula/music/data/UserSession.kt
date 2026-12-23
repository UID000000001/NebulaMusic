package com.nebula.music.data

import com.nebula.music.data.model.UserProfile
import com.nebula.music.data.netease.CookieStore
import com.nebula.music.data.netease.NeteaseApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Logged-in user state + liked songs. Guest mode = profile null. */
class UserSession(private val api: NeteaseApi, private val cookies: CookieStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _profile = MutableStateFlow<UserProfile?>(null)
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _liked = MutableStateFlow<Set<Long>>(emptySet())
    val liked: StateFlow<Set<Long>> = _liked.asStateFlow()

    /** Bumped whenever login state changes so screens can reload. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    val isLoggedIn get() = cookies.isLoggedIn

    init { if (cookies.isLoggedIn) refresh() }

    fun refresh() = scope.launch {
        val p = runCatching { api.account() }.getOrNull()
        _profile.value = p
        if (p != null) {
            _liked.value = runCatching { api.likedIds(p.userId) }.getOrDefault(emptySet())
        }
        _version.value++
    }

    fun logout() = scope.launch {
        api.logout()
        _profile.value = null
        _liked.value = emptySet()
        _version.value++
    }

    suspend fun toggleLike(songId: Long): Result<Boolean> {
        val now = songId !in _liked.value
        return runCatching {
            api.like(songId, now)
            _liked.value = if (now) _liked.value + songId else _liked.value - songId
            now
        }
    }
}
