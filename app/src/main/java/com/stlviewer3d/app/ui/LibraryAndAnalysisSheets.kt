package com.stlviewer3d.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stlviewer3d.app.model.DemoModel
import com.stlviewer3d.app.model.PrintMaterial
import com.stlviewer3d.app.model.RenderMode
import com.stlviewer3d.app.model.StlMesh
import com.stlviewer3d.app.ui.theme.AccentCyan
import com.stlviewer3d.app.ui.theme.HudBorder
import com.stlviewer3d.app.ui.theme.TextPrimary
import com.stlviewer3d.app.ui.theme.TextSecondary
import com.stlviewer3d.app.util.ModelLibraryManager
import com.stlviewer3d.app.util.RecentModelEntry
import com.stlviewer3d.app.util.ScannedModelFile
import java.io.File
import java.util.Locale
import kotlin.math.PI

/**
 * Feuille Bibliothèque : Récents (avec miniatures 3D), Scanneur .stl/.3mf/.obj/.zip intégré
 * + raccourci Files by Google, et Modèles de démonstration.
 */
@Composable
fun ModelLibraryBottomSheetContent(
    context: Context,
    recentModels: List<RecentModelEntry>,
    scannedFiles: List<ScannedModelFile>,
    isScanning: Boolean,
    connectedFolderCount: Int,
    onSelectRecent: (RecentModelEntry) -> Unit,
    onSelectScanned: (ScannedModelFile) -> Unit,
    onSelectDemo: (DemoModel) -> Unit,
    onConnectFolder: () -> Unit,
    onOpenSystemPicker: () -> Unit,
    onRefreshScan: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(if (recentModels.isNotEmpty()) 0 else 1) }
    var searchQuery by remember { mutableStateOf("") }
    val hasFilesByGoogle = remember { ModelLibraryManager.isFilesByGoogleInstalled(context) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            onRefreshScan()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Actions d'ouverture rapide en haut
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpenSystemPicker,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = Color(0xFF04131F)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Choisir un fichier", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }

            if (hasFilesByGoogle) {
                OutlinedButton(
                    onClick = { ModelLibraryManager.launchFilesByGoogle(context) },
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Launch, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Files by Google", color = AccentCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            } else {
                OutlinedButton(
                    onClick = {
                        val chooser = Intent.createChooser(
                            Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            },
                            "Ouvrir un modèle 3D (.stl, .3mf, .obj, .zip)"
                        )
                        context.startActivity(chooser)
                    },
                    border = BorderStroke(1.dp, HudBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Autre explorateur", color = TextPrimary, fontSize = 13.sp)
                }
            }
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color(0xFF1E293B),
            contentColor = AccentCyan,
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Récents (${recentModels.size})", fontSize = 12.sp) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Scan Téléphone", fontSize = 12.sp) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Modèles Démo", fontSize = 12.sp) }
            )
        }

        when (selectedTab) {
            0 -> {
                if (recentModels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Aucun fichier récent pour l'instant.", color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recentModels, key = { it.id }) { entry ->
                            RecentModelRow(entry = entry, onClick = { onSelectRecent(entry) })
                        }
                    }
                }
            }

            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Rechercher un .stl, .3mf, .obj, .zip…", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onRefreshScan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = AccentCyan)
                    }
                }

                Surface(
                    color = Color(0xFF1A253B),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onConnectFolder() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = AccentCyan)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (connectedFolderCount == 0) {
                                    "Connecter mon dossier Téléchargements / STL"
                                } else {
                                    "Ajouter un autre dossier STL ($connectedFolderCount connecté)"
                                },
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Autorise une seule fois un dossier pour lister tous ses .stl, .3mf et .zip instantanément",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                val filtered = remember(scannedFiles, searchQuery) {
                    if (searchQuery.isBlank()) scannedFiles
                    else scannedFiles.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
                }

                if (isScanning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = AccentCyan, modifier = Modifier.size(28.dp))
                    }
                } else if (filtered.isEmpty()) {
                    Text(
                        text = "Aucun fichier trouvé. Appuyez sur « Connecter mon dossier Téléchargements / STL » ci-dessus pour lister automatiquement tous vos modèles.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.uri.toString() }) { item ->
                            Surface(
                                color = Color(0xFF1E293B),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectScanned(item) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ViewInAr,
                                        contentDescription = null,
                                        tint = AccentCyan,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.sourceLabel} • ${formatBytes(item.sizeBytes)}",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DemoModel.entries.forEach { demo ->
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HudBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectDemo(demo) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(demo.displayTitle, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(demo.description, color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentModelRow(entry: RecentModelEntry, onClick: () -> Unit) {
    val thumbBitmap = remember(entry.thumbnailPath) {
        entry.thumbnailPath?.let { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
        }
    }

    Surface(
        color = Color(0xFF1E293B),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HudBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0C121E)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap,
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp)
                    )
                } else {
                    Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = AccentCyan)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.formatLabel} • ${String.format(Locale.US, "%,d", entry.triangleCount).replace(',', ' ')} triangles",
                    color = AccentCyan,
                    fontSize = 11.sp
                )
                Text(
                    text = entry.dimensionsMm,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * Feuille d'analyse CAO, Diagnostic d'étanchéité (Watertight) et Calculateur d'Impression 3D.
 */
@Composable
fun AnalysisAndPrintCalculatorSheet(
    mesh: StlMesh?,
    material: PrintMaterial,
    infillPercent: Int,
    spoolPriceEurPerKg: Float,
    onSelectMaterial: (PrintMaterial) -> Unit,
    onChangeInfill: (Int) -> Unit,
    onChangePrice: (Float) -> Unit,
    onShowOverhangsIn3D: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Analyse CAO & Calculateur Impression 3D",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        if (mesh == null) {
            Text("Aucun modèle chargé.", color = TextSecondary)
            return@Column
        }

        // Diagnostic d'intégrité du maillage (Mesh Doctor)
        val diag = mesh.diagnostics
        if (diag != null) {
            val ok = diag.isWatertight
            Surface(
                color = if (ok) Color(0x2610B981) else Color(0x26F59E0B),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (ok) Color(0xFF10B981) else Color(0xFFF59E0B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = if (ok) Color(0xFF34D399) else Color(0xFFFBBF24)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (ok) {
                                "Maillage fermé et étanche (Watertight)"
                            } else {
                                "Maillage non-étanche détecté"
                            },
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (ok) {
                                "Prêt pour le tranchage (0 trou, 0 arête non-manifold)."
                            } else {
                                "${diag.openEdges} arête(s) ouverte(s) • ${diag.nonManifoldEdges} arête(s) non-manifold."
                            },
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Métriques géométriques complètes
        Surface(
            color = Color(0xFF1E293B),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricRow("Format", mesh.format.label)
                MetricRow("Triangles", String.format(Locale.US, "%,d", mesh.triangleCount).replace(',', ' '))
                MetricRow(
                    "Dimensions (X × Y × Z)",
                    String.format(Locale.US, "%.2f × %.2f × %.2f mm", mesh.sizeX, mesh.sizeY, mesh.sizeZ)
                )
                MetricRow(
                    "Surface totale",
                    String.format(Locale.US, "%.2f cm²", mesh.surfaceAreaMm2 / 100.0)
                )
                MetricRow(
                    "Volume géométrique plein",
                    String.format(Locale.US, "%.2f cm³ (%.0f mm³)", mesh.volumeMm3 / 1000.0, mesh.volumeMm3)
                )
                MetricRow(
                    "Zones en surplomb (> 45°)",
                    String.format(Locale.US, "%.1f %% de la surface", mesh.overhangPercentage)
                )
            }
        }

        Button(
            onClick = onShowOverhangsIn3D,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF334155),
                contentColor = TextPrimary
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Colorer les surplombs (> 45°) sur le modèle 3D",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }

        HorizontalDivider(color = HudBorder)

        // Calculateur de poids de filament & coût matière
        Text(
            text = "Estimation Filament / Résine",
            fontWeight = FontWeight.Bold,
            color = AccentCyan,
            fontSize = 14.sp
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PrintMaterial.entries.forEach { mat ->
                val selected = mat == material
                Surface(
                    color = if (selected) AccentCyan.copy(alpha = 0.22f) else Color(0xFF1E293B),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (selected) AccentCyan else HudBorder),
                    modifier = Modifier.clickable { onSelectMaterial(mat) }
                ) {
                    Text(
                        text = mat.label,
                        color = if (selected) AccentCyan else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        val volCm3 = mesh.volumeMm3 / 1000.0
        val effectiveVolumeFactor = if (material.isResin) {
            1.0
        } else {
            // Estimation réaliste FDM : ~32% coques/parois pleines + 68% remplissage interne
            0.32 + 0.68 * (infillPercent / 100.0)
        }
        val effectiveVolCm3 = volCm3 * effectiveVolumeFactor
        val weightGrams = effectiveVolCm3 * material.densityGPerCm3
        val filamentCrossSectionCm2 = PI * (0.175 * 0.5) * (0.175 * 0.5) // Ø 1,75 mm
        val lengthMeters = (effectiveVolCm3 / filamentCrossSectionCm2) / 100.0
        val estimatedCostEur = (weightGrams / 1000.0) * spoolPriceEurPerKg

        if (!material.isResin) {
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Remplissage (Infill + parois)", color = TextSecondary, fontSize = 12.sp)
                    Text("$infillPercent %", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
                Slider(
                    value = infillPercent.toFloat(),
                    onValueChange = { onChangeInfill(it.toInt()) },
                    valueRange = 5f..100f,
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                )
            }
        }

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Prix matière (€ / kg ou L)", color = TextSecondary, fontSize = 12.sp)
                Text(String.format(Locale.US, "%.0f €/kg", spoolPriceEurPerKg), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            Slider(
                value = spoolPriceEurPerKg,
                onValueChange = onChangePrice,
                valueRange = 10f..80f,
                colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
            )
        }

        Surface(
            color = Color(0xFF1A253B),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricRow("Poids matière estimé", String.format(Locale.US, "%.1f g", weightGrams))
                if (!material.isResin) {
                    MetricRow("Longueur filament (Ø 1,75 mm)", String.format(Locale.US, "%.2f m", lengthMeters))
                }
                MetricRow("Coût matière estimé", String.format(Locale.US, "%.2f €", estimatedCostEur))
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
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
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.2f Mo", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.1f Ko", bytes / 1_024.0)
        bytes > 0L -> "$bytes o"
        else -> "Modèle 3D"
    }
}
