package com.dolphindash.game

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal sealed interface EntryRoute {
    data object Offline : EntryRoute
    data object Native : EntryRoute
    data class Portal(val key: String?, val address: String) : EntryRoute

    companion object {
        fun saved(key: String?, address: String?): Portal? =
            if (address.isNullOrBlank()) null else Portal(key, address)

        fun parse(payload: String?): EntryRoute {
            if (payload.isNullOrBlank()) return Offline
            val body = payload.trimStart()
            if (body.startsWith('{') || body.startsWith('[')) {
                val reader = JSONTokener(body)
                try {
                    while (reader.nextClean() != '\u0000') {
                        reader.back()
                        findAddress(reader.nextValue())?.let { return Portal(null, it) }
                    }
                } catch (_: JSONException) {
                    return Native
                }
                return Native
            }
            val fields = payload.split('#', limit = 2)
            if (fields.size != 2 || fields.any { it.isBlank() }) return Native
            return Portal(fields[0], fields[1])
        }

        private fun findAddress(node: Any?): String? {
            when (node) {
                is JSONObject -> {
                    val address = (node.opt("rdstr") as? String)?.trim()
                    if (address?.toHttpUrlOrNull() != null) return address
                    for (field in node.keys()) {
                        findAddress(node.opt(field))?.let { return it }
                    }
                }
                is JSONArray -> for (index in 0 until node.length()) {
                    findAddress(node.opt(index))?.let { return it }
                }
            }
            return null
        }
    }
}
