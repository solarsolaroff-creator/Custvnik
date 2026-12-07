package com.custvnik.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("custvnik")

class Store(private val context: Context) {
    private val tokenKey = stringPreferencesKey("token")
    private val cookieKey = stringPreferencesKey("cookie")
    private val hostKey = stringPreferencesKey("host")
    private val studentIdKey = stringPreferencesKey("student_id")
    private val profileNameKey = stringPreferencesKey("profile_name")
    private val iconKey = stringPreferencesKey("icon")
    private val styleKey = stringPreferencesKey("style")

    val token: Flow<String> = context.dataStore.data.map { it[tokenKey] ?: "" }
    val cookie: Flow<String> = context.dataStore.data.map { it[cookieKey] ?: "" }
    val host: Flow<String> = context.dataStore.data.map { it[hostKey] ?: "https://ms-edu.tatar.ru" }
    val studentId: Flow<String> = context.dataStore.data.map { it[studentIdKey] ?: "" }
    val profileName: Flow<String> = context.dataStore.data.map { it[profileNameKey] ?: "" }
    val icon: Flow<String> = context.dataStore.data.map { it[iconKey] ?: "default" }
    val style: Flow<String> = context.dataStore.data.map { it[styleKey] ?: "standard" }

    suspend fun saveAuth(token: String, cookie: String, host: String) {
        context.dataStore.edit { it[tokenKey] = token; it[cookieKey] = cookie; it[hostKey] = host }
    }
    suspend fun saveStudent(id: String, name: String) {
        context.dataStore.edit { it[studentIdKey] = id; it[profileNameKey] = name }
    }
    suspend fun saveName(name: String) {
        context.dataStore.edit { it[profileNameKey] = name }
    }
    suspend fun saveIcon(icon: String) { context.dataStore.edit { it[iconKey] = icon } }
    suspend fun saveStyle(style: String) { context.dataStore.edit { it[styleKey] = style } }
    suspend fun clear() { context.dataStore.edit { it.clear() } }
}
