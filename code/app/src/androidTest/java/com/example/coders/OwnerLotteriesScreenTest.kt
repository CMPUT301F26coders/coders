package com.example.coders

import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.OwnerLotteriesScreen
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Tests the owner's lottery list, invitation filtering,
 * button availability and navigation.
 */
@RunWith(AndroidJUnit4::class)
class OwnerLotteriesScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val db = Firebase.firestore

    private val context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private val authManager = AuthManager(context)
    private val documents = mutableListOf<DocumentReference>()

    /** Clears the current session before each test. */
    @Before
    fun setUp() {
        runBlocking {
            authManager.clearUserId()
        }
    }

    /** Deletes temporary records and clears the session. */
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

    /** Waits for Firebase operations to complete. */
    private fun <T> await(task: Task<T>): T {
        return Tasks.await(task, 20, TimeUnit.SECONDS)
    }

    /** Saves a temporary Firebase document. */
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

    /** Creates a temporary lottery with optional changes. */
    private fun createLottery(
        owner: Profile,
        name: String = "Test Pine Lake",
        change: (Lottery) -> Lottery = { it }
    ): Lottery {

        val campsite = createCampsite(owner, name)

        val lottery = Lottery(
            id = UUID.randomUUID().toString(),
            campOwnerId = owner.id,
            campsiteIds = listOf(campsite.id),
            winnerCount = 5,
            status = CampOwnerLotteryStatus.Active
        )

        val result = change(lottery)

        save("lottery", result.id, result)

        return result
    }

    /** Opens the lottery list inside a navigation graph. */
    private fun openScreen() {
        composeTestRule.setContent {
            MaterialTheme {
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = "home"
                ) {
                    composable("home") {
                        Button(onClick = {
                            navController.navigate("lotteries")
                        }) {
                            Text("Open Lotteries")
                        }
                    }

                    composable("lotteries") {
                        OwnerLotteriesScreen(navController)
                    }

                    composable("multiOwnerLottery") {
                        Text("Add Lottery Opened")
                    }

                    composable("joinMultiOwnerLottery") {
                        Text("Join Lottery Opened")
                    }

                    composable("ownerLotteryDetails/{lotteryId}") {
                        val id = it.arguments?.getString("lotteryId")

                        Text("Lottery Details: $id")
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Open Lotteries")
            .performClick()
    }

    /** Waits for text to appear. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodesWithText(text)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Waits for a button to become enabled. */
    private fun waitForEnabled(text: String) {
        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodes(
                hasText(text) and isEnabled()
            ).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Tests that the lottery screen opens. */
    @Test
    fun testScreenOpens() {
        openScreen()

        composeTestRule.onNodeWithText("Lotteries")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Back")
            .assertIsDisplayed()
    }

    /** Tests that signed-out users cannot add or join lotteries. */
    @Test
    fun testNotSignedIn() {
        openScreen()
        waitForText("You have no lotteries yet.")

        composeTestRule.onNodeWithText("+ Add Lottery")
            .assertIsNotEnabled()

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests an owner without any lotteries. */
    @Test
    fun testNoLotteries() {
        createOwner()
        openScreen()

        waitForEnabled("+ Add Lottery")
        waitForText("You have no lotteries yet.")

        composeTestRule.onNodeWithText("You have no lotteries yet.")
            .assertIsDisplayed()
    }

    /** Tests that an owner's lottery and campsite are displayed. */
    @Test
    fun testLotteryDisplayed() {
        val owner = createOwner()
        createLottery(owner)

        openScreen()
        waitForText("Test Pine Lake")

        composeTestRule.onNodeWithText("Booking Lottery")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Test Pine Lake")
            .assertIsDisplayed()
    }

    /** Tests that multiple owned lotteries are displayed. */
    @Test
    fun testMultipleLotteries() {
        val owner = createOwner()

        createLottery(owner, "Test Pine Lake")
        createLottery(owner, "Test Mountain View")

        openScreen()

        waitForText("Test Pine Lake")
        waitForText("Test Mountain View")

        composeTestRule.onAllNodesWithText("Booking Lottery")
            .assertCountEquals(2)
    }

    /** Tests that another owner's lottery is not displayed. */
    @Test
    fun testOnlyOwnedLotteries() {
        val owner = createOwner()
        val otherOwner = createOwner(false)

        createLottery(owner, "My Test Campsite")
        createLottery(otherOwner, "Other Test Campsite")

        openScreen()
        waitForText("My Test Campsite")

        composeTestRule.onNodeWithText("Other Test Campsite")
            .assertDoesNotExist()

        composeTestRule.onAllNodesWithText("Booking Lottery")
            .assertCountEquals(1)
    }

    /** Tests that a lottery displays multiple campsite names. */
    @Test
    fun testMultipleCampsites() {
        val owner = createOwner()

        val campsite = createCampsite(owner, "Test Mountain View")

        createLottery(owner, "Test Pine Lake") {
            it.copy(
                campsiteIds = it.campsiteIds + campsite.id
            )
        }

        openScreen()

        composeTestRule.waitUntil(30000) {
            composeTestRule.onAllNodes(
                hasText("Test Pine Lake", substring = true) and
                        hasText("Test Mountain View", substring = true)
            ).fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNode(
            hasText("Test Pine Lake", substring = true) and
                    hasText("Test Mountain View", substring = true)
        ).assertIsDisplayed()
    }

    /** Tests that clicking a lottery opens its correct details. */
    @Test
    fun testLotteryNavigation() {
        val owner = createOwner()
        val lottery = createLottery(owner)

        openScreen()
        waitForText("Test Pine Lake")

        composeTestRule.onNode(
            hasText("Test Pine Lake") and hasClickAction()
        ).performClick()

        waitForText("Lottery Details: ${lottery.id}")

        composeTestRule.onNodeWithText(
            "Lottery Details: ${lottery.id}"
        ).assertIsDisplayed()
    }

    /** Tests navigation to the lottery creation screen. */
    @Test
    fun testAddLotteryNavigation() {
        createOwner()
        openScreen()

        waitForEnabled("+ Add Lottery")

        composeTestRule.onNodeWithText("+ Add Lottery")
            .performClick()

        waitForText("Add Lottery Opened")

        composeTestRule.onNodeWithText("Add Lottery Opened")
            .assertIsDisplayed()
    }

    /** Tests that joining is disabled without an invitation. */
    @Test
    fun testNoInvitation() {
        createOwner()
        openScreen()

        waitForEnabled("+ Add Lottery")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests that a valid invitation enables joining and navigation. */
    @Test
    fun testValidInvitation() {
        val owner = createOwner()
        val otherOwner = createOwner(false)

        createLottery(otherOwner) {
            it.copy(
                allowOtherOwners = true,
                invitedOwnerIds = listOf(owner.id)
            )
        }

        openScreen()
        waitForEnabled("Join Lottery")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsEnabled()
            .performClick()

        waitForText("Join Lottery Opened")

        composeTestRule.onNodeWithText("Join Lottery Opened")
            .assertIsDisplayed()
    }

    /** Tests that an invitation must allow other owners. */
    @Test
    fun testOtherOwnersNotAllowed() {
        val owner = createOwner()
        val otherOwner = createOwner(false)

        createLottery(otherOwner) {
            it.copy(
                allowOtherOwners = false,
                invitedOwnerIds = listOf(owner.id)
            )
        }

        openScreen()
        waitForEnabled("+ Add Lottery")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests that an owner cannot join their own lottery. */
    @Test
    fun testCannotJoinOwnLottery() {
        val owner = createOwner()

        createLottery(owner) {
            it.copy(
                allowOtherOwners = true,
                invitedOwnerIds = listOf(owner.id)
            )
        }

        openScreen()
        waitForText("Test Pine Lake")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests that already joined lotteries cannot be joined again. */
    @Test
    fun testAlreadyJoined() {
        val owner = createOwner()
        val otherOwner = createOwner(false)

        createLottery(otherOwner) {
            it.copy(
                allowOtherOwners = true,
                invitedOwnerIds = listOf(owner.id),
                participatingOwnerIds = listOf(owner.id)
            )
        }

        openScreen()
        waitForEnabled("+ Add Lottery")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests that completed draws cannot be joined. */
    @Test
    fun testDrawCompleted() {
        val owner = createOwner()
        val otherOwner = createOwner(false)

        createLottery(otherOwner) {
            it.copy(
                allowOtherOwners = true,
                invitedOwnerIds = listOf(owner.id),
                drawCompleted = true
            )
        }

        openScreen()
        waitForEnabled("+ Add Lottery")

        composeTestRule.onNodeWithText("Join Lottery")
            .assertIsNotEnabled()
    }

    /** Tests that new lotteries appear automatically. */
    @Test
    fun testLiveLotteryUpdate() {
        val owner = createOwner()

        openScreen()
        waitForEnabled("+ Add Lottery")
        waitForText("You have no lotteries yet.")

        createLottery(owner, "New Test Campsite")

        waitForText("New Test Campsite")

        composeTestRule.onNodeWithText("New Test Campsite")
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("You have no lotteries yet.")
            .assertDoesNotExist()
    }

    /** Tests that the Back button returns to the previous screen. */
    @Test
    fun testBackNavigation() {
        openScreen()

        composeTestRule.onNodeWithText("Back")
            .performClick()

        waitForText("Open Lotteries")

        composeTestRule.onNodeWithText("Open Lotteries")
            .assertIsDisplayed()
    }
}
