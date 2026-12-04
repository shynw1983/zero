package com.zero.todo.core.common

import org.junit.Assert.*
import org.junit.Test

class InstallmentTitleTest {
    @Test fun fourLanguageExamples() {
        val rows = requireNotNull(javaClass.getResourceAsStream("/installment-titles.tsv")).bufferedReader().readLines()
        rows.forEach { row ->
            val (source, total, next) = row.split('\t')
            val title = InstallmentTitle(source)
            val rule = title.suggest(emptyList()).copy(total = total.toInt())
            assertEquals(source, next, title.preview(rule)?.next)
        }
    }

    @Test fun manualRolesPersistOnlyForTheSameSeries() {
        val source = InstallmentTitle("Shop 77 · 26 · 04")
        val rule = InstallmentRule(1, 2, 4)
        assertNull(source.preview(source.suggest(emptyList())))
        assertEquals("Shop 77 · 27 · 01", source.preview(rule)?.next)
        assertEquals("Shop 77 · 26 · 01", source.preview(rule)?.previousYear)
        val saved = listOf(SavedInstallmentRule(source.template(rule)!!, rule))
        assertEquals(rule, InstallmentTitle("Shop 77 · 27 · 01").suggest(saved))
        assertNotEquals(rule, InstallmentTitle("Shop 78 · 27 · 01").suggest(saved))
        assertNull(source.preview(rule.copy(total = 2)))
        assertNull(source.preview(rule.copy(year = rule.period)))
        val fraction = InstallmentTitle("Tax 4/4")
        assertFalse(fraction.isPeriod(0))
        assertNull(fraction.preview(InstallmentRule(-1, 0, 6)))
    }
}
