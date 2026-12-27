package com.anand.cueprompter.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anand.cueprompter.data.AspectPreset
import com.anand.cueprompter.data.PrompterSettings
import com.anand.cueprompter.data.ScriptItem
import com.anand.cueprompter.data.ScriptRepository
import com.anand.cueprompter.data.ScrollMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ScriptRepository(application.applicationContext)

    private val _scripts = MutableStateFlow<List<ScriptItem>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _settings = MutableStateFlow(PrompterSettings())

    val searchQuery: StateFlow<String> = _searchQuery
    val settings: StateFlow<PrompterSettings> = _settings

    val filteredScripts: StateFlow<List<ScriptItem>> = combine(_scripts, _searchQuery) { list, query ->
        if (query.isBlank()) list
        else list.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.body.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            _scripts.value = repository.loadScripts()
            _settings.value = repository.loadSettings()
        }
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun getScriptById(id: String?): ScriptItem? {
        if (id == null) return null
        return _scripts.value.find { it.id == id }
    }

    fun saveScript(id: String?, title: String, body: String, onSaved: (ScriptItem) -> Unit = {}) {
        val cleanTitle = title.trim().ifEmpty { "Untitled Script" }
        val cleanBody = body.trim()
        val now = System.currentTimeMillis()
        val updatedItem = if (id != null) {
            ScriptItem(id = id, title = cleanTitle, body = cleanBody, updatedAt = now)
        } else {
            ScriptItem(title = cleanTitle, body = cleanBody, updatedAt = now)
        }
        val nextList = _scripts.value
            .filterNot { it.id == updatedItem.id }
            .let { listOf(updatedItem) + it }
        _scripts.value = nextList
        viewModelScope.launch {
            repository.saveScripts(nextList)
            onSaved(updatedItem)
        }
    }

    fun deleteScript(id: String) {
        val nextList = _scripts.value.filterNot { it.id == id }
        _scripts.value = nextList
        viewModelScope.launch {
            repository.saveScripts(nextList)
        }
    }

    fun updateSettings(transform: (PrompterSettings) -> PrompterSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        viewModelScope.launch {
            repository.saveSettings(next)
        }
    }

    fun toggleScrollMode() {
        updateSettings {
            it.copy(
                scrollMode = if (it.scrollMode == ScrollMode.VOICE_FOLLOW) {
                    ScrollMode.AUTO_SPEED
                } else {
                    ScrollMode.VOICE_FOLLOW
                }
            )
        }
    }

    fun cycleAspectPreset() {
        updateSettings {
            val values = AspectPreset.entries
            val nextIdx = (values.indexOf(it.aspectPreset) + 1) % values.size
            it.copy(aspectPreset = values[nextIdx])
        }
    }
}
