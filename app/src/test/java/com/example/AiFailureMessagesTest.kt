package com.example

import com.example.data.remote.AiFailureKind
import com.example.data.remote.studentFacingAiFailureMessage
import com.example.data.remote.toStudentFacingAiMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AiFailureMessagesTest {

    @Test
    fun `network exceptions become the offline message never the raw host text`() {
        val offline = studentFacingAiFailureMessage(AiFailureKind.NETWORK)
        assertEquals(offline, UnknownHostException("Unable to resolve host \"api.openrouter.ai\": No address associated with hostname").toStudentFacingAiMessage())
        assertEquals(offline, IOException("timeout").toStudentFacingAiMessage())
        assertEquals(offline, SocketTimeoutException("failed to connect to /10.0.0.1 (port 443)").toStudentFacingAiMessage())
    }

    @Test
    fun `technical looking runtime messages are replaced with the generic message`() {
        val generic = studentFacingAiFailureMessage(AiFailureKind.UNKNOWN)
        assertEquals(generic, RuntimeException("HTTP 500 from https://generativelanguage.googleapis.com").toStudentFacingAiMessage())
        assertEquals(generic, IllegalStateException("Expected BEGIN_OBJECT but was STRING at JSON line 1").toStudentFacingAiMessage())
        assertEquals(generic, RuntimeException("   ").toStudentFacingAiMessage())
        assertEquals(generic, RuntimeException().toStudentFacingAiMessage())
    }

    @Test
    fun `app authored plain language messages pass through unchanged`() {
        val friendly = "The AI key could not be used. Open Settings, check the API key, then try again."
        assertEquals(friendly, IllegalStateException(friendly).toStudentFacingAiMessage())
        assertEquals(
            "Enter an API key first.",
            IllegalStateException("Enter an API key first.").toStudentFacingAiMessage()
        )
    }
}
