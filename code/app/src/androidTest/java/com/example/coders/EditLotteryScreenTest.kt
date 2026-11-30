package com.example.coders

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.EditLotteryScreen
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests lottery editing, validation, saving and cancellation.
 */
@RunWith(AndroidJUnit4::class)
class EditLotteryScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val db = Firebase.firestore
    private val context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private val authManager = AuthManager(context)
    private val documents = mutableListOf<DocumentReference>()
    private val today = LocalDate.now(LOTTERY_TIME_ZONE)

    /** Clears the current session before testing. */
    /** Clears the session and synchronizes the lottery clock. */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()

            val synchronized = LotteryClock.synchronize()

            assertTrue("Unable to synchronize lottery clock.", synchronized)
        }
    }

    /** Removes temporary records after testing. */
    @After
    fun cleanUp() {
        try {
            documents.reversed().forEach {
                await(it.delete())
            }
        } finally {
            runBlocking {
                authManager.clearUserId()
            }
        }
    }

    /** Waits for a Firebase operation. */
    private fun <T> await(task: Task<T>): T {
        return Tasks.await(task, 20, TimeUnit.SECONDS)
    }

    /** Saves a temporary Firebase document. */
    private fun save(collection: String, id: String, data: Any) {
        val document = db.collection(collection).document(id)
        documents.add(document)
        await(document.set(data))
    }

    /** Creates and signs in a temporary owner. */
    private fun createOwner(): Profile {
        val owner = Profile(
            id = UUID.randomUUID().toString(),
            name = "Test Owner",
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550101"
        )

        save("profiles", owner.id, owner)

        runBlocking {
            authManager.saveUserId(owner.id)
        }

        return owner
    }

    /** Creates a temporary lottery with editable settings. */
    private fun createLottery(
        change: (Lottery) -> Lottery = { it }
    ): Lottery {

        val owner = createOwner()

        val campsite = Campsite(
            id = UUID.randomUUID().toString(),
            name = "Test Pine Lake",
            location = "Jasper, Alberta",
            campOwnerId = owner.id
        )

        save("campsites", campsite.id, campsite)

        val lottery = Lottery(
            id = UUID.randomUUID().toString(),
            campOwnerId = owner.id,
            campsiteIds = listOf(campsite.id),

            availabilityStartDate = today.plusDays(30).toString(),
            availabilityEndDate = today.plusDays(60).toString(),

            registrationStartDate = today.plusDays(1).toString(),
            registrationEndDate = today.plusDays(5).toString(),

            bookingStartDate = today.plusDays(10).toString(),
            bookingEndDate = today.plusDays(20).toString(),

            availabilityStartTime = "10:00",
            availabilityEndTime = "12:00",

            registrationStartTime = "09:00",
            registrationEndTime = "17:00",

            bookingStartTime = "08:00",
            bookingEndTime = "18:00",

            winnerCount = 5,
            waitlistCapacity = 20,
            allowOtherOwners = true,
            status = CampOwnerLotteryStatus.Active,
            timeZoneId = LOTTERY_TIME_ZONE_ID
        )

        val result = change(lottery)
        save("lottery", result.id, result)

        return result
    }

    /** Opens the edit lottery screen. */
    private fun openScreen(id: String = "missingLottery") {
        composeTestRule.setContent {
            MaterialTheme {
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = "ownerlotteries"
                ) {
                    composable("ownerlotteries") {
                        Button(onClick = {
                            navController.navigate("editLottery")
                        }) {
                            Text("Open Edit Lottery")
                        }
                    }

                    composable("editLottery") {
                        EditLotteryScreen(navController, id)
                    }

                    composable("ownerLotteryDetails/{lotteryId}") {
                        Text("Lottery Details Opened")
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Edit Lottery")
            .performClick()
    }

    /** Waits for information to load. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodesWithText(text)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Checks that text appears on the screen. */
    private fun checkText(text: String) {
        waitForText(text)

        composeTestRule.onNodeWithText(text)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Changes the number of winners. */
    private fun changeWinners(value: String) {
        composeTestRule.onNode(hasSetTextAction())
            .performScrollTo()
            .performTextReplacement(value)
    }

    /** Clicks the Confirm button. */
    private fun confirm() {
        composeTestRule.onNodeWithText("Confirm")
            .performScrollTo()
            .performClick()
    }

    /** Retrieves the latest saved lottery. */
    private fun getLottery(id: String): Lottery {
        return await(
            db.collection("lottery").document(id).get(Source.SERVER)
        ).toObject(Lottery::class.java)
            ?: error("Lottery not found.")
    }

    /** Tests invalid lottery settings without saving changes. */
    private fun testInvalid(
        message: String,
        change: (Lottery) -> Lottery
    ) {
        val lottery = createLottery(change)

        openScreen(lottery.id)
        waitForText("Confirm")
        confirm()
        checkText(message)

        assertEquals(lottery, getLottery(lottery.id))
    }

    /** Tests that the screen opens with a Cancel button. */
    @Test
    fun testScreenOpens() {
        openScreen()

        checkText("Lottery Info")
        checkText("Cancel")
    }

    /** Tests that signed-out users cannot edit lotteries. */
    @Test
    fun testNotSignedIn() {
        openScreen()

        checkText("Please sign in as a campsite owner.")

        composeTestRule.onNodeWithText("Confirm")
            .assertDoesNotExist()
    }

    /** Tests that another owner cannot edit the lottery. */
    @Test
    fun testWrongOwner() {
        val lottery = createLottery()
        createOwner()

        openScreen(lottery.id)

        checkText("You do not own this lottery.")

        composeTestRule.onNodeWithText("Confirm")
            .assertDoesNotExist()
    }

    /** Tests that missing lotteries display an error. */
    @Test
    fun testLotteryNotFound() {
        createOwner()
        openScreen(UUID.randomUUID().toString())

        checkText("Unable to load lottery.")
    }

    /** Tests that existing lottery information is loaded. */
    @Test
    fun testLotteryInformation() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        val information = listOf(
            "Test Pine Lake Lottery",
            "Jasper, Alberta",
            "Campsite Period",
            "Registration Period",
            "Booking Period",
            "Time: 10:00",
            "Time: 12:00",
            "Time: 09:00",
            "Time: 17:00",
            "Time: 08:00",
            "Time: 18:00",
            "Number of Winners"
        )

        information.forEach {
            checkText(it)
        }

        composeTestRule.onNode(hasSetTextAction())
            .performScrollTo()
            .assertTextEquals("5")
    }

    /** Tests that all saved dates are displayed. */
    @Test
    fun testSavedDates() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        val dates = listOf(
            lottery.availabilityStartDate,
            lottery.availabilityEndDate,
            lottery.registrationStartDate,
            lottery.registrationEndDate,
            lottery.bookingStartDate,
            lottery.bookingEndDate
        )

        val parts = dates.flatMap {
            it.split("-")
        }.groupingBy { it }.eachCount()

        parts.forEach { (part, count) ->
            composeTestRule.onAllNodes(
                hasText(part) and hasClickAction()
            ).assertCountEquals(count)
        }
    }

    /** Tests that letters are rejected. */
    @Test
    fun testInvalidWinnerInput() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        changeWinners("abc")

        composeTestRule.onNode(hasSetTextAction())
            .assertTextEquals("5")
    }

    /** Tests that zero winners cannot be saved. */
    @Test
    fun testZeroWinners() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        changeWinners("0")
        confirm()

        checkText("Enter at least one winner.")
        assertEquals(5, getLottery(lottery.id).winnerCount)
    }

    /** Tests that an empty winner count cannot be saved. */
    @Test
    fun testEmptyWinners() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        changeWinners("")
        confirm()

        checkText("Enter at least one winner.")
        assertEquals(5, getLottery(lottery.id).winnerCount)
    }

    /** Tests that missing dates cannot be saved. */
    @Test
    fun testMissingDate() {
        testInvalid("Please select all dates and times.") {
            it.copy(availabilityStartDate = "")
        }
    }

    /** Tests that missing times cannot be saved. */
    @Test
    fun testMissingTime() {
        testInvalid("Please select all dates and times.") {
            it.copy(bookingStartTime = "")
        }
    }

    /** Tests that invalid date and time formats are rejected. */
    @Test
    fun testInvalidDateTime() {
        testInvalid("Please enter valid dates and times.") {
            it.copy(availabilityStartTime = "99:99")
        }
    }

    /** Tests that campsite end must be after start. */
    @Test
    fun testInvalidCampsitePeriod() {
        testInvalid("Campsite end must be after start.") {
            it.copy(
                availabilityEndDate = today.plusDays(25).toString()
            )
        }
    }

    /** Tests that registration end must be after start. */
    @Test
    fun testInvalidRegistrationPeriod() {
        testInvalid("Registration end must be after start.") {
            it.copy(
                registrationStartDate = today.plusDays(7).toString()
            )
        }
    }

    /** Tests that booking end must be after start. */
    @Test
    fun testInvalidBookingPeriod() {
        testInvalid("Booking end must be after start.") {
            it.copy(
                bookingEndDate = today.plusDays(8).toString()
            )
        }
    }

    /** Tests that booking must start after registration ends. */
    @Test
    fun testBookingBeforeRegistrationEnds() {
        testInvalid("Booking must start after registration ends.") {
            it.copy(
                bookingStartDate = today.plusDays(3).toString()
            )
        }
    }

    /** Tests that editing is blocked after registration ends. */
    @Test
    fun testRegistrationEnded() {
        val lottery = createLottery {
            it.copy(
                registrationStartDate = today.minusDays(10).toString(),
                registrationEndDate = today.minusDays(1).toString()
            )
        }

        openScreen(lottery.id)

        checkText(
            "Registration has already ended. This lottery cannot be edited."
        )

        composeTestRule.onNodeWithText("Confirm")
            .assertDoesNotExist()
    }

    /** Tests saving changes, preserving data and navigation. */
    @Test
    fun testSaveLottery() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        changeWinners("10")
        confirm()

        waitForText("Lottery Details Opened")

        composeTestRule.onNodeWithText("Lottery Details Opened")
            .assertIsDisplayed()

        assertEquals(
            lottery.copy(winnerCount = 10),
            getLottery(lottery.id)
        )
    }

    /** Tests that cancelling discards changes and returns back. */
    @Test
    fun testCancelLottery() {
        val lottery = createLottery()

        openScreen(lottery.id)
        waitForText("Confirm")

        changeWinners("15")

        composeTestRule.onNodeWithText("Cancel")
            .performScrollTo()
            .performClick()

        waitForText("Open Edit Lottery")

        composeTestRule.onNodeWithText("Open Edit Lottery")
            .assertIsDisplayed()

        assertEquals(lottery, getLottery(lottery.id))
    }
}
