package com.zero.todo.core.common

import java.text.Normalizer
import java.util.Locale

/** Token indices, rather than offsets, also work after 9 becomes 10. A year of -1 is optional. */
data class InstallmentRule(val year: Int, val period: Int, val total: Int)
data class SavedInstallmentRule(val template: String, val rule: InstallmentRule)
data class InstallmentPreview(val next: String, val previousYear: String?)

class InstallmentTitle(val title: String) {
    private val numbers = digits.findAll(title).toList()
    val hasNumbers get() = numbers.isNotEmpty()
    val labels get() = numbers.map { match ->
        title.substring(maxOf(0, match.range.first - 8), match.range.first) +
            "〔" + match.value + "〕" +
            title.substring(match.range.last + 1, minOf(title.length, match.range.last + 9))
    }

    private fun before(i: Int) = comparable(title.substring(0, numbers[i].range.first))
    private fun after(i: Int) = comparable(title.substring(numbers[i].range.last + 1))
    private fun value(i: Int) = numbers.getOrNull(i)?.value?.toIntOrNull()
    private fun isYear(i: Int) = yearPrefix.containsMatchIn(before(i)) || yearSuffix.containsMatchIn(after(i))
    fun isPeriod(i: Int) = i in numbers.indices && (periodPrefix.containsMatchIn(before(i)) || periodSuffix.containsMatchIn(after(i)))

    fun explicitTotal(period: Int): Int? {
        if (period !in numbers.indices || period + 1 !in numbers.indices) return null
        val between = title.substring(numbers[period].range.last + 1, numbers[period + 1].range.first)
        return value(period + 1).takeIf { totalSeparator.matches(between) }
    }

    fun suggest(saved: List<SavedInstallmentRule>): InstallmentRule {
        saved.firstOrNull { template(it.rule) == it.template }?.let { return it.rule }
        val year = numbers.indices.filter(::isYear).singleOrNull()
            ?: numbers.indices.filter { value(it) in 1900..2099 }.singleOrNull() ?: -1
        val candidates = numbers.indices.filter { it != year && isPeriod(it) }
        val period = candidates.singleOrNull() ?: if (candidates.isEmpty()) {
            numbers.indices.filter { it != year && explicitTotal(it) != null }.singleOrNull()
        } else null
        val ordinal = period ?: -1
        return InstallmentRule(year, ordinal, explicitTotal(ordinal) ?: 0)
    }

    private fun replace(rule: InstallmentRule, year: String, period: String): String = buildString {
        var start = 0
        numbers.forEachIndexed { i, match ->
            append(title, start, match.range.first)
            append(when (i) { rule.period -> period; rule.year -> year; else -> match.value })
            start = match.range.last + 1
        }
        append(title, start, title.length)
    }

    fun template(rule: InstallmentRule): String? {
        if (rule.period !in numbers.indices || rule.year !in -1 until numbers.size || rule.year == rule.period) return null
        return replace(rule, "{year}", "{period}")
    }

    fun comparableOccurrence(rule: InstallmentRule): String {
        val period = value(rule.period) ?: return comparable(title)
        val year = value(rule.year)?.toString().orEmpty()
        return comparable(replace(rule, year, period.toString()))
    }

    private fun formatted(i: Int, n: Int, shortYear: Boolean = false): String {
        val old = numbers[i].value
        val padded = if (shortYear || old.length > 1 && old.first().digitToInt() == 0) old.length else 1
        val raw = n.toString().padStart(padded, '0')
        return if (old.first() in '０'..'９') raw.map { '０' + it.digitToInt() }.joinToString("") else raw
    }

    fun preview(rule: InstallmentRule): InstallmentPreview? {
        val current = value(rule.period) ?: return null
        if (template(rule) == null || current !in 1..rule.total || rule.total !in 1..9999) return null
        val explicit = explicitTotal(rule.period)
        if (explicit != null && (rule.total != explicit || rule.year == rule.period + 1)) return null
        val rollover = current == rule.total
        val period = formatted(rule.period, if (rollover) 1 else current + 1)
        if (rule.year < 0) {
            val next = replace(rule, "", period)
            return InstallmentPreview(next, null).takeUnless { next == title }
        }
        val year = value(rule.year) ?: return null
        if (year !in 0..9999) return null
        val short = numbers[rule.year].value.length == 2 && !era.containsMatchIn(before(rule.year))
        val nextYear = year + if (rollover) 1 else 0
        fun render(y: Int) = replace(rule, formatted(rule.year, if (short) Math.floorMod(y, 100) else y, short), period)
        if (!short && nextYear > 9999) return null
        return InstallmentPreview(render(nextYear), if (nextYear > 1 || short) render(nextYear - 1) else null)
    }

    companion object {
        private val digits = Regex("[0-9０-９]+")
        private val era = Regex("(?:令和|平成|昭和)\\s*$")
        private val yearPrefix = Regex("""(?:\bFY\.?|令和|平成|昭和)\s*$""", RegexOption.IGNORE_CASE)
        private val yearSuffix = Regex("""^\s*(?:年度?|년도|년)""")
        private val periodPrefix = Regex("""(?:\b(?:instal+ment|inst|payment|pmt|period|round|quarter|term|part|q)\.?\s*(?:no\.?\s*)?|第\s*|제\s*|[#＃]\s*)$""", RegexOption.IGNORE_CASE)
        private val periodSuffix = Regex("""^\s*(?:期|次|回|회차|회|차)""")
        private val totalSeparator = Regex("""\s*(?:[/／]|of)\s*""", RegexOption.IGNORE_CASE)

        fun comparable(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT)
    }
}
