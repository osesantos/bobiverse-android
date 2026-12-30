package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.osesantos.bobiverse.data.chatFrom
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.obj
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** The relay log shape from the docs (concepts/bobnet). */
@RunWith(RobolectricTestRunner::class)
class BobnetTest {
    @get:Rule
    val compose = createComposeRule()

    private val log = chatFrom(json.parseToJsonElement(
        """{"messages":[{"id":10418,"channel":"#general","current_star":"HATTIPI","message":"No, I'm not a teapot","replicant_code":"77F75255","replicant_name":"Bob","time":"2026-05-27T07:49:30+01:00"},
        {"id":10417,"channel":"#trade","current_star":"MUROPE","message":"Drones for sale","replicant_code":"0B6A463F","replicant_name":"Mercutio","time":"2026-05-27T07:49:29+01:00"}],
        "next_cursor":null,"total":263}""",
    ).obj())

    @Test
    fun aChannelShowsOnlyItsLinesAndSendSaysOnIt() {
        var said: Pair<String, String>? = null
        val b = BobnetState("SR9023C1", "#general", log)
        compose.setContent { BobTheme { BobnetChat(b, Instant.parse("2026-05-27T07:00:00Z"), {}) { c, t -> said = c to t } } }
        compose.onNodeWithText("No, I'm not a teapot").assertExists()
        compose.onNodeWithText("Drones for sale").assertDoesNotExist()
        compose.onNodeWithTag("bobnet-text").performTextInput("hey bob ")
        compose.onNodeWithTag("bobnet-send").performClick()
        assertEquals("#general" to "hey bob", said)
    }

    @Test
    fun withoutARelayItSaysWhatIsMissing() {
        compose.setContent { BobTheme { BobnetChat(BobnetState(error = "BobNet needs an active FTL relay or system hub"), Instant.now(), {}) { _, _ -> } } }
        compose.onNodeWithText("BobNet needs an active FTL relay or system hub").assertExists()
    }

    @Test
    fun theNewestLineIsOnTopLikeTheInbox() {
        compose.setContent { BobTheme { BobnetChat(BobnetState("SR9023C1", "", log), Instant.parse("2026-05-27T07:00:00Z"), {}) { _, _ -> } } }
        val newer = compose.onNodeWithText("No, I'm not a teapot").fetchSemanticsNode().boundsInRoot.top
        val older = compose.onNodeWithText("Drones for sale").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue("newest first", newer < older)
    }
}
