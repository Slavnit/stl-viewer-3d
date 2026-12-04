package com.stlviewer3d.app.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.RenderMode
import com.stlviewer3d.app.model.SectionAxis
import com.stlviewer3d.app.renderer.StlSurfaceView
import com.stlviewer3d.app.renderer.ViewPreset
import com.stlviewer3d.app.ui.theme.AccentCyan
import com.stlviewer3d.app.ui.theme.HudBorder
import com.stlviewer3d.app.ui.theme.HudSurface
import com.stlviewer3d.app.ui.theme.HudSurfaceElevated
import com.stlviewer3d.app.ui.theme.StudioBackground
import com.stlviewer3d.app.ui.theme.TextPrimary
import com.stlviewer3d.app.ui.theme.TextSecondary
import com.stlviewer3d.app.util.ScreenshotExporter
import java.util.Locale

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StlViewerScreen(viewModel: StlViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsState()

    var surfaceViewRef by remember { mutableStateOf<StlSurfaceView?>(null) }
    var uploadedMeshVersion by remember { mutableLongStateOf(-1L) }

    var showLibrarySheet by remember { mutableStateOf(false) }
    var showAnalysisSheet by remember { mutableStateOf(false) }
    var showRenderModeMenu by remember { mutableStateOf(false) }
    var showSectionCard by remember { mutableStateOf(false) }

    var cubeYaw by remember { mutableFloatStateOf(ViewPreset.ISO.yawDeg) }
    var cubePitch by remember { mutableFloatStateOf(ViewPreset.ISO.pitchDeg) }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showLibrarySheet = false
            viewModel.loadFromUri(context, uri)
        }
    }

    val openFolderTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.onFolderConnected(context, treeUri)
        }
    }

    DisposableEffect(lifecycleOwner, surfaceViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> surfaceViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> surfaceViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBackground)
    ) {
        // Vue OpenGL ES 3D plein écran
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                StlSurfaceView(ctx).also { glView ->
                    glView.onCameraAnglesChangedUi = { yaw, pitch ->
                        cubeYaw = yaw
                        cubePitch = pitch
                    }
                    glView.onMeasurementPointPicked = { pt ->
                        viewModel.onSurfacePointTapped(pt)
                    }
                    surfaceViewRef = glView
                }
            },
            update = { glView ->
                glView.stlRenderer.renderMode = state.renderMode
                glView.stlRenderer.colorPreset = state.colorPreset
                glView.stlRenderer.showGridAndAxes = state.showGridAndAxes
                glView.stlRenderer.sectionPlane = state.sectionPlane
                glView.stlRenderer.measurementState = state.measurement
                glView.cameraController.isOrthographic = state.isOrthographic
                glView.cameraController.isTurntable = state.isTurntable

                val currentMesh = state.mesh
                if (currentMesh != null && uploadedMeshVersion != state.meshVersion) {
                    uploadedMeshVersion = state.meshVersion
                    glView.stlRenderer.setMesh(currentMesh, resetCamera = true)
                } else {
                    glView.requestRender()
                }
            }
        )

        // Barre supérieure + Sélecteur multi-pièces ZIP + ViewCube + Bandeaux d'outils actifs
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = HudSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.mesh?.name ?: "STL Viewer 3D",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = state.mesh?.let { mesh ->
                            String.format(
                                Locale.US,
                                "%,d tri • %.1f × %.1f × %.1f mm",
                                mesh.triangleCount,
                                mesh.sizeX,
                                mesh.sizeY,
                                mesh.sizeZ
                            ).replace(',', ' ')
                        } ?: "STL • 3MF • OBJ • ZIP"
                        Text(
                            text = subtitle,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Button(
                        onClick = { showLibrarySheet = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = Color(0xFF04131F)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Ouvrir ou parcourir",
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Ouvrir",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = {
                            val glView = surfaceViewRef ?: return@IconButton
                            val meshSnap = state.mesh
                            val measureSnap = state.measurement
                            glView.stlRenderer.requestScreenshot { bmp ->
                                Handler(Looper.getMainLooper()).post {
                                    ScreenshotExporter.annotateAndShare(
                                        context = context,
                                        glBitmap = bmp,
                                        mesh = meshSnap,
                                        measurement = measureSnap
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = "Capturer et partager en HD",
                            tint = TextPrimary
                        )
                    }

                    IconButton(onClick = { showAnalysisSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Analytics,
                            contentDescription = "Analyse CAO et calculateur d'impression 3D",
                            tint = AccentCyan
                        )
                    }
                }
            }

            // Sélecteur de pièces lorsqu'une archive .ZIP contient plusieurs fichiers 3D
            val siblings = state.mesh?.zipSiblingEntries.orEmpty()
            if (siblings.size > 1) {
                Surface(
                    color = HudSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Archive ZIP :", color = TextSecondary, fontSize = 11.sp)
                        siblings.forEach { entryPath ->
                            val shortName = entryPath.substringAfterLast('/')
                            val active = shortName == state.mesh?.name
                            Surface(
                                color = if (active) AccentCyan.copy(alpha = 0.22f) else Color(0x331E293B),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (active) AccentCyan else HudBorder),
                                modifier = Modifier.clickable { viewModel.loadZipSiblingEntry(entryPath) }
                            ) {
                                Text(
                                    text = shortName,
                                    color = if (active) AccentCyan else TextPrimary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Ligne supérieure sous l'en-tête : Bandeau Règle 3D / Coupe à gauche + ViewCube 3D à droite
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Bannière Règle 3D point-à-point
                    AnimatedVisibility(visible = state.measurement.enabled) {
                        val m = state.measurement
                        Surface(
                            color = HudSurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFFFBBF24)),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val dist = m.distanceMm
                                    if (dist != null) {
                                        Text(
                                            text = String.format(Locale.US, "Distance A–B : %.2f mm", dist),
                                            color = Color(0xFFFDE68A),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "ΔX %.2f  •  ΔY %.2f  •  ΔZ %.2f mm",
                                                m.deltaX, m.deltaY, m.deltaZ
                                            ),
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    } else if (m.pointA == null) {
                                        Text(
                                            text = "Règle 3D : touchez le point A sur l'objet",
                                            color = Color(0xFFFDE68A),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    } else {
                                        Text(
                                            text = "Point A placé — touchez le point B",
                                            color = Color(0xFF6EE7B7),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { viewModel.toggleMeasurementTool() },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Fermer la règle",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Carte Coupe transversale interactive (Section Plane X/Y/Z)
                    AnimatedVisibility(visible = showSectionCard) {
                        Surface(
                            color = HudSurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.7f)),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SectionAxis.entries.forEach { ax ->
                                        val sel = state.sectionPlane.axis == ax
                                        Surface(
                                            color = if (sel) AccentCyan.copy(alpha = 0.25f) else Color(0x331E293B),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, if (sel) AccentCyan else HudBorder),
                                            modifier = Modifier.clickable { viewModel.setSectionAxis(ax) }
                                        ) {
                                            Text(
                                                text = ax.label,
                                                color = if (sel) AccentCyan else TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.toggleSectionInverted() },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapHoriz,
                                            contentDescription = "Inverser le sens de coupe",
                                            tint = AccentCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            viewModel.setSectionAxis(SectionAxis.NONE)
                                            showSectionCard = false
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Fermer coupe",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                if (state.sectionPlane.axis != SectionAxis.NONE) {
                                    Slider(
                                        value = state.sectionPlane.fraction,
                                        onValueChange = { viewModel.setSectionFraction(it) },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = AccentCyan,
                                            activeTrackColor = AccentCyan
                                        ),
                                        modifier = Modifier.height(28.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bannière d'erreur éventuelle
                    AnimatedVisibility(
                        visible = state.errorMessage != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            color = Color(0xE6450A0A),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFFF87171)),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.errorMessage ?: "",
                                    color = Color(0xFFFECACA),
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.dismissError() },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Fermer",
                                        tint = Color(0xFFFECACA),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Cube d'orientation 3D interactif (ViewCube)
                Surface(
                    color = HudSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HudBorder)
                ) {
                    Box(modifier = Modifier.padding(4.dp)) {
                        ViewCubeGizmo(
                            yawDeg = cubeYaw,
                            pitchDeg = cubePitch,
                            size = 68.dp,
                            onSelectPreset = { preset ->
                                viewModel.markPresetSelected(preset)
                                surfaceViewRef?.let { view ->
                                    view.cameraController.applyPreset(preset, recenter = false)
                                    view.requestRender()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Indicateur de chargement en streaming avec barre de progression en %
        AnimatedVisibility(
            visible = state.isLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = HudSurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier.width(260.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = AccentCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Chargement 3D… ${state.loadingProgressPercent}%",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (state.loadingProgressPercent / 100f).coerceIn(0.04f, 1f) },
                        color = AccentCyan,
                        trackColor = Color(0xFF1E293B),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
        }

        // Dock inférieur : Outils CAO + Modes matériaux + Vues Caméra
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = HudSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // Sélecteur de matériau / mode de rendu
                    Box {
                        SmallHudButton(
                            label = state.renderMode.label,
                            active = true,
                            icon = {
                                Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            onClick = { showRenderModeMenu = true }
                        )
                        DropdownMenu(
                            expanded = showRenderModeMenu,
                            onDismissRequest = { showRenderModeMenu = false },
                            modifier = Modifier.background(HudSurfaceElevated)
                        ) {
                            RenderMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mode.label,
                                            color = if (state.renderMode == mode) AccentCyan else TextPrimary,
                                            fontWeight = if (state.renderMode == mode) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 13.sp
                                        )
                                    },
                                    onClick = {
                                        showRenderModeMenu = false
                                        viewModel.setRenderMode(mode)
                                    }
                                )
                            }
                        }
                    }

                    // Coupe transversale 3D (Section Plane)
                    SmallHudButton(
                        label = "Coupe",
                        active = showSectionCard || state.sectionPlane.axis != SectionAxis.NONE,
                        icon = {
                            Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = {
                            val nextVisible = !showSectionCard
                            showSectionCard = nextVisible
                            if (nextVisible && state.sectionPlane.axis == SectionAxis.NONE) {
                                viewModel.setSectionAxis(SectionAxis.Z)
                            }
                        }
                    )

                    // Règle de mesure 3D point-à-point
                    SmallHudButton(
                        label = "Règle mm",
                        active = state.measurement.enabled,
                        icon = {
                            Icon(Icons.Rounded.Straighten, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = { viewModel.toggleMeasurementTool() }
                    )

                    // Projection Orthographique / Perspective
                    SmallHudButton(
                        label = if (state.isOrthographic) "Ortho" else "Persp",
                        active = state.isOrthographic,
                        icon = {
                            Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = { viewModel.toggleOrthographic() }
                    )

                    // Rotation automatique Turntable
                    SmallHudButton(
                        label = "Auto 360°",
                        active = state.isTurntable,
                        icon = {
                            Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = {
                            viewModel.toggleTurntable()
                            surfaceViewRef?.requestRender()
                        }
                    )

                    // Grille & Axes
                    SmallHudButton(
                        label = "Grille",
                        active = state.showGridAndAxes,
                        icon = {
                            Icon(Icons.Rounded.GridOn, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = { viewModel.toggleGridAndAxes() }
                    )

                    // Pastilles de couleur
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 3.dp)
                    ) {
                        ModelColorPreset.entries.forEach { preset ->
                            val isSelected = state.colorPreset == preset
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 23.dp else 19.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.previewColorHex))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color(0x55FFFFFF),
                                        shape = CircleShape
                                    )
                                    .clickable { viewModel.setColorPreset(preset) }
                            )
                        }
                    }

                    // Zoom - / Zoom + / Recentrer
                    IconPillButton(
                        contentDescription = "Zoom arrière",
                        onClick = {
                            surfaceViewRef?.let { view ->
                                view.cameraController.zoomStep(zoomIn = false)
                                view.requestRender()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(17.dp))
                    }

                    IconPillButton(
                        contentDescription = "Zoom avant",
                        onClick = {
                            surfaceViewRef?.let { view ->
                                view.cameraController.zoomStep(zoomIn = true)
                                view.requestRender()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    }

                    SmallHudButton(
                        label = "Recentrer",
                        active = false,
                        icon = {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        onClick = {
                            surfaceViewRef?.let { view ->
                                view.cameraController.recenterSmooth()
                                view.requestRender()
                            }
                        }
                    )
                }
            }

            // Barre des vues prédéfinies CAO
            Surface(
                color = HudSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ViewPreset.entries.forEach { preset ->
                        val selected = state.selectedViewPreset == preset
                        Surface(
                            color = if (selected) AccentCyan.copy(alpha = 0.22f) else Color(0x331E293B),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) AccentCyan else Color(0x3394A3B8)
                            ),
                            modifier = Modifier.clickable {
                                viewModel.markPresetSelected(preset)
                                surfaceViewRef?.let { view ->
                                    view.cameraController.applyPreset(preset, recenter = true)
                                    view.requestRender()
                                }
                            }
                        ) {
                            Text(
                                text = preset.label,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showLibrarySheet) {
            ModalBottomSheet(
                onDismissRequest = { showLibrarySheet = false },
                containerColor = Color(0xFF111827),
                contentColor = TextPrimary
            ) {
                ModelLibraryBottomSheetContent(
                    context = context,
                    recentModels = state.recentModels,
                    scannedFiles = state.scannedFiles,
                    isScanning = state.isScanningFiles,
                    connectedFolderCount = state.connectedFolderCount,
                    onSelectRecent = { entry ->
                        showLibrarySheet = false
                        viewModel.loadRecentEntry(context, entry)
                    },
                    onSelectScanned = { scanned ->
                        showLibrarySheet = false
                        viewModel.loadFromUri(context, scanned.uri)
                    },
                    onSelectDemo = { demo ->
                        showLibrarySheet = false
                        viewModel.loadDemo(context, demo)
                    },
                    onConnectFolder = { openFolderTreeLauncher.launch(null) },
                    onOpenSystemPicker = { openDocumentLauncher.launch(arrayOf("*/*")) },
                    onRefreshScan = { viewModel.refreshScannedFiles(context) }
                )
            }
        }

        if (showAnalysisSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAnalysisSheet = false },
                containerColor = Color(0xFF111827),
                contentColor = TextPrimary
            ) {
                AnalysisAndPrintCalculatorSheet(
                    mesh = state.mesh,
                    material = state.printMaterial,
                    infillPercent = state.infillPercent,
                    spoolPriceEurPerKg = state.spoolPriceEurPerKg,
                    onSelectMaterial = { viewModel.setPrintMaterial(it) },
                    onChangeInfill = { viewModel.setInfillPercent(it) },
                    onChangePrice = { viewModel.setSpoolPrice(it) },
                    onShowOverhangsIn3D = {
                        showAnalysisSheet = false
                        viewModel.setRenderMode(RenderMode.OVERHANGS)
                    }
                )
            }
        }
    }
}

@Composable
private fun SmallHudButton(
    label: String,
    active: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) AccentCyan.copy(alpha = 0.18f) else Color(0x331E293B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (active) AccentCyan.copy(alpha = 0.7f) else HudBorder),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(modifier = Modifier.size(15.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(
                    LocalContentColor provides (if (active) AccentCyan else TextPrimary)
                ) {
                    icon()
                }
            }
            Text(
                text = label,
                color = if (active) AccentCyan else TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun IconPillButton(
    contentDescription: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Surface(
        color = Color(0x331E293B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HudBorder),
        modifier = Modifier
            .size(32.dp)
            .clickable(onClick = onClick, onClickLabel = contentDescription)
    ) {
        Box(contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalContentColor provides TextPrimary) {
                icon()
            }
        }
    }
}
