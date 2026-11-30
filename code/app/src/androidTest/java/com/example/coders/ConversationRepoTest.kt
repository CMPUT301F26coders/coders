/** Exercises production conversation and reservation repositories against a designated test Firestore project. */
package com.example.coders

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ConversationRepoTest {
    private val firestore = Firebase.firestore
    private val repo = ConversationRepo()
    private val createdDocuments = mutableListOf<DocumentReference>()
    private fun id() = "messaging-test-${UUID.randomUUID()}"
    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    /** Waits for a repository write callback. */
    private fun awaitError(start: ((Exception?) -> Unit) -> Unit): Exception? {
        val latch = CountDownLatch(1)
        val error = AtomicReference<Exception?>()
        start { result -> error.set(result); latch.countDown() }
        assertTrue("Timed out waiting for repository", latch.await(20, TimeUnit.SECONDS))
        return error.get()
    }

    @After
    fun cleanUpFirebaseTestRecords() {
        val failures = createdDocuments.distinctBy { it.path }.asReversed().mapNotNull {
            runCatching { await(it.delete()) }.exceptionOrNull()
        }
        assertTrue("Fixture cleanup failed: $failures", failures.isEmpty())
    }

    private fun track(collection: String, id: String): DocumentReference =
        firestore.collection(collection).document(id).also { createdDocuments += it }

    private fun reservation(status: ReservationStatus = ReservationStatus.Active): Reservation =
        Reservation(id = id(), campsiteId = id(), campOwnerId = id(), entrantIds = listOf(id()), status = status)

    private fun conversationRef(reservation: Reservation, entrantId: String): DocumentReference =
        track("conversation", "${reservation.id}_${entrantId}")

    /** Creation currently returns Unit before its transaction finishes; wait for the server record. */
    private fun waitForConversation(ref: DocumentReference): Conversation {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        do {
            val saved = await(ref.get(Source.SERVER)).toObject(Conversation::class.java)
            if (saved != null) return saved
            Thread.sleep(150)
        } while (System.nanoTime() < deadline)
        error("Conversation was not created: ${ref.path}")
    }

    private fun assertRelationships(saved: Conversation, reservation: Reservation, entrantId: String) {
        assertEquals("${reservation.id}_${entrantId}", saved.id)
        assertEquals(reservation.campOwnerId, saved.campOwnerId)
        assertEquals(entrantId, saved.entrantId)
        assertEquals(reservation.campsiteId, saved.campsiteId)
        assertEquals(listOf(reservation.campOwnerId, entrantId), saved.participantIds)
    }

    /** Creates separate chats for distinct nonblank entrant IDs. */
    @Test
    fun activeReservation_createsConversationForEachEntrant() {
        val first = id()
        val second = id()
        val reservation = reservation().copy(entrantIds = listOf(first, first, "", " ", second))
        val refs = reservation.entrantIds.distinct().associateWith { conversationRef(reservation, it) }
        repo.createConversationsForReservation(reservation)
        listOf(first, second).forEach { entrant ->
            val saved = waitForConversation(refs.getValue(entrant))
            assertRelationships(saved, reservation, entrant)
            assertTrue(saved.messages.isEmpty())
        }
        listOf("", " ").forEach { assertFalse(await(refs.getValue(it).get(Source.SERVER)).exists()) }
        val actual = await(firestore.collection("conversation").whereEqualTo("campsiteId", reservation.campsiteId).get(Source.SERVER))
        createdDocuments += actual.documents.map { it.reference }
        assertEquals(refs.filterKeys { it == first || it == second }.values.map { it.id }.toSet(), actual.documents.map { it.id }.toSet())
    }

    @Test
    fun pastReservation_createsConversation() {
        val reservation = reservation(ReservationStatus.Past)
        val entrant = reservation.entrantIds.single()
        val ref = conversationRef(reservation, entrant)
        repo.createConversationsForReservation(reservation)
        assertRelationships(waitForConversation(ref), reservation, entrant)
    }

    /** Negative creation checks observe expected documents for a bounded interval. */
    @Test
    fun ineligibleReservations_doNotCreateConversations() {
        val reservations = listOf(reservation(ReservationStatus.Pending), reservation(ReservationStatus.Cancelled), reservation(ReservationStatus.Rejected), reservation().copy(campOwnerId = ""), reservation().copy(campsiteId = ""), reservation().copy(entrantIds = emptyList()), reservation().copy(entrantIds = listOf(" ")))
        val refs = reservations.flatMap { r -> r.entrantIds.map { conversationRef(r, it) } }
        reservations.forEach(repo::createConversationsForReservation)
        // No completion callback exists for this method, so absence is only observed for this window.
        repeat(3) {
            refs.forEach { assertFalse("Unexpected conversation ${it.id}", await(it.get(Source.SERVER)).exists()) }
            Thread.sleep(250)
        }
        reservations.filter { it.entrantIds.isEmpty() }.forEach { r ->
            val docs = await(firestore.collection("conversation").whereEqualTo("campsiteId", r.campsiteId).get(Source.SERVER)).documents
            createdDocuments += docs.map { it.reference }
            assertTrue(docs.isEmpty())
        }
    }

    /** Re-creating a chat must not overwrite existing messages. */
    @Test
    fun repeatedCreation_preservesExistingMessages() {
        val r = reservation()
        val ref = conversationRef(r, r.entrantIds.single())
        repo.createConversationsForReservation(r)
        waitForConversation(ref)
        val message = Message(senderId = r.campOwnerId, content = "Keep this message", date = "Today")
        assertNull(awaitError { repo.addMessage(ref.id, message, it) })
        repo.createConversationsForReservation(r)
        // There is no completion signal for the second transaction; observe the persisted chat repeatedly.
        repeat(4) {
            Thread.sleep(300)
            assertEquals(listOf(message), waitForConversation(ref).messages)
        }
    }

    /** Tests the actual reservation write path, including its asynchronous chat creation. */
    @Test
    fun addReservation_createsConversation() {
        val r = reservation()
        val entrant = r.entrantIds.single()
        track("reservation", r.id)
        track("notification", UUID.nameUUIDFromBytes("${r.id}:$entrant".toByteArray()).toString())
        val ref = conversationRef(r, entrant)
        assertNull(awaitError { ReservationRepo().addReservation(r, it) })
        assertRelationships(waitForConversation(ref), r, entrant)
    }

    /** Confirms a pending reservation and checks that the resulting chat is created. */
    @Test
    fun confirmReservation_createsConversation() {
        val r = reservation(ReservationStatus.Pending)
        val entrant = r.entrantIds.single()
        val reservationDoc = track("reservation", r.id)
        track("notification", UUID.nameUUIDFromBytes("reservation-confirmed:${r.id}:$entrant".toByteArray()).toString())
        val ref = conversationRef(r, entrant)
        await(reservationDoc.set(r))
        assertNull(awaitError { ReservationRepo().confirmReservation(r, entrant, true, onComplete = it) })
        assertEquals("Active", await(reservationDoc.get(Source.SERVER)).getString("status"))
        assertRelationships(waitForConversation(ref), r, entrant)
    }

    private fun saveConversation(owner: String = id(), entrant: String = id()): Conversation {
        val c = Conversation(id = id(), campOwnerId = owner, entrantId = entrant, campsiteId = id(), participantIds = listOf(owner, entrant))
        track("conversation", c.id)
        assertNull(awaitError { repo.addConversation(c, it) })
        return c
    }

    /** Verifies both participants receive their chat but not a stranger's chat. */
    @Test
    fun participantListeners_onlyReturnRelevantConversations() {
        val c = saveConversation()
        val unrelated = saveConversation()
        listOf(c.campOwnerId, c.entrantId).forEach { user ->
            val latch = CountDownLatch(1)
            val error = AtomicReference<Exception?>()
            val observed = AtomicReference<List<Conversation>>()
            val listener = repo.listenForUserConversations(user, onUpdate = { rows ->
                if (rows.any { it.id == c.id }) { observed.set(rows); latch.countDown() }
            }, onError = { error.set(it); latch.countDown() })
            try {
                assertTrue(latch.await(20, TimeUnit.SECONDS))
                assertNull(error.get())
                assertEquals(setOf(c.id), observed.get().map { it.id }.toSet())
                assertFalse(observed.get().any { it.id == unrelated.id })
            } finally { listener.remove() }
        }
    }

    /** Verifies live listeners receive appended messages in their stored order. */
    @Test
    fun addMessage_appendsAndNotifiesListener() {
        val c = saveConversation()
        val first = Message(senderId = c.entrantId, content = "First", date = "2026-11-30 10:00:00")
        val second = Message(senderId = c.campOwnerId, content = "Second", date = "2026-11-30 10:01:00")
        val initial = CountDownLatch(1)
        val updated = CountDownLatch(1)
        val error = AtomicReference<Exception?>()
        val listener = repo.listenForConversation(c.id, onUpdate = {
            if (it != null) initial.countDown()
            if (it?.messages == listOf(first, second)) updated.countDown()
        }, onError = { error.set(it); initial.countDown(); updated.countDown() })
        try {
            assertTrue(initial.await(20, TimeUnit.SECONDS))
            assertNull(error.get())
            assertNull(awaitError { repo.addMessage(c.id, first, it) })
            assertNull(awaitError { repo.addMessage(c.id, second, it) })
            assertTrue(updated.await(20, TimeUnit.SECONDS))
            assertNull(error.get())
            assertEquals(listOf(first, second), waitForConversation(firestore.collection("conversation").document(c.id)).messages)
        } finally { listener.remove() }
    }

    @Test
    fun addMessage_missingConversationReportsError() {
        val ref = track("conversation", id())
        assertNotNull(awaitError { repo.addMessage(ref.id, Message(content = "Missing"), it) })
        assertFalse(await(ref.get(Source.SERVER)).exists())
    }

    /** Checks the repository's administrative listing, not server-side authorization. */
    @Test
    fun allConversationsListener_includesDifferentParticipants() {
        val a = saveConversation()
        val b = saveConversation()
        val latch = CountDownLatch(1)
        val error = AtomicReference<Exception?>()
        val listener = repo.listenForAllConversations(onUpdate = { rows ->
            if (rows.map { it.id }.containsAll(listOf(a.id, b.id))) latch.countDown()
        }, onError = { error.set(it); latch.countDown() })
        try { assertTrue(latch.await(20, TimeUnit.SECONDS)); assertNull(error.get()) }
        finally { listener.remove() }
    }
}
