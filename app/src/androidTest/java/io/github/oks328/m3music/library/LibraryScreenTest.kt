package io.github.oks328.m3music.library

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.oks328.m3music.music.SearchState
import io.github.oks328.m3music.playback.PlaybackState
import io.github.oks328.m3music.ui.MusicScreen
import io.github.oks328.m3music.ui.theme.M3MusicTheme
import org.junit.Rule
import org.junit.Test

class LibraryScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun libraryOffersYouTubeMusicAndDownloads() {
        compose.setContent {
            M3MusicTheme {
                MusicScreen(SearchState(), PlaybackState(connected = true), {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("YouTube Music").assertIsDisplayed()
        compose.onNodeWithText("On device", ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("Downloads").performClick()
        compose.onNodeWithText("Downloaded Songs").assertIsDisplayed()
    }
}
