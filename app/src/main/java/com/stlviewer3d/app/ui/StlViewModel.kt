package com.stlviewer3d.app.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stlviewer3d.app.model.DemoModel
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.RenderMode
import com.stlviewer3d.app.model.StlMesh
import com.stlviewer3d.app.parser.StlParseException
import com.stlviewer3d.app.parser.StlParser
import com.stlviewer3d.app.renderer.ViewPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ViewerUiState(
    val mesh: StlMesh? = null,
    val meshVersion: Long = 0L,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val renderMode: RenderMode = RenderMode.SHADED,
    val colorPreset: ModelColorPreset = ModelColorPreset.STUDIO_CYAN,
    val showGridAndAxes: Boolean = true,
    val selectedViewPreset: ViewPreset = ViewPreset.ISO
)

class StlViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var initialized = false

    fun initializeDefaultIfNeeded(context: Context, initialUri: Uri?) {
        if (initialUri != null) {
            initialized = true
            loadFromUri(context, initialUri)
        } else if (!initialized) {
            initialized = true
            loadDemo(context, DemoModel.MECHANICAL_PART)
        }
    }

    fun loadDemo(context: Context, demo: DemoModel) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val parsed = withContext(Dispatchers.IO) {
                    appContext.assets.open(demo.assetFileName).use { input ->
                        StlParser.parse(input, demo.displayTitle)
                    }
                }
                _uiState.update { prev ->
                    prev.copy(
                        mesh = parsed,
                        meshVersion = prev.meshVersion + 1L,
                        isLoading = false,
                        errorMessage = null,
                        selectedViewPreset = ViewPreset.ISO
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Impossible de charger le modèle de démonstration."
                    )
                }
            }
        }
    }

    fun loadFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val fileName = resolveFileName(appContext, uri)
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: throw StlParseException("Impossible d'ouvrir le fichier sélectionné.")
                    stream.use { input ->
                        StlParser.parse(input, fileName)
                    }
                }
                _uiState.update { prev ->
                    prev.copy(
                        mesh = parsed,
                        meshVersion = prev.meshVersion + 1L,
                        isLoading = false,
                        errorMessage = null,
                        selectedViewPreset = ViewPreset.ISO
                    )
                }
            } catch (e: StlParseException) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = e.message)
                }
            } catch (e: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Mémoire insuffisante pour charger ce fichier STL très volumineux."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Erreur lors de la lecture du fichier STL : ${e.localizedMessage ?: "fichier invalide"}"
                    )
                }
            }
        }
    }

    fun cycleRenderMode() {
        _uiState.update { state ->
            val modes = RenderMode.entries
            val next = modes[(state.renderMode.ordinal + 1) % modes.size]
            state.copy(renderMode = next)
        }
    }

    fun setRenderMode(mode: RenderMode) {
        _uiState.update { it.copy(renderMode = mode) }
    }

    fun setColorPreset(preset: ModelColorPreset) {
        _uiState.update { it.copy(colorPreset = preset) }
    }

    fun toggleGridAndAxes() {
        _uiState.update { it.copy(showGridAndAxes = !it.showGridAndAxes) }
    }

    fun markPresetSelected(preset: ViewPreset) {
        _uiState.update { it.copy(selectedViewPreset = preset) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val colIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (colIdx >= 0) {
                            val name = cursor.getString(colIdx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            } catch (_: Exception) {
                // Repli sur le chemin de l'URI
            }
        }
        val segment = uri.lastPathSegment ?: return "Modèle.stl"
        return segment.substringAfterLast('/')
    }
}
