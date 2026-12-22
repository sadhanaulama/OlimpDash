package com.dolphindash.game

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.entryStore by preferencesDataStore(name = "olimp_entry")

internal class EntryPreferences(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.entryStore)

    private val tokenKey = stringPreferencesKey("access_token")
    private val addressKey = stringPreferencesKey("resource_address")

    suspend fun resolve(fetch: suspend () -> String?): EntryRoute {
        val cached = store.data.first()
        EntryRoute.saved(cached[tokenKey], cached[addressKey])?.let { return it }

        val destination = EntryRoute.parse(fetch())
        if (destination is EntryRoute.Portal) {
            store.edit { values ->
                val token = destination.key
                if (token == null) values.remove(tokenKey) else values[tokenKey] = token
                values[addressKey] = destination.address
            }
        }
        return destination
    }
}
