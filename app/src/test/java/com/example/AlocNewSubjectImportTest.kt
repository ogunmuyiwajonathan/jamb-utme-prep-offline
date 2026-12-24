package com.example

import com.example.data.remote.AlocApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies bundled pack rows for the three added subjects survive parsing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlocNewSubjectImportTest {

    private fun sampleJson(rawSubject: String) = """
        {
          "data": [
            {
              "id": "q1",
              "question": "Sample question for $rawSubject?",
              "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
              "answer": "a",
              "examyear": "2020",
              "subject": "$rawSubject",
              "section": "",
              "solution": "Because A is correct."
            }
          ]
        }
    """.trimIndent()

    @Test
    fun newSubjectsAreAcceptedFromBundledRawSubjectNames() {
        val client = AlocApiClient()
        val cases = listOf(
            "crk" to "Christian Religious Knowledge",
            "government" to "Government",
            "literature" to "Literature in English"
        )
        cases.forEach { (slug, rawSubject) ->
            val batch = client.parseAlocResponse(
                rawJson = sampleJson(rawSubject),
                subjectSlug = slug,
                requestedYear = 2020,
                minYear = 2001
            )
            assertEquals("$slug should keep its row", 1, batch.questions.size)
            assertEquals(slug, batch.questions.first().subject)
            assertTrue(batch.questions.first().id.startsWith("aloc_${slug}_"))
        }
    }

    @Test
    fun unknownRawSubjectFallsBackToRequestedSlug() {
        val client = AlocApiClient()
        val batch = client.parseAlocResponse(
            rawJson = sampleJson("Unrecognised Subject"),
            subjectSlug = "crk",
            requestedYear = 2020,
            minYear = 2001
        )
        assertEquals(1, batch.questions.size)
        assertEquals("crk", batch.questions.first().subject)
    }
}
