/** Exercises the production messages and chat screens against a designated test Firestore project. */
package com.example.coders

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.coders.ui.screens.ChatData
import com.example.coders.ui.screens.ChatScreen
import com.example.coders.ui.screens.MessagesScreen
import com.example.coders.ui.theme.CodersTheme
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MessagingScreenTest {
    private val composeTestRule = createAndroidComposeRule<MainActivity>()
    private val firestore = Firebase.firestore
    private val createdDocuments = mutableListOf<DocumentReference>()
    private val suffix = UUID.randomUUID().toString().take(8)
    private val testEmail = "messaging-ui-${UUID.randomUUID()}@example.com"
    @get:Rule
    val testRule: TestRule = freshSessionRule(composeTestRule)

    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    private fun seed(collection: String, id: String, value: Any): DocumentReference {
        val ref = firestore.collection(collection).document(id)
        createdDocuments += ref
        await(ref.set(value))
        return ref
    }

    @After
    fun cleanUpFirebaseTestRecords() {
        // Dispose the screen's reservation and conversation listeners before deleting fixtures.
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent { }
            ChatData.conversationId = ""
            ChatData.otherPerson = ""
            UserSession.clearSession()
        }
        composeTestRule.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { AuthManager(context).clearUserId() }
        val failures = createdDocuments.distinctBy { it.path }.asReversed().mapNotNull {
            runCatching { await(it.delete()) }.exceptionOrNull()
        }
        assertTrue("Fixture cleanup failed: $failures", failures.isEmpty())
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 20_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Seeds a unique profile and uses the same saved-ID mechanism as the running app. */
    private fun signIn(role: UserRole = UserRole.NORMAL, mode: ViewMode = ViewMode.ENTRANT): Profile {
        val profile = Profile(name = "Messaging Viewer $suffix", email = testEmail, phone = "7801234567", type = if (role == UserRole.ADMIN) "Admin" else "User")
        seed("profiles", profile.id, profile)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { AuthManager(context).saveUserId(profile.id) }
        composeTestRule.runOnUiThread {
            UserSession.clearSession()
            UserSession.initializeView(profile)
            UserSession.switchView(mode)
        }
        return profile
    }

    private data class Fixture(val conversation: Conversation, val campsite: Campsite, val owner: Profile, val entrant: Profile)

    /** Creates independent profile and campsite documents for the production ID-based lookups. */
    private fun fixture(viewer: Profile? = null, ownerView: Boolean = false, empty: Boolean = false): Fixture {
        val owner = if (ownerView && viewer != null) viewer else Profile(name = "Messaging Owner $suffix")
        val entrant = if (!ownerView && viewer != null) viewer else Profile(name = "Messaging Entrant $suffix")
        if (owner.id != viewer?.id) seed("profiles", owner.id, owner)
        if (entrant.id != viewer?.id) seed("profiles", entrant.id, entrant)
        val campsite = Campsite(name = "Messaging Camp ${UUID.randomUUID().toString().take(8)}", location = "Jasper, AB", capacity = 4, campOwnerId = owner.id)
        seed("campsites", campsite.id, campsite)
        val messages = if (empty) emptyList() else listOf(Message(entrant, "Earlier $suffix", "2026-11-30 10:00:00"), Message(owner, "Latest $suffix", "2026-11-30 10:01:00"))
        val conversation = Conversation(messages = messages, campOwnerId = owner.id, entrantId = entrant.id, campsiteId = campsite.id, participantIds = listOf(owner.id, entrant.id))
        return Fixture(conversation, campsite, owner, entrant)
    }

    private fun saveConversation(fixture: Fixture) = seed("conversation", fixture.conversation.id, fixture.conversation)

    /** Renders production screens in a small navigation graph, as in the team's other UI tests. */
    private fun showMessages() {
        composeTestRule.runOnUiThread {
            composeTestRule.activity.setContent {
                CodersTheme {
                    val nav = rememberNavController()
                    NavHost(navController = nav, startDestination = "messages") {
                        composable("messages") { MessagesScreen(nav) }
                        composable("chat") { ChatScreen(nav) }
                    }
                }
            }
        }
    }

    private fun showChat(fixture: Fixture) {
        composeTestRule.runOnUiThread {
            ChatData.conversationId = fixture.conversation.id
            ChatData.otherPerson = fixture.owner.name
            composeTestRule.activity.setContent {
                CodersTheme { ChatScreen(rememberNavController()) }
            }
        }
    }

    @Test
    fun entrant_seesOwnerCampsiteAndLatestMessageOnlyForOwnConversation() {
        val viewer = signIn()
        val own = fixture(viewer)
        val unrelated = fixture()
        saveConversation(own)
        saveConversation(unrelated)
        showMessages()
        waitForText(own.campsite.name)
        composeTestRule.onNodeWithText(own.owner.name).assertExists()
        composeTestRule.onNodeWithText("Latest $suffix").assertExists()
        composeTestRule.onNodeWithText("2026-11-30 10:01:00").assertExists()
        composeTestRule.onNodeWithText("Earlier $suffix").assertDoesNotExist()
        composeTestRule.onNodeWithText(unrelated.campsite.name).assertDoesNotExist()
    }

    @Test
    fun owner_seesEntrantAndEmptyConversationPlaceholder() {
        val viewer = signIn(mode = ViewMode.CAMP_OWNER)
        val f = fixture(viewer, ownerView = true, empty = true)
        saveConversation(f)
        showMessages()
        waitForText(f.campsite.name)
        composeTestRule.onNodeWithText(f.entrant.name).assertExists()
        composeTestRule.onNodeWithText("No messages yet").assertExists()
    }

    @Test
    fun noConversations_showsEmptyState() {
        signIn()
        showMessages()
        waitForText("No conversations yet.")
    }

    /** A legacy reservation without a chat should create one when MessagesScreen opens. */
    private fun verifyReservationBackfill(mode: ViewMode, status: ReservationStatus) {
        val viewer = signIn(mode = mode)
        val f = fixture(viewer, ownerView = mode == ViewMode.CAMP_OWNER, empty = true)
        val r = Reservation(campsiteId = f.campsite.id, campOwnerId = f.owner.id, entrantIds = listOf(f.entrant.id), status = status)
        val conversationId = "${r.id}_${f.entrant.id}"
        val chatRef = firestore.collection("conversation").document(conversationId)
        createdDocuments += chatRef
        seed("reservation", r.id, r)
        assertFalse(await(chatRef.get(Source.SERVER)).exists())
        showMessages()
        waitForText(f.campsite.name)
        val saved = await(chatRef.get(Source.SERVER)).toObject(Conversation::class.java)
        assertNotNull(saved)
        assertEquals(listOf(f.owner.id, f.entrant.id), saved!!.participantIds)
        composeTestRule.onNodeWithText("No messages yet").assertExists()
    }

    @Test
    fun entrantMessages_backfillsPastReservation() = verifyReservationBackfill(ViewMode.ENTRANT, ReservationStatus.Past)

    @Test
    fun ownerMessages_backfillsActiveReservation() = verifyReservationBackfill(ViewMode.CAMP_OWNER, ReservationStatus.Active)

    @Test
    fun preview_opensCorrectChatAndShowsMessageHistory() {
        val viewer = signIn()
        val f = fixture(viewer)
        saveConversation(f)
        showMessages()
        waitForText(f.campsite.name)
        composeTestRule.onNodeWithText(f.campsite.name).performClick()
        waitForText("Earlier $suffix")
        composeTestRule.onNodeWithText("Latest $suffix").assertExists()
        assertEquals(f.conversation.id, ChatData.conversationId)
        assertEquals(f.owner.name, ChatData.otherPerson)
    }

    @Test
    fun chat_sendsTrimmedMessageAndReceivesLiveUpdate() {
        val viewer = signIn()
        val f = fixture(viewer)
        val ref = saveConversation(f)
        showChat(f)
        waitForText("Latest $suffix")
        val send = composeTestRule.onNodeWithText("➜")
        composeTestRule.waitUntil(timeoutMillis = 20_000) {
            composeTestRule.onAllNodes(hasText("➜") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNode(hasSetTextAction()).performTextInput("  Hello $suffix  ")
        send.performClick()
        waitForText("Hello $suffix")
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        var saved: Conversation? = null
        do {
            saved = await(ref.get(Source.SERVER)).toObject(Conversation::class.java)
            if (saved?.messages?.lastOrNull()?.content == "Hello $suffix") break
            Thread.sleep(100)
        } while (System.nanoTime() < deadline)
        val messages = requireNotNull(saved).messages
        assertEquals(3, messages.size)
        assertEquals(f.conversation.messages, messages.take(2))
        assertEquals(viewer.id, messages.last().senderId)
        assertEquals("Hello $suffix", messages.last().content)
        assertTrue(messages.last().date.isNotBlank())
        composeTestRule.waitUntil(timeoutMillis = 20_000) {
            composeTestRule.onAllNodesWithText("Type a message...").fetchSemanticsNodes().isNotEmpty()
        }
        // Simulate a second participant updating Firestore while the chat remains open.
        await(ref.update("messages", com.google.firebase.firestore.FieldValue.arrayUnion(Message(f.owner, "Live reply $suffix", "2026-11-30 10:02:00"))))
        waitForText("Live reply $suffix")
    }

    @Test
    fun chat_whitespaceMessageIsNotSent() {
        val viewer = signIn()
        val f = fixture(viewer)
        val ref = saveConversation(f)
        showChat(f)
        waitForText("Latest $suffix")
        composeTestRule.waitUntil(timeoutMillis = 20_000) {
            composeTestRule.onAllNodes(hasText("➜") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNode(hasSetTextAction()).performTextInput("   ")
        composeTestRule.onNodeWithText("➜").performClick()
        composeTestRule.waitForIdle()
        assertEquals(f.conversation.messages, await(ref.get(Source.SERVER)).toObject(Conversation::class.java)?.messages)
    }

    @Test
    fun adminChat_displaysSenderNamesAndHidesMessageComposer() {
        signIn(UserRole.ADMIN, ViewMode.ADMIN)
        val f = fixture()
        saveConversation(f)
        showChat(f)
        waitForText("Latest $suffix")
        // Owner name also appears in the chat header, so use a collection assertion.
        assertTrue(composeTestRule.onAllNodesWithText(f.owner.name).fetchSemanticsNodes().isNotEmpty())
        composeTestRule.onNodeWithText(f.entrant.name).assertExists()
        composeTestRule.onNodeWithText("Earlier $suffix").assertExists()
        composeTestRule.onNodeWithText("➜").assertDoesNotExist()
        composeTestRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }
}
