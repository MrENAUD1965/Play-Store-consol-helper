package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.ExportFormat
import com.example.model.IconLabState
import com.example.model.IconMaskShape
import com.example.model.PlayAssetPreset
import com.example.model.SaveFolderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SavedFileResult(
    val uri: Uri?,
    val fileName: String,
    val destinationLabel: String
)

object PlayExportEngine {

    private const val PREFS_NAME = "playcanvas_export_prefs"
    private const val KEY_TREE_URI = "save_folder_tree_uri"
    private const val KEY_TREE_NAME = "save_folder_display_name"
    private const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"

    fun loadSavedFolder(context: Context): SaveFolderState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStr = prefs.getString(KEY_TREE_URI, null) ?: return SaveFolderState()
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return SaveFolderState()
        val stillPersisted = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isWritePermission
        }
        return if (stillPersisted) {
            val label = prefs.getString(KEY_TREE_NAME, null) ?: resolveFolderDisplayName(uri)
            SaveFolderState(treeUri = uri, displayName = label)
        } else {
            clearSavedFolder(context)
            SaveFolderState()
        }
    }

    fun persistSaveFolder(context: Context, treeUri: Uri): SaveFolderState {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val label = resolveFolderDisplayName(treeUri)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_TREE_NAME, label)
            .apply()
        return SaveFolderState(treeUri = treeUri, displayName = label)
    }

    fun clearSavedFolder(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_TREE_NAME)
            .apply()
    }

    fun resolveFolderDisplayName(treeUri: Uri): String {
        val rawDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!rawDocId.isNullOrBlank()) {
            val clean = rawDocId
                .replace("primary:", "Internal/")
                .replace("home:", "Documents/")
                .replace(':', '/')
            if (clean.isNotBlank()) return clean.trim('/')
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Selected Folder" }
            ?: "Selected Folder"
    }

    /**
     * Saves Play-compliant bytes into the user's selected SAF folder if set,
     * otherwise falls back to Pictures/PlayCanvas via MediaStore (zero permission).
     */
    suspend fun saveBytesToDestination(
        context: Context,
        bytes: ByteArray,
        baseFileName: String,
        format: ExportFormat,
        saveFolder: SaveFolderState
    ): SavedFileResult = withContext(Dispatchers.IO) {
        val sanitized = sanitizeName(baseFileName)
        val fullName = "$sanitized.${format.extension}"

        val customTree = saveFolder.treeUri
        if (customTree != null) {
            val createdUri = writeToSafTree(context, customTree, fullName, format.mimeType, bytes)
            if (createdUri != null) {
                return@withContext SavedFileResult(
                    uri = createdUri,
                    fileName = fullName,
                    destinationLabel = saveFolder.displayName
                )
            }
        }

        val fallbackUri = saveBytesToGallery(context, bytes, fullName, format.mimeType)
        SavedFileResult(
            uri = fallbackUri,
            fileName = fullName,
            destinationLabel = "Pictures/PlayCanvas"
        )
    }

    suspend fun saveZipBytesToFolder(
        context: Context,
        zipBytes: ByteArray,
        baseFileName: String,
        saveFolder: SaveFolderState
    ): SavedFileResult = withContext(Dispatchers.IO) {
        val sanitized = sanitizeName(baseFileName)
        val fullName = if (sanitized.endsWith(".zip")) sanitized else "$sanitized.zip"
        val customTree = saveFolder.treeUri
        if (customTree != null) {
            val createdUri = writeToSafTree(context, customTree, fullName, "application/zip", zipBytes)
            if (createdUri != null) {
                return@withContext SavedFileResult(
                    uri = createdUri,
                    fileName = fullName,
                    destinationLabel = saveFolder.displayName
                )
            }
        }

        // Save ZIP into app Downloads/PlayCanvas (MediaStore.Downloads on API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fullName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PlayCanvas")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return@withContext SavedFileResult(
                    uri = uri,
                    fileName = fullName,
                    destinationLabel = "Downloads/PlayCanvas"
                )
            }
        }

        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "PlayCanvas"
        ).apply { mkdirs() }
        val file = File(dir, fullName)
        FileOutputStream(file).use { it.write(zipBytes) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        SavedFileResult(uri = uri, fileName = fullName, destinationLabel = "Downloads/PlayCanvas")
    }

    private fun writeToSafTree(
        context: Context,
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        bytes: ByteArray
    ): Uri? = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            displayName
        ) ?: return null
        context.contentResolver.openOutputStream(created)?.use { it.write(bytes) }
            ?: return null
        created
    }.getOrNull()

    private fun saveBytesToGallery(
        context: Context,
        bytes: ByteArray,
        fullName: String,
        mimeType: String
    ): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fullName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PlayCanvas")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "PlayCanvas"
            ).apply { mkdirs() }
            val file = File(dir, fullName)
            FileOutputStream(file).use { it.write(bytes) }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    suspend fun writeBytesToCacheForShare(
        context: Context,
        bytes: ByteArray,
        fileName: String
    ): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val sanitized = sanitizeName(fileName)
        val file = File(dir, sanitized)
        FileOutputStream(file).use { it.write(bytes) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun isGoogleDriveInstalled(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    GOOGLE_DRIVE_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(GOOGLE_DRIVE_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the official Google Drive "Save to Drive" upload dialog directly if installed,
     * otherwise falls back to the system share sheet so users can still save to Drive / cloud.
     */
    fun launchSaveToGoogleDrive(
        context: Context,
        uri: Uri,
        mimeType: String,
        title: String
    ): Boolean {
        val hasDrive = isGoogleDriveInstalled(context)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (hasDrive) {
                `package` = GOOGLE_DRIVE_PACKAGE
            }
        }
        return runCatching {
            val target = if (hasDrive) intent else Intent.createChooser(intent, "Save to Google Drive").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(target)
            hasDrive
        }.getOrElse {
            val fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Save to Google Drive"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            false
        }
    }

    fun launchSaveMultipleToGoogleDrive(
        context: Context,
        uris: ArrayList<Uri>,
        mimeType: String,
        subject: String
    ): Boolean {
        val hasDrive = isGoogleDriveInstalled(context)
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (hasDrive) {
                `package` = GOOGLE_DRIVE_PACKAGE
            }
        }
        return runCatching {
            val target = if (hasDrive) intent else Intent.createChooser(intent, "Save Batch to Google Drive").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(target)
            hasDrive
        }.getOrDefault(false)
    }

    fun buildCompliantIconPackZipBytes(
        sourceBitmap: Bitmap,
        state: IconLabState
    ): Pair<ByteArray, Int> {
        val entries = buildList<Pair<String, ByteArray>> {
            // 1. Google Play Store 512x512 Hi-res icon: full square, 32-bit PNG, sRGB, <= 1024 KB
            val playStoreRaw = ImageProcessingEngine.renderIconLabAsset(
                source = sourceBitmap,
                state = state.copy(cornerRadiusPercent = 0f),
                targetSize = 512,
                maskShape = IconMaskShape.NONE
            )
            val encodedIcon = PlayComplianceEngine.prepareAndEncode(
                bitmap = playStoreRaw,
                preset = PlayAssetPreset.PLAY_STORE_ICON,
                requestedFormat = ExportFormat.PNG,
                requestedQuality = 100,
                fallbackFillColorArgb = state.backdropColor1
            )
            add("playstore-icon-512.png" to encodedIcon.bytes)

            // 2. Adaptive layers (108dp @ xxxhdpi = 432x432)
            val fgBytes = bitmapToPngBytes(
                ImageProcessingEngine.renderAdaptiveForeground(sourceBitmap, state.foregroundScalePercent, 432)
            )
            val bgBytes = bitmapToPngBytes(
                ImageProcessingEngine.renderAdaptiveBackground(state, 432)
            )
            add("adaptive/ic_launcher_foreground.png" to fgBytes)
            add("adaptive/ic_launcher_background.png" to bgBytes)

            // 3. Legacy & round mipmaps across all 5 densities
            val densities = listOf(
                "mdpi" to 48,
                "hdpi" to 72,
                "xhdpi" to 96,
                "xxhdpi" to 144,
                "xxxhdpi" to 192
            )
            for ((density, px) in densities) {
                val square = Bitmap.createScaledBitmap(encodedIcon.bitmap, px, px, true)
                val round = ImageProcessingEngine.maskCircleBitmap(encodedIcon.bitmap, px)
                add("res/mipmap-$density/ic_launcher.png" to bitmapToPngBytes(square))
                add("res/mipmap-$density/ic_launcher_round.png" to bitmapToPngBytes(round))
            }
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return baos.toByteArray() to entries.size
    }

    fun buildZipBytesFromEncoded(items: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            for ((fileName, data) in items) {
                zip.putNextEntry(ZipEntry(fileName))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    suspend fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
    }

    private fun bitmapToPngBytes(bitmap: Bitmap): ByteArray {
        return ByteArrayOutputStream().use { baos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            baos.toByteArray()
        }
    }

    private fun sanitizeName(name: String): String =
        name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "playcanvas_asset" }

    fun estimateByteSizeKb(bitmap: Bitmap, format: ExportFormat, quality: Int): Int {
        val baos = ByteArrayOutputStream()
        val compressFormat = if (format == ExportFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        bitmap.compress(compressFormat, quality, baos)
        return (baos.size() / 1024).coerceAtLeast(1)
    }
}
