/**
 * Defines the Reservation, rating, and review models and their Firestore repositories.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID



/**
 * Represents a rating submitted for a past reservation.
 *
 * @property reservationId ID of the associated reservation.
 * @property entrantId ID of the entrant who submitted the rating.
 * @property campsiteId ID of the campsite being rated.
 * @property score The score the entrant gave the reservation.
 */
data class ReservationRating(
    val reservationId: String = "",
    val entrantId: String = "",
    val campsiteId: String = "",
    val score: Int = 0
)

/**
 * Represents a written review submitted for a past reservation.
 *
 * @property reservationId ID of the associated reservation.
 * @property entrantId ID of the entrant who submitted the review.
 * @property campsiteId ID of the campsite being reviewed.
 * @property content The written review.
 */
data class ReservationReview(
    val reservationId: String = "",
    val entrantId: String = "",
    val campsiteId: String = "",
    val content: String = ""
)

/**
 * Represents the status of a reservation.
 *
 * @property Pending The reservation is a lottery offer awaiting the entrant's decision.
 * @property Active The reservation is currently active.
 * @property Past The reservation has already passed.
 * @property Cancelled The reservation has been cancelled.
 * @property Rejected The reservation has been rejected.
 */
enum class ReservationStatus {
    Active,
    Past,
    Cancelled,
    Rejected,
    Pending
}


/**
 * Represents a reservation for a campsite.
 *
 * @property campsite The campsite details captured with the reservation.
 * @property dates The dates of the reservation.
 * @property guestNumber The number of guests for the reservation.
 * @property status The status of the reservation.
 * @property campOwner The camp owner of the reservation.
 * @property entrants The entrants for the reservation.
 * @property id The id of the reservation.
 * @property campsiteId The id of the campsite being reserved.
 * @property campOwnerId The id of the camp owner of the reservation.
 * @property entrantIds The ids of the entrants for the reservation.
 * @property rulesAcknowledged Whether the entrant agreed to the campsite rules and policies
 * when confirming the reservation.
 * @property rulesAcknowledgedAt ISO local date-time the entrant gave that agreement, or blank.
 */
data class Reservation (
    val campsite : Campsite = Campsite(),
    val dates : String = "",
    val guestNumber : Int = 0,
    val status : ReservationStatus = ReservationStatus.Active,
    val campOwner : Profile = Profile(),
    val entrants : List<Profile> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
    val campsiteId: String = "",
    val campOwnerId: String = "",
    val entrantIds: List<String> = emptyList(),
    val lotteryId: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val rulesAcknowledged: Boolean = false,
    val rulesAcknowledgedAt: String = ""
)


/** Reasons an entrant cannot confirm a reservation, shown to the entrant as-is. */
object ReservationConfirmationErrors {
    const val NOT_OWNER = "You do not own this reservation."
    const val NOT_PENDING = "This reservation is not awaiting confirmation."
    const val RULES_NOT_ACKNOWLEDGED =
        "You must read and agree to the campsite rules and policies before confirming."
}

/**
 * Returns why [entrantId] cannot confirm this reservation, or `null` when they can.
 *
 * Shared by [ReservationRepo.confirmReservation], which enforces it before writing, and the
 * entrant reservations screen, which uses it to decide whether Confirm Reservation is enabled.
 *
 * @param entrantId The profile ID of the entrant confirming.
 * @param rulesAccepted Whether the entrant checked the rules and policies box.
 * @return One of the [ReservationConfirmationErrors] messages, or `null` if confirming is allowed.
 */
fun Reservation.confirmationError(entrantId: String, rulesAccepted: Boolean): String? = when {
    entrantId.isBlank() || entrantId !in entrantIds -> ReservationConfirmationErrors.NOT_OWNER
    status != ReservationStatus.Pending -> ReservationConfirmationErrors.NOT_PENDING
    !rulesAccepted -> ReservationConfirmationErrors.RULES_NOT_ACKNOWLEDGED
    else -> null
}

/**
 * Returns this reservation confirmed as [ReservationStatus.Active] with the entrant's rules
 * acknowledgement and the time it was given.
 *
 * @param at The time the entrant agreed to the rules and policies.
 */
