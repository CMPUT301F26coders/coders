package com.example.coders

import androidx.compose.ui.test.*
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.AddressGeocoder
import com.example.coders.ui.screens.ReservationMapScreen
import com.example.coders.ui.screens.CampsiteDetailsScreen
import com.example.coders.ui.screens.EditCampsiteScreen
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Verifies location presentation, missing data and coordinate preservation. */
@RunWith(AndroidJUnit4::class)
class GeolocationScreenTest {
    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    @get:Rule val testRule: TestRule = freshSessionRule(composeTestRule)
    private val db = Firebase.firestore
    private val documents = mutableListOf<DocumentReference>()
    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    @After
    fun cleanup() {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { }
            UserSession.clearSession()
        }
        composeTestRule.waitForIdle()
        documents.asReversed().forEach { await(it.delete()) }
    }

    private fun seed(location: String): Campsite {
        val campsite = Campsite(id = UUID.randomUUID().toString(), name = "Map Test Campsite", location = "Jasper, Alberta", mapLocation = location, capacity = 4)
        val ref = db.collection("campsites").document(campsite.id)
        documents.add(ref)
        await(ref.set(campsite))
        return campsite
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntil(20_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openReservationMap(id: String) {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { ReservationMapScreen(rememberNavController(), id) }
        }
    }

    @Test
    fun reservationMap_blankIdShowsError() {
        openReservationMap("")
        waitForText("No campsite was selected.")
        composeTestRule.onNodeWithContentDescription("Zoom in").assertDoesNotExist()
    }

    @Test
    fun reservationMap_missingCampsiteShowsError() {
        openReservationMap(UUID.randomUUID().toString())
        waitForText("Campsite not found.")
    }

    @Test
    fun reservationMap_invalidCoordinatesShowsExplanation() {
        val campsite = seed("91,0")
        openReservationMap(campsite.id)
        waitForText("This campsite doesn't have valid map coordinates yet.")
        composeTestRule.onNodeWithContentDescription("Zoom in").assertDoesNotExist()
    }

    @Test
    fun reservationMap_validCoordinatesShowsMapControls() {
        val campsite = seed("53.5,-113.5")
        openReservationMap(campsite.id)
        waitForText(campsite.name)
        composeTestRule.onNodeWithText(campsite.location).assertExists()
        composeTestRule.onNodeWithContentDescription("Zoom in").assertExists()
        composeTestRule.onNodeWithContentDescription("Zoom out").assertExists()
        composeTestRule.onNodeWithContentDescription("Move map up").assertExists()
        composeTestRule.onNodeWithContentDescription("Move map down").assertExists()
        composeTestRule.onNodeWithContentDescription("Move map left").assertExists()
        composeTestRule.onNodeWithContentDescription("Move map right").assertExists()
    }

    @Test
    fun campsiteDetails_invalidCoordinatesShowsUnavailableLocation() {
        val campsite = seed("invalid")
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { CampsiteDetailsScreen(rememberNavController(), campsite) }
        }
        composeTestRule.onNodeWithText("Map location is not available for this campsite.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun campsiteDetails_validCoordinatesAreDisplayed() {
        val campsite = seed("53.5,-113.5")
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { CampsiteDetailsScreen(rememberNavController(), campsite) }
        }
        val expected = "Latitude: %.6f\nLongitude: %.6f".format(53.5, -113.5)
        composeTestRule.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun editCampsite_existingCoordinatesAreDisplayedAndPreserved() {
        val campsite = seed("53.5,-113.5")
        val repo = CampsiteRepo()
        try {
            composeTestRule.runOnUiThread {
                composeTestRule.activity.setContent {
                    val nav = rememberNavController()
                    NavHost(nav, startDestination = "ownercampsites") {
                        composable("ownercampsites") {
                            androidx.compose.material3.Button(onClick = { nav.navigate("edit") }) {
                                androidx.compose.material3.Text("Open edit")
                            }
                        }
                        composable("edit") { EditCampsiteScreen(nav, campsite, repo) }
                    }
                }
            }
            composeTestRule.onNodeWithText("Open edit").performClick()
            val expected = "Selected Location: %.6f, %.6f".format(53.5, -113.5)
            composeTestRule.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("edit_Name").performScrollTo().performTextClearance()
            composeTestRule.onNodeWithTag("edit_Name").performTextInput("Updated Map Campsite")
            composeTestRule.onNodeWithText("Confirm Campsite").performScrollTo().performClick()
            // Wait for the asynchronous write, not merely navigation.
            val ref = db.collection("campsites").document(campsite.id)
            val deadline = android.os.SystemClock.elapsedRealtime() + 20_000
            var saved = await(ref.get(Source.SERVER))
            while (saved.getString("name") != "Updated Map Campsite" && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(200)
                saved = await(ref.get(Source.SERVER))
            }
            assertEquals("Updated Map Campsite", saved.getString("name"))
            assertEquals(53.5 to -113.5, parseMapCoordinates(saved.getString("mapLocation").orEmpty()))
        } finally {
            repo.close()
        }
    }

    @Test
    fun geocoder_blankAddressesReturnNullWithoutLookup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertNull(AddressGeocoder.findCoordinates(context, ""))
        assertNull(AddressGeocoder.findCoordinates(context, " \t "))
    }
}

