package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.OwnerJoinLotteryScreen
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
import kotlin.math.abs

/**
 * Tests lottery invitations, campsite selection,
 * owner joining functionality and navigation.
 */
@RunWith(AndroidJUnit4::class)
class OwnerJoinLotteryScreenTest {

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

    /** Removes temporary Firebase data after each test. */
    @After
    fun cleanUp() {
        try {
            for (document in createdDocuments.reversed()) {
                Tasks.await(document.delete(), 20, TimeUnit.SECONDS)
            }
        } finally {
            runBlocking {
                authManager.clearUserId()
            }
        }
    }

    /** Saves temporary test data in Firebase. */
    private fun saveDocument(
        collection: String,
        id: String,
        data: Any
    ) {
        val document = db.collection(collection).document(id)

        createdDocuments.add(document)

        Tasks.await(document.set(data), 20, TimeUnit.SECONDS)
    }

    /** Creates a temporary campsite owner. */
    private fun createOwner(
        name: String = "Test Owner",
        signIn: Boolean = false
    ): Profile {

        val owner = Profile(
            name = name,
            email = "${UUID.randomUUID()}@example.com",
            phone = "7805550199"
        )

        saveDocument("profiles", owner.id, owner)

        if (signIn) {
            runBlocking {
                authManager.saveUserId(owner.id)
            }
        }

        return owner
    }

    /** Creates a temporary campsite belonging to an owner. */
    private fun createCampsite(
        owner: Profile,
        name: String
    ): Campsite {

        val campsite = Campsite(
            name = name,
            location = "Jasper, Alberta",
            description = "Temporary test campsite",
            capacity = 4,
            mapLocation = "53.6015, -112.8683",
            campOwner = owner,
            campOwnerId = owner.id
        )

        saveDocument("campsites", campsite.id, campsite)

        return campsite
    }

    /** Creates a lottery with configurable invitation settings. */
    private fun createLottery(
        creator: Profile,
        invitedOwner: Profile,
        campsiteName: String = "Pine Lake",
        allowOtherOwners: Boolean = true,
        invited: Boolean = true,
        alreadyParticipating: Boolean = false,
        drawCompleted: Boolean = false
    ): Lottery {

        val campsite = createCampsite(
            creator,
            campsiteName
        )

        val today = LotteryClock.now()?.toLocalDate()
            ?: LocalDate.now()

        val lottery = Lottery(
            campOwnerId = creator.id,
            campsiteIds = listOf(campsite.id),

            allowOtherOwners = allowOtherOwners,

            invitedOwnerIds = if (invited) {
                listOf(invitedOwner.id)
            } else {
                emptyList()
            },

            participatingOwnerIds = if (alreadyParticipating) {
                listOf(invitedOwner.id)
            } else {
                emptyList()
            },

            drawCompleted = drawCompleted,
            status = CampOwnerLotteryStatus.Active,

            winnerCount = 5,
            waitlistCapacity = 20,

            availabilityStartDate = today.plusDays(20).toString(),
            availabilityStartTime = "09:00",
            availabilityEndDate = today.plusDays(30).toString(),
            availabilityEndTime = "18:00",

            registrationStartDate = today.minusDays(1).toString(),
            registrationStartTime = "08:00",
            registrationEndDate = today.plusDays(5).toString(),
            registrationEndTime = "17:00",

            bookingStartDate = today.plusDays(7).toString(),
            bookingStartTime = "10:00",
            bookingEndDate = today.plusDays(15).toString(),
            bookingEndTime = "20:00"
        )

        saveDocument("lottery", lottery.id, lottery)

        return lottery
    }

