/** Tests administrative repository operations against the connected test Firestore project.
 * Outstanding issues: UI confirmation, authorization, automatic audit creation and
 * notification/message browsing require separate screen-level tests.
 * Run only against a dedicated test project; uses uniquely identified fixtures.
 */
package com.example.coders

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.android.gms.tasks.Task
import com.example.coders.ui.screens.Deletion
import com.google.firebase.firestore.Source
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class AdminDeletionTest {
    private val firestore = Firebase.firestore
    private fun <T> await(task: Task<T>): T = Tasks.await(task, 20, TimeUnit.SECONDS)

    private val fixtures = mutableListOf<DocumentReference>()
    private fun id() = "admin-test-${UUID.randomUUID()}"

    /** Seeds only uniquely identified test records. */
    private fun seed(collection: String, id: String, data: Any): DocumentReference {
        val ref = firestore.collection(collection).document(id)
        fixtures.add(ref)
        await(ref.set(data))
        assertTrue(await(ref.get(Source.SERVER)).exists())
        return ref
    }

    /** Waits for a repository callback without blocking the Android main thread. */
    private fun awaitCallback(action: ((Exception?) -> Unit) -> Unit): Exception? {
        val latch = CountDownLatch(1)
        val error = AtomicReference<Exception?>()
        action { result -> error.set(result); latch.countDown() }
        assertTrue("Repository callback timed out", latch.await(30, TimeUnit.SECONDS))
        return error.get()
    }

    private fun assertDeleted(ref: DocumentReference) {
        assertFalse(await(ref.get(Source.SERVER)).exists())
    }

    @After
    fun cleanUpFirebaseTestRecords() {
        val failures = fixtures.distinctBy { it.path }.mapNotNull { ref ->
            runCatching { await(ref.delete()) }.exceptionOrNull()
        }
        assertTrue("Fixture cleanup failed: $failures", failures.isEmpty())
    }

    /** Verifies profile deletion through the production repository. */
    @Test
    fun deleteProfile_removesDocument() {
        val id = id()
        val ref = seed("profiles", id, Profile(id = id, name = "Test entrant"))
        val repo = ProfileRepo()
        try {
            assertNull(awaitCallback { repo.deleteProfile(id, it) })
            assertDeleted(ref)
        } finally { (repo as? AutoCloseable)?.close() }
    }

    /** Verifies campsite deletion through the production repository. */
    @Test
    fun deleteCampsite_removesDocument() {
        val id = id()
        val ref = seed("campsites", id, Campsite(id = id, name = "Test campsite"))
        val repo = CampsiteRepo()
        try {
            assertNull(awaitCallback { repo.deleteCampsite(id, it) })
            assertDeleted(ref)
        } finally { (repo as? AutoCloseable)?.close() }
    }

    /** Verifies image deletion through the production repository. */
    @Test
    fun deleteImage_removesDocument() {
        val id = id()
        val ref = seed("images", id, Image(id = id, uploaderId = "test-owner"))
        val repo = ImageRepo()
        try {
            assertNull(awaitCallback { repo.deleteImage(id, it) })
            assertDeleted(ref)
        } finally { (repo as? AutoCloseable)?.close() }
    }

    /** Verifies review deletion through the production repository. */
    @Test
    fun deleteReview_removesDocument() {
        val id = id()
        val ref = seed("reservationReviews", id, ReservationReview(
            reservationId = id, entrantId = "test-entrant", campsiteId = id(), content = "Test review"
        ))
        assertNull(awaitCallback { ReservationReviewRepo().deleteReview(id, it) })
        assertDeleted(ref)
    }

    /** Verifies rating deletion updates the aggregate without affecting other ratings. */
    @Test
    fun deleteRating_recalculatesAggregate() {
        val campsiteId = id()
        val ratingId = id()
        val remainingId = id()
        val site = seed("campsites", campsiteId, mapOf(
            "id" to campsiteId, "name" to "Test campsite", "ratingTotal" to 8,
            "ratingCount" to 2, "rating" to 4.0
        ))
        val rating = seed("reservationRatings", ratingId, ReservationRating(
            reservationId = ratingId, entrantId = "test-entrant", campsiteId = campsiteId, score = 5
        ))
        val remaining = seed("reservationRatings", remainingId, ReservationRating(
            reservationId = remainingId, entrantId = "other-entrant", campsiteId = campsiteId, score = 3
        ))
        assertNull(awaitCallback { ReservationRatingRepo().deleteRating(ratingId, it) })
        assertDeleted(rating)
        assertTrue(await(remaining.get(Source.SERVER)).exists())
        val updated = await(site.get(Source.SERVER))
        assertEquals(3L, updated.getLong("ratingTotal"))
        assertEquals(1L, updated.getLong("ratingCount"))
        assertEquals(3.0, updated.getDouble("rating") ?: Double.NaN, 0.001)
        assertNull(awaitCallback { ReservationRatingRepo().deleteRating(remainingId, it) })
        val empty = await(site.get(Source.SERVER))
        assertEquals(0L, empty.getLong("ratingTotal"))
        assertEquals(0L, empty.getLong("ratingCount"))
        assertNull(empty.get("rating"))
        assertDeleted(remaining)
    }

    /** Verifies a missing rating reports failure rather than silently succeeding. */
    @Test
    fun deleteMissingRating_reportsError() {
        assertNotNull(awaitCallback { ReservationRatingRepo().deleteRating(id(), it) })
    }

    /** Verifies audit model serialization, including the server-generated timestamp.
     * This does not verify that the UI automatically writes an audit record.
     */
    @Test
    fun deletionRecord_persistsMetadataAndTimestamp() {
        val objectId = id()
        val record = Deletion(
            deletedObjectId = objectId, collectionName = "images",
            reason = "Test reason", objectDeletedBy = "test-admin", objectCreatedBy = "test-owner"
        )
        val ref = seed("deletions", id(), record)
        val saved = await(ref.get(Source.SERVER))
        assertEquals(objectId, saved.getString("deletedObjectId"))
        assertEquals("images", saved.getString("collectionName"))
        assertEquals("Test reason", saved.getString("reason"))
        assertEquals("test-admin", saved.getString("objectDeletedBy"))
        assertEquals("test-owner", saved.getString("objectCreatedBy"))
        assertNotNull(saved.getTimestamp("deletedAt"))
    }
}
