package dev.mufasaxz.freefall.control

import org.junit.Assert.*
import org.junit.Test

class ChatRequestTest {
    @Test
    fun standaloneChatAcceptsOnlyValidatedText() {
        fun result(action: AgentAction) = ChatRequest.answer(PlannerResult(action = action))
        assertEquals("Hello!", result(AgentAction.Answer("Hello!")))
        assertNull(result(AgentAction.Open("Settings")))
        assertNull(result(AgentAction.Answer("Hello!", 1)))
        assertNull(result(AgentAction.Answer(" ")))
        assertNull(
            ChatRequest.answer(
                PlannerResult(error = PlannerError.LIMIT, action = AgentAction.Answer("Hello!"))
            )
        )
    }
}
