package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.OwnerCampsitesScreen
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
 * Tests owner campsite listings, campsite management,
 * Firebase updates and navigation.
 */
@RunWith(AndroidJUnit4::class)
class OwnerCampsiteScreenTest {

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

    /** Removes temporary Firebase documents after each test. */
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
        signIn: Boolean = true
    ): Profile {

        val owner = Profile(
            name = "Test Owner",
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
        name: String = "Test Pine Lake"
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

    /** Checks whether a campsite exists in Firebase. */
    private fun campsiteExists(id: String): Boolean {
        return Tasks.await(
            db.collection("campsites")
                .document(id)
                .get(Source.SERVER),
            20,
            TimeUnit.SECONDS
        ).exists()
    }

    /** Opens the campsite screen with test navigation routes. */
    private fun openScreen(
        savedStateHandle: SavedStateHandle? = null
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
                                navController.navigate("ownerCampsites")
                            }
                        ) {
                            Text("Open Campsites")
                        }
                    }

                    composable("ownerCampsites") {
                        OwnerCampsitesScreen(
                            navController = navController,
                            savedStateHandle = savedStateHandle
                        )
                    }

                    composable("campsiteDetails/{id}") {
                        Text("Details: ${it.arguments?.getString("id")}")
                    }

                    composable("booked_dates/{id}") {
                        Text("Booked Dates: ${it.arguments?.getString("id")}")
                    }

                    composable("create_campsite") {
                        Text("Create Campsite Screen")
                    }
                }
            }
        }

        composeTestRule
            .onNodeWithText("Open Campsites")
            .performClick()
    }

    /** Waits for information to load. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule
                .onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** Checks text displayed inside the campsite list. */
    private fun checkText(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** Clicks a button or campsite inside the list. */
    private fun click(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .performScrollTo()
            .performClick()
    }

    /** Checks text on a dialog or destination screen. */
    private fun checkDisplayed(text: String) {
        waitForText(text)

        composeTestRule
            .onNodeWithText(text)
            .assertIsDisplayed()
    }

    /** Opens the campsite deletion dialog. */
    private fun openDeleteDialog(campsite: Campsite) {
        waitForText(campsite.name)

        composeTestRule
            .onNodeWithContentDescription("Delete")
            .performScrollTo()
            .performClick()
    }

    /** Tests that the campsite screen opens correctly. */
    @Test
    fun testScreenLoads() {
        createOwner()

        openScreen()

        checkText("My Campsites:")
        checkText("Register a Campsite")
    }

    /** Tests an owner without registered campsites. */
    @Test
    fun testNoCampsites() {
        createOwner()

        openScreen()

        checkText("Register a Campsite")

        composeTestRule
            .onAllNodesWithContentDescription("Delete")
            .assertCountEquals(0)
    }

    /** Tests campsite name, location and capacity. */
    @Test
    fun testCampsiteInformation() {
        val owner = createOwner()

        createCampsite(owner)

        openScreen()

        checkText("Test Pine Lake")
        checkText("Jasper, Alberta")
        checkText("4 guests")
        checkText("Booked Dates")
    }

    /** Tests displaying multiple campsites. */
    @Test
    fun testMultipleCampsites() {
        val owner = createOwner()

        createCampsite(owner, "Test Pine Lake")
        createCampsite(owner, "Test Mountain View")

        openScreen()

        checkText("Test Pine Lake")
        checkText("Test Mountain View")
    }

    /** Tests that only the signed-in owner's campsites appear. */
    @Test
    fun testOwnerFiltering() {
        val owner = createOwner()

        val otherOwner = createOwner(signIn = false)

        createCampsite(owner, "My Test Campsite")
        createCampsite(otherOwner, "Other Owner Campsite")

        openScreen()

        checkText("My Test Campsite")

        composeTestRule
            .onNodeWithText("Other Owner Campsite")
            .assertDoesNotExist()
    }

    /** Tests that signed-out users cannot see owner listings. */
    @Test
    fun testNotSignedIn() {
        val owner = createOwner(signIn = false)

        createCampsite(owner, "Private Test Campsite")

        openScreen()

        checkText("My Campsites:")

        composeTestRule
            .onNodeWithText("Private Test Campsite")
            .assertDoesNotExist()
    }

    /** Tests navigation to the correct campsite details. */
    @Test
    fun testCampsiteDetails() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        click(campsite.name)

        checkDisplayed("Details: ${campsite.id}")
    }

    /** Tests navigation to the correct campsite's booked dates. */
    @Test
    fun testBookedDates() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        waitForText(campsite.name)

        click("Booked Dates")

        checkDisplayed("Booked Dates: ${campsite.id}")
    }

    /** Tests navigation to campsite registration. */
    @Test
    fun testRegisterCampsite() {
        createOwner()

        openScreen()

        composeTestRule
            .onNodeWithTag("registerCampsiteButton")
            .performScrollTo()
            .performClick()

        checkDisplayed("Create Campsite Screen")
    }

    /** Tests that deleting requires confirmation. */
    @Test
    fun testDeleteConfirmation() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        openDeleteDialog(campsite)

        checkDisplayed("Delete ${campsite.name}?")
        checkDisplayed("Are you sure? cant undo.")
        checkDisplayed("Nevermind")

        assertTrue(campsiteExists(campsite.id))
    }

    /** Tests cancelling campsite deletion. */
    @Test
    fun testCancelDeletion() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        openDeleteDialog(campsite)

        composeTestRule
            .onNodeWithText("Nevermind")
            .performClick()

        checkText(campsite.name)

        composeTestRule
            .onNodeWithText("Delete ${campsite.name}?")
            .assertDoesNotExist()

        assertTrue(campsiteExists(campsite.id))
    }

    /** Tests removing a campsite from Firebase and the screen. */
    @Test
    fun testConfirmDeletion() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        openDeleteDialog(campsite)

        composeTestRule
            .onNodeWithText("Delete")
            .performClick()

        composeTestRule.waitUntil(30000) {
            composeTestRule
                .onAllNodesWithText(campsite.name)
                .fetchSemanticsNodes()
                .isEmpty()
        }

        composeTestRule.waitUntil(30000) {
            !campsiteExists(campsite.id)
        }

        assertFalse(campsiteExists(campsite.id))
    }

    /** Tests that new campsites appear automatically. */
    @Test
    fun testLiveCampsiteUpdate() {
        val owner = createOwner()

        createCampsite(owner, "Original Campsite")

        openScreen()

        checkText("Original Campsite")

        createCampsite(owner, "New Test Campsite")

        checkText("New Test Campsite")
        checkText("Original Campsite")
    }

    /** Tests campsite image placeholder and upload controls. */
    @Test
    fun testCampsiteImage() {
        val owner = createOwner()
        val campsite = createCampsite(owner)

        openScreen()

        waitForText(campsite.name)

        composeTestRule
            .onNodeWithContentDescription(
                "Campsite image for ${campsite.name}",
                useUnmergedTree = true
            )
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(
                "uploadCampsiteImage_${campsite.id}",
                useUnmergedTree = true
            )
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHasClickAction()
    }

    /** Tests the registration success message. */
    @Test
    fun testRegistrationConfirmation() {
        createOwner()

        val savedStateHandle = SavedStateHandle()

        openScreen(savedStateHandle)

        checkText("My Campsites:")

        composeTestRule.mainClock.autoAdvance = false

        try {
            composeTestRule.runOnIdle {
                savedStateHandle[CAMPSITE_REGISTERED_RESULT_KEY] =
                    "Campsite registered successfully."
            }

            composeTestRule.mainClock.advanceTimeBy(1000)

            checkDisplayed("Campsite registered successfully.")

            composeTestRule.runOnIdle {
                assertNull(
                    savedStateHandle.get<String>(
                        CAMPSITE_REGISTERED_RESULT_KEY
                    )
                )
            }
        } finally {
            composeTestRule.mainClock.autoAdvance = true
        }
    }

    /** Tests returning to the previous screen. */
    @Test
    fun testBackNavigation() {
        createOwner()

        openScreen()

        composeTestRule
            .onNodeWithContentDescription("Back")
            .performClick()

        checkDisplayed("Open Campsites")
    }
}
