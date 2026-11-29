/** Exercises US 01.04.02: a multi-campsite lottery winner choosing a campsite and dates. */
package com.example.coders

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

// The following test class was added using Anthropic, Claude Code, "Implement US 01.04.02: let a
// multi-campsite lottery winner choose a campsite and dates", 2026-11-28.
/**
 * End-to-end checks against Firestore for choosing a campsite and dates from a won two-campsite
 * lottery: booked dates can't be picked, switching campsites clears the dates, Confirm saves a
 * pending booking, a pending choice can be changed, and nothing can be confirmed outside the
 * booking period.
 */
@RunWith(AndroidJUnit4::class)
class EntrantChooseLotteryCampsiteTest {

    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    private val testEmail = "choose-campsite-${UUID.randomUUID()}@example.com"
    private val firestore = Firebase.firestore
    private val createdDocuments = mutableListOf<DocumentReference>()

    @get:Rule
    val testRule: TestRule = freshSessionRule(composeTestRule)

    private data class SeededLottery(val lottery: Lottery, val lakeId: String, val forestId: String)

    @After
    fun cleanUpFirebaseTestRecords() {
        runCatching {
            val entrantProfiles = await(
                firestore.collection("profiles").whereEqualTo("email", testEmail).get()
            )
            entrantProfiles.documents.forEach { document -> await(document.reference.delete()) }
        }
        createdDocuments.forEach { document -> runCatching { await(document.delete()) } }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { AuthManager(context).clearUserId() }
    }

    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    private fun signUpEntrant(): String {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("firstNameInput")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("firstNameInput").performTextInput("Choose")
        composeTestRule.onNodeWithTag("lastNameInput").performTextInput("Winner")
        composeTestRule.onNodeWithTag("emailInput").performTextInput(testEmail)
        composeTestRule.onNodeWithTag("phoneInput").performTextInput("7801234567")
        composeTestRule.onNodeWithText(UserRole.NORMAL.name).performClick()
        composeTestRule.onNodeWithText("Sign Up").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithText("Home").fetchSemanticsNodes().isNotEmpty()
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return runBlocking { AuthManager(context).getCurrentUserId() }
            ?: error("The entrant profile ID was not saved after sign-up.")
    }


    private fun seedWonTwoCampsiteLottery(entrantId: String, bookingClosed: Boolean = false): SeededLottery {
        val ownerA = Profile(
            name = "Lake Owner",
            email = "lake-owner-${UUID.randomUUID()}@example.com",
            phone = "7805550101"
        )
        val ownerB = Profile(
            name = "Forest Owner",
            email = "forest-owner-${UUID.randomUUID()}@example.com",
            phone = "7805550102"
        )
        val lake = Campsite(
            name = "Lake Choice Camp",
            location = "Jasper, Alberta",
            description = "Lakefront campsite in a multi-campsite lottery.",
            capacity = 4,
            mapLocation = "53.6015, -112.8683",
            campOwner = ownerA,
            campOwnerId = ownerA.id
        )
        val forest = Campsite(
            name = "Forest Choice Camp",
            location = "Banff, Alberta",
            description = "Forest campsite in a multi-campsite lottery.",
            capacity = 4,
            mapLocation = "51.1784, -115.5708",
            campOwner = ownerB,
            campOwnerId = ownerB.id
        )
        val today = LocalDate.now(LOTTERY_TIME_ZONE)
        val lottery = Lottery(
            campOwnerId = ownerA.id,
            campsiteIds = listOf(lake.id, forest.id),
            participatingOwnerIds = listOf(ownerA.id, ownerB.id),
            allowOtherOwners = true,
            registrationStartDate = today.minusDays(10).toString(),
            registrationEndDate = today.minusDays(5).toString(),
            status = CampOwnerLotteryStatus.Drawn,
            drawCompleted = true,
            waitlistEntrantIds = listOf(entrantId, "other-entrant"),
            winnerEntrantIds = listOf(entrantId, "other-entrant"),
            availabilityStartDate = "2027-01-05",
            availabilityEndDate = "2027-01-10",
            bookingStartDate = (if (bookingClosed) today.minusDays(4) else today.minusDays(1)).toString(),
            bookingEndDate = (if (bookingClosed) today.minusDays(1) else today.plusDays(1)).toString()
        )

        val documents = listOf(
            firestore.collection("profiles").document(ownerA.id) to ownerA,
            firestore.collection("profiles").document(ownerB.id) to ownerB,
            firestore.collection("campsites").document(lake.id) to lake,
            firestore.collection("campsites").document(forest.id) to forest,
            firestore.collection("lottery").document(lottery.id) to lottery
        )
        documents.forEach { (document, record) ->
            createdDocuments += document
            await(document.set(record))
        }

        seedReservation(
            id = UUID.randomUUID().toString(),
            campsite = lake,
            entrantId = "other-entrant",
            lotteryId = lottery.id,
            start = "2027-01-07",
            end = "2027-01-09",
            status = ReservationStatus.Active
        )

        return SeededLottery(lottery, lake.id, forest.id)
    }

