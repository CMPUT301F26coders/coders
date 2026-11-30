/**
 * Defines the Profile model and ProfileRepo, which stores user profiles in Firestore.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import androidx.compose.runtime.mutableStateListOf
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import java.time.LocalDate
import java.util.UUID

/**
 * Checks whether a profile contains identity fields rather than placeholder defaults
 *
 * @return Whether the profile contains identity fields.
 */
fun Profile.hasStoredIdentity(): Boolean =
    name.isNotBlank() || email.isNotBlank() || phone.isNotBlank()

/**
 * Represents a repository of profiles.
 *
 * @property _profiles A list of profiles.
 * @property profileRef The reference to the profiles collection in the database.
 * @property db The database.
 */
class ProfileRepo : AutoCloseable {
    private val db = Firebase.firestore
    private val profileRef = db.collection("profiles")
    private val reservationRef = db.collection("reservation")

    private val _profiles = mutableStateListOf<Profile>()


    /**
     * Filters profiles currently loaded in the compatibility cache.
     *
     * @param name The name to match.
     * @param type The profile role to match, or an empty string for all roles.
     * @return The profiles matching the supplied name and role.
     */
    fun searchProfiles(
        name: String = "",
        type: String = ""
    ): List<Profile> {
        return filterProfiles(_profiles, name, type)
    }

    /**
     * Adds a profile to the repository.
     *
     * @param profile The profile record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addProfile(profile: Profile, onComplete: (Exception?) -> Unit) {
        profileRef.document(profile.id)
            .set(profile)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Updates a profile in the repository.
     *
     * @param oldProfile The existing profile, used to preserve its ID.
     * @param updatedProfile The updated profile data to save.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun updateProfile(oldProfile: Profile, updatedProfile: Profile, onComplete: (Exception?) -> Unit = {}) {
        val record = withProfileId(updatedProfile, oldProfile.id)
        profileRef.document(oldProfile.id).set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    // The following function was added using OpenAI, Codex, "Implement US 01.04.03: create a
    // pending reservation offer in a lottery winner's profile", 2026-11-06.
    /**
     * Creates a lottery offer for the winner. The supplied reservation is stored in both the
     * winner's profile history and the reservation collection as [ReservationStatus.Pending],
     * because a lottery win is not an accepted reservation yet. Both writes occur in one
     * transaction, and relationships are represented by their document IDs.
     *
     * @param winnerId The entrant profile document ID selected by the lottery draw.
     * @param reservation The reservation details offered to that entrant.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun addPendingLotteryOffer(
        winnerId: String,
        reservation: Reservation,
        onComplete: (Exception?) -> Unit = {}
    ) {
        require(winnerId.isNotBlank()) { "Lottery winner ID is required." }
        require(reservation.id.isNotBlank()) { "Reservation ID is required." }
        require(reservation.campsiteId.isNotBlank()) { "Campsite ID is required." }
        require(reservation.campOwnerId.isNotBlank()) { "Camp owner ID is required." }

        val winnerDocument = profileRef.document(winnerId)
        val reservationDocument = reservationRef.document(reservation.id)
        val notification = Notification(
            title = "Lottery Won!",
            content = "You won the campsite lottery. Review your pending reservation offer.",
            date = java.time.LocalDate.now().toString(),
            id = reservation.lotteryId.takeIf(String::isNotBlank)?.let { lotteryId ->
                UUID.nameUUIDFromBytes("lottery-result:$lotteryId:$winnerId".toByteArray()).toString()
            } ?: "lottery-win-${reservation.id}",
            recipientId = winnerId,
            senderId = reservation.campOwnerId
        )
        val notificationDocument = db.collection("notification").document(notification.id)

        db.runTransaction { transaction ->
            val snapshot = transaction.get(winnerDocument)
            val winner = profileFromDocument(snapshot)
                ?: throw IllegalArgumentException("Lottery winner profile was not found.")

            val pendingOffer = reservation.copy(
                status = ReservationStatus.Pending,
                entrantIds = (reservation.entrantIds + winner.id)
                    .filter(String::isNotBlank)
                    .distinct()
            )
            val updatedWinner = winner.copy(
                reservations = winner.reservations
                    .filterNot { it.id == pendingOffer.id } + pendingOffer
            )

            transaction.update(
                winnerDocument,
                "reservations",
                updatedWinner.reservations.map(::reservationStorageRecord)
            )
            transaction.set(reservationDocument, reservationStorageRecord(pendingOffer))
            transaction.set(notificationDocument, notification)
        }.addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /** Serializes reservation relationships by ID rather than embedded Firestore objects. */
    private fun reservationStorageRecord(reservation: Reservation): Map<String, Any> = buildMap {
        put("id", reservation.id)
        put("campsiteId", reservation.campsiteId)
        put("campOwnerId", reservation.campOwnerId)
        put("entrantIds", reservation.entrantIds)
        put("dates", reservation.dates)
        put("guestNumber", reservation.guestNumber)
        put("status", reservation.status.name)
        // The following two fields were added using Anthropic, Claude Code, "Implement
        // US 02.11.01: require entrants to acknowledge campsite rules and policies before
        // confirming a reservation", 2026-11-28.
        put("rulesAcknowledged", reservation.rulesAcknowledged)
        put("rulesAcknowledgedAt", reservation.rulesAcknowledgedAt)

        put("lotteryId", reservation.lotteryId)
        put("startDate", reservation.startDate)
        put("endDate", reservation.endDate)
    }

