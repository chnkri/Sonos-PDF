package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appNameMatchesSonosPdf() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Sonos PDF", context.getString(R.string.app_name))
    }

    @Test
    fun fullNavigationAndSampleImportCuj() {
        composeTestRule.waitForIdle()

        // 1. Library tab renders cleanly with Import & Sample buttons
        composeTestRule.onNodeWithTag("import_book_fab").assertIsDisplayed()
        composeTestRule.onNodeWithTag("try_sample_epub_button").assertIsDisplayed()

        // 2. Import genuine sample EPUB through real parser + Room DB
        composeTestRule.onNodeWithTag("try_sample_epub_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 8_000L) {
            composeTestRule.onAllNodesWithTag("library_search_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Around the World in Eighty Days").assertIsDisplayed()

        // 3. Switch to Studio tab and verify Smart Cleanup toggle
        composeTestRule.onNodeWithTag("nav_studio").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("smart_cleanup_switch").assertIsDisplayed()

        // 4. Switch to Voices tab and verify Google TTS engine & controls
        composeTestRule.onNodeWithTag("nav_voices").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speech_rate_slider").assertIsDisplayed()
        composeTestRule.onNodeWithTag("voice_pitch_slider").assertIsDisplayed()
        composeTestRule.onNodeWithTag("install_google_voices_button").assertIsDisplayed()
    }
}
