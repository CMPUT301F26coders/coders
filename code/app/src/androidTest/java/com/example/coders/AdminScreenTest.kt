/**
 * Exercises admin browsing and role-dependent controls through production Compose screens.
 * Run only against a dedicated test Firestore project.
 * Outstanding issues: notification/message log screen selectors and deletion dialog selectors
 * were not available; those flows require additional tests once their source is available.
 */
package com.example.coders

import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.AdminSearchScreen
import com.example.coders.ui.theme.CodersTheme
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AdminScreenTest {
    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    private val testEmail = "admin-screen-${UUID.randomUUID()}@example.com"
    private val firestore = Firebase.firestore
    private val createdDocuments = mutableListOf<DocumentReference>()

    @get:Rule
    val testRule: TestRule = freshSessionRule(composeTestRule)

    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    /** Removes only the records created by this test, and clears its saved session. */
    @After
    fun cleanUpFirebaseTestRecords() {
        val failures = mutableListOf<Throwable>()
        runCatching {
            val profiles = await(firestore.collection("profiles").whereEqualTo("email", testEmail).get())
            createdDocuments += profiles.documents.map { it.reference }
        }.exceptionOrNull()?.let { failures.add(it) }
        createdDocuments.distinctBy { it.path }.forEach { document ->
            runCatching { await(document.delete()) }.exceptionOrNull()?.let { failures.add(it) }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { AuthManager(context).clearUserId() }
        composeTestRule.runOnUiThread { UserSession.initializeView(Profile(type = "User")) }
        assertTrue("Fixture cleanup failed: $failures", failures.isEmpty())
    }

    /** Waits for the production UI to display the expected text. */
    private fun waitForText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Signs up through the same production flow used by the existing UI tests. */
    private fun signUpAs(role: UserRole): String {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("firstNameInput").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("firstNameInput").performTextInput("AdminTest")
        composeTestRule.onNodeWithTag("lastNameInput").performTextInput("Viewer")
        composeTestRule.onNodeWithTag("emailInput").performTextInput(testEmail)
        composeTestRule.onNodeWithTag("phoneInput").performTextInput("7801234567")
        composeTestRule.onNodeWithText(role.name).performClick()
        composeTestRule.onNodeWithText("Sign Up").performClick()
        waitForText("Home")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = runBlocking { AuthManager(context).getCurrentUserId() }
            ?: error("Sign-up did not save the profile ID")
        createdDocuments += firestore.collection("profiles").document(id)
        composeTestRule.runOnIdle { assertEquals(role, UserSession.userRole) }
        return id
    }

    private fun openProfile() {
        composeTestRule.onNodeWithContentDescription("Profile").performClick()
        waitForText("Switch View")
    }

    private fun openViewMenu() {
        composeTestRule.onNodeWithText("Switch View").performScrollTo().performClick()
        waitForText("Campsite Owner")
    }

    private fun switchView(label: String, mode: ViewMode) {
        openViewMenu()
        composeTestRule.onNodeWithText(label).performClick()
        composeTestRule.runOnIdle { assertEquals(mode, UserSession.viewMode) }
    }

    private fun seed(collection: String, id: String, value: Any) {
        val document = firestore.collection(collection).document(id)
        createdDocuments += document
        await(document.set(value))
    }

    /** Renders the production admin search screen after authenticating the test admin. */
    private fun showAdminSearch() {
        composeTestRule.runOnIdle { assertEquals(ViewMode.ADMIN, UserSession.viewMode) }
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent {
                CodersTheme {
                    val navController = rememberNavController()
                    NavHost(navController, startDestination = "adminsearch") {
                        composable("adminsearch") { AdminSearchScreen(navController) }
                    }
                }
            }
        }
        waitForText("Browse Campsites")
    }

    private fun signUpAndOpenAdminSearch(): String {
        val id = signUpAs(UserRole.ADMIN)
        openProfile()
        switchView("Admin", ViewMode.ADMIN)
        showAdminSearch()
        return id
    }

    @Test
    fun normalUser_cannotSeeAdminViewOption() {
        signUpAs(UserRole.NORMAL)
        openProfile()
        openViewMenu()
        composeTestRule.onNodeWithText("Entrant").assertExists()
        composeTestRule.onNodeWithText("Campsite Owner").assertExists()
        composeTestRule.onNodeWithText("Admin").assertDoesNotExist()
    }

    @Test
    fun admin_canSwitchBetweenAllViews() {
        signUpAs(UserRole.ADMIN)
        openProfile()
        switchView("Entrant", ViewMode.ENTRANT)
        switchView("Campsite Owner", ViewMode.CAMP_OWNER)
        switchView("Admin", ViewMode.ADMIN)
        composeTestRule.runOnIdle { assertEquals(UserRole.ADMIN, UserSession.userRole) }
    }

    @Test
    fun notificationToggle_onlyAppearsInEntrantView() {
        signUpAs(UserRole.ADMIN)
        openProfile()
        switchView("Entrant", ViewMode.ENTRANT)
        composeTestRule.onNodeWithText("Turn Off Notifications").assertExists()
        switchView("Campsite Owner", ViewMode.CAMP_OWNER)
        composeTestRule.onNodeWithText("Turn Off Notifications").assertDoesNotExist()
        switchView("Admin", ViewMode.ADMIN)
        composeTestRule.onNodeWithText("Turn Off Notifications").assertDoesNotExist()
    }

    @Test
    fun admin_canBrowseCampsitesAndSearchByName() {
        val suffix = UUID.randomUUID().toString()
        val owner = Profile(name = "Fixture Owner $suffix")
        val matching = Campsite(name = "Matching $suffix", location = "Jasper, AB", capacity = 4,
            campOwner = owner, campOwnerId = owner.id, mapLocation = "52.87,-118.08")
        val other = matching.copy(id = UUID.randomUUID().toString(), name = "Different $suffix")
        seed("profiles", owner.id, owner)
        seed("campsites", matching.id, matching)
        seed("campsites", other.id, other)
        signUpAndOpenAdminSearch()
        composeTestRule.onNodeWithText("Search Campsites...").performTextInput(matching.name)
        waitForText(matching.name)
        composeTestRule.onNodeWithText(other.name).assertDoesNotExist()
    }

    @Test
    fun admin_canBrowseOtherProfiles() {
        val other = Profile(name = "Browse Profile ${UUID.randomUUID()}")
        seed("profiles", other.id, other)
        signUpAndOpenAdminSearch()
        composeTestRule.onNodeWithText("Profiles").performClick()
        waitForText("Browse Profiles")
        composeTestRule.onNodeWithText("Search Profiles...").performTextInput(other.name)
        waitForText(other.name)
        composeTestRule.onNodeWithText(other.name).assertExists()
    }

    @Test
    fun admin_canOpenImagesBrowsingTab() {
        signUpAndOpenAdminSearch()
        composeTestRule.onNodeWithText("Images").performClick()
        waitForText("Browse Images")
        // This verifies navigation to the tab, not rendering of an individual image.
    }
}