    /**
     * Saves a lottery winners chosen [campsite] and dates as a [ReservationStatus.Pending]
     * reservation in both the reservation collection and the winner's profile. The entrant then
     * acknowledges the rules and confirms it from My Bookings.
     * @param lotteryId The lottery the entrant won.
     * @param entrantId The winner's profile document ID.
     * @param campsite The chosen campsite from the lottery.
     * @param checkIn The first night.
     * @param checkOut The checkout day.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun bookLotteryCampsite(
        lotteryId: String,
        entrantId: String,
        campsite: Campsite,
        checkIn: LocalDate,
        checkOut: LocalDate,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val lotteryDocument = db.collection("lottery").document(lotteryId)
        val winnerDocument = profileRef.document(entrantId)
        val bookingDocument = reservationRef.document(
            lotteryBookingReservationId(lotteryId, entrantId)
        )

        reservationRef.whereEqualTo("campsiteId", campsite.id).get()
            .addOnSuccessListener { snapshot ->
                val campsiteReservations = snapshot.documents.mapNotNull { document ->
                    document.toObject(Reservation::class.java)?.copy(id = document.id)
                }

                db.runTransaction { transaction ->
                    val lottery = transaction.get(lotteryDocument)
                        .toObject(Lottery::class.java)
                        ?.copy(id = lotteryId)
                        ?: throw IllegalArgumentException("Lottery not found.")
                    val winner = profileFromDocument(transaction.get(winnerDocument))
                        ?: throw IllegalArgumentException("Your profile was not found.")
                    val existingSnapshot = transaction.get(bookingDocument)
                    val existing = if (existingSnapshot.exists()) {
                        existingSnapshot.toObject(Reservation::class.java)
                            ?.copy(id = existingSnapshot.id)
                    } else {
                        null
                    }
                    val now = LotteryClock.now() ?: throw IllegalStateException(
                        "Unable to verify current time. Connect and try again."
                    )

                    lottery.bookingSelectionError(
                        entrantId = entrantId,
                        campsiteId = campsite.id,
                        checkIn = checkIn,
                        checkOut = checkOut,
                        reservations = campsiteReservations,
                        existing = existing,
                        now = now
                    )?.let { message -> throw IllegalStateException(message) }

                    val booking = lottery.winnerBooking(entrantId, campsite, checkIn, checkOut)
                    transaction.set(bookingDocument, reservationStorageRecord(booking))
                    transaction.update(
                        winnerDocument,
                        "reservations",
                        (winner.reservations.filterNot { it.id == booking.id } + booking)
                            .map(::reservationStorageRecord)
                    )
                }.addOnSuccessListener { onComplete(null) }
                    .addOnFailureListener { error -> onComplete(error) }
            }
            .addOnFailureListener { error -> onComplete(error) }
    }


    /**
     * Deletes a profile from the repository.
     *
     * @param profile The profile record to delete.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteProfile(profile: Profile, onComplete: (Exception?) -> Unit = {}) {
        deleteProfile(profile.id, onComplete)
    }

    /**
     * Deletes a profile by its document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteProfile(id: String, onComplete: (Exception?) -> Unit = {}) {
        profileRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Loads a profile by its saved Firestore document ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getProfileById(id: String, onComplete: (Profile?, Exception?) -> Unit) {
        profileRef.document(id).get()
            .addOnSuccessListener { document ->
                onComplete(if (document.exists()) profileFromDocument(document) else null, null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Fetches all profiles once, for administrative browsing.
     *
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getAllProfiles(onComplete: (List<Profile>?, Exception?) -> Unit) {
        profileRef.get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.mapNotNull(::profileFromDocument), null)
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes profiles, optionally filtered by role.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param type The profile role to match, or `null` for all roles.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForProfiles(
        onUpdate: (List<Profile>) -> Unit,
        type: String? = null,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration {
        val query = when (type?.trim()?.uppercase()) {
            null, "", "USER" -> profileRef

            "NORMAL" -> profileRef.whereIn(
                "type", listOf("Entrant", "CampOwner", "User")
            )

            "ADMIN" -> profileRef.whereEqualTo(
                "type", "Admin"
            )

            else -> throw IllegalArgumentException("Unknown user role")
        }

        return query.listenForDecodedDocuments(
            ::profileFromDocument,
            onUpdate,
            onError
        )
    }

    /**
     * Converts a Firestore document to a user.
     *
     * @param document The Firestore document to convert.
     * @return The decoded user, or null if the document is missing.
     */
    private fun profileFromDocument(document: DocumentSnapshot): Profile? {
        return document.toObject(Profile::class.java)?.copy(id = document.id)
    }