    /** Opens the Join Lottery screen. */
    private fun openScreen() {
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
                                navController.navigate("join")
                            }
                        ) {
                            Text("Open Join Screen")
                        }
                    }

                    composable("join") {
                        OwnerJoinLotteryScreen(navController)
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Join Screen")
            .performClick()
    }

    /** Waits for information to finish loading. */
    private fun waitForText(text: String) {
        try {
            composeTestRule.waitUntil(30000) {
                composeTestRule
                    .onAllNodesWithText(text)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(
                "Could not find expected text: $text",
                error
            )
        }
    }

    /** Checks text inside the scrollable screen. */
    private fun checkText(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Clicks text inside the scrollable screen. */
    private fun click(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .performScrollTo()
            .performClick()
    }

    /** Finds the Join Lottery button instead of the title. */
    private fun joinButton(): SemanticsNodeInteraction {
        return composeTestRule.onNode(
            hasText("Join Lottery") and hasClickAction()
        )
    }

    /** Finds the checkbox beside the correct campsite name. */
    private fun campsiteCheckbox(
        name: String
    ): SemanticsNodeInteraction {

        waitForText(name)

        val campsite = composeTestRule.onNodeWithText(
            name,
            useUnmergedTree = true
        )

        // Scroll to the campsite before checking its position.
        campsite.performScrollTo()
        campsite.assertIsDisplayed()

        composeTestRule.waitForIdle()

        val campsiteNode = campsite.fetchSemanticsNode()

        val checkboxes = composeTestRule.onAllNodes(
            isToggleable(),
            useUnmergedTree = true
        )

        val checkboxNodes = checkboxes.fetchSemanticsNodes()

        val index = checkboxNodes.indices
            .filter { index ->
                checkboxes[index].isDisplayed()
            }
            .minByOrNull { index ->
                abs(
                    checkboxNodes[index].boundsInRoot.center.y -
                            campsiteNode.boundsInRoot.center.y
                )
            } ?: error("No visible checkbox found for $name")

        return checkboxes[index]
    }

    /** Selects or deselects the correct campsite. */
    private fun toggleCampsite(name: String) {
        campsiteCheckbox(name)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        composeTestRule.waitForIdle()
    }

    /** Tests that the screen title appears. */
    @Test
    fun testScreenTitle() {
        openScreen()

        checkText("Join Lottery")
    }

    /** Tests that users must sign in. */
    @Test
    fun testNotSignedIn() {
        openScreen()

        checkText("Please sign in.")

        joinButton().assertDoesNotExist()
    }

    /** Tests a saved user ID without a valid profile. */
    @Test
    fun testMissingProfile() {
        runBlocking {
            authManager.saveUserId(
                UUID.randomUUID().toString()
            )
        }

        openScreen()

        checkText("Unable to load your profile.")
    }

    /** Tests an owner without lottery invitations. */
    @Test
    fun testNoInvitations() {
        createOwner(signIn = true)

        openScreen()

        checkText("You have no lottery invitations.")

        joinButton().assertDoesNotExist()
    }

    /** Tests displaying a valid lottery invitation. */
    @Test
    fun testValidInvitation() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)

        openScreen()

        checkText("Pine Lake Lottery")
        checkText("You have been invited")
        checkText("My Campsites")
    }

    /** Tests lottery creator, dates, times and winner count. */
    @Test
    fun testLotteryInformation() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        val lottery = createLottery(creator, owner)

        openScreen()

        checkText("Created by Lottery Creator")

        checkText("Availability Period")
        checkText(
            "From: ${lottery.availabilityStartDate} 09:00"
        )
        checkText(
            "To: ${lottery.availabilityEndDate} 18:00"
        )

        checkText("Registration Period")
        checkText(
            "From: ${lottery.registrationStartDate} 08:00"
        )
        checkText(
            "To: ${lottery.registrationEndDate} 17:00"
        )

        checkText("Booking Period")
        checkText(
            "From: ${lottery.bookingStartDate} 10:00"
        )
        checkText(
            "To: ${lottery.bookingEndDate} 20:00"
        )

        checkText("Number of winners: 5")
    }

    /** Tests that uninvited lotteries are hidden. */
    @Test
    fun testNotInvited() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(
            creator = creator,
            invitedOwner = owner,
            invited = false
        )

        openScreen()

        checkText("You have no lottery invitations.")

        composeTestRule
            .onNodeWithText("Pine Lake Lottery")
            .assertDoesNotExist()
    }

    /** Tests that owners cannot join their own lotteries. */
    @Test
    fun testOwnLottery() {
        val owner = createOwner(signIn = true)

        createLottery(
            creator = owner,
            invitedOwner = owner
        )

        openScreen()

        checkText("You have no lottery invitations.")
    }

    /** Tests hiding lotteries the owner already joined. */
    @Test
    fun testAlreadyParticipating() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(
            creator = creator,
            invitedOwner = owner,
            alreadyParticipating = true
        )

        openScreen()

        checkText("You have no lottery invitations.")
    }

    /** Tests hiding lotteries with completed draws. */
    @Test
    fun testDrawCompleted() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(
            creator = creator,
            invitedOwner = owner,
            drawCompleted = true
        )

        openScreen()

        checkText("You have no lottery invitations.")
    }

    /** Tests lotteries that do not allow other owners. */
    @Test
    fun testOtherOwnersNotAllowed() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(
            creator = creator,
            invitedOwner = owner,
            allowOtherOwners = false
        )

        openScreen()

        checkText("You have no lottery invitations.")
    }

    /** Tests an invited owner without campsites. */
    @Test
    fun testNoCampsites() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)

        openScreen()

        checkText("You have no campsites.")
        checkText("Selected campsites: 0")

        joinButton().assertIsNotEnabled()
    }

    /** Tests that only the current owner's campsites can be selected. */
    @Test
    fun testCampsiteFiltering() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)

        createCampsite(owner, "My Campsite")
        createCampsite(creator, "Other Owner Campsite")

        openScreen()

        checkText("My Campsite")

        campsiteCheckbox("My Campsite")
            .assertExists()

        composeTestRule
            .onNodeWithText("Other Owner Campsite")
            .assertDoesNotExist()

        composeTestRule
            .onAllNodes(isToggleable())
            .assertCountEquals(1)
    }

    /** Tests automatically selecting a lottery invitation. */
    @Test
    fun testAutomaticSelection() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)
        createCampsite(owner, "My Campsite")

        openScreen()

        checkText("✓ Selected")
        checkText("Selected campsites: 0")

        joinButton().assertIsNotEnabled()
    }

    /** Tests selecting a campsite and enabling joining. */
    @Test
    fun testSelectCampsite() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)
        createCampsite(owner, "My Campsite")

        openScreen()

        checkText("✓ Selected")

        toggleCampsite("My Campsite")

        checkText("Selected campsites: 1")

        campsiteCheckbox("My Campsite")
            .assertIsOn()

        joinButton().assertIsEnabled()
    }

    /** Tests deselecting a campsite and disabling joining. */
    @Test
    fun testDeselectCampsite() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)
        createCampsite(owner, "My Campsite")

        openScreen()

        checkText("✓ Selected")

        toggleCampsite("My Campsite")
        checkText("Selected campsites: 1")

        toggleCampsite("My Campsite")
        checkText("Selected campsites: 0")

        campsiteCheckbox("My Campsite")
            .assertIsOff()

        joinButton().assertIsNotEnabled()
    }

    /** Tests selecting multiple campsites. */
    @Test
    fun testMultipleSelections() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(creator, owner)

        createCampsite(owner, "My First Campsite")
        createCampsite(owner, "My Second Campsite")

        openScreen()

        checkText("✓ Selected")
        checkText("Selected campsites: 0")

        // Select the first campsite.
        toggleCampsite("My First Campsite")

        checkText("Selected campsites: 1")

        campsiteCheckbox("My First Campsite")
            .assertIsOn()

        // Select the second campsite.
        toggleCampsite("My Second Campsite")

        checkText("Selected campsites: 2")

        // Both campsites should now be selected.
        campsiteCheckbox("My First Campsite")
            .assertIsOn()

        campsiteCheckbox("My Second Campsite")
            .assertIsOn()

        joinButton().assertIsEnabled()
    }

    /** Tests clearing selections when switching lotteries. */
    @Test
    fun testSwitchLottery() {
        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        createLottery(
            creator,
            owner,
            campsiteName = "Pine Lake"
        )

        createLottery(
            creator,
            owner,
            campsiteName = "Mountain View"
        )

        createCampsite(owner, "My Campsite")

        openScreen()

        checkText("Pine Lake Lottery")
        checkText("Mountain View Lottery")
        checkText("✓ Selected")

        // Explicitly select the first lottery.
        click("Pine Lake Lottery")

        toggleCampsite("My Campsite")

        checkText("Selected campsites: 1")

        // Switch to the second lottery.
        click("Mountain View Lottery")

        checkText("Selected campsites: 0")

        campsiteCheckbox("My Campsite")
            .assertIsOff()

        joinButton().assertIsNotEnabled()
    }

    /** Tests joining a lottery and updating Firebase. */
    @Test
    fun testSuccessfulJoin() {
        runBlocking {
            assertTrue(
                "Unable to synchronize lottery clock.",
                LotteryClock.synchronize()
            )
        }

        val owner = createOwner(signIn = true)
        val creator = createOwner("Lottery Creator")

        val lottery = createLottery(creator, owner)

        val firstCampsite = createCampsite(
            owner,
            "My First Campsite"
        )

        val secondCampsite = createCampsite(
            owner,
            "My Second Campsite"
        )

        val unselectedCampsite = createCampsite(
            owner,
            "My Unselected Campsite"
        )

        openScreen()

        checkText("✓ Selected")
        checkText("Selected campsites: 0")

        // Select the first campsite.
        toggleCampsite(firstCampsite.name)

        checkText("Selected campsites: 1")

        campsiteCheckbox(firstCampsite.name)
            .assertIsOn()

        // Select the second campsite.
        toggleCampsite(secondCampsite.name)

        checkText("Selected campsites: 2")

        // Verify the correct campsites are selected.
        campsiteCheckbox(firstCampsite.name)
            .assertIsOn()

        campsiteCheckbox(secondCampsite.name)
            .assertIsOn()

        campsiteCheckbox(unselectedCampsite.name)
            .assertIsOff()

        // Join the lottery.
        joinButton()
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        // Successful joining returns to the previous screen.
        waitForText("Open Join Screen")

        composeTestRule
            .onNodeWithText("Open Join Screen")
            .assertIsDisplayed()

        // Retrieves the updated lottery from Firebase.
        val snapshot = Tasks.await(
            db.collection("lottery")
                .document(lottery.id)
                .get(Source.SERVER),
            20,
            TimeUnit.SECONDS
        )

        val updatedLottery =
            snapshot.toObject(Lottery::class.java)

        assertNotNull(updatedLottery)

        val savedLottery = updatedLottery!!

        // Checks that the owner successfully joined.
        assertTrue(
            savedLottery.participatingOwnerIds.contains(owner.id)
        )

        // Checks that both selected campsites were added.
        assertTrue(
            savedLottery.campsiteIds.contains(firstCampsite.id)
        )

        assertTrue(
            savedLottery.campsiteIds.contains(secondCampsite.id)
        )

        // Checks that the original campsites were preserved.
        assertTrue(
            savedLottery.campsiteIds.containsAll(lottery.campsiteIds)
        )

        // Checks that unselected campsites were not added.
        assertFalse(
            savedLottery.campsiteIds.contains(unselectedCampsite.id)
        )
    }

    /** Tests returning to the previous screen. */
    @Test
    fun testBackNavigation() {
        createOwner(signIn = true)

        openScreen()

        checkText("You have no lottery invitations.")

        click("Back")

        waitForText("Open Join Screen")

        composeTestRule
            .onNodeWithText("Open Join Screen")
            .assertIsDisplayed()
    }
}
