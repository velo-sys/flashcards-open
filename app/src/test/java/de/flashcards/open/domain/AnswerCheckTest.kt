package de.flashcards.open.domain

import de.flashcards.open.domain.card.AnswerCheck
import de.flashcards.open.domain.card.Matching
import de.flashcards.open.domain.card.SelfGrade
import org.junit.Assert.assertEquals
import org.junit.Test

/** Found with real course decks: numbers, signs and symbols that used to be graded wrongly. */
class AnswerCheckTest {

    private fun grade(input: String, expected: String, vararg more: String) =
        AnswerCheck.grade(input, expected, more.toList())

    @Test fun `a different number is wrong, not partly right`() {
        assertEquals(SelfGrade.WRONG, grade("26", "25"))
        assertEquals(SelfGrade.WRONG, grade("60000", "30000"))
        assertEquals(SelfGrade.WRONG, grade("26", "25", "25 %"))
        assertEquals(SelfGrade.WRONG, grade("4 days", "3 days"))
        assertEquals(SelfGrade.WRONG, grade("10.0.0.2", "10.0.0.1"))
        assertEquals(SelfGrade.WRONG, grade("4.10.1990", "3.10.1990"))
    }

    @Test fun `one or two characters leave no room for a typo`() {
        assertEquals(SelfGrade.WRONG, grade("C", "B"))
        assertEquals(SelfGrade.WRONG, grade("Na", "Ne"))
        assertEquals(SelfGrade.CORRECT, grade("b", "B"))
        assertEquals(SelfGrade.PARTIAL, grade("Hais", "Haus"))
    }

    @Test fun `the sign counts`() {
        assertEquals(SelfGrade.WRONG, grade("-25", "25"))
        assertEquals(SelfGrade.WRONG, grade("25", "-25"))
        assertEquals(SelfGrade.WRONG, grade("-25 %", "25 %"))
        assertEquals(SelfGrade.CORRECT, grade("−25", "-25"))
    }

    @Test fun `the same number in another notation is correct`() {
        assertEquals(SelfGrade.CORRECT, grade("30.000", "30000"))
        assertEquals(SelfGrade.CORRECT, grade("30 000", "30000"))
        assertEquals(SelfGrade.CORRECT, grade("2.5", "2,5"))
        assertEquals(SelfGrade.CORRECT, grade("1.234,50", "1,234.5"))
        assertEquals(SelfGrade.CORRECT, grade("25%", "25"))
        assertEquals(SelfGrade.CORRECT, grade("1914–1918", "1914-1918"))
        assertEquals(SelfGrade.WRONG, grade("25", "2,5"))
    }

    @Test fun `text keeps its tolerance`() {
        assertEquals(SelfGrade.CORRECT, grade("paris!", "Paris"))
        assertEquals(SelfGrade.CORRECT, grade("black box", "Black-Box"))
        assertEquals(SelfGrade.PARTIAL, grade("Mississipip", "Mississippi"))
        assertEquals(SelfGrade.WRONG, grade("Rom", "Paris"))
    }

    @Test fun `symbols that carry the meaning are kept`() {
        assertEquals(SelfGrade.CORRECT, grade("^", "^"))
        assertEquals(SelfGrade.WRONG, grade("%%%", "^"))
        assertEquals(SelfGrade.CORRECT, grade("c++", "C++"))
        assertEquals(false, AnswerCheck.normalize("C") == AnswerCheck.normalize("C#"))
        assertEquals(AnswerCheck.normalize("5+3"), AnswerCheck.normalize("5 + 3"))
    }

    private fun solved(back: String): Pair<Int, SelfGrade> {
        val board = Matching.build(back, "", 1)
        val right = board.items.indices.associateWith { board.targets.indexOf(board.solution[it]) }
        return board.targets.size to Matching.grade(board, right)
    }

    @Test fun `targets made of symbols can be matched`() {
        assertEquals(3 to SelfGrade.CORRECT, solved("and => && | not => ! | xor => ^"))
        assertEquals(3 to SelfGrade.CORRECT, solved("Ritchie => C | Stroustrup => C++ | Microsoft => C#"))
        assertEquals(2 to SelfGrade.CORRECT, solved("deposit => 5 | withdrawal => -5"))
    }

    @Test fun `a term may contain an equals sign`() {
        assertEquals(
            listOf(Matching.MatchPair("x = 5", "five"), Matching.MatchPair("y", "six")),
            Matching.pairs("x = 5 => five | y = six"),
        )
    }
}
