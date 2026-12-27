package io.github.pyaston.snoteplus.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class MetadataCatalogTest {
    @Test
    fun renameAndRestoreOriginalName() {
        val catalog = MetadataCatalog()
        catalog.putTemplate("stable-id", "原始名称")
        assertEquals("原始名称", catalog.renameTemplate("stable-id", "  ").displayName)
        assertEquals("工程方格纸", catalog.renameTemplate("stable-id", " 工程方格纸 ").displayName)
        assertEquals("原始名称", catalog.renameTemplate("stable-id", null).displayName)
    }

    @Test
    fun favoriteAndCaseInsensitiveSearch() {
        val catalog = MetadataCatalog()
        catalog.putTemplate("one", "Grid Paper")
        catalog.putTemplate("two", "Cornell")
        catalog.setFavorite("one", true)
        catalog.renameTemplate("two", "工程方格纸")
        assertEquals(listOf("one"), catalog.searchTemplates("GRID", favoritesOnly = true).map { it.id })
        assertEquals(listOf("two"), catalog.searchTemplates("方格").map { it.id })
        assertTrue(catalog.searchTemplates("no match").isEmpty())
        assertFalse(catalog.template("two")!!.favorite)
    }

    @Test
    fun updateSourceNameKeepsUserCustomizations() {
        val catalog = MetadataCatalog()
        catalog.putTemplate("one", "Old name")
        catalog.renameTemplate("one", "My name")
        catalog.setFavorite("one", true)
        val updated = catalog.putTemplate("one", "New source name")
        assertEquals("My name", updated.displayName)
        assertEquals("New source name", updated.originalName)
        assertTrue(updated.favorite)
    }

    @Test
    fun bookmarkKeysUseNoteAndStablePageId() {
        val catalog = MetadataCatalog()
        catalog.renameBookmark("note-A", "page-UUID", " 工作原理 ")
        catalog.renameBookmark("note-B", "page-UUID", "Other")
        assertEquals("工作原理", catalog.bookmark("note-A", "page-UUID")?.customName)
        assertEquals("Other", catalog.bookmark("note-B", "page-UUID")?.customName)
        assertTrue(catalog.removeBookmark("note-A", "page-UUID"))
        assertNull(catalog.bookmark("note-A", "page-UUID"))
        assertFailsWith<IllegalArgumentException> { catalog.renameBookmark("note-A", "page-x", " ") }
    }

    @Test
    fun restoreIsTransactionalForInvalidInput() {
        val catalog = MetadataCatalog()
        catalog.putTemplate("one", "Original")
        assertFailsWith<IllegalArgumentException> {
            catalog.restore(listOf(TemplateMeta("", "invalid")), emptyList())
        }
        assertEquals("Original", catalog.template("one")?.displayName)
    }
}
