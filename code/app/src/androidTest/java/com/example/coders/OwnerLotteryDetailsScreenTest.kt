package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.OwnerLotteryDetailsScreen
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
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests lottery details, owner permissions, navigation,
 * notifications and lottery deletion.
 */
@RunWith(AndroidJUnit4::class)
class OwnerLotteryDetailsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val db = Firebase.firestore

    private val context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private val authManager = AuthManager(context)

    private val documents = mutableListOf<DocumentReference>()

    /** Clears the saved user before each test. */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()
        }
    }

    /** Removes temporary Firebase records and clears the session. */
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

    /** Waits for a Firebase operation to finish. */
    private fun <T> await(task: Task<T>): T {
        return Tasks.await(task, 20, TimeUnit.SECONDS)
    }

    /** Saves temporary test information. */
    private fun save(collection: String, id: String, data: Any) {
        val document = db.collection(collection).document(id)

        documents.add(document)

        await(document.set(data))
    }

    /** Creates a temporary owner. */
    private fun createOwner(signIn: Boolean = true): Profile {
        val owner = Profile(
            id = UUID.randomUUID().toString(),
            name = "Test Owner",
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550101"
        )

        save("profiles", owner.id, owner)

        if (signIn) {
            runBlocking {
                authManager.saveUserId(owner.id)
            }
        }

        return owner
    }

    /** Creates a temporary campsite. */
    private fun createCampsite(
        owner: Profile,
        name: String
    ): Campsite {

        val campsite = Campsite(
            id = UUID.randomUUID().toString(),
            name = name,
            location = "Jasper, Alberta",
            campOwnerId = owner.id
        )

        save("campsites", campsite.id, campsite)

        return campsite
    }

    /** Creates a temporary lottery. */
    private fun createLottery(
        owner: Profile = createOwner(),
        multipleCampsites: Boolean = false,
        allowOtherOwners: Boolean = true
    ): Lottery {

        val campsite = createCampsite(owner, "Test Pine Lake")

        val campsiteIds = mutableListOf(campsite.id)

        if (multipleCampsites) {
            val second = createCampsite(owner, "Test Mountain View")
            campsiteIds.add(second.id)
        }

        val lottery = Lottery(
            id = UUID.randomUUID().toString(),
            campOwnerId = owner.id,
            campsiteIds = campsiteIds,
            winnerCount = 5,
            allowOtherOwners = allowOtherOwners,
            status = CampOwnerLotteryStatus.Active,

            availabilityStartDate = "2027-07-01",
            availabilityStartTime = "09:00",
            availabilityEndDate = "2027-07-31",
            availabilityEndTime = "18:00",

            registrationStartDate = "2027-05-01",
            registrationStartTime = "08:00",
            registrationEndDate = "2027-05-15",
            registrationEndTime = "17:00",

            bookingStartDate = "2027-06-01",
            bookingStartTime = "10:00",
            bookingEndDate = "2027-06-15",
            bookingEndTime = "20:00"
        )

        save("lottery", lottery.id, lottery)

        return lottery
    }

    /** Checks whether the lottery exists in Firebase. */
    private fun lotteryExists(id: String): Boolean {
        return await(
            db.collection("lottery")
                .document(id)
                .get(Source.SERVER)
        ).exists()
    }

    /** Opens the lottery details screen with test navigation. */
    private fun openScreen(lotteryId: String) {
        composeTestRule.setContent {
            MaterialTheme {

                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = "home"
                ) {

                    composable("home") {
                        Button(onClick = {
                            navController.navigate("details")
                        }) {
                            Text("Open Lottery")
                        }
                    }

                    composable("details") {
                        OwnerLotteryDetailsScreen(
                            navController,
                            lotteryId
                        )
                    }

                    composable("ownerLotteryWaitlist/{id}") {
                        Text(
                            "Waitlist: ${it.arguments?.getString("id")}"
                        )
                    }

                    composable("booked_dates/{id}") {
                        Text(
                            "Booked Dates: ${it.arguments?.getString("id")}"
                        )
                    }

                    composable("editLottery/{id}") {
                        Text(
                            "Edit Lottery: ${it.arguments?.getString("id")}"
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Open Lottery")
            .performClick()
    }

    /** Waits for information to appear. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** Scrolls to text and checks that it is displayed. */
    private fun checkText(text: String) {
        waitForText(text)

        composeTestRule.onNodeWithText(text)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Scrolls to a button and clicks it. */
    private fun click(text: String) {
        waitForText(text)

        composeTestRule.onNodeWithText(text)
            .performScrollTo()
            .performClick()
    }

    /** Tests the lottery's main information. */
    @Test
    fun testLotteryDetails() {
        val lottery = createLottery()

        openScreen(lottery.id)

        checkText("Test Pine Lake Lottery")
        checkText("Jasper, Alberta")
        checkText("Times shown in $LOTTERY_TIME_ZONE_LABEL")

        checkText("Campsite Period")
        checkText("From: 2027-07-01 at 09:00")
        checkText("To: 2027-07-31 at 18:00")

        checkText("Registration Period")
        checkText("From: 2027-05-01 at 08:00")
        checkText("To: 2027-05-15 at 17:00")

        checkText("Booking Period")
        checkText("From: 2027-06-01 at 10:00")
        checkText("To: 2027-06-15 at 20:00")

        checkText("Number of Winners")
        checkText("5")
        checkText("Other Campsite Owners")
        checkText("Allowed")
    }

    /** Tests when other campsite owners are not allowed. */
    @Test
    fun testOtherOwnersNotAllowed() {
        val lottery = createLottery(allowOtherOwners = false)

        openScreen(lottery.id)

        checkText("Not Allowed")
    }

    /** Tests that signed-out users cannot access lottery details. */
    @Test
    fun testNotSignedIn() {
        openScreen(UUID.randomUUID().toString())

        checkText("Please sign in as a campsite owner.")

        composeTestRule.onNodeWithText("Delete Lottery")
            .assertDoesNotExist()

        composeTestRule.onNodeWithText("Edit Lottery")
            .assertDoesNotExist()
    }

    /** Tests that another owner cannot access the lottery. */
    @Test
    fun testWrongOwner() {
        val lottery = createLottery()

        createOwner()

        openScreen(lottery.id)

        checkText("You do not own this lottery.")

        composeTestRule.onNodeWithText("Delete Lottery")
            .assertDoesNotExist()

        composeTestRule.onNodeWithText("Edit Lottery")
            .assertDoesNotExist()
    }

    /** Tests opening a lottery that does not exist. */
    @Test
    fun testLotteryNotFound() {
        createOwner()

        openScreen(UUID.randomUUID().toString())

        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodesWithText("Lottery not found.")
                .fetchSemanticsNodes().isNotEmpty() ||
                    composeTestRule.onAllNodesWithText("Unable to load lottery.")
                        .fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("Delete Lottery")
            .assertDoesNotExist()

        composeTestRule.onNodeWithText("Edit Lottery")
            .assertDoesNotExist()
    }

    /** Tests navigation to the correct lottery waitlist. */
    @Test
    fun testViewWaitlist() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("View Waitlist")

        waitForText("Waitlist: ${lottery.id}")

        composeTestRule.onNodeWithText("Waitlist: ${lottery.id}")
            .assertIsDisplayed()
    }

    /** Tests booked dates for a single campsite. */
    @Test
    fun testBookedDates() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Booked Dates")

        val text = "Booked Dates: ${lottery.campsiteIds[0]}"

        waitForText(text)

        composeTestRule.onNodeWithText(text)
            .assertIsDisplayed()
    }

    /** Tests selecting a campsite when multiple campsites exist. */
    @Test
    fun testMultipleCampsites() {
        val lottery = createLottery(multipleCampsites = true)

        openScreen(lottery.id)

        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodes(
                hasText("Test Pine Lake", substring = true) and
                        hasText("Test Mountain View", substring = true)
            ).fetchSemanticsNodes().isNotEmpty()
        }

        click("Booked Dates")

        composeTestRule.onNodeWithText("Choose a Campsite")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Test Pine Lake")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Test Mountain View")
            .performClick()

        val text = "Booked Dates: ${lottery.campsiteIds[1]}"

        waitForText(text)

        composeTestRule.onNodeWithText(text)
            .assertIsDisplayed()
    }

    /** Tests cancelling the campsite picker. */
    @Test
    fun testCancelCampsitePicker() {
        val lottery = createLottery(multipleCampsites = true)

        openScreen(lottery.id)

        click("Booked Dates")

        composeTestRule.onNodeWithText("Cancel")
            .performClick()

        composeTestRule.onNodeWithText("Choose a Campsite")
            .assertDoesNotExist()

        checkText("Booked Dates")
    }

    /** Tests navigation to the correct edit lottery screen. */
    @Test
    fun testEditLottery() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Edit Lottery")

        waitForText("Edit Lottery: ${lottery.id}")

        composeTestRule.onNodeWithText("Edit Lottery: ${lottery.id}")
            .assertIsDisplayed()
    }

    /** Tests notification input validation. */
    @Test
    fun testNotificationValidation() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Send Notification")

        composeTestRule.onNodeWithText("Notify waitlisted entrants")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Send")
            .assertIsNotEnabled()

        composeTestRule.onNodeWithText("Message")
            .performTextInput("Test notification message")

        composeTestRule.onNodeWithText("Send")
            .assertIsEnabled()

        composeTestRule.onNodeWithText("Title")
            .performTextClearance()

        composeTestRule.onNodeWithText("Send")
            .assertIsNotEnabled()
    }

    /** Tests cancelling a notification. */
    @Test
    fun testCancelNotification() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Send Notification")

        composeTestRule.onNodeWithText("Message")
            .performTextInput("Test message")

        composeTestRule.onNodeWithText("Cancel")
            .performClick()

        composeTestRule.onNodeWithText("Notify waitlisted entrants")
            .assertDoesNotExist()

        checkText("Send Notification")
    }

    /** Tests sending a notification to an empty waitlist. */
    @Test
    fun testEmptyWaitlistNotification() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Send Notification")

        composeTestRule.onNodeWithText("Message")
            .performTextInput("Test lottery update")

        composeTestRule.onNodeWithText("Send")
            .performClick()

        checkText("There are no entrants on this waitlist yet.")

        composeTestRule.onNodeWithText("Notify waitlisted entrants")
            .assertDoesNotExist()
    }

    /** Tests cancelling lottery deletion. */
    @Test
    fun testCancelDeleteLottery() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Delete Lottery")

        composeTestRule.onNodeWithText("Delete Lottery?")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Cancel")
            .performClick()

        composeTestRule.onNodeWithText("Delete Lottery?")
            .assertDoesNotExist()

        assertTrue(lotteryExists(lottery.id))
    }

    /** Tests deleting a lottery from Firebase. */
    @Test
    fun testDeleteLottery() {
        val lottery = createLottery()

        openScreen(lottery.id)

        click("Delete Lottery")

        composeTestRule.onNodeWithText("Delete Lottery?")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Delete")
            .performClick()

        waitForText("Open Lottery")

        composeTestRule.onNodeWithText("Open Lottery")
            .assertIsDisplayed()

        assertFalse(lotteryExists(lottery.id))
    }

    /** Tests returning to the previous screen. */
    @Test
    fun testBackNavigation() {
        val lottery = createLottery()

        openScreen(lottery.id)

        checkText("Test Pine Lake Lottery")

        click("Back")

        waitForText("Open Lottery")

        composeTestRule.onNodeWithText("Open Lottery")
            .assertIsDisplayed()
    }
}
