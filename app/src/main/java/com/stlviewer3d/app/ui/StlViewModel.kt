package com.stlviewer3d.app.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stlviewer3d.app.model.DemoModel
import com.stlviewer3d.app.model.MeasurementState
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.Point3D
import com.stlviewer3d.app.model.PrintMaterial
import com.stlviewer3d.app.model.RenderMode
import com.stlviewer3d.app.model.SectionAxis
import com.stlviewer3d.app.model.SectionPlaneState
import com.stlviewer3d.app.model.StlMesh
import com.stlviewer3d.app.parser.StlParseException
import com.stlviewer3d.app.parser.StlParser
import com.stlviewer3d.app.renderer.ViewPreset
import com.stlviewer3d.app.util.ModelLibraryManager
import com.stlviewer3d.app.util.RecentModelEntry
import com.stlviewer3d.app.util.ScannedModelFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

data class ViewerUiState(
    val mesh: StlMesh? = null,
    val meshVersion: Long = 0L,
    val isLoading: Boolean = false,
    val loadingProgressPercent: Int = 0,
    val errorMessage: String? = null,
    val renderMode: RenderMode = RenderMode.SHADED,
    val colorPreset: ModelColorPreset = ModelColorPreset.STUDIO_CYAN,
    val showGridAndAxes: Boolean = true,
    val isOrthographic: Boolean = false,
    val isTurntable: Boolean = false,
    val sectionPlane: SectionPlaneState = SectionPlaneState(),
    val measurement: MeasurementState = MeasurementState(),
    val selectedViewPreset: ViewPreset = ViewPreset.ISO,
    val recentModels: List<RecentModelEntry> = emptyList(),
    val scannedFiles: List<ScannedModelFile> = emptyList(),
    val isScanningFiles: Boolean = false,
    val connectedFolderCount: Int = 0,
    val printMaterial: PrintMaterial = PrintMaterial.PLA,
    val infillPercent: Int = 20,
    val spoolPriceEurPerKg: Float = 20f
)

class StlViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var initialized = false
    private var lastContainerBytes: ByteArray? = null
    private var lastContainerName: String = ""

    fun initializeDefaultIfNeeded(context: Context, initialUri: Uri?) {
        val appCtx = context.applicationContext
        _uiState.update {
            it.copy(
                recentModels = ModelLibraryManager.loadRecents(appCtx),
                connectedFolderCount = ModelLibraryManager.getConnectedFolderCount(appCtx)
            )
        }
        if (initialUri != null) {
            initialized = true
            loadFromUri(appCtx, initialUri)
        } else if (!initialized) {
            initialized = true
            loadDemo(appCtx, DemoModel.MECHANICAL_PART)
        }
    }

    fun refreshScannedFiles(context: Context) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningFiles = true,
                    connectedFolderCount = ModelLibraryManager.getConnectedFolderCount(appCtx)
                )
            }
            val files = withContext(Dispatchers.IO) {
                ModelLibraryManager.scanDeviceModels(appCtx)
            }
            _uiState.update {
                it.copy(scannedFiles = files, isScanningFiles = false)
            }
        }
    }

    fun onFolderConnected(context: Context, treeUri: Uri) {
        val appCtx = context.applicationContext
        ModelLibraryManager.addConnectedFolderUri(appCtx, treeUri)
        refreshScannedFiles(appCtx)
    }

    fun loadDemo(context: Context, demo: DemoModel) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingProgressPercent = 5, errorMessage = null) }
            try {
                val parsed = withContext(Dispatchers.IO) {
                    appContext.assets.open(demo.assetFileName).use { input ->
                        StlParser.parse(
                            inputStream = input,
                            fileName = demo.displayTitle,
                            onProgress = { pct ->
                                _uiState.update { s -> s.copy(loadingProgressPercent = pct) }
                            }
                        )
                    }
                }
                lastContainerBytes = null
                _uiState.update { prev ->
                    prev.copy(
                        mesh = parsed,
                        meshVersion = prev.meshVersion + 1L,
                        isLoading = false,
                        loadingProgressPercent = 100,
                        errorMessage = null,
                        sectionPlane = SectionPlaneState(),
                        measurement = MeasurementState(enabled = prev.measurement.enabled),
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

    fun loadRecentEntry(context: Context, entry: RecentModelEntry) {
        val appCtx = context.applicationContext
        val cachedFile = entry.cachedFilePath?.let { File(it) }
        if (cachedFile != null && cachedFile.exists()) {
            loadJob?.cancel()
            loadJob = viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, loadingProgressPercent = 5, errorMessage = null) }
                try {
                    val bytes = withContext(Dispatchers.IO) { cachedFile.readBytes() }
                    val parsed = withContext(Dispatchers.Default) {
                        StlParser.parse(bytes, entry.name) { pct ->
                            _uiState.update { s -> s.copy(loadingProgressPercent = pct) }
                        }
                    }
                    _uiState.update { prev ->
                        prev.copy(
                            mesh = parsed,
                            meshVersion = prev.meshVersion + 1L,
                            isLoading = false,
                            loadingProgressPercent = 100,
                            sectionPlane = SectionPlaneState(),
                            measurement = MeasurementState(enabled = prev.measurement.enabled),
                            selectedViewPreset = ViewPreset.ISO
                        )
                    }
                } catch (e: Exception) {
                    entry.uriString?.let { loadFromUri(appCtx, Uri.parse(it)) } ?: _uiState.update {
                        it.copy(isLoading = false, errorMessage = "Ce fichier récent n'est plus disponible.")
                    }
                }
            }
        } else if (entry.uriString != null) {
            loadFromUri(appCtx, Uri.parse(entry.uriString))
        }
    }

    fun loadZipSiblingEntry(entryPath: String) {
        val zipBytes = lastContainerBytes ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingProgressPercent = 15, errorMessage = null) }
            try {
                val parsed = withContext(Dispatchers.Default) {
                    StlParser.parse(
                        bytes = zipBytes,
                        fileName = lastContainerName,
                        preferredZipEntry = entryPath,
                        onProgress = { pct ->
                            _uiState.update { s -> s.copy(loadingProgressPercent = pct) }
                        }
                    )
                }
                _uiState.update { prev ->
                    prev.copy(
                        mesh = parsed,
                        meshVersion = prev.meshVersion + 1L,
                        isLoading = false,
                        loadingProgressPercent = 100,
                        sectionPlane = SectionPlaneState(),
                        measurement = MeasurementState(enabled = prev.measurement.enabled),
                        selectedViewPreset = ViewPreset.ISO
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = e.message ?: "Impossible d'ouvrir cette pièce de l'archive.")
                }
            }
        }
    }

    fun loadFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingProgressPercent = 2, errorMessage = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    val (fileName, sizeHint) = resolveFileMeta(appContext, uri)
                    val cacheable = sizeHint in 1..(25L * 1024L * 1024L) || sizeHint <= 0L
                    var rawBytesForCache: ByteArray? = null

                    val parsedMesh = if (cacheable && (sizeHint <= 0L || sizeHint <= 25L * 1024L * 1024L)) {
                        val stream = appContext.contentResolver.openInputStream(uri)
                            ?: throw StlParseException("Impossible d'ouvrir le fichier sélectionné.")
                        val allBytes = stream.use { it.readBytes() }
                        if (allBytes.size <= 25 * 1024 * 1024) {
                            rawBytesForCache = allBytes
                        }
                        if (allBytes.size >= 4 &&
                            allBytes[0] == 0x50.toByte() &&
                            allBytes[1] == 0x4B.toByte()
                        ) {
                            lastContainerBytes = allBytes
                            lastContainerName = fileName
                        } else {
                            lastContainerBytes = null
                        }
                        StlParser.parse(
                            inputStream = ByteArrayInputStream(allBytes),
                            fileName = fileName,
                            totalBytesHint = allBytes.size.toLong(),
                            onProgress = { pct ->
                                _uiState.update { s -> s.copy(loadingProgressPercent = pct) }
                            }
                        )
                    } else {
                        lastContainerBytes = null
                        val stream = appContext.contentResolver.openInputStream(uri)
                            ?: throw StlParseException("Impossible d'ouvrir le fichier sélectionné.")
                        stream.use { input ->
                            StlParser.parse(
                                inputStream = input,
                                fileName = fileName,
                                totalBytesHint = sizeHint,
                                onProgress = { pct ->
                                    _uiState.update { s -> s.copy(loadingProgressPercent = pct) }
                                }
                            )
                        }
                    }

                    val updatedRecents = ModelLibraryManager.recordRecentModel(
                        context = appContext,
                        mesh = parsedMesh,
                        sourceUri = uri,
                        rawBytesForCache = rawBytesForCache,
                        colorPreset = _uiState.value.colorPreset
                    )
                    Pair(parsedMesh, updatedRecents)
                }

                _uiState.update { prev ->
                    prev.copy(
                        mesh = result.first,
                        meshVersion = prev.meshVersion + 1L,
                        recentModels = result.second,
                        isLoading = false,
                        loadingProgressPercent = 100,
                        errorMessage = null,
                        sectionPlane = SectionPlaneState(),
                        measurement = MeasurementState(enabled = prev.measurement.enabled),
                        selectedViewPreset = ViewPreset.ISO
                    )
                }
            } catch (e: StlParseException) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
            } catch (e: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Mémoire insuffisante pour charger ce modèle très volumineux."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Erreur de lecture : ${e.localizedMessage ?: "fichier invalide"}"
                    )
                }
            }
        }
    }

    fun setRenderMode(mode: RenderMode) {
        _uiState.update { it.copy(renderMode = mode) }
    }

    fun cycleRenderMode() {
        _uiState.update { state ->
            val modes = RenderMode.entries
            val next = modes[(state.renderMode.ordinal + 1) % modes.size]
            state.copy(renderMode = next)
        }
    }

    fun setColorPreset(preset: ModelColorPreset) {
        _uiState.update { it.copy(colorPreset = preset) }
    }

    fun toggleGridAndAxes() {
        _uiState.update { it.copy(showGridAndAxes = !it.showGridAndAxes) }
    }

    fun toggleOrthographic() {
        _uiState.update { it.copy(isOrthographic = !it.isOrthographic) }
    }

    fun toggleTurntable() {
        _uiState.update { it.copy(isTurntable = !it.isTurntable) }
    }

    fun setSectionAxis(axis: SectionAxis) {
        _uiState.update { prev ->
            prev.copy(
                sectionPlane = prev.sectionPlane.copy(
                    axis = axis,
                    fraction = if (prev.sectionPlane.axis == SectionAxis.NONE) 0.5f else prev.sectionPlane.fraction
                )
            )
        }
    }

    fun setSectionFraction(fraction: Float) {
        _uiState.update { prev ->
            prev.copy(sectionPlane = prev.sectionPlane.copy(fraction = fraction.coerceIn(0f, 1f)))
        }
    }

    fun toggleSectionInverted() {
        _uiState.update { prev ->
            prev.copy(sectionPlane = prev.sectionPlane.copy(inverted = !prev.sectionPlane.inverted))
        }
    }

    fun toggleMeasurementTool() {
        _uiState.update { prev ->
            val nextEnabled = !prev.measurement.enabled
            prev.copy(
                measurement = if (nextEnabled) {
                    MeasurementState(enabled = true)
                } else {
                    MeasurementState(enabled = false)
                }
            )
        }
    }

    fun clearMeasurementPoints() {
        _uiState.update { prev ->
            prev.copy(measurement = prev.measurement.copy(pointA = null, pointB = null))
        }
    }

    fun onSurfacePointTapped(hit: Point3D?) {
        if (hit == null) return
        _uiState.update { prev ->
            val m = prev.measurement
            if (!m.enabled) return@update prev
            val nextMeasurement = when {
                m.pointA == null -> m.copy(pointA = hit, pointB = null)
                m.pointB == null -> m.copy(pointB = hit)
                else -> m.copy(pointA = hit, pointB = null)
            }
            prev.copy(measurement = nextMeasurement)
        }
    }

    fun setPrintMaterial(material: PrintMaterial) {
        _uiState.update { it.copy(printMaterial = material) }
    }

    fun setInfillPercent(infill: Int) {
        _uiState.update { it.copy(infillPercent = infill.coerceIn(5, 100)) }
    }

    fun setSpoolPrice(price: Float) {
        _uiState.update { it.copy(spoolPriceEurPerKg = price.coerceIn(5f, 150f)) }
    }

    fun markPresetSelected(preset: ViewPreset) {
        _uiState.update { it.copy(selectedViewPreset = preset) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun resolveFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var resolvedName: String? = null
        var resolvedSize = -1L
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) resolvedName = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            resolvedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        val finalName = resolvedName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Modèle.stl"
        return Pair(finalName, resolvedSize)
    }
}
