package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.OwnerLotteryWaitlistScreen
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests lottery waitlist information, owner permissions,
 * entrant statuses, winner selection and navigation.
 */
@RunWith(AndroidJUnit4::class)
class OwnerLotteryWaitlistScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val db = Firebase.firestore

    private val context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private val authManager = AuthManager(context)

    private val createdDocuments =
        mutableListOf<DocumentReference>()

    /** Clears the saved session before each test. */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()
        }
    }

    /** Removes temporary test data after each test. */
    @After
    fun cleanUp() {
        runBlocking {
            authManager.clearUserId()
        }

        for (document in createdDocuments.reversed()) {
            Tasks.await(
                document.delete(),
                20,
                TimeUnit.SECONDS
            )
        }

        createdDocuments.clear()
    }

    /** Saves a temporary document in Firebase. */
    private fun saveDocument(
        collection: String,
        id: String,
        data: Any
    ) {
        val document = db.collection(collection).document(id)

        createdDocuments.add(document)

        Tasks.await(
            document.set(data),
            20,
            TimeUnit.SECONDS
        )
    }

    /** Creates a temporary user profile. */
    private fun createProfile(
        name: String,
        signIn: Boolean = false
    ): Profile {

        val profile = Profile(
            name = name,
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550199"
        )

        saveDocument("profiles", profile.id, profile)

        if (signIn) {
            runBlocking {
                authManager.saveUserId(profile.id)
            }
        }

        return profile
    }

    /** Synchronizes the clock for registration deadline tests. */
    private fun synchronizeClock() {
        runBlocking {
            assertTrue(
                "Unable to synchronize lottery clock.",
                LotteryClock.synchronize()
            )
        }
    }

    /** Creates a temporary lottery with configurable settings. */
    private fun createLottery(
        ownerId: String,
        entrants: List<String> = emptyList(),
        joinedDates: Map<String, String> = emptyMap(),
        registrationEnded: Boolean = true,
        drawCompleted: Boolean = false,
        winners: List<String> = emptyList(),
        capacity: Int? = 10
    ): Lottery {

        synchronizeClock()

        val today = LotteryClock.now()!!.toLocalDate()

        val endDate = if (registrationEnded) {
            today.minusDays(1)
        } else {
            today.plusDays(1)
        }

        val lottery = Lottery(
            campOwnerId = ownerId,
            waitlistEntrantIds = entrants,
            waitlistJoinedDates = joinedDates,
            registrationStartDate = today.minusDays(5).toString(),
            registrationEndDate = endDate.toString(),
            registrationEndTime = "12:00",
            waitlistCapacity = capacity,
            winnerCount = 2,
            drawCompleted = drawCompleted,
            winnerEntrantIds = winners
        )

        saveDocument("lottery", lottery.id, lottery)

        return lottery
    }

    /** Opens the waitlist screen inside a navigation graph. */
    private fun openScreen(
        lotteryId: String,
        onDrawWinners: (String, (String?) -> Unit) -> Unit =
            { _, complete -> complete(null) }
    ) {
        composeTestRule.setContent {
            MaterialTheme {

                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = "home"
                ) {
                    composable("home") {
                        Button(
                            onClick = {
                                navController.navigate("waitlist")
                            }
                        ) {
                            Text("Open Waitlist")
                        }
                    }

                    composable("waitlist") {
                        OwnerLotteryWaitlistScreen(
                            navController = navController,
                            lotteryId = lotteryId,
                            onDrawWinners = onDrawWinners
                        )
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Waitlist")
            .performClick()
    }

    /** Waits for information to finish loading. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule
                .onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** Checks that the expected text is displayed. */
    private fun checkText(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .assertIsDisplayed()
    }

    /** Tests that signed-out users cannot access the waitlist. */
    @Test
    fun testNotSignedIn() {
        openScreen(UUID.randomUUID().toString())

        checkText("Please sign in.")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertDoesNotExist()
    }

    /** Tests that another owner cannot access the lottery. */
    @Test
    fun testWrongOwner() {
        createProfile("Wrong Owner", signIn = true)

        val owner = createProfile("Lottery Owner")
        val lottery = createLottery(owner.id)

        openScreen(lottery.id)

        checkText("You do not own this lottery.")
    }

    /** Tests that a missing lottery displays an error. */
    @Test
    fun testLotteryNotFound() {
        createProfile("Lottery Owner", signIn = true)

        openScreen(UUID.randomUUID().toString())

        checkText("Lottery not found.")
    }

    /** Tests lottery information and waitlist settings. */
    @Test
    fun testLotteryInformation() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val lottery = createLottery(owner.id)

        openScreen(lottery.id)

        checkText("Lottery Waitlist")
        checkText("Total Entrants: 0")
        checkText("Maximum Capacity: 10")
        checkText("Number of Winners: 2")
        checkText("Registration Ends: ${lottery.registrationEndDate}")
    }

    /** Tests a lottery without a maximum waitlist capacity. */
    @Test
    fun testUnlimitedCapacity() {
        val owner = createProfile("Lottery Owner", signIn = true)

        val lottery = createLottery(
            ownerId = owner.id,
            capacity = null
        )

        openScreen(lottery.id)

        checkText("Maximum Capacity: No Limit")
    }

    /** Tests an empty waitlist and disabled draw button. */
    @Test
    fun testEmptyWaitlist() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val lottery = createLottery(owner.id)

        openScreen(lottery.id)

        checkText("Total Entrants: 0")
        checkText("No entrants have joined the waitlist yet.")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertIsNotEnabled()
    }

    /** Tests entrant names, joined dates and waitlisted status. */
    @Test
    fun testEntrantInformation() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id),
            joinedDates = mapOf(
                entrant.id to "2026-11-20"
            )
        )

        openScreen(lottery.id)

        checkText("Total Entrants: 1")
        checkText("John Smith")
        checkText("Joined: 2026-11-20")
        checkText("Status: Waitlisted")
    }

    /** Tests that duplicate entrants are only counted once. */
    @Test
    fun testDuplicateEntrants() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id, entrant.id)
        )

        openScreen(lottery.id)

        checkText("Total Entrants: 1")
        waitForText("John Smith")

        composeTestRule
            .onAllNodesWithText("John Smith")
            .assertCountEquals(1)
    }

    /** Tests missing entrant profiles and joined dates. */
    @Test
    fun testMissingEntrantInformation() {
        val owner = createProfile("Lottery Owner", signIn = true)

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(UUID.randomUUID().toString())
        )

        openScreen(lottery.id)

        checkText("Profile unavailable")
        checkText("Joined: Not recorded")
    }

    /** Tests that winners cannot be drawn during registration. */
    @Test
    fun testRegistrationStillOpen() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id),
            registrationEnded = false
        )

        openScreen(lottery.id)

        waitForText("Draw Winners")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertIsNotEnabled()
    }

    /** Tests that winners can be drawn after registration ends. */
    @Test
    fun testRegistrationEnded() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id)
        )

        openScreen(lottery.id)

        waitForText("Draw Winners")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertIsEnabled()
    }

    /** Tests that drawing winners requests the correct lottery. */
    @Test
    fun testDrawWinners() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id)
        )

        var drawnLotteryId = ""

        openScreen(lottery.id) { id, complete ->
            drawnLotteryId = id
            complete(null)
        }

        waitForText("Draw Winners")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .performClick()

        checkText("Winner selection completed.")

        composeTestRule.runOnIdle {
            assertEquals(lottery.id, drawnLotteryId)
        }
    }

    /** Tests that winner selection errors are displayed. */
    @Test
    fun testDrawError() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id)
        )

        openScreen(lottery.id) { _, complete ->
            complete("Unable to draw winners.")
        }

        waitForText("Draw Winners")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .performClick()

        checkText("Unable to draw winners.")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertIsEnabled()
    }

    /** Tests that repeated drawing is prevented during selection. */
    @Test
    fun testDrawingInProgress() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id)
        )

        var callback: ((String?) -> Unit)? = null

        openScreen(lottery.id) { _, complete ->
            callback = complete
        }

        waitForText("Draw Winners")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .performClick()

        composeTestRule
            .onNodeWithText("Drawing...")
            .assertIsDisplayed()
            .assertIsNotEnabled()

        composeTestRule.runOnIdle {
            callback?.invoke(null)
        }

        checkText("Winner selection completed.")
    }

    /** Tests completed draws and prevents drawing again. */
    @Test
    fun testDrawCompleted() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id),
            drawCompleted = true,
            winners = listOf(entrant.id)
        )

        openScreen(lottery.id)

        checkText("Draw Completed")
        checkText("Status: Selected")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertDoesNotExist()
    }

    /** Tests entrants who were not selected as winners. */
    @Test
    fun testNotSelected() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")

        val lottery = createLottery(
            ownerId = owner.id,
            entrants = listOf(entrant.id),
            drawCompleted = true
        )

        openScreen(lottery.id)

        checkText("John Smith")
        checkText("Status: Not Selected")
    }

    /** Tests that Firebase updates appear on the waitlist. */
    @Test
    fun testLiveWaitlistUpdate() {
        val owner = createProfile("Lottery Owner", signIn = true)
        val entrant = createProfile("John Smith")
        val lottery = createLottery(owner.id)

        openScreen(lottery.id)

        checkText("Total Entrants: 0")

        Tasks.await(
            db.collection("lottery")
                .document(lottery.id)
                .update(
                    "waitlistEntrantIds",
                    listOf(entrant.id)
                ),
            20,
            TimeUnit.SECONDS
        )

        checkText("Total Entrants: 1")
        checkText("John Smith")

        composeTestRule
            .onNodeWithText("Draw Winners")
            .assertIsEnabled()
    }

    /** Tests that the back button returns to the previous screen. */
    @Test
    fun testBackNavigation() {
        openScreen(UUID.randomUUID().toString())

        checkText("Lottery Waitlist")

        composeTestRule
            .onNodeWithText("Back")
            .performClick()

        checkText("Open Waitlist")
    }
}