fun Reservation.confirmedWithRulesAcknowledgement(
    at: LocalDateTime = LocalDateTime.now()
): Reservation = copy(
    status = ReservationStatus.Active,
    rulesAcknowledged = true,
    rulesAcknowledgedAt = at.withNano(0).toString()
)




/**
 * Represents a repository of reservation. Provides Firebase operations for reservations, including scoped live queries.
 *
 * @property reservationRef The reference to the reservation collection in the database.
 * @property db The database.
 */
class ReservationRepo {
    private val db = Firebase.firestore
    private val reservationRef = db.collection("reservation")

    /**
     * Saves a reservation, filling its relationship IDs from the embedded objects
     * when they were not provided.
     *
     * @param reservation The reservation record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addReservation(
        reservation: Reservation,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val record = withRelationshipIds(reservation)
        val batch = db.batch()
        batch.set(reservationRef.document(record.id), record)
        val notificationRef = db.collection("notification")
        val sendGroupId = UUID.randomUUID().toString()
        record.entrantIds.forEach { entrantId ->
            if (entrantId.isNotBlank()) {
                val notification = Notification(
                    title = "Reservation Received",
                    content = "A reservation is available for ${record.campsite.name.ifBlank { "the campsite" }} (${record.dates}).",
                    date = java.time.LocalDate.now().toString(),
                    id = UUID.nameUUIDFromBytes("${record.id}:$entrantId".toByteArray()).toString(),
                    recipientId = entrantId,
                    senderId = record.campOwnerId,
                    sendGroupId = sendGroupId
                )
                batch.set(notificationRef.document(notification.id), notification)
            }
        }

        batch.commit()
            .addOnSuccessListener {
                if (record.status == ReservationStatus.Active ||
                    record.status == ReservationStatus.Past
                ) {
                    ConversationRepo().createConversationsForReservation(record)
                }

                onComplete(null)
            }
            .addOnFailureListener { error ->
                onComplete(error)
            }
    }

    /**
     * Replaces the saved reservation with the supplied version.
     *
     * @param reservation The reservation record to update.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateReservation(reservation: Reservation, onComplete: (Exception?) -> Unit = {}) {
        val record = withRelationshipIds(reservation)
        reservationRef.document(record.id)
            .set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Updates only the status field of an existing reservation.
     *
     * @param reservationId The reservation document ID.
     * @param status The new reservation status.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateReservationStatus(
        reservationId: String,
        status: ReservationStatus,
        notification: Notification? = null,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val batch = db.batch()
        batch.update(reservationRef.document(reservationId), "status", status.name)
        notification?.let {
            batch.set(db.collection("notification").document(it.id), it)
        }
        batch.commit()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using Anthropic, Claude Code, "Implement US 02.11.01:
    // require entrants to acknowledge campsite rules and policies before confirming a
    // reservation", 2026-11-28.
    /**
     * Confirms a pending reservation once the entrant has agreed to the campsite rules and
     * policies. The Active status, the acknowledgement, and its time are written in one batch,
     * so a confirmed reservation is never saved without its acknowledgement.
     *
     * @param reservation The pending reservation being confirmed.
     * @param entrantId The signed-in entrant's profile ID.
     * @param rulesAccepted Whether the entrant checked the rules and policies box.
     * @param acknowledgedAt The time the entrant agreed to the rules and policies.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun confirmReservation(
        reservation: Reservation,
        entrantId: String,
        rulesAccepted: Boolean,
        acknowledgedAt: LocalDateTime = LocalDateTime.now(),
        campsiteName: String = reservation.campsite.name,
        onComplete: (Exception?) -> Unit = {}
    ) {
        reservation.confirmationError(entrantId, rulesAccepted)?.let { message ->
            onComplete(IllegalStateException(message))
            return
        }

        val confirmed = reservation.confirmedWithRulesAcknowledgement(acknowledgedAt)
        val batch = db.batch()
        batch.update(
            reservationRef.document(reservation.id),
            mapOf(
                "status" to confirmed.status.name,
                "rulesAcknowledged" to confirmed.rulesAcknowledged,
                "rulesAcknowledgedAt" to confirmed.rulesAcknowledgedAt
            )
        )
        val displayCampsiteName = campsiteName.ifBlank { "the campsite" }
        val reservationDates = reservation.dates.ifBlank {
            "${reservation.startDate} to ${reservation.endDate}"
        }
        val notification = Notification(
            title = "Reservation Confirmed",
            content = "Your reservation at $displayCampsiteName for $reservationDates is confirmed. " +
                    "Reservation ID: ${reservation.id}",
            date = LocalDate.now(LOTTERY_TIME_ZONE).toString(),
            id = UUID.nameUUIDFromBytes(
                "reservation-confirmed:${reservation.id}:$entrantId".toByteArray()
            ).toString(),
            recipientId = entrantId,
            senderId = reservation.campOwnerId
        )
        batch.set(db.collection("notification").document(notification.id), notification)
        batch.commit()
            .addOnSuccessListener {
                ConversationRepo().createConversationsForReservation(confirmed)
                onComplete(null)
            }
            .addOnFailureListener { error ->
                onComplete(error)
            }
    }

    /**
     * Deletes a reservation by its stable document ID.
     *
     * @param reservationId The reservation document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteReservation(reservationId: String, onComplete: (Exception?) -> Unit = {}) {
        reservationRef.document(reservationId)
            .delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Loads one reservation. A missing document returns `null` without an error.
     *
     * @param reservationId The reservation document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getReservationById(
        reservationId: String,
        onComplete: (Reservation?, Exception?) -> Unit
    ) {
        reservationRef.document(reservationId)
            .get()
            .addOnSuccessListener { document ->
                onComplete(reservationFromDocument(document), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Fetches every reservation once, for administrative browsing.
     *
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getAllReservations(onComplete: (List<Reservation>?, Exception?) -> Unit) {
        reservationRef.get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::reservationFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes all reservations, for administrative browsing.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForAllReservations(
        onUpdate: (List<Reservation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = reservationRef.listenForDecodedDocuments(::reservationFromDocument, onUpdate, onError)

    /**
     * Listens only to reservations associated with the given entrant.
     *
     * @param entrantId The entrant profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForEntrantReservations(
        entrantId: String,
        onUpdate: (List<Reservation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = reservationRef.whereArrayContains("entrantIds", entrantId)
        .listenForDecodedDocuments(::reservationFromDocument, onUpdate, onError)

    /**
     * Listens only to reservations associated with the given camp owner.
     *
     * @param campOwnerId The camp owner profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForOwnerReservations(
        campOwnerId: String,
        onUpdate: (List<Reservation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = reservationRef.whereEqualTo("campOwnerId", campOwnerId)
        .listenForDecodedDocuments(::reservationFromDocument, onUpdate, onError)

    /**
     * Listens only to reservations associated with the given campsite.
     *
     * @param campsiteId The campsite document ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForCampsiteReservations(
        campsiteId: String,
        onUpdate: (List<Reservation>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = reservationRef.whereEqualTo("campsiteId", campsiteId)
        .listenForDecodedDocuments(::reservationFromDocument, onUpdate, onError)

    /**
     * Fills missing relationship IDs from the reservation's associated records.
     *
     * @param reservation The reservation record to save or add.
     * @return The reservation with its relationship IDs filled.
     */
    private fun withRelationshipIds(reservation: Reservation): Reservation = reservation.copy(
        campsiteId = reservation.campsiteId.ifBlank {
            if (reservation.campsite.name.isNotBlank()) reservation.campsite.id else ""
        },
        campOwnerId = reservation.campOwnerId.ifBlank {
            when {
                reservation.campOwner.hasStoredIdentity() -> reservation.campOwner.id
                reservation.campsite.campOwner.hasStoredIdentity() -> reservation.campsite.campOwner.id
                else -> ""
            }
        },
        entrantIds = (reservation.entrantIds + reservation.entrants.map { it.id })
            .filter(String::isNotBlank)
            .distinct()
    )

