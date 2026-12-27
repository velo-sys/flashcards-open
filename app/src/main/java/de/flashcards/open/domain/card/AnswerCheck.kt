package de.flashcards.open.domain.card

import de.flashcards.open.domain.text.TextDecoding
import java.math.BigDecimal
import kotlin.math.max
import kotlin.math.min

/**
 * Compares a typed answer against the expected one. The result is only a suggestion: the final
 * grade is given by the user, who can overrule it.
 */
object AnswerCheck {

    /**
     * Ignored characters. Listed one by one on purpose: `\p{Punct}` covers `+ < = > ^ | ~` on the JVM
     * but not on Android, so tests and device would disagree.
     */
    private const val IGNORED = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~„“”‚‘’»«›‹…–—−"
    private const val MINUS = "-–−"
    private val SPACE = Regex("""\s+""")

    /**
     * Case, punctuation and repeated whitespace do not matter for the comparison – except where
     * punctuation carries the meaning: a minus in front of a number (`-5`), a trailing `+` or `#`
     * (`C++`, `C#`, `Na+`) and answers made of symbols only (`&&`).
     */
    fun normalize(s: String): String {
        val text = TextDecoding.nfc(s).lowercase().trim()
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c !in IGNORED) {
                out.append(c); i++; continue
            }
            if (i == 0 && c in MINUS && text.getOrNull(1)?.isDigit() == true) {
                out.append('-'); i++; continue
            }
            var end = i
            while (end < text.length && (text[end] == '+' || text[end] == '#')) end++
            val suffix = end > i && i > 0 && text[i - 1].isLetterOrDigit() &&
                text.getOrNull(end)?.isLetterOrDigit() != true
            if (suffix) {
                out.append(text, i, end); i = end
            } else {
                out.append(' '); i++
            }
        }
        return out.replace(SPACE, " ").trim().ifEmpty { text.replace(SPACE, "") }
    }

    private val NUMBER = Regex("""[-–−+]?\d[\d., ]*""")
    /** Number, date, range or address, followed by a unit without digits. */
    private val WITH_UNIT = Regex("""([-–−+]?\d(?:[\d.,:/ –−-]*\d)?)(\D*)""")
    private val GROUPED = Regex("""\d{1,3}(?:([., ])\d{3})(?:\1\d{3})*""")
    private val DECIMAL = Regex("""\d+(?:[.,]\d+)?""")
    private val GROUPED_DECIMAL = Regex("""(\d{1,3}(?:\.\d{3})+),(\d+)|(\d{1,3}(?:,\d{3})+)\.(\d+)""")

    /** Every value [s] can stand for: `1.900` is 1900 in German and 1.9 in English notation. */
    private fun values(s: String): List<BigDecimal> {
        val text = s.trim()
        if (!NUMBER.matches(text)) return emptyList()
        val negative = text[0] in MINUS
        val body = text.trimStart('-', '–', '−', '+').trim()
        val found = ArrayList<String>()
        if (DECIMAL.matches(body)) found += body.replace(',', '.')
        if (GROUPED.matches(body)) found += body.filter { it.isDigit() }
        GROUPED_DECIMAL.matchEntire(body)?.let { m ->
            val (a, b, c, d) = m.destructured
            found += (a + c).filter { it.isDigit() } + "." + b + d
        }
        return found.map { BigDecimal(it).let { v -> if (negative) v.negate() else v } }
    }

    /**
     * Numbers have no typos: `26` is not “almost” `25`, with or without a unit behind it. `null` if
     * one side is not a number, or if only the unit differs.
     */
    private fun sameNumber(given: String, target: String): Boolean? {
        val (a, unitA) = WITH_UNIT.matchEntire(given.trim())?.destructured ?: return null
        val (b, unitB) = WITH_UNIT.matchEntire(target.trim())?.destructured ?: return null
        val wanted = values(b)
        val same = normalize(a) == normalize(b) || values(a).any { g -> wanted.any { it.compareTo(g) == 0 } }
        return if (!same) false else if (normalize(unitA) == normalize(unitB)) true else null
    }

    /**
     * @param expected the expected answer (the card's back)
     * @param alternatives further accepted answers (the card's `options` column)
     */
    fun grade(input: String, expected: String, alternatives: List<String> = emptyList()): SelfGrade {
        val given = normalize(input)
        if (given.isEmpty()) return SelfGrade.WRONG
        val accepted = (listOf(expected) + alternatives).filter { normalize(it).isNotEmpty() }
        // Without an expected answer there is nothing to check – the user decides
        if (accepted.isEmpty()) return SelfGrade.PARTIAL
        if (accepted.any { normalize(it) == given || sameNumber(input, it) == true }) return SelfGrade.CORRECT
        val partial = accepted.any { answer ->
            val target = normalize(answer)
            sameNumber(input, answer) != false &&
                (distance(given, target) <= tolerance(target.length) ||
                    given.length >= 3 && (target.contains(given) || given.contains(target)))
        }
        return if (partial) SelfGrade.PARTIAL else SelfGrade.WRONG
    }

    /**
     * Allowed typos: one per eight characters of the expected answer, at least one. Answers of one or
     * two characters have none: `C` is a different answer than `B`, not a typo.
     */
    private fun tolerance(length: Int): Int = if (length < 3) 0 else max(1, length / 8)

    /**
     * Distance between two strings (Damerau-Levenshtein, optimal string alignment). Swapped
     * neighbours count as a single error – “Mississipip” is a typo, “Missouri” a different answer.
     */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var d = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d = min(d, prev2[j - 2] + 1)
                }
                cur[j] = d
            }
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
