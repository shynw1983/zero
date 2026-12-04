package com.zero.todo.feature.taskdetail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownChecklistTest {
    @Test
    fun `quantities accept local units and leave dimensions intact`() {
        for ((text, name, amount) in listOf(
            Triple("牛すじ *2.5kg", "牛すじ", "2.5 kg"), Triple("牛バラ ＊３パック", "牛バラ", "3 パック"),
            Triple("Model 12 *2", "Model 12", "2"), Triple("Milk*2L", "Milk", "2 L"), Triple("양말 × ３켤레", "양말", "3 켤레"),
            Triple("保鲜袋 30×40cm *2盒", "保鲜袋 30×40cm", "2 盒")
        )) {
            val expected = ChecklistLabel(name, amount)
            assertEquals(expected, checklistLabel(text))
            assertEquals(expected, checklistLabel(expected.plainText()))
        }
        listOf("袋 30×40cm", "袋 30 × 40cm", "USB 3.0", "https://example.org/p*2", "Milk *many").forEach {
            assertEquals(ChecklistLabel(it), checklistLabel(it))
        }
    }

    @Test
    fun `batch entry and reordering preserve notes and code examples`() {
        val note = "Intro\r\n+ [X] Milk *2L\r\nParagraph\r\n~~~md\r\n- [ ] Example"
        val added = appendChecklistRows(note, "牛すじ *2kg\n\n- [x] 양말 *3켤레")
        assertEquals(listOf("Milk *2L", "牛すじ *2kg", "양말 *3켤레"), markdownChecklistItems(added).map { it.text })
        assertEquals(added.replace("+ [X] Milk *2L", "- [ ] 牛すじ *2kg").replace("Paragraph\r\n- [ ] 牛すじ *2kg", "Paragraph\r\n+ [X] Milk *2L"), moveChecklistRow(added, 3, -1))
        assertEquals(added, moveChecklistRow(added, 1, -1))
    }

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
