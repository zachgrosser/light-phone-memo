package com.zachgrosser.memo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class MemoSettings(private val dataStore: DataStore<Preferences>) {

    val quality: Flow<Quality> = dataStore.data.map { Quality.fromName(it[QUALITY]) }

    suspend fun quality(): Quality = quality.first()

    suspend fun setQuality(quality: Quality) {
        dataStore.edit { it[QUALITY] = quality.name }
    }

    private companion object {
        val QUALITY = stringPreferencesKey("quality")
    }
}
