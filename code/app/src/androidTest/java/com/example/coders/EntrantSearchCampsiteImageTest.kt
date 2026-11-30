/**
 * Exercises campsite listing images on the entrant search screen against the connected
 * Firestore project.
 *
 * Outstanding issues: None.
 */
package com.example.coders

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.coders.ui.screens.EntrantSearchScreen
import com.example.coders.ui.theme.CodersTheme
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

// The following test class was added using Anthropic, Claude Code, "Show campsite images on the
// entrant search screen, left of the campsite details with the QR code on the right", 2026-11-29.
/**
 * Verifies a campsite's listing image appears on its search result card, to the left of the
 * campsite details with the QR code on the right, and that a placeholder is replaced live once
 * an image is uploaded.
 */
@RunWith(AndroidJUnit4::class)
class EntrantSearchCampsiteImageTest {

    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    private val firestore = Firebase.firestore
    private val ownerId = UUID.randomUUID().toString()
    private val campsiteId = UUID.randomUUID().toString()
    private val campsiteName = "Search Image Test ${UUID.randomUUID().toString().take(8)}"
    private val campsiteDocument = firestore.collection("campsites").document(campsiteId)
    private val imageDocument = firestore.collection("images")
        .document(CampsiteListingImageRepo.campsiteImageId(campsiteId))

    private val imageDescription = "Campsite image for $campsiteName"
    private val placeholderDescription = "No image for $campsiteName"

    @get:Rule
    val testRule: TestRule = freshSessionRule(composeTestRule)

    /** Removes the campsite and image documents created by this test instance. */
    @After
    fun cleanUpFirebaseTestRecords() {
        await(imageDocument.delete())
        await(campsiteDocument.delete())
    }

    /**
     * Waits for a Firebase task or fails after the test timeout.
     *
     * @param task The Firebase task to await.
     * @return The completed task result.
     */
    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    /** Saves a campsite owned by someone other than the (signed-out) viewer. */
    private fun seedCampsite() {
        await(
            campsiteDocument.set(
                Campsite(
                    id = campsiteId,
                    name = campsiteName,
                    location = "Jasper, AB",
                    description = "Seeded for the entrant search image UI test.",
                    capacity = 4,
                    mapLocation = "52.8737,-118.0814",
                    campOwnerId = ownerId
                )
            )
        )
    }

    /** Saves the campsite's listing image using the production image-record helper. */
    private fun seedImage() {
        await(
            imageDocument.set(
                CampsiteListingImageRepo.campsiteImageRecord(campsiteId, ownerId, tinyJpegDataUrl())
            )
        )
    }

    /** Renders the production search screen and narrows the results to the seeded campsite. */
    private fun showSearchScreenForSeededCampsite() {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent {
                CodersTheme {
                    val navController = rememberNavController()
                    NavHost(navController = navController, startDestination = "entrantsearch") {
                        composable("entrantsearch") { EntrantSearchScreen(navController) }
                    }
                }
            }
        }
        composeTestRule.onNodeWithTag("entrantSearchInput").performTextInput(campsiteName)
    }

    /**
     * Waits until a node with [description] is shown on the search screen.
     *
     * @param description The content description to wait for.
     */
    private fun waitForContentDescription(description: String) {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodesWithContentDescription(description, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Confirms a stored image is drawn left of the campsite details, with the QR code right. */
    @Test
    fun campsiteWithImage_showsImageLeftOfDetailsAndQrCodeOnRight() {
        seedCampsite()
        seedImage()
        showSearchScreenForSeededCampsite()

        waitForContentDescription(imageDescription)
        composeTestRule.onNodeWithContentDescription(placeholderDescription, useUnmergedTree = true)
            .assertDoesNotExist()

        val image = composeTestRule
            .onNodeWithTag("campsiteSearchImage_$campsiteId", useUnmergedTree = true)
            .getBoundsInRoot()
        val details = composeTestRule
            .onNodeWithTag("campsiteSearchDetails_$campsiteId", useUnmergedTree = true)
            .getBoundsInRoot()
        val qrCode = composeTestRule
            .onNodeWithContentDescription("QR code for $campsiteName", useUnmergedTree = true)
            .getBoundsInRoot()

        assertTrue(
            "The campsite image should be left of the campsite details",
            image.right <= details.left
        )
        assertTrue(
            "The QR code should be right of the campsite details",
            details.right <= qrCode.left
        )
        assertTrue(
            "The image, details, and QR code should share one row",
            image.top < details.bottom && details.top < image.bottom &&
                qrCode.top < details.bottom && details.top < qrCode.bottom
        )
    }

    /** Confirms a campsite with no image shows a placeholder that is replaced once one is saved. */
    @Test
    fun campsiteWithoutImage_showsPlaceholderUntilImageIsUploaded() {
        seedCampsite()
        showSearchScreenForSeededCampsite()

        waitForContentDescription(placeholderDescription)
        composeTestRule.onNodeWithContentDescription(imageDescription, useUnmergedTree = true)
            .assertDoesNotExist()

        seedImage()

        waitForContentDescription(imageDescription)
        composeTestRule.onNodeWithContentDescription(placeholderDescription, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    /**
     * Creates a small valid JPEG data URL for the Firestore-backed UI test.
     *
     * @return A decodable JPEG data URL.
     */
    private fun tinyJpegDataUrl(): String {
        val bytes = ByteArrayOutputStream()
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.GREEN)
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, bytes)) {
                "Unable to encode the test JPEG."
            }
        } finally {
            bitmap.recycle()
        }
        return jpegBytesToDataUrl(bytes.toByteArray())
    }
}