    private fun seedReservation(
        id: String,
        campsite: Campsite,
        entrantId: String,
        lotteryId: String,
        start: String,
        end: String,
        status: ReservationStatus
    ) {
        val document = firestore.collection("reservation").document(id)
        createdDocuments += document
        await(
            document.set(
                mapOf(
                    "id" to id,
                    "campsiteId" to campsite.id,
                    "campOwnerId" to campsite.campOwnerId,
                    "entrantIds" to listOf(entrantId),
                    "lotteryId" to lotteryId,
                    "dates" to "$start - $end",
                    "startDate" to start,
                    "endDate" to end,
                    "guestNumber" to 1,
                    "status" to status.name
                )
            )
        )
    }

    private fun savedBooking(lotteryId: String, entrantId: String): DocumentSnapshot =
        await(
            firestore.collection("reservation")
                .document(lotteryBookingReservationId(lotteryId, entrantId))
                .get()
        )

    private fun waitForText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun tap(tag: String) {
        composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
    }

    private fun waitForDay(date: String, description: String) {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(
                hasTestTag("day_$date") and SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("$date $description")
                )
            ).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForConfirmEnabled() {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodes(hasTestTag("confirmBooking") and isEnabled())
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openCampsitePicker(lotteryId: String) {
        composeTestRule.onNodeWithContentDescription("My Stuff").performClick()
        composeTestRule.onNodeWithText("Waitlists").performClick()
        waitForText("My Waitlists")
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("viewAvailableDates_$lotteryId")
                .fetchSemanticsNodes().isNotEmpty()
        }
        tap("viewAvailableDates_$lotteryId")
        waitForText("Choose a campsite")
    }

