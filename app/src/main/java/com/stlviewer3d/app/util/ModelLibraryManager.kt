package com.stlviewer3d.app.util

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import com.stlviewer3d.app.model.ModelColorPreset
import com.stlviewer3d.app.model.StlMesh
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class RecentModelEntry(
    val id: String,
    val name: String,
    val formatLabel: String,
    val triangleCount: Int,
    val dimensionsMm: String,
    val cachedFilePath: String?,
    val uriString: String?,
    val thumbnailPath: String?,
    val lastOpenedEpochMs: Long
)

data class ScannedModelFile(
    val name: String,
    val uri: Uri,
    val sizeBytes: Long,
    val sourceLabel: String
)

/**
 * Gère :
 * 1. L'historique persistant des modèles récents avec miniatures 3D et cache local rapide
 * 2. Le scanneur intégré de fichiers .stl / .3mf / .obj / .zip (MediaStore + Dossiers connectés)
 * 3. L'ouverture directe de Files by Google ou du sélecteur multi-explorateurs
 */
object ModelLibraryManager {

    private const val PREFS_NAME = "stl_viewer_library_prefs"
    private const val KEY_RECENTS_JSON = "recents_json"
    private const val KEY_TREE_URIS = "connected_tree_uris"
    private const val MAX_RECENTS = 12
    private const val MAX_CACHEABLE_BYTES = 25L * 1024L * 1024L
    const val FILES_BY_GOOGLE_PACKAGE = "com.google.android.apps.nbu.files"

    private val SUPPORTED_EXTENSIONS = setOf("stl", "obj", "3mf", "zip")

    fun loadRecents(context: Context): List<RecentModelEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENTS_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<RecentModelEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    RecentModelEntry(
                        id = obj.optString("id"),
                        name = obj.optString("name", "Modèle.stl"),
                        formatLabel = obj.optString("formatLabel", "STL"),
                        triangleCount = obj.optInt("triangleCount", 0),
                        dimensionsMm = obj.optString("dimensionsMm", ""),
                        cachedFilePath = obj.optString("cachedFilePath").takeIf { it.isNotBlank() },
                        uriString = obj.optString("uriString").takeIf { it.isNotBlank() },
                        thumbnailPath = obj.optString("thumbnailPath").takeIf { it.isNotBlank() },
                        lastOpenedEpochMs = obj.optLong("lastOpenedEpochMs", 0L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentModel(
        context: Context,
        mesh: StlMesh,
        sourceUri: Uri?,
        rawBytesForCache: ByteArray?,
        colorPreset: ModelColorPreset
    ): List<RecentModelEntry> {
        if (sourceUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    sourceUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Certains providers (ex: pièces jointes, Files by Google VIEW) n'offrent qu'un accès temporaire :
                // le cache local ci-dessous prend alors le relais automatiquement.
            }
        }

        val safeKey = (sourceUri?.toString() ?: mesh.name).hashCode().toUInt().toString(16)
        val cacheDir = File(context.filesDir, "recent_cache").apply { mkdirs() }
        val thumbDir = File(context.filesDir, "recent_thumbs").apply { mkdirs() }

        var savedCachePath: String? = null
        if (rawBytesForCache != null && rawBytesForCache.size <= MAX_CACHEABLE_BYTES) {
            try {
                val ext = mesh.name.substringAfterLast('.', "stl").lowercase()
                val cacheFile = File(cacheDir, "model_${safeKey}.$ext")
                cacheFile.writeBytes(rawBytesForCache)
                savedCachePath = cacheFile.absolutePath
            } catch (_: Exception) {
                savedCachePath = null
            }
        }

        var savedThumbPath: String? = null
        try {
            val thumbBmp = ThumbnailGenerator.renderThumbnail(mesh, colorPreset, sizePx = 160)
            val thumbFile = File(thumbDir, "thumb_${safeKey}.png")
            FileOutputStream(thumbFile).use { fos ->
                thumbBmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
            }
            savedThumbPath = thumbFile.absolutePath
        } catch (_: Exception) {
            savedThumbPath = null
        }

        val dims = String.format(
            Locale.US,
            "%.1f × %.1f × %.1f mm",
            mesh.sizeX,
            mesh.sizeY,
            mesh.sizeZ
        )

        val newEntry = RecentModelEntry(
            id = safeKey,
            name = mesh.name,
            formatLabel = mesh.format.label,
            triangleCount = mesh.triangleCount,
            dimensionsMm = dims,
            cachedFilePath = savedCachePath,
            uriString = sourceUri?.toString(),
            thumbnailPath = savedThumbPath,
            lastOpenedEpochMs = System.currentTimeMillis()
        )

        val existing = loadRecents(context).toMutableList()
        val removed = existing.filter { it.id == safeKey || it.name.equals(mesh.name, ignoreCase = true) }
        existing.removeAll(removed.toSet())
        existing.add(0, newEntry)

        while (existing.size > MAX_RECENTS) {
            val evicted = existing.removeAt(existing.lastIndex)
            evicted.cachedFilePath?.let { File(it).delete() }
            evicted.thumbnailPath?.let { File(it).delete() }
        }

        saveRecents(context, existing)
        return existing
    }

    private fun saveRecents(context: Context, entries: List<RecentModelEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("name", e.name)
                    put("formatLabel", e.formatLabel)
                    put("triangleCount", e.triangleCount)
                    put("dimensionsMm", e.dimensionsMm)
                    put("cachedFilePath", e.cachedFilePath ?: "")
                    put("uriString", e.uriString ?: "")
                    put("thumbnailPath", e.thumbnailPath ?: "")
                    put("lastOpenedEpochMs", e.lastOpenedEpochMs)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENTS_JSON, arr.toString())
            .apply()
    }

