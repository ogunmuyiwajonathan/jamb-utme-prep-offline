package com.example

import com.example.data.ai.StudentContext
import com.example.data.local.MistakeSubjectTuple
import com.example.data.local.MistakeTopicTuple
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentContextTest {

    @Test
    fun promptBlockNamesWeakTopicsMistakesAndSubjects() {
        val ctx = StudentContext.from(
            studentName = "Ada",
            targetScore = 300,
            subjects = listOf("english", "mathematics", "chemistry", "physics"),
            mistakeTopics = listOf(
                MistakeTopicTuple("biology", "Cell Structure", 5),
                MistakeTopicTuple("chemistry", "Electrolysis", 3)
            ),
            mistakeSubjects = listOf(
                MistakeSubjectTuple("biology", 14),
                MistakeSubjectTuple("chemistry", 6)
            ),
            history = emptyList()
        )

        val block = ctx.toPromptBlock()
        assertTrue(ctx.hasEvidence)
        assertTrue(block.contains("Name: Ada | Target UTME score: 300"))
        assertTrue(block.contains("Biology · Cell Structure (5)"))
        assertTrue(block.contains("Chemistry · Electrolysis (3)"))
        assertTrue(block.contains("Biology 14, Chemistry 6"))
        assertTrue(block.contains("Use of English"))
        assertFalse(block.contains("No practice history yet"))
    }

    @Test
    fun emptyHistoryIsReportedAsNoHistoryYet() {
        val ctx = StudentContext.from(
            studentName = "",
            targetScore = 280,
            subjects = emptyList(),
            mistakeTopics = emptyList(),
            mistakeSubjects = emptyList(),
            history = emptyList()
        )

        val block = ctx.toPromptBlock()
        assertFalse(ctx.hasEvidence)
        assertTrue(block.contains("Name: Student"))
        assertTrue(block.contains("No practice history yet"))
    }

    @Test
    fun zeroCountMistakeRowsAreDropped() {
        val ctx = StudentContext.from(
            studentName = "Ada",
            targetScore = 250,
            subjects = listOf("english"),
            mistakeTopics = listOf(MistakeTopicTuple("chemistry", "", 4)),
            mistakeSubjects = listOf(
                MistakeSubjectTuple("physics", 0),
                MistakeSubjectTuple("english", 2)
            ),
            history = emptyList()
        )

        assertEquals(listOf("Use of English" to 2), ctx.unmasteredBySubject)
        assertTrue(ctx.weakestTopics.isEmpty())
    }
}