    // AC: The won lottery's campsites are listed, one can be picked, booked dates can't be
    // chosen, the campsite and dates can be changed, and Confirm saves the choice.
    @Test
    fun winnerPicksCampsiteAndDatesThenConfirms() {
        val entrantId = signUpEntrant()
        val seeded = seedWonTwoCampsiteLottery(entrantId)
        openCampsitePicker(seeded.lottery.id)

        waitForText("Lake Choice Camp")
        waitForText("Forest Choice Camp")
        composeTestRule.onNodeWithTag("campsiteOption_${seeded.lakeId}").assertExists()
        composeTestRule.onNodeWithTag("campsiteOption_${seeded.forestId}").assertExists()

        // Campsite A: January 7 is booked by another entrant and can't be chosen.
        tap("campsiteOption_${seeded.lakeId}")
        waitForDay("2027-01-07", "Booked")
        tap("day_2027-01-07")
        composeTestRule.onNodeWithText("Check-in: Tap an available date").assertExists()

        tap("day_2027-01-05")
        tap("day_2027-01-07")
        composeTestRule.onNodeWithText("Check-in: 2027-01-05").assertExists()
        composeTestRule.onNodeWithText("Checkout: 2027-01-07").assertExists()
        waitForDay("2027-01-05", "Available, selected")

        // Switching to campsite B clears the dates, and B's January 7 is open.
        tap("campsiteOption_${seeded.forestId}")
        composeTestRule.onNodeWithText("Check-in: Tap an available date").assertExists()
        waitForDay("2027-01-07", "Available")
        tap("day_2027-01-07")
        tap("day_2027-01-09")
        composeTestRule.onNodeWithText("Checkout: 2027-01-09").assertExists()

        waitForConfirmEnabled()
        tap("confirmBooking")

        waitForText("Your Reservations")
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            savedBooking(seeded.lottery.id, entrantId).exists()
        }
        val saved = savedBooking(seeded.lottery.id, entrantId)
        assertEquals(ReservationStatus.Pending.name, saved.getString("status"))
        assertEquals(seeded.forestId, saved.getString("campsiteId"))
        assertEquals("2027-01-07", saved.getString("startDate"))
        assertEquals("2027-01-09", saved.getString("endDate"))
        assertEquals(seeded.lottery.id, saved.getString("lotteryId"))
    }

    // AC: Participants can alter their campsite and dates before finalizing.
    @Test
    fun pendingChoiceCanBeChangedFromMyBookings() {
        val entrantId = signUpEntrant()
        val seeded = seedWonTwoCampsiteLottery(entrantId)
        val forest = Campsite(id = seeded.forestId, campOwnerId = seeded.lottery.campOwnerId)
        seedReservation(
            id = lotteryBookingReservationId(seeded.lottery.id, entrantId),
            campsite = forest,
            entrantId = entrantId,
            lotteryId = seeded.lottery.id,
            start = "2027-01-07",
            end = "2027-01-09",
            status = ReservationStatus.Pending
        )

        composeTestRule.onNodeWithContentDescription("My Stuff").performClick()
        composeTestRule.onNodeWithText("My Bookings").performClick()
        composeTestRule.onNodeWithText("Pending").performClick()
        waitForText("Change Campsite or Dates")
        composeTestRule.onNodeWithText("Change Campsite or Dates")
            .performSemanticsAction(SemanticsActions.OnClick)

        waitForText("Choose a campsite")
        waitForText("Check-in: 2027-01-07")
        composeTestRule.onNodeWithText("Checkout: 2027-01-09").assertExists()
        waitForText("Update Selection")

        tap("campsiteOption_${seeded.lakeId}")
        waitForDay("2027-01-05", "Available")
        tap("day_2027-01-05")
        tap("day_2027-01-06")
        composeTestRule.onNodeWithText("Checkout: 2027-01-06").assertExists()

        waitForConfirmEnabled()
        tap("confirmBooking")

        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            savedBooking(seeded.lottery.id, entrantId).getString("campsiteId") == seeded.lakeId
        }
        val saved = savedBooking(seeded.lottery.id, entrantId)
        assertEquals(ReservationStatus.Pending.name, saved.getString("status"))
        assertEquals("2027-01-05", saved.getString("startDate"))
        assertEquals("2027-01-06", saved.getString("endDate"))
    }

    // Supporting rule: Confirm only works during the lottery's booking period.
    @Test
    fun confirmIsDisabledOutsideBookingPeriod() {
        val entrantId = signUpEntrant()
        val seeded = seedWonTwoCampsiteLottery(entrantId, bookingClosed = true)
        openCampsitePicker(seeded.lottery.id)

        tap("campsiteOption_${seeded.forestId}")
        waitForDay("2027-01-05", "Available")
        tap("day_2027-01-05")
        tap("day_2027-01-07")

        composeTestRule.onNodeWithText("Checkout: 2027-01-07").assertExists()
        composeTestRule.onNodeWithText(LotteryBookingErrors.BOOKING_NOT_OPEN).assertExists()
        composeTestRule.onNodeWithTag("confirmBooking").assertIsNotEnabled()
        assertEquals(false, savedBooking(seeded.lottery.id, entrantId).exists())
    }
}
