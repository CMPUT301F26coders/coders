package com.example.coders

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.CampsiteMemoriesMapScreen
import com.example.coders.ui.theme.CodersTheme
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Tests the memories screen using isolated Firestore fixtures. */
@RunWith(AndroidJUnit4::class)
class CampsiteMemoriesMapTest {
    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    @get:Rule val testRule: TestRule = freshSessionRule(composeTestRule)
    private val db = Firebase.firestore
    private val documents = mutableListOf<DocumentReference>()
    private val email = "memories-${UUID.randomUUID()}@example.com"
    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    private fun seed(collection: String, id: String, value: Any) {
        val ref = db.collection(collection).document(id)
        documents.add(ref)
        await(ref.set(value))
    }

    private fun signIn(): String {
        composeTestRule.waitUntil(20_000) {
            composeTestRule.onAllNodesWithTag("firstNameInput").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("firstNameInput").performTextInput("Memory")
        composeTestRule.onNodeWithTag("lastNameInput").performTextInput("Test")
        composeTestRule.onNodeWithTag("emailInput").performTextInput(email)
        composeTestRule.onNodeWithTag("phoneInput").performTextInput("7801234567")
        composeTestRule.onNodeWithText(UserRole.NORMAL.name).performClick()
        composeTestRule.onNodeWithText("Sign Up").performClick()
        composeTestRule.waitUntil(20_000) {
            composeTestRule.onAllNodesWithContentDescription("My Stuff").fetchSemanticsNodes().isNotEmpty()
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return requireNotNull(runBlocking { AuthManager(context).getCurrentUserId() })
    }

    private fun campsite(coordinates: String): Campsite {
        val site = Campsite(name = "Memory Test Campsite", location = "Jasper, Alberta", mapLocation = coordinates, capacity = 4)
        seed("campsites", site.id, site)
        return site
    }

    private fun reservation(entrantId: String, campsiteId: String, status: ReservationStatus) {
        val record = Reservation(campsiteId = campsiteId, entrantIds = listOf(entrantId), status = status, dates = "2026-10-01 - 2026-10-03", guestNumber = 2)
        // Direct fixture write: no notification or conversation side effects.
        seed("reservation", record.id, record)
    }

    private fun openMap() {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent {
                CodersTheme { CampsiteMemoriesMapScreen(rememberNavController()) }
            }
        }
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntil(20_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun cleanup() {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { }
            UserSession.clearSession()
        }
        composeTestRule.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { AuthManager(context).clearUserId() }
        val profiles = await(db.collection("profiles").whereEqualTo("email", email).get())
        documents.asReversed().forEach { await(it.delete()) }
        profiles.documents.forEach { await(it.reference.delete()) }
    }

    @Test
    fun noReservations_showsEmptyMemories() {
        signIn()
        openMap()
        waitForText("You don't have any campsite memories yet.")
        composeTestRule.onNodeWithText("Campsite Memories").assertExists()
    }

    @Test
    fun nonPastReservations_doNotCountAsMemories() {
        val entrantId = signIn()
        val site = campsite("53.5,-113.5")
        listOf(ReservationStatus.Active, ReservationStatus.Pending, ReservationStatus.Cancelled, ReservationStatus.Rejected).forEach {
            reservation(entrantId, site.id, it)
        }
        openMap()
        waitForText("You don't have any campsite memories yet.")
    }

    @Test
    fun otherEntrantsPastReservations_areExcluded() {
        signIn()
        val site = campsite("53.5,-113.5")
        reservation(UUID.randomUUID().toString(), site.id, ReservationStatus.Past)
        openMap()
        waitForText("You don't have any campsite memories yet.")
    }

    @Test
    fun pastReservationWithInvalidCoordinates_showsExplanation() {
        val entrantId = signIn()
        val site = campsite("91,0")
        reservation(entrantId, site.id, ReservationStatus.Past)
        openMap()
        waitForText("Your past reservations don't have valid campsite map coordinates yet.")
    }

    @Test
    fun pastReservationWithMissingCampsite_showsExplanation() {
        val entrantId = signIn()
        reservation(entrantId, UUID.randomUUID().toString(), ReservationStatus.Past)
        openMap()
        waitForText("Your past reservations don't have valid campsite map coordinates yet.")
    }

    @Test
    fun pastReservationUpdates_areObserved() {
        val entrantId = signIn()
        val site = campsite("invalid")
        openMap()
        waitForText("You don't have any campsite memories yet.")
        reservation(entrantId, site.id, ReservationStatus.Past)
        waitForText("Your past reservations don't have valid campsite map coordinates yet.")
        composeTestRule.onNodeWithText("You don't have any campsite memories yet.").assertDoesNotExist()
    }
}