    fun addConnectedFolderUri(context: Context, treeUri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_TREE_URIS, emptySet()) ?: emptySet()).toMutableSet()
        set.add(treeUri.toString())
        prefs.edit().putStringSet(KEY_TREE_URIS, set).apply()
    }

    fun getConnectedFolderCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_TREE_URIS, emptySet())?.size ?: 0
    }

    /**
     * Scanne les fichiers .stl / .3mf / .obj / .zip accessibles via MediaStore ET dans les dossiers connectés.
     */
    fun scanDeviceModels(context: Context): List<ScannedModelFile> {
        val results = ArrayList<ScannedModelFile>()
        val seenUris = HashSet<String>()

        // 1. Scanner les dossiers connectés par l'utilisateur (ex: Téléchargements, Impression 3D)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val treeUriStrings = prefs.getStringSet(KEY_TREE_URIS, emptySet()) ?: emptySet()
        for (uriStr in treeUriStrings) {
            try {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(uriStr)) ?: continue
                val folderLabel = rootDoc.name ?: "Dossier"
                scanDocumentTreeRecursive(rootDoc, folderLabel, depth = 0, maxDepth = 4, results, seenUris)
            } catch (_: Exception) {
            }
        }

        // 2. Interroger MediaStore.Files pour les téléchargements / documents publics visibles
        try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE
            )
            val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.stl' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.STL' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.3mf' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.obj'"

            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                while (cursor.moveToNext() && results.size < 250) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    if (seenUris.add(contentUri.toString())) {
                        results.add(
                            ScannedModelFile(
                                name = name,
                                uri = contentUri,
                                sizeBytes = size,
                                sourceLabel = "Mémoire partagée"
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        return results
    }

    private fun scanDocumentTreeRecursive(
        dir: DocumentFile,
        folderLabel: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<ScannedModelFile>,
        seenUris: MutableSet<String>
    ) {
        if (depth > maxDepth || out.size >= 300) return
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            return
        }
        for (child in children) {
            if (out.size >= 300) break
            if (child.isDirectory) {
                val subName = child.name ?: folderLabel
                if (!subName.startsWith(".")) {
                    scanDocumentTreeRecursive(child, "$folderLabel/$subName", depth + 1, maxDepth, out, seenUris)
                }
            } else {
                val name = child.name ?: continue
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext in SUPPORTED_EXTENSIONS) {
                    val uriStr = child.uri.toString()
                    if (seenUris.add(uriStr)) {
                        out.add(
                            ScannedModelFile(
                                name = name,
                                uri = child.uri,
                                sizeBytes = child.length(),
                                sourceLabel = folderLabel
                            )
                        )
                    }
                }
            }
        }
    }

    fun isFilesByGoogleInstalled(context: Context): Boolean {
        return context.packageManager.getLaunchIntentForPackage(FILES_BY_GOOGLE_PACKAGE) != null
    }

    fun launchFilesByGoogle(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(FILES_BY_GOOGLE_PACKAGE)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            Toast.makeText(
                context,
                "Dans Files by Google : appuyez sur un fichier .stl → Ouvrir avec STL Viewer 3D",
                Toast.LENGTH_LONG
            ).show()
            context.startActivity(launchIntent)
            true
        } else {
            false
        }
    }
}
