package com.alphamessenger.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A group ban as the core keeps it; bans are permanent until lifted. */
data class BanEntry(
    val npub: String,
    val name: String,
    val avatarPath: String = "",
    val reason: String = "",
)

/** A pending join request (G-7): someone asked to join via an invite
 *  link and awaits manual Accept/Reject by an owner/admin. [token] is the
 *  invite token the core needs to actually add the member on accept. */
data class PendingJoin(
    val npub: String,
    val token: String,
    val name: String = "",
    val avatarPath: String = "",
    val requestedAt: Long = System.currentTimeMillis(),
)

/** G-9: one audit-log entry (recent actions). */
data class AuditEntry(
    val actorPubkey: String,
    val actorName: String,
    val action: String,       // ban|unban|mute|unmute|role_*|join|leave|perms|metadata
    val targetPubkey: String,
    val targetName: String,
    val ts: String,           // RFC3339
)

/** Device-local group moderation state: pending join requests. Bans live in the core. */
class GroupModeration(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("alpha_group_mod", Context.MODE_PRIVATE)

    // --- Pending join requests (G-7) ---

    fun pendingJoins(chatId: String): List<PendingJoin> {
        val raw = prefs.getString(joinKey(chatId), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PendingJoin(
                    o.optString("npub"), o.optString("token"),
                    o.optString("name"), o.optString("avatar"), o.optLong("at", 0L),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addPendingJoin(chatId: String, npub: String, token: String, name: String = "", avatarPath: String = "") {
        if (npub.isBlank()) return
        // De-dup by npub; keep the freshest token.
        val list = pendingJoins(chatId).filter { it.npub != npub } +
            PendingJoin(npub, token, name, avatarPath)
        saveJoins(chatId, list)
    }

    fun removePendingJoin(chatId: String, npub: String) {
        saveJoins(chatId, pendingJoins(chatId).filter { it.npub != npub })
    }

    private fun saveJoins(chatId: String, list: List<PendingJoin>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("npub", it.npub).put("token", it.token)
                    .put("name", it.name).put("avatar", it.avatarPath).put("at", it.requestedAt),
            )
        }
        prefs.edit().putString(joinKey(chatId), arr.toString()).apply()
    }

    private fun joinKey(chatId: String) = "joins:$chatId"
}
