package io.github.pyaston.snoteplus.core

import java.util.Locale

/**
 * Domain model only. Source IDs must be stable identifiers discovered in the target APK;
 * never use display names or page indices as persistent keys.
 */
data class TemplateMeta(
    val id: String,
    val originalName: String,
    val customName: String? = null,
    val favorite: Boolean = false,
) {
    val displayName: String get() = customName ?: originalName
}

data class BookmarkMeta(
    val noteId: String,
    val pageId: String,
    val customName: String,
)

class MetadataCatalog {
    private val templates = linkedMapOf<String, TemplateMeta>()
    private val bookmarks = linkedMapOf<Pair<String, String>, BookmarkMeta>()

    fun putTemplate(id: String, originalName: String): TemplateMeta {
        require(id.isNotBlank()) { "Template ID is required" }
        require(originalName.isNotBlank()) { "Original template name is required" }
        val updated = templates[id]?.copy(originalName = originalName)
            ?: TemplateMeta(id = id, originalName = originalName)
        templates[id] = updated
        return updated
    }

    fun renameTemplate(id: String, name: String?): TemplateMeta {
        val existing = requireTemplate(id)
        val normalized = name?.trim()?.takeIf { it.isNotEmpty() }
        val updated = existing.copy(customName = normalized)
        templates[id] = updated
        return updated
    }

    fun setFavorite(id: String, value: Boolean): TemplateMeta {
        val updated = requireTemplate(id).copy(favorite = value)
        templates[id] = updated
        return updated
    }

    fun template(id: String): TemplateMeta? = templates[id]

    fun searchTemplates(query: String = "", favoritesOnly: Boolean = false): List<TemplateMeta> {
        val normalized = query.trim().lowercase(Locale.ROOT)
        return templates.values
            .asSequence()
            .filter { !favoritesOnly || it.favorite }
            .filter { normalized.isEmpty() || it.displayName.lowercase(Locale.ROOT).contains(normalized) }
            .toList()
    }

    fun renameBookmark(noteId: String, pageId: String, name: String): BookmarkMeta {
        require(noteId.isNotBlank()) { "Note ID is required" }
        require(pageId.isNotBlank()) { "Stable page ID is required" }
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "Bookmark name cannot be empty" }
        return BookmarkMeta(noteId, pageId, normalized).also {
            bookmarks[noteId to pageId] = it
        }
    }

    fun bookmark(noteId: String, pageId: String): BookmarkMeta? = bookmarks[noteId to pageId]

    fun removeBookmark(noteId: String, pageId: String): Boolean =
        bookmarks.remove(noteId to pageId) != null

    fun templateSnapshot(): List<TemplateMeta> = templates.values.toList()

    fun bookmarkSnapshot(): List<BookmarkMeta> = bookmarks.values.toList()

    /** Restore a previously saved metadata snapshot without altering source note/template files. */
    fun restore(templates: Iterable<TemplateMeta>, bookmarks: Iterable<BookmarkMeta>) {
        val incomingTemplates = linkedMapOf<String, TemplateMeta>()
        val incomingBookmarks = linkedMapOf<Pair<String, String>, BookmarkMeta>()
        for (item in templates) {
            require(item.id.isNotBlank() && item.originalName.isNotBlank())
            incomingTemplates[item.id] = item
        }
        for (item in bookmarks) {
            require(item.noteId.isNotBlank() && item.pageId.isNotBlank() && item.customName.isNotBlank())
            incomingBookmarks[item.noteId to item.pageId] = item
        }
        this.templates.clear()
        this.templates.putAll(incomingTemplates)
        this.bookmarks.clear()
        this.bookmarks.putAll(incomingBookmarks)
    }

    private fun requireTemplate(id: String): TemplateMeta =
        templates[id] ?: throw NoSuchElementException("Unknown template ID: $id")
}
