package com.example.coders

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.InvitedLotteryCard
import com.example.coders.ui.screens.OwnerInvitedLotteryScreen
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests the owner lottery invitation screen and invitation card.
 */
@RunWith(AndroidJUnit4::class)
class OwnerLotteryInvitationScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val firestore = Firebase.firestore

    private val context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private val authManager = AuthManager(context)

    private val createdDocuments =
        mutableListOf<DocumentReference>()

    private var ownerId = ""
    private var creatorId = ""
    private var creatorCampsiteId = ""
    private var ownerCampsiteId = ""

    /**
     * Clears the saved user before each test.
     */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()
        }
    }

    /**
     * Removes temporary Firebase records after each test.
     */
    @After
    fun cleanUp() {
        try {
            createdDocuments.reversed().forEach { document ->
                await(document.delete())
            }
        } finally {
            runBlocking {
                authManager.clearUserId()
            }
        }
    }

    /**
     * Waits for Firebase operations to finish.
     */
    private fun <T> await(task: Task<T>): T {
        return Tasks.await(task, 20, TimeUnit.SECONDS)
    }

    /**
     * Creates a temporary Firebase document.
     */
    private fun saveDocument(
        collection: String,
        id: String,
        data: Any
    ) {
        val document = firestore
            .collection(collection)
            .document(id)

        createdDocuments.add(document)

        await(document.set(data))
    }

    /**
     * Creates temporary owners and signs in as the invited owner.
     */
    private fun createTestOwners() {
        val creator = Profile(
            id = UUID.randomUUID().toString(),
            name = "Test Lottery Creator",
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550101"
        )

        val owner = Profile(
            id = UUID.randomUUID().toString(),
            name = "Test Invited Owner",
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550102"
        )

        creatorId = creator.id
        ownerId = owner.id

        saveDocument("profiles", creator.id, creator)
        saveDocument("profiles", owner.id, owner)

        runBlocking {
            authManager.saveUserId(owner.id)
        }
    }

    /**
     * Creates a temporary lottery and its campsites.
     */
    private fun createTestLottery(
        invited: Boolean = true,
        joined: Boolean = false,
        drawCompleted: Boolean = false,
        status: CampOwnerLotteryStatus =
            CampOwnerLotteryStatus.Active,
        ownLottery: Boolean = false
    ): Lottery {

        createTestOwners()

        val creatorCampsite = Campsite(
            id = UUID.randomUUID().toString(),
            name = "Test Pine Lake",
            location = "Jasper, Alberta",
            campOwnerId = creatorId
        )

        val ownerCampsite = Campsite(
            id = UUID.randomUUID().toString(),
            name = "Test Mountain View",
            location = "Banff, Alberta",
            campOwnerId = ownerId
        )

        creatorCampsiteId = creatorCampsite.id
        ownerCampsiteId = ownerCampsite.id

        saveDocument(
            "campsites",
            creatorCampsite.id,
            creatorCampsite
        )

        saveDocument(
            "campsites",
            ownerCampsite.id,
            ownerCampsite
        )

        val campsiteIds = if (joined) {
            listOf(creatorCampsiteId, ownerCampsiteId)
        } else {
            listOf(creatorCampsiteId)
        }

        val invitedOwners = if (invited) {
            listOf(ownerId)
        } else {
            emptyList()
        }

        val participatingOwners = if (joined) {
            listOf(creatorId, ownerId)
        } else {
            listOf(creatorId)
        }

        val lottery = Lottery(
            id = UUID.randomUUID().toString(),

            campOwnerId = if (ownLottery) {
                ownerId
            } else {
                creatorId
            },

            campsiteIds = campsiteIds,
            invitedOwnerIds = invitedOwners,
            participatingOwnerIds = participatingOwners,
            allowOtherOwners = true,

            availabilityStartDate = "2027-07-01",
            availabilityEndDate = "2027-07-30",

            registrationStartDate = "2027-06-01",
            registrationEndDate = "2027-06-05",

            bookingStartDate = "2027-06-10",
            bookingEndDate = "2027-06-20",

            availabilityStartTime = "10:00",
            availabilityEndTime = "12:00",

            registrationStartTime = "09:00",
            registrationEndTime = "17:00",

            bookingStartTime = "08:00",
            bookingEndTime = "18:00",

            winnerCount = 5,
            status = status,
            drawCompleted = drawCompleted
        )

        saveDocument("lottery", lottery.id, lottery)

        return lottery
    }

    /**
     * Opens the lottery invitation screen.
     */
    private fun openScreen(
        lotteryId: String = "lottery1"
    ) {
        composeTestRule.setContent {
            MaterialTheme {
                OwnerInvitedLotteryScreen(
                    navController = rememberNavController(),
                    lotteryId = lotteryId
                )
            }
        }
    }

    /**
     * Opens an invitation card with test information.
     */
    private fun openCard(
        onClick: () -> Unit = {}
    ) {
        composeTestRule.setContent {
            MaterialTheme {
                InvitedLotteryCard(
                    ownerName = "John Smith",
                    campsiteNames = "Pine Lake, Mountain View",
                    onClick = onClick
                )
            }
        }
    }

    /**
     * Waits for text to appear on the screen.
     */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(20000) {
            composeTestRule
                .onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /**
     * Waits for the signed-out message.
     */
    private fun waitForSignInMessage() {
        waitForText("Please sign in.")
    }

    /**
     * Retrieves the saved lottery from Firebase.
     */
    private fun getSavedLottery(lotteryId: String): Lottery {
        return await(
            firestore.collection("lottery")
                .document(lotteryId)
                .get()
        ).toObject(Lottery::class.java)
            ?: error("Test lottery not found.")
    }

    // ORIGINAL NINE TESTS

    /** Tests that the invitation displays the creator's name. */
    @Test
    fun testOwnerNameDisplayed() {
        openCard()

        composeTestRule
            .onNodeWithText("Lottery Invite from John Smith")
            .assertIsDisplayed()
    }

    /** Tests that campsite names are displayed. */
    @Test
    fun testCampsiteNamesDisplayed() {
        openCard()

        composeTestRule
            .onNodeWithText("Pine Lake, Mountain View")
            .assertIsDisplayed()
    }

    /** Tests that the navigation arrow is displayed. */
    @Test
    fun testArrowDisplayed() {
        openCard()

        composeTestRule
            .onNodeWithText("→")
            .assertIsDisplayed()
    }

    /** Tests that clicking the invitation works. */
    @Test
    fun testInvitationClicked() {
        var clicked = false

        openCard {
            clicked = true
        }

        composeTestRule
            .onNode(
                hasText("Lottery Invite from John Smith")
                        and hasClickAction()
            )
            .performClick()

        composeTestRule.runOnIdle {
            assertTrue(clicked)
        }
    }

    /** Tests that the lottery information screen opens. */
    @Test
    fun testScreenOpens() {
        openScreen()

        composeTestRule
            .onNodeWithText("Lottery Info")
            .assertIsDisplayed()
    }

    /** Tests that the back button is displayed and enabled. */
    @Test
    fun testBackButton() {
        openScreen()

        composeTestRule
            .onNodeWithText("Back")
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    /** Tests that the owner must be signed in. */
    @Test
    fun testNotSignedIn() {
        openScreen()
        waitForSignInMessage()

        composeTestRule
            .onNodeWithText("Please sign in.")
            .assertIsDisplayed()
    }

    /** Tests that lottery details are hidden when signed out. */
    @Test
    fun testLotteryDetailsHidden() {
        openScreen()
        waitForSignInMessage()

        composeTestRule
            .onNodeWithText("Campsite Period")
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithText("Registration Period")
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithText("Booking Period")
            .assertDoesNotExist()
    }

    /** Tests that signed-out users cannot leave lotteries. */
    @Test
    fun testCannotLeaveWhenSignedOut() {
        openScreen()
        waitForSignInMessage()

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .assertDoesNotExist()
    }

    // NEW FIREBASE TESTS

    /** Tests that lottery information is displayed correctly. */
    @Test
    fun testLotteryDetails() {
        val lottery = createTestLottery()

        openScreen(lottery.id)

        waitForText("Test Pine Lake Lottery")

        val expectedText = listOf(
            "Test Pine Lake Lottery",
            "Invited by Test Lottery Creator",
            "Jasper, Alberta",
            "Times shown in $LOTTERY_TIME_ZONE_LABEL",
            "Campsite Period",
            "Registration Period",
            "Booking Period",
            "From: 2027-07-01 10:00",
            "To: 2027-07-30 12:00",
            "From: 2027-06-01 09:00",
            "To: 2027-06-05 17:00",
            "From: 2027-06-10 08:00",
            "To: 2027-06-20 18:00",
            "Number of Winners",
            "5"
        )

        expectedText.forEach { text ->
            composeTestRule
                .onNodeWithText(text)
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    /** Tests that an invited owner sees Invited status. */
    @Test
    fun testInvitedStatus() {
        val lottery = createTestLottery()

        openScreen(lottery.id)
        waitForText("Invited")

        composeTestRule
            .onNodeWithText("Invited")
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Tests that a participating owner sees Joined status. */
    @Test
    fun testJoinedStatus() {
        val lottery = createTestLottery(joined = true)

        openScreen(lottery.id)
        waitForText("Joined")

        composeTestRule
            .onNodeWithText("Joined")
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Tests that uninvited owners cannot view lottery details. */
    @Test
    fun testNotInvited() {
        val lottery = createTestLottery(invited = false)

        openScreen(lottery.id)
        waitForText("You are not invited to this lottery.")

        composeTestRule
            .onNodeWithText("You are not invited to this lottery.")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .assertDoesNotExist()
    }

    /** Tests that creators cannot access their own invitation screen. */
    @Test
    fun testOwnLotteryRejected() {
        val lottery = createTestLottery(ownLottery = true)

        openScreen(lottery.id)
        waitForText("You are not invited to this lottery.")

        composeTestRule
            .onNodeWithText("You are not invited to this lottery.")
            .assertIsDisplayed()
    }

    /** Tests that the leave confirmation dialog opens. */
    @Test
    fun testLeaveConfirmation() {
        val lottery = createTestLottery()

        openScreen(lottery.id)
        waitForText("Leave Lottery")

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        composeTestRule
            .onNodeWithText("Leave Lottery?")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText(
                "Are you sure you want to leave this lottery?"
            )
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("Cancel")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("Leave")
            .assertIsDisplayed()
    }

    /** Tests that cancelling does not remove the invitation. */
    @Test
    fun testCancelLeave() {
        val lottery = createTestLottery()

        openScreen(lottery.id)
        waitForText("Leave Lottery")

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .performScrollTo()
            .performClick()

        composeTestRule
            .onNodeWithText("Cancel")
            .performClick()

        composeTestRule
            .onNodeWithText("Leave Lottery?")
            .assertDoesNotExist()

        val savedLottery = getSavedLottery(lottery.id)

        assertTrue(ownerId in savedLottery.invitedOwnerIds)
    }

    /** Tests that leaving removes the owner and their campsites. */
    @Test
    fun testLeaveLottery() {
        val lottery = createTestLottery(joined = true)

        openScreen(lottery.id)
        waitForText("Leave Lottery")

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .performScrollTo()
            .performClick()

        composeTestRule
            .onNodeWithText("Leave")
            .performClick()

        composeTestRule.waitUntil(20000) {
            composeTestRule
                .onAllNodesWithText("Leave Lottery?")
                .fetchSemanticsNodes()
                .isEmpty()
        }

        val savedLottery = getSavedLottery(lottery.id)

        assertFalse(ownerId in savedLottery.invitedOwnerIds)

        assertFalse(ownerId in savedLottery.participatingOwnerIds)

        assertFalse(ownerCampsiteId in savedLottery.campsiteIds)

        assertTrue(creatorCampsiteId in savedLottery.campsiteIds)

        assertEquals(creatorId, savedLottery.campOwnerId)
    }

    /** Tests that owners cannot leave after the lottery draw. */
    @Test
    fun testDrawCompleted() {
        val lottery = createTestLottery(
            drawCompleted = true
        )

        openScreen(lottery.id)
        waitForText("Leave Lottery")

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .performScrollTo()
            .assertIsNotEnabled()
    }

    /** Tests that owners cannot leave inactive lotteries. */
    @Test
    fun testInactiveLottery() {
        val lottery = createTestLottery(
            status = CampOwnerLotteryStatus.BookingPeriod
        )

        openScreen(lottery.id)
        waitForText("Leave Lottery")

        composeTestRule
            .onNodeWithText("Leave Lottery")
            .performScrollTo()
            .assertIsNotEnabled()
    }

    /** Tests that missing lotteries display an error. */
    @Test
    fun testLotteryNotFound() {
        createTestOwners()

        openScreen(UUID.randomUUID().toString())

        waitForText("Unable to load lottery.")

        composeTestRule
            .onNodeWithText("Unable to load lottery.")
            .assertIsDisplayed()
    }
}