    /**
     * Converts a Firestore document into a reservation using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded reservation, or `null` if conversion fails.
     */
    private fun reservationFromDocument(document: DocumentSnapshot): Reservation? =
        document.toObject(Reservation::class.java)?.copy(id = document.id)
}

// campsite reservation with an ID-based campsite lookup and atomic average update", 2026-11-06.
/**
 * Manages the submission, retrieval and deletion of reservation ratings.
 *
 * Maintains the aggregate rating of each campsite and ensures
 * that reservations cannot have multiple ratings simultaneously.
 *
 * Outstanding issues: None known.
 */
class ReservationRatingRepo {

    private val db = Firebase.firestore
    private val reservationRef = db.collection("reservation")
    private val campsiteRef = db.collection("campsites")
    private val ratingRef = db.collection("reservationRatings")

    /**
     * Submits a rating for a past reservation.
     *
     * @param entrantId ID of the entrant submitting the rating.
     * @param reservationId ID of the reservation being rated.
     * @param score Rating between 1 and 5.
     * @param onComplete Called with null on success or an exception on failure.
     */
    fun submitRating(
        entrantId: String,
        reservationId: String,
        score: Int,
        onComplete: (Exception?) -> Unit = {}
    ) {
        if (score !in 1..5) {
            onComplete(
                IllegalArgumentException("Rating must be between 1 and 5.")
            )
            return
        }

        if (entrantId.isBlank() || reservationId.isBlank()) {
            onComplete(
                IllegalArgumentException("Entrant and reservation IDs are required.")
            )
            return
        }

        val reservationDocument = reservationRef.document(reservationId)
        val ratingDocument = ratingRef.document(reservationId)

        db.runTransaction { transaction ->

            val reservation = transaction.get(reservationDocument)
                .toObject(Reservation::class.java)
                ?: error("Reservation was not found.")

            check(entrantId in reservation.entrantIds) {
                "Entrant is not associated with this reservation."
            }

            check(reservation.status == ReservationStatus.Past) {
                "Only past reservations can be rated."
            }

            check(reservation.campsiteId.isNotBlank()) {
                "Reservation does not have a campsite ID."
            }


            val campsiteDocument =
                campsiteRef.document(reservation.campsiteId)

            val campsite = transaction.get(campsiteDocument)
                .toObject(Campsite::class.java)
                ?: error("Campsite was not found.")


            check(!transaction.get(ratingDocument).exists()) {
                "Reservation has already been rated."
            }

            val rating = ReservationRating(
                reservationId = reservationId,
                entrantId = entrantId,
                campsiteId = reservation.campsiteId,
                score = score
            )

            transaction.set(ratingDocument, rating)


            transaction.update(
                campsiteDocument,
                calculateRating(
                    campsite.ratingTotal + score,
                    campsite.ratingCount + 1
                )
            )

        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }

    /**
     * Retrieves all individual ratings for a campsite.
     *
     * @param campsiteId ID of the campsite.
     * @param onComplete Returns the ratings or an exception.
     */
    fun getRatingsByCampsite(
        campsiteId: String,
        onComplete: (List<ReservationRating>?, Exception?) -> Unit
    ) {
        ratingRef
            .whereEqualTo("campsiteId", campsiteId)
            .get()
            .addOnSuccessListener { snapshot ->
                onComplete(
                    snapshot.toObjects(ReservationRating::class.java),
                    null
                )
            }
            .addOnFailureListener { error ->
                onComplete(null, error)
            }
    }

    /**
     * Deletes a rating and recalculates the campsite's aggregate rating.
     *
     * @param reservationId ID of the reservation associated with the rating.
     * @param onComplete Called with null on success or an exception on failure.
     */
    fun deleteRating(
        reservationId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {

        val ratingDocument = ratingRef.document(reservationId)

        db.runTransaction { transaction ->

            val rating = transaction.get(ratingDocument)
                .toObject(ReservationRating::class.java)
                ?: error("Rating was not found.")

            val campsiteDocument =
                campsiteRef.document(rating.campsiteId)

            val campsite = transaction.get(campsiteDocument)
                .toObject(Campsite::class.java)
                ?: error("Campsite was not found.")

            /*check(campsite.ratingCount > 0) {
                "Campsite rating count is invalid."
            }

            check(campsite.ratingTotal >= rating.score) {
                "Campsite rating total is invalid."
            }*/

            transaction.delete(ratingDocument)

            transaction.update(
                campsiteDocument,
                calculateRating(
                    (campsite.ratingTotal - rating.score).coerceAtLeast(0), //cant be negative
                    (campsite.ratingCount - 1).coerceAtLeast(0) //cant be negative
                )
            )

        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }

    /**
     * Calculates the campsite's aggregate rating.
     */
    private fun calculateRating(
        total: Int,
        count: Int
    ): Map<String, Any?> {
        val average = if (count > 0) {
            total.toDouble() / count
        } else {
            null
        }

        return mapOf(
            "ratingTotal" to total,
            "ratingCount" to count,
            "rating" to average
        )
    }

    /**
     * Retrieves the rating associated with a reservation.
     *
     * @param reservationId ID of the reservation.
     * @param onComplete Returns the rating or an exception.
     */
    fun getRatingByReservation(
        reservationId: String,
        onComplete: (ReservationRating?, Exception?) -> Unit
    ) {
        ratingRef.document(reservationId)
            .get()
            .addOnSuccessListener { snapshot ->
                onComplete(
                    snapshot.toObject(ReservationRating::class.java),
                    null
                )
            }
            .addOnFailureListener { error ->
                onComplete(null, error)
            }
    }
}

/**
 * Manages the submission, retrieval and deletion of reservation reviews.
 *
 * Ensures that only past reservations can be reviewed and that
 * each reservation can have at most one review.
 */
class ReservationReviewRepo {

    private val db = Firebase.firestore
    private val reservationRef = db.collection("reservation")
    private val reviewRef = db.collection("reservationReviews")

    /**
     * Submits a written review for a past reservation.
     *
     * @param entrantId ID of the entrant submitting the review.
     * @param reservationId ID of the reservation being reviewed.
     * @param content The written review.
     * @param onComplete Called with null on success or an exception on failure.
     */
    fun submitReview(
        entrantId: String,
        reservationId: String,
        content: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        if (content.isBlank()) {
            onComplete(
                IllegalArgumentException("Review cannot be empty.")
            )
            return
        }

        if (entrantId.isBlank() || reservationId.isBlank()) {
            onComplete(
                IllegalArgumentException(
                    "Entrant and reservation IDs are required."
                )
            )
            return
        }

        val reservationDocument = reservationRef.document(reservationId)
        val reviewDocument = reviewRef.document(reservationId)

        db.runTransaction { transaction ->

            val reservation = transaction.get(reservationDocument)
                .toObject(Reservation::class.java)
                ?: error("Reservation was not found.")

            check(entrantId in reservation.entrantIds) {
                "Entrant is not associated with this reservation."
            }

            check(reservation.status == ReservationStatus.Past) {
                "Only past reservations can be reviewed."
            }

            check(reservation.campsiteId.isNotBlank()) {
                "Reservation does not have a campsite ID."
            }

            check(!transaction.get(reviewDocument).exists()) {
                "Reservation has already been reviewed."
            }

            val review = ReservationReview(
                reservationId = reservationId,
                entrantId = entrantId,
                campsiteId = reservation.campsiteId,
                content = content.trim()
            )

            transaction.set(reviewDocument, review)

        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }

    /**
     * Retrieves all written reviews for a campsite.
     *
     * @param campsiteId ID of the campsite.
     * @param onComplete Returns the reviews or an exception.
     */
    fun getReviewsByCampsite(
        campsiteId: String,
        onComplete: (List<ReservationReview>?, Exception?) -> Unit
    ) {
        reviewRef
            .whereEqualTo("campsiteId", campsiteId)
            .get()
            .addOnSuccessListener { snapshot ->
                onComplete(
                    snapshot.toObjects(ReservationReview::class.java),
                    null
                )
            }
            .addOnFailureListener { error ->
                onComplete(null, error)
            }
    }

    /**
     * Retrieves the review associated with a reservation.
     *
     * @param reservationId ID of the reservation.
     * @param onComplete Returns the review or an exception.
     */
    fun getReviewByReservation(
        reservationId: String,
        onComplete: (ReservationReview?, Exception?) -> Unit
    ) {
        reviewRef.document(reservationId)
            .get()
            .addOnSuccessListener { snapshot ->
                onComplete(
                    snapshot.toObject(ReservationReview::class.java),
                    null
                )
            }
            .addOnFailureListener { error ->
                onComplete(null, error)
            }
    }

    /**
     * Deletes a review using its associated reservation ID.
     *
     * @param reservationId ID of the reservation associated with the review.
     * @param onComplete Called with null on success or an exception on failure.
     */
    fun deleteReview(
        reservationId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        reviewRef.document(reservationId)
            .delete()
            .addOnSuccessListener {
                onComplete(null)
            }
            .addOnFailureListener { error ->
                onComplete(error)
            }
    }
}