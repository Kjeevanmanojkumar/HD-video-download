package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.DownloaderRepository
import com.example.model.DownloadStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app_name matches HD Video Pro and queue survives crash recovery`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("HD Video Pro", appName)

        val db = AppDatabase.getInstance(context)
        val repo = DownloaderRepository(db)
        val insertedId = repo.insertTask(
            DownloadTaskEntity(
                url = "https://example.com/sample_recovery.mp4",
                normalizedUrl = "https://example.com/sample_recovery.mp4",
                title = "sample_recovery.mp4",
                sourceSite = "example.com",
                status = DownloadStatus.DOWNLOADING.name,
            )
        )
        repo.recoverInterruptedQueue()
        val recovered = repo.getTaskById(insertedId)
        assertEquals(DownloadStatus.PAUSED, recovered?.statusEnum)
        repo.deleteTask(insertedId)
    }

    @Test
    fun `downloader UI renders primary input and controls`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("downloader_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("add_and_download_button").assertIsDisplayed()
        composeRule.onNodeWithTag("downloader_list").performScrollToNode(hasTestTag("start_all_button"))
        composeRule.onNodeWithTag("start_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("start_all_button").performClick()
        assertTrue(true)
    }
}
