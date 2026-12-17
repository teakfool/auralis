package com.auralis.app.ingest

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.auralis.app.model.BookChapter
import com.auralis.app.model.BookItem
import com.auralis.app.model.CoverPalette
import com.auralis.app.model.DocumentFormat
import com.auralis.app.model.NarrationChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class ImportedBookBundle(
    val book: BookItem,
    val chapters: List<BookChapter>,
    val chunks: List<NarrationChunk>
)

sealed interface ImportResult {
    data class Success(val bundle: ImportedBookBundle) : ImportResult
    data class Failure(val message: String) : ImportResult
}

/**
 * Handles Android SAF single-file import and Plex-style local folder scanning.
 */
class LibraryImportManager(private val context: Context) {

    suspend fun importDocumentUri(
        uri: Uri,
        configuredMaxMb: Int,
        collectionTag: String = "Personal Library",
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ImportResult = withContext(Dispatchers.IO) {
        try {
            val meta = queryUriMetadata(uri)
            val format = DocumentFormat.fromFilenameOrMime(meta.displayName, meta.mimeType)
                ?: return@withContext ImportResult.Failure(
                    "Unsupported file type for '${meta.displayName}'. Supported: PDF, EPUB, DOCX, TXT, MD."
                )

            val availableBytes = runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrNull()
            when (val validation = FileSizePolicy.validate(meta.sizeBytes, configuredMaxMb, availableBytes)) {
                is FileSizePolicy.ValidationResult.Rejected -> {
                    return@withContext ImportResult.Failure(validation.reason)
                }
                is FileSizePolicy.ValidationResult.Accepted -> {
                    if (validation.useLowMemoryStreaming) {
                        onProgress(0.03f, "Large book detected (${com.auralis.app.model.formatByteSize(meta.sizeBytes)}) — streaming mode active")
                    }
                }
            }

            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext ImportResult.Failure("Unable to open file stream for '${meta.displayName}'.")

            val parsed = inputStream.use { stream ->
                DocumentParser.parseStream(
                    inputStream = stream,
                    filename = meta.displayName,
                    format = format,
                    fileSizeBytes = meta.sizeBytes,
                    onProgress = onProgress
                )
            }

            if (parsed.chapters.isEmpty()) {
                return@withContext ImportResult.Failure(
                    "No readable text was found in '${meta.displayName}'. Scanned image-only PDFs require OCR first."
                )
            }

            val bookId = UUID.randomUUID().toString()
            val (chapters, chunks) = TextChunker.buildChaptersAndChunks(bookId, parsed.chapters)
            val totalDurationSec = chunks.sumOf { it.estimatedDurationSec }

            val book = BookItem(
                id = bookId,
                title = parsed.title,
                author = parsed.author,
                description = parsed.description,
                format = parsed.format,
                fileSizeBytes = parsed.fileSizeBytes,
                sourceUri = uri.toString(),
                coverPalette = CoverPalette.forSeed(parsed.title + parsed.author),
                totalWords = parsed.totalWords,
                totalChapters = chapters.size,
                totalChunks = chunks.size,
                estimatedDurationSec = totalDurationSec,
                collectionTag = collectionTag
            )

            onProgress(1f, "Added '${book.title}' to library!")
            ImportResult.Success(ImportedBookBundle(book, chapters, chunks))
        } catch (e: OutOfMemoryError) {
            ImportResult.Failure("Device ran low on memory while reading this document. Try closing other apps and re-importing.")
        } catch (e: Exception) {
            ImportResult.Failure("Could not import document: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    /**
     * Plex-style folder scanner: recursively discovers supported books in a user-selected
     * local folder URI while skipping already-imported files.
     */
    suspend fun scanFolderTree(
        treeUri: Uri,
        existingSourceUris: Set<String>,
        configuredMaxMb: Int,
        collectionTag: String = "Synced Folder",
        onFileDiscovered: (String) -> Unit = {}
    ): List<ImportResult> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val results = mutableListOf<ImportResult>()

        fun collectFiles(dir: DocumentFile, out: MutableList<DocumentFile>) {
            for (child in dir.listFiles()) {
                if (child.isDirectory) {
                    collectFiles(child, out)
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    if (DocumentFormat.fromFilenameOrMime(name, child.type) != null &&
                        child.uri.toString() !in existingSourceUris
                    ) {
                        out.add(child)
                    }
                }
            }
        }

        val candidates = mutableListOf<DocumentFile>()
        collectFiles(root, candidates)

        for (file in candidates) {
            onFileDiscovered(file.name ?: "Document")
            results.add(
                importDocumentUri(
                    uri = file.uri,
                    configuredMaxMb = configuredMaxMb,
                    collectionTag = collectionTag
                )
            )
        }
        results
    }

    private data class UriMeta(
        val displayName: String,
        val sizeBytes: Long,
        val mimeType: String?
    )

    private fun queryUriMetadata(uri: Uri): UriMeta {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) cursor.getString(nameIndex)?.let { name = it }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        if (size <= 0L) {
            size = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 1L
            }.getOrDefault(1L)
        }
        val mime = context.contentResolver.getType(uri)
        return UriMeta(name, size.coerceAtLeast(1L), mime)
    }
}
