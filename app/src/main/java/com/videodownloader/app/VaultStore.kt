package com.videodownloader.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class VaultItem(
    val id: String,
    val name: String,
    val fileName: String,
    val isAudio: Boolean,
    val sizeBytes: Long,
    val addedAt: Long
)

/**
 * The Vault: a PIN-gated private area. Files are moved into app-private
 * storage (invisible to galleries and other apps) and only listed/played
 * after the PIN is entered. PIN is stored as a salted SHA-256 hash — never
 * in plain text.
 */
object VaultStore {
    private const val PREFS = "vault_prefs"
    private const val KEY_HASH = "pin_hash"
    private const val KEY_SALT = "pin_salt"

    fun vaultDir(context: Context): File =
        File(context.filesDir, "vault").apply { mkdirs() }

    private fun indexFile(context: Context): File = File(vaultDir(context), "index.json")

    fun hasPin(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .contains(KEY_HASH)

    fun setPin(context: Context, pin: String) {
        val salt = UUID.randomUUID().toString()
        val hash = hash(salt, pin)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, hash)
            .apply()
    }

    fun checkPin(context: Context, pin: String): Boolean {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val salt = sp.getString(KEY_SALT, "") ?: return false
        val expected = sp.getString(KEY_HASH, "") ?: return false
        return hash(salt, pin) == expected
    }

    private fun hash(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun items(context: Context): List<VaultItem> {
        val f = indexFile(context)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                VaultItem(
                    id = o.getString("id"),
                    name = o.optString("name"),
                    fileName = o.optString("fileName"),
                    isAudio = o.optBoolean("isAudio"),
                    sizeBytes = o.optLong("sizeBytes"),
                    addedAt = o.optLong("addedAt")
                )
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    private fun saveItems(context: Context, items: List<VaultItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id); put("name", item.name)
                put("fileName", item.fileName); put("isAudio", item.isAudio)
                put("sizeBytes", item.sizeBytes); put("addedAt", item.addedAt)
            })
        }
        indexFile(context).writeText(arr.toString())
    }

    /** Copies a downloaded file (content URI or local path) into the vault. */
    fun moveIn(context: Context, item: LibraryItem): VaultItem? {
        return try {
            val id = UUID.randomUUID().toString()
            val ext = item.name.substringAfterLast('.', "dat")
            val stored = File(vaultDir(context), "$id.$ext")
            val uri = Uri.parse(item.uriString)
            val input = if (uri.scheme == "content") {
                context.contentResolver.openInputStream(uri)
            } else {
                File(uri.path ?: item.uriString).inputStream()
            } ?: return null
            input.use { inp -> stored.outputStream().use { inp.copyTo(it) } }
            val vaultItem = VaultItem(
                id = id,
                name = item.name,
                fileName = stored.name,
                isAudio = item.isAudio,
                sizeBytes = stored.length(),
                addedAt = System.currentTimeMillis()
            )
            saveItems(context, items(context) + vaultItem)
            AppLog.log("vault", "moved in ${item.name}")
            vaultItem
        } catch (t: Throwable) {
            AppLog.log("vault", "moveIn failed: ${t.message}")
            null
        }
    }

    fun fileOf(context: Context, item: VaultItem): File =
        File(vaultDir(context), item.fileName)

    fun remove(context: Context, item: VaultItem) {
        fileOf(context, item).delete()
        saveItems(context, items(context).filter { it.id != item.id })
    }
}