    /**
     * Copies a profile with the Firestore document ID as its stable ID.
     *
     * @param profile The profile record to save or add.
     * @param id The stable document ID.
     * @return The profile with its Firestore document ID.
     */
    private fun withProfileId(profile: Profile, id: String): Profile = profile.copy(id = id)

    private val cacheListener = profileRef.addSnapshotListener { snapshot, error ->
        if (error != null) {
            return@addSnapshotListener
        }

        _profiles.clear()

        snapshot?.documents?.forEach { document ->
            val profile = profileFromDocument(document)
            if (profile != null) {
                _profiles.add(profile)
            }
        }

    }

    /**
     * Removes the repository's compatibility cache listener.
     */
    override fun close() = cacheListener.remove()
}


data class Profile(
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val reservations: List<Reservation> = emptyList(),
    val waitlists: List<Waitlist> = emptyList(),
    val campsites: List<Campsite> = emptyList(),
    val lotteries: List<Lottery> = emptyList(),
    val notifications: List<Notification> = emptyList(),
    val notificationsSent: List<Notification> = emptyList(),
    val conversations: MutableList<Conversation> = mutableListOf(),
    val notificationLogs: List<Notification> = emptyList(),
    val messageLogs: List<Message> = emptyList(),
    /** Whether the user wants to receive notifications in the app inbox. */
    val receiveNotifications: Boolean = true,
    val id: String = UUID.randomUUID().toString(),
    val type: String = "User"
) {
    @get:Exclude
    val role: UserRole //basically makes it so the pre-existing profiles that used "Entrant" or "Campsite Owner" will still function. This automatically makes them NORMAL users
        get() = if (type.equals("Admin", ignoreCase = true)) {
            UserRole.ADMIN
        } else {
            UserRole.NORMAL
        }
}