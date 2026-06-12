package com.example.listik

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

private val Application.dataStore by preferencesDataStore(name = "shopping_data")

data class ShoppingItem(
    val id: Long,
    val title: String
)

data class ShoppingUiState(
    val items: List<ShoppingItem> = emptyList(),
    val draft: String = "",
    val isDarkTheme: Boolean = false
)

class ShoppingViewModel(application: Application) : AndroidViewModel(application) {

    private val dataStore = application.dataStore
    private val itemsKey = stringPreferencesKey("items")
    private val themeKey = booleanPreferencesKey("dark_theme")
    private val nextIdKey = longPreferencesKey("next_id")

    private val draft = MutableStateFlow("")

    private val savedData = dataStore.data.catch { error ->
        if (error is IOException) {
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    val uiState = combine(savedData, draft) { preferences: Preferences, currentDraft: String ->
        ShoppingUiState(
            items = readItems(preferences[itemsKey]),
            draft = currentDraft,
            isDarkTheme = preferences[themeKey] ?: false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ShoppingUiState()
    )

    fun changeDraft(value: String) {
        draft.value = value
    }

    fun addItem() {
        val text = draft.value.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            dataStore.edit { preferences ->
                val currentItems = readItems(preferences[itemsKey]).toMutableList()
                val nextId = preferences[nextIdKey] ?: 1L

                currentItems.add(ShoppingItem(id = nextId, title = text))

                preferences[itemsKey] = saveItems(currentItems)
                preferences[nextIdKey] = nextId + 1L
            }

            draft.update { "" }
        }
    }

    fun deleteItem(id: Long) {
        viewModelScope.launch {
            dataStore.edit { preferences ->
                val updatedItems = readItems(preferences[itemsKey])
                    .filterNot { it.id == id }

                preferences[itemsKey] = saveItems(updatedItems)
            }
        }
    }

    fun changeTheme(isDark: Boolean) {
        viewModelScope.launch {
            dataStore.edit { preferences ->
                preferences[themeKey] = isDark
            }
        }
    }

    private fun readItems(rawValue: String?): List<ShoppingItem> {
        if (rawValue.isNullOrBlank()) return emptyList()

        return rawValue
            .split("\n")
            .mapNotNull { line ->
                val parts = line.split("|", limit = 2)
                if (parts.size != 2) return@mapNotNull null

                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                val title = Uri.decode(parts[1])
                ShoppingItem(id = id, title = title)
            }
    }

    private fun saveItems(items: List<ShoppingItem>): String {
        return items.joinToString(separator = "\n") { item ->
            "${item.id}|${Uri.encode(item.title)}"
        }
    }
}
