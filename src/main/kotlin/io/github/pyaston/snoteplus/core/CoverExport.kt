package io.github.pyaston.snoteplus.core

/**
 * Contract for future Samsung Notes integration.
 *
 * The APK adapter must obtain the real composed cover bitmap (background,
 * title and any decorations), then serialize it to PNG using Android's
 * storage-access framework. This interface intentionally does not attempt
 * screenshots, internal Samsung APIs, or content access.
 */
interface CoverExport {
    fun exportPng(noteId: String, outputName: String): ExportResult
}

sealed interface ExportResult {
    data class Saved(val uri: String) : ExportResult
    data class Failed(val reason: String) : ExportResult
}
