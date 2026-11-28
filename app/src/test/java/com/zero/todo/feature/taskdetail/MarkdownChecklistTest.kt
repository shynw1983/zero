package com.zero.todo.feature.taskdetail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownChecklistTest {
    @Test
    fun `only the selected checklist marker changes`() {
        val notes = "# Packing\r\n- [ ] Passport\r\n  - [X] Charger\r\n- Socks"
        val checked = "# Packing\r\n- [x] Passport\r\n  - [X] Charger\r\n- Socks"
        assertEquals(checked, toggleMarkdownChecklistItem(notes, 1))
        assertEquals(notes, toggleMarkdownChecklistItem(checked, 1))
        assertEquals(notes.replace("[X]", "[ ]"), toggleMarkdownChecklistItem(notes, 2))
        assertEquals(notes, toggleMarkdownChecklistItem(notes, 0))
        assertEquals(notes, toggleMarkdownChecklistItem(notes, 4))
    }

    @Test
    fun `checklist changes preserve notes and existing markdown markers`() {
        val notes = "訪問先\r\n  + [X] Book train\r\nhttps://example.org/venue"
        val added = appendMarkdownChecklistItem(notes, "Pack\r\n bags")
        assertEquals("$notes\r\n- [ ] Pack bags", added)
        assertEquals(
            listOf(MarkdownChecklistItem(1, "Book train", true), MarkdownChecklistItem(3, "Pack bags", false)),
            markdownChecklistItems(added)
        )
        val renamed = renameMarkdownChecklistItem(added, 1, "Reserve seats")
        assertEquals(added.replace("Book train", "Reserve seats"), renamed)
        assertEquals("訪問先\r\nhttps://example.org/venue\r\n- [ ] Pack bags", removeMarkdownChecklistItem(renamed, 1))
        assertEquals(added, renameMarkdownChecklistItem(added, 2, "Unrelated"))
        assertEquals(added, removeMarkdownChecklistItem(added, 2))
    }

    @Test
    fun `markdown examples stay in the note and do not turn into checklist items`() {
        val notes = "~~~md\n- [ ] Example\n~~~\n* [ ] Real item\n```md\n- [ ] Another example"
        assertEquals(listOf(MarkdownChecklistItem(3, "Real item", false)), markdownChecklistItems(notes))
        assertEquals(notes, toggleMarkdownChecklistItem(notes, 1))
        val added = appendMarkdownChecklistItem(notes, "Another real item")
        assertEquals(listOf("Real item", "Another real item"), markdownChecklistItems(added).map { it.text })
        assertEquals(notes, removeMarkdownChecklistItem(added, 4))
    }

    @Test
    fun `plain and labelled note links open the same destinations in edit and preview`() {
        val bare = "https://example.org/events/maizuru-flea-market-2027-01-10/"
        val labelled = "https://example.org/maps/A_(B)"
        val note = "会場$bare。 **[地図]($labelled)** と <https://example.org/info>"
        val opened = mutableListOf<String>()
        val preview = renderInlineMarkdown(note, Color.Unspecified, Color.Unspecified) { opened.add(it) }

        assertEquals("会場$bare。 地図 と https://example.org/info", preview.text)
        val destinations = listOf(bare, labelled, "https://example.org/info")
        val links = preview.getLinkAnnotations(0, preview.length).map { it.item as LinkAnnotation.Url }
        assertEquals(destinations, links.map { it.url })
        links.forEach { it.linkInteractionListener?.onClick(it) }
        assertEquals(destinations, opened)
        assertEquals(destinations, markdownNoteLinks("$note\n$bare").map { it.url })
    }

    @Test
    fun `note shortcuts ignore code checklist lines and non web destinations`() {
        val note = """
            `https://example.org/inline-code`
            ```
            https://example.org/block-code
            ```
            - [ ] https://example.org/checklist
            [script](javascript:alert(1)) [intent](intent://launch)
            (www.example.org/route). http://[::1]
        """.trimIndent()
        assertEquals(
            listOf(MarkdownWebLink("www.example.org/route", "https://www.example.org/route"), MarkdownWebLink("http://[::1]", "http://[::1]")),
            markdownNoteLinks(note)
        )
    }
}
