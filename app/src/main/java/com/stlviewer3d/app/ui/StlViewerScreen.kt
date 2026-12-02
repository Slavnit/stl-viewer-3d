package com.stlviewer3d.app.ui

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
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.stlviewer3d.app.model.DemoModel
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.StlMesh
import com.stlviewer3d.app.renderer.StlSurfaceView
import com.stlviewer3d.app.renderer.ViewPreset
import com.stlviewer3d.app.ui.theme.AccentCyan
import com.stlviewer3d.app.ui.theme.HudBorder
import com.stlviewer3d.app.ui.theme.HudSurface
import com.stlviewer3d.app.ui.theme.HudSurfaceElevated
import com.stlviewer3d.app.ui.theme.StudioBackground
import com.stlviewer3d.app.ui.theme.TextPrimary
import com.stlviewer3d.app.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StlViewerScreen(viewModel: StlViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsState()

    var surfaceViewRef by remember { mutableStateOf<StlSurfaceView?>(null) }
    var uploadedMeshVersion by remember { mutableLongStateOf(-1L) }
    var showDemoMenu by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadFromUri(context, uri)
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
                    surfaceViewRef = glView
                }
            },
            update = { glView ->
                glView.stlRenderer.renderMode = state.renderMode
                glView.stlRenderer.colorPreset = state.colorPreset
                glView.stlRenderer.showGridAndAxes = state.showGridAndAxes

                val currentMesh = state.mesh
                if (currentMesh != null && uploadedMeshVersion != state.meshVersion) {
                    uploadedMeshVersion = state.meshVersion
                    glView.stlRenderer.setMesh(currentMesh, resetCamera = true)
                } else {
                    glView.requestRender()
                }
            }
        )

        // Barre supérieure flottante (Titre + Infos rapides + Bouton Ouvrir un STL + Démo)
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
                        .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                "%,d triangles • %.1f × %.1f × %.1f mm",
                                mesh.triangleCount,
                                mesh.sizeX,
                                mesh.sizeY,
                                mesh.sizeZ
                            ).replace(',', ' ')
                        } ?: "Prêt à charger un fichier .stl"
                        Text(
                            text = subtitle,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = Color(0xFF04131F)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Ouvrir un STL",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ouvrir STL",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box {
                        IconButton(onClick = { showDemoMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = "Modèles démo",
                                tint = TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showDemoMenu,
                            onDismissRequest = { showDemoMenu = false },
                            modifier = Modifier.background(HudSurfaceElevated)
                        ) {
                            DemoModel.entries.forEach { demo ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = demo.displayTitle,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = demo.description,
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    },
                                    onClick = {
                                        showDemoMenu = false
                                        viewModel.loadDemo(context, demo)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(onClick = { showInfoSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Informations et gestes",
                            tint = TextSecondary
                        )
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.errorMessage ?: "",
                            color = Color(0xFFFECACA),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.dismissError() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fermer",
                                tint = Color(0xFFFECACA),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Indicateur de chargement centré
        AnimatedVisibility(
            visible = state.isLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = HudSurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, HudBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = AccentCyan,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Analyse du fichier STL…",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Dock inférieur : Outils d'affichage + Navigation 3D (Iso / Face / Dessus / Droite / Recentrer / Zoom)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Ligne d'outils rapides : Mode de rendu, Grille, Couleur, Zoom -/+, Recentrer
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmallHudButton(
                        label = state.renderMode.label,
                        active = true,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        onClick = { viewModel.cycleRenderMode() }
                    )

                    SmallHudButton(
                        label = "Grille",
                        active = state.showGridAndAxes,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.GridOn,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        onClick = { viewModel.toggleGridAndAxes() }
                    )

                    // Pastilles de couleur
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        ModelColorPreset.entries.forEach { preset ->
                            val isSelected = state.colorPreset == preset
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 24.dp else 20.dp)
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

                    Spacer(modifier = Modifier.width(2.dp))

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
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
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

            // Barre des vues prédéfinies : Iso, Face, Dessus, Droite, Gauche, Arrière, Dessous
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

        if (showInfoSheet) {
            ModalBottomSheet(
                onDismissRequest = { showInfoSheet = false },
                containerColor = Color(0xFF111827),
                contentColor = TextPrimary
            ) {
                ModelInfoAndHelpSheet(mesh = state.mesh)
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
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides (if (active) AccentCyan else TextPrimary)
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
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides TextPrimary
            ) {
                icon()
            }
        }
    }
}

@Composable
private fun ModelInfoAndHelpSheet(mesh: StlMesh?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Détails du modèle & Contrôles 3D",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        if (mesh != null) {
            Surface(
                color = Color(0xFF1E293B),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InfoRow("Nom", mesh.name)
                    InfoRow("Format", mesh.format.label)
                    InfoRow("Triangles", String.format(Locale.US, "%,d", mesh.triangleCount).replace(',', ' '))
                    InfoRow(
                        "Dimensions (X × Y × Z)",
                        String.format(Locale.US, "%.2f × %.2f × %.2f mm", mesh.sizeX, mesh.sizeY, mesh.sizeZ)
                    )
                    InfoRow(
                        "Volume estimé",
                        String.format(Locale.US, "%.2f cm³ (%.0f mm³)", mesh.volumeMm3 / 1000.0, mesh.volumeMm3)
                    )
                    InfoRow(
                        "Taille fichier",
                        formatFileSize(mesh.fileSizeBytes)
                    )
                }
            }
        }

        HorizontalDivider(color = HudBorder)

        Text(
            text = "Gestes tactiles",
            fontWeight = FontWeight.SemiBold,
            color = AccentCyan,
            fontSize = 14.sp
        )
        Text(
            text = "• 1 doigt : Rotation orbitale 360° autour de l'objet\n" +
                "• 2 doigts (pincement) : Zoom avant / arrière\n" +
                "• 2 doigts (glisser) : Déplacement latéral (pan)\n" +
                "• Double-tap : Réinitialiser vers la vue isométrique",
            color = TextSecondary,
            fontSize = 13.sp,
            lineHeight = 20.sp
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextSecondary, fontSize = 13.sp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.2f Mo", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.1f Ko", bytes / 1_024.0)
        else -> "$bytes octets"
    }
}
