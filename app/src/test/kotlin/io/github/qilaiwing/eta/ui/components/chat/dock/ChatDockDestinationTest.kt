package io.github.qilaiwing.eta.ui.components.chat.dock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDockDestinationTest {
    @Test
    fun destinationsKeepTheFixedFiveEntryOrder() {
        assertEquals(
            listOf(
                ChatDockDestination.Chat,
                ChatDockDestination.Skills,
                ChatDockDestination.Tasks,
                ChatDockDestination.Memory,
                ChatDockDestination.Library,
            ),
            ChatDockDestination.entries.toList(),
        )
    }

    @Test
    fun onlyChatStaysOnTheConversationPage() {
        assertTrue(ChatDockDestination.entries.filterNot { it.opensPanel } == listOf(ChatDockDestination.Chat))
        assertTrue(ChatDockDestination.entries.filter { it.opensPanel }.size == 4)
    }
}
