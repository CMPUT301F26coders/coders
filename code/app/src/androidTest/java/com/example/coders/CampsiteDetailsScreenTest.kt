package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.CampsiteDetailsScreen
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
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Tests campsite details, owner permissions, lottery joining,
 * campsite information and navigation.
 */
@RunWith(AndroidJUnit4::class)
class CampsiteDetailsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val db = Firebase.firestore

    private val instrumentation =
        InstrumentationRegistry.getInstrumentation()

    private val authManager =
        AuthManager(instrumentation.targetContext)

    private val createdDocuments =
        mutableListOf<DocumentReference>()

    /** Clears the session before each test. */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()
        }

        instrumentation.runOnMainSync {
            UserSession.clearSession()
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

            instrumentation.runOnMainSync {
                UserSession.clearSession()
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

    /** Creates a temporary user profile. */
    private fun createProfile(
        name: String = "Test Owner",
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

            instrumentation.runOnMainSync {
                UserSession.initializeView(profile)
                UserSession.switchView(ViewMode.ENTRANT)
            }
        }

        return profile
    }

    /** Creates a temporary campsite. */
    private fun createCampsite(
        owner: Profile = createProfile(),
        mapLocation: String = "",
        tags: List<String> = emptyList()
    ): Campsite {

        val campsite = Campsite(
            name = "Test Pine Lake",
            location = "Jasper, Alberta",
            description = "A beautiful campsite beside the lake.",
            capacity = 4,
            mapLocation = mapLocation,
            campOwner = owner,
            campOwnerId = owner.id,
            tags = tags,
            rating = null
        )

        saveDocument("campsites", campsite.id, campsite)

        return campsite
    }

    /** Creates a lottery with configurable registration settings. */
    private fun createLottery(
        campsite: Campsite,
        ownerId: String = campsite.campOwnerId,
        registrationOpen: Boolean = true,
        drawCompleted: Boolean = false,
        entrants: List<String> = emptyList(),
        participatingOwners: List<String> = emptyList()
    ): Lottery {

        runBlocking {
            assertTrue(
                "Unable to synchronize lottery clock.",
                LotteryClock.synchronize()
            )
        }

        val today = LotteryClock.now()!!.toLocalDate()

        val endDate = if (registrationOpen) {
            today.plusDays(1)
        } else {
            today.minusDays(1)
        }

        val lottery = Lottery(
            campOwnerId = ownerId,
            campsiteIds = listOf(campsite.id),
            registrationStartDate = today.minusDays(5).toString(),
            registrationStartTime = "08:00",
            registrationEndDate = endDate.toString(),
            registrationEndTime = "18:00",
            bookingStartDate = today.plusDays(3).toString(),
            bookingStartTime = "08:00",
            bookingEndDate = today.plusDays(5).toString(),
            bookingEndTime = "18:00",
            availabilityStartDate = today.plusDays(10).toString(),
            availabilityStartTime = "08:00",
            availabilityEndDate = today.plusDays(20).toString(),
            availabilityEndTime = "18:00",
            winnerCount = 2,
            waitlistCapacity = 10,
            status = CampOwnerLotteryStatus.Active,
            drawCompleted = drawCompleted,
            waitlistEntrantIds = entrants,
            participatingOwnerIds = participatingOwners
        )

        saveDocument("lottery", lottery.id, lottery)

        return lottery
    }

    /** Opens the campsite details screen. */
    private fun openScreen(campsite: Campsite) {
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
                                navController.navigate("details")
                            }
                        ) {
                            Text("Open Campsite")
                        }
                    }

                    composable("details") {
                        CampsiteDetailsScreen(
                            navController = navController,
                            campsite = campsite
                        )
                    }

                    composable("edit_campsite/{id}") {
                        Text("Edit: ${it.arguments?.getString("id")}")
                    }

                    composable("campsite_ratings/{id}") {
                        Text("Ratings: ${it.arguments?.getString("id")}")
                    }

                    composable("campsite_reviews/{id}") {
                        Text("Reviews: ${it.arguments?.getString("id")}")
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Campsite")
            .performClick()
    }

    /** Waits for expected text to appear. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule
                .onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** Waits for a lottery button to appear. */
    private fun waitForLottery(lottery: Lottery) {
        composeTestRule.waitUntil(30000) {
            composeTestRule
                .onAllNodesWithTag(
                    "joinWaitlistButton_${lottery.id}"
                )
                .fetchSemanticsNodes()
                .isNotEmpty()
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

    /** Clicks a button inside the scrollable screen. */
    private fun click(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .performScrollTo()
            .performClick()
    }

    /** Checks text on a destination screen or dialog. */
    private fun checkDisplayed(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .assertIsDisplayed()
    }

    /** Tests the campsite name, location and description. */
    @Test
    fun testCampsiteInformation() {
        val campsite = createCampsite()

        openScreen(campsite)

        checkText("Test Pine Lake")
        checkText("Jasper, Alberta")
        checkText("About This Campsite")
        checkText("A beautiful campsite beside the lake.")
    }

    /** Tests the maximum guest capacity. */
    @Test
    fun testMaximumOccupancy() {
        val campsite = createCampsite()

        openScreen(campsite)

        checkText("Maximum Occupancy: 4 guests")
    }

    /** Tests a campsite that has no rating. */
    @Test
    fun testNoRating() {
        val campsite = createCampsite()

        openScreen(campsite)

        checkText("Rating: Not rated yet")
    }

    /** Tests the displayed campsite owner's name. */
    @Test
    fun testOwnerInformation() {
        val owner = createProfile("John Smith")
        val campsite = createCampsite(owner)

        openScreen(campsite)

        checkText("Campsite Owner: John Smith")
    }

    /** Tests displaying campsite amenities. */
    @Test
    fun testAmenities() {
        val campsite = createCampsite(
            tags = listOf("WiFi", "Fire Pit", "Parking")
        )

        openScreen(campsite)

        checkText("Amenities & Features")
        checkText("• WiFi")
        checkText("• Fire Pit")
        checkText("• Parking")
    }

    /** Tests a campsite without amenities. */
    @Test
    fun testNoAmenities() {
        val campsite = createCampsite()

        openScreen(campsite)

        checkText("No amenities listed")
    }

    /** Tests valid campsite coordinates. */
    @Test
    fun testValidCoordinates() {
        val campsite = createCampsite(
            mapLocation = "53.6015, -112.8683"
        )

        openScreen(campsite)

        checkText("Campsite Location")

        val coordinates =
            String.format(
                Locale.getDefault(),
                "Latitude: %.6f\nLongitude: %.6f",
                53.6015,
                -112.8683
            )

        checkText(coordinates)
    }

    /** Tests invalid campsite coordinates. */
    @Test
    fun testInvalidCoordinates() {
        val campsite = createCampsite(
            mapLocation = "100.0, 200.0"
        )

        openScreen(campsite)

        checkText(
            "Map location is not available for this campsite."
        )
    }

    /** Tests displaying the QR code section. */
    @Test
    fun testQrCodeSection() {
        val campsite = createCampsite()

        openScreen(campsite)

        checkText("Campsite QR Code")
    }

    /** Tests that the owner can edit their campsite. */
    @Test
    fun testEditCampsite() {
        val owner = createProfile(signIn = true)
        val campsite = createCampsite(owner)

        openScreen(campsite)

        click("Edit Campsite")

        checkDisplayed("Edit: ${campsite.id}")
    }

    /** Tests that another user cannot edit the campsite. */
    @Test
    fun testEditPermissions() {
        createProfile("Test Entrant", signIn = true)

        val campsite = createCampsite()

        val lottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(lottery)

        composeTestRule
            .onNodeWithText("Edit Campsite")
            .assertDoesNotExist()
    }

    /** Tests navigation to campsite ratings. */
    @Test
    fun testRatingsNavigation() {
        val campsite = createCampsite()

        openScreen(campsite)

        click("View all ratings")

        checkDisplayed("Ratings: ${campsite.id}")
    }

    /** Tests navigation to campsite reviews. */
    @Test
    fun testReviewsNavigation() {
        val campsite = createCampsite()

        openScreen(campsite)

        click("View all reviews")

        checkDisplayed("Reviews: ${campsite.id}")
    }

    /** Tests that an active lottery can be joined. */
    @Test
    fun testActiveLottery() {
        createProfile("Test Entrant", signIn = true)

        val campsite = createCampsite()
        val lottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(lottery)

        composeTestRule
            .onNodeWithTag("joinWaitlistButton_${lottery.id}")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextEquals("Join Lottery")
    }

    /** Tests that closed lotteries cannot be joined. */
    @Test
    fun testClosedLottery() {
        createProfile("Test Entrant", signIn = true)

        val campsite = createCampsite()

        val closedLottery = createLottery(
            campsite = campsite,
            registrationOpen = false
        )

        val activeLottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(activeLottery)

        composeTestRule
            .onNodeWithTag(
                "joinWaitlistButton_${closedLottery.id}"
            )
            .assertDoesNotExist()
    }

    /** Tests that completed lotteries are hidden. */
    @Test
    fun testCompletedLottery() {
        createProfile("Test Entrant", signIn = true)

        val campsite = createCampsite()

        val completedLottery = createLottery(
            campsite = campsite,
            drawCompleted = true
        )

        val activeLottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(activeLottery)

        composeTestRule
            .onNodeWithTag(
                "joinWaitlistButton_${completedLottery.id}"
            )
            .assertDoesNotExist()
    }

    /** Tests that entrants cannot join the same lottery twice. */
    @Test
    fun testAlreadyJoined() {
        val entrant = createProfile(
            "Test Entrant",
            signIn = true
        )

        val campsite = createCampsite()

        val lottery = createLottery(
            campsite = campsite,
            entrants = listOf(entrant.id)
        )

        openScreen(campsite)

        waitForLottery(lottery)

        composeTestRule
            .onNodeWithTag("joinWaitlistButton_${lottery.id}")
            .assertTextEquals("On Waiting List")
            .assertIsNotEnabled()
    }

    /** Tests that lottery managers cannot join their own lottery. */
    @Test
    fun testLotteryManager() {
        val manager = createProfile(
            "Lottery Manager",
            signIn = true
        )

        val campsite = createCampsite()

        val managedLottery = createLottery(
            campsite = campsite,
            ownerId = manager.id
        )

        val activeLottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(activeLottery)

        composeTestRule
            .onNodeWithTag(
                "joinWaitlistButton_${managedLottery.id}"
            )
            .assertDoesNotExist()
    }

    /** Tests joining a lottery and saving the entrant in Firebase. */
    @Test
    fun testJoinLottery() {
        val entrant = createProfile(
            "Test Entrant",
            signIn = true
        )

        val campsite = createCampsite()
        val lottery = createLottery(campsite)

        openScreen(campsite)

        waitForLottery(lottery)

        composeTestRule
            .onNodeWithTag("joinWaitlistButton_${lottery.id}")
            .performScrollTo()
            .performClick()

        checkDisplayed("Joined Lottery")

        checkDisplayed(
            "You have joined the waiting list for ${campsite.name}."
        )

        composeTestRule
            .onNodeWithText("OK")
            .performClick()

        checkText("On Waiting List")

        composeTestRule
            .onNodeWithTag("joinWaitlistButton_${lottery.id}")
            .assertIsNotEnabled()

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

        assertTrue(
            updatedLottery!!.waitlistEntrantIds.contains(entrant.id)
        )
    }

    /** Tests returning to the previous screen. */
    @Test
    fun testBackNavigation() {
        val campsite = createCampsite()

        openScreen(campsite)

        click("Back")

        checkDisplayed("Open Campsite")
    }
}
