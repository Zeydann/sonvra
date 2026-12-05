package app.sonvra.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.data.source.ConnectionTest
import app.sonvra.core.data.source.SourceDraft
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SourceEditorState(
    val id: String? = null,
    val type: SourceType = SourceType.SUBSONIC,
    val displayName: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val hasStoredPassword: Boolean = false,
    val allowSelfSigned: Boolean = false,
    val allowCleartext: Boolean = false,
    val saving: Boolean = false,
    val testing: Boolean = false,
    val error: SourceError? = null,
    val test: ConnectionTest? = null,
    val pinFingerprint: String? = null,
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    private val registry: SourceRegistry,
    settings: SettingsRepository,
) : ViewModel() {

    val sources: StateFlow<List<SourceConfig>> = registry.configs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val ytMusicEnabled: StateFlow<Boolean> = settings.settings
        .map { it.ytMusicEnabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false,
        )

    private val _editor = MutableStateFlow<SourceEditorState?>(null)
    val editor: StateFlow<SourceEditorState?> = _editor.asStateFlow()

    private val _busyId = MutableStateFlow<String?>(null)
    val busyId: StateFlow<String?> = _busyId.asStateFlow()

    private val _testResults = MutableStateFlow<Map<String, ConnectionTest>>(emptyMap())
    val testResults: StateFlow<Map<String, ConnectionTest>> = _testResults.asStateFlow()

    fun openNew(type: SourceType = SourceType.SUBSONIC) {
        _editor.value = SourceEditorState(type = type)
    }

    fun open(config: SourceConfig) {
        _editor.value = SourceEditorState(
            id = config.id,
            type = config.type,
            displayName = config.displayName,
            serverUrl = config.serverUrl,
            username = config.username,
            hasStoredPassword = true,
            allowSelfSigned = config.allowSelfSigned,
            allowCleartext = config.allowCleartext,
        )
    }

    fun closeEditor() {
        _editor.value = null
    }

    fun update(transform: (SourceEditorState) -> SourceEditorState) {
        _editor.value = _editor.value?.let(transform)
    }

    fun save() {
        val editor = _editor.value ?: return
        val draft = SourceDraft(
            id = editor.id,
            type = editor.type,
            displayName = editor.displayName,
            serverUrl = editor.serverUrl,
            username = editor.username,
            password = editor.password.takeIf { it.isNotEmpty() },
            allowSelfSigned = editor.allowSelfSigned,
            allowCleartext = editor.allowCleartext,
        )
        _editor.value = editor.copy(saving = true, error = null)
        viewModelScope.launch {
            when (val result = registry.save(draft)) {
                is SourceResult.Success -> {
                    _editor.value = null
                }
                is SourceResult.Failed -> {
                    _editor.value = _editor.value?.copy(saving = false, error = result.error)
                }
                is SourceResult.Missing -> {
                    _editor.value = _editor.value?.copy(saving = false)
                }
            }
        }
    }

    /** Saving first keeps test and connect on exactly the stored configuration. */
    fun testEditor() {
        val editor = _editor.value ?: return
        val draft = SourceDraft(
            id = editor.id,
            type = editor.type,
            displayName = editor.displayName,
            serverUrl = editor.serverUrl,
            username = editor.username,
            password = editor.password.takeIf { it.isNotEmpty() },
            allowSelfSigned = editor.allowSelfSigned,
            allowCleartext = editor.allowCleartext,
        )
        _editor.value = editor.copy(saving = true, testing = true, error = null, test = null)
        viewModelScope.launch {
            when (val saved = registry.save(draft)) {
                is SourceResult.Success -> {
                    _editor.value = _editor.value?.copy(
                        id = saved.value.id,
                        hasStoredPassword = editor.hasStoredPassword || editor.password.isNotEmpty(),
                        password = "",
                    )
                    val result = registry.test(saved.value.id)
                    _editor.value = _editor.value?.copy(
                        saving = false,
                        testing = false,
                        test = result,
                        pinFingerprint = (result as? ConnectionTest.NeedsPin)?.fingerprint,
                    )
                }
                is SourceResult.Failed -> {
                    _editor.value = _editor.value?.copy(
                        saving = false,
                        testing = false,
                        error = saved.error,
                    )
                }
                is SourceResult.Missing -> {
                    _editor.value = _editor.value?.copy(saving = false, testing = false)
                }
            }
        }
    }

    fun test(id: String) {
        _busyId.value = id
        viewModelScope.launch {
            val result = registry.test(id)
            _testResults.value = _testResults.value + (id to result)
            _busyId.value = null
        }
    }

    fun confirmPin(id: String, fingerprint: String) {
        _busyId.value = id
        viewModelScope.launch {
            registry.confirmPin(id, fingerprint)
            val result = registry.test(id)
            _testResults.value = _testResults.value + (id to result)
            _busyId.value = null
        }
    }

    fun confirmEditorPin() {
        val editor = _editor.value ?: return
        val id = editor.id ?: return
        val fingerprint = editor.pinFingerprint ?: return
        _editor.value = editor.copy(testing = true)
        viewModelScope.launch {
            registry.confirmPin(id, fingerprint)
            val result = registry.test(id)
            _editor.value = _editor.value?.copy(
                testing = false,
                test = result,
                pinFingerprint = (result as? ConnectionTest.NeedsPin)?.fingerprint,
            )
        }
    }

    fun dismissTest(id: String) {
        _testResults.value = _testResults.value - id
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { registry.setEnabled(id, enabled) }
    }

    fun move(id: String, up: Boolean) {
        val current = sources.value
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = if (up) index - 1 else index + 1
        if (target !in current.indices) return
        val reordered = current.toMutableList().apply {
            val item = removeAt(index)
            add(target, item)
        }
        viewModelScope.launch { registry.reorder(reordered.map { it.id }) }
    }

    fun delete(id: String) {
        viewModelScope.launch { registry.delete(id) }
    }
}
