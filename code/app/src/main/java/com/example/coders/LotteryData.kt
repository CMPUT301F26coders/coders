/**
 * Defines the Lottery and Waitlist models, lottery status enums, waitlist eligibility rules,
 * and LotteryRepo, which stores lotteries in Firestore.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.collections.distinct
import kotlin.collections.plus


/** Geographic timezone identifier retained in lottery records for compatibility. */
const val LOTTERY_TIME_ZONE_ID = "America/Edmonton"
/**
 * Alberta adopted permanent UTC-6 Alberta Time in November 2026. Use the fixed
 * offset so devices with older timezone databases do not incorrectly fall back to UTC-7.
 */
val LOTTERY_TIME_ZONE: ZoneId = ZoneOffset.ofHours(-6)
const val LOTTERY_TIME_ZONE_LABEL = "Edmonton time (ABT, UTC−06:00)"


/**
 * Represents the status of a campsite's lottery from a CampOwner perspective.
 *
 * @property Active The campsite's lottery is currently active.
 * @property BookingPeriod The campsite's lottery is currently in the booking period.
 * @property Drawn The campsite's lottery has been drawn.
 */
enum class CampOwnerLotteryStatus {
    Active,
    BookingPeriod,
    Drawn
}

/**
 * Represents the status of a campsite's lottery from an Entrant perspective.
 *
 * @property Waitlisted The campsite's lottery has been waitlisted.
 * @property Won The campsite's lottery has been won.
 * @property Lost The campsite's lottery has been lost.
 * @property Declined The campsite's lottery has been declined.
 */
enum class EntrantLotteryStatus {
    Waitlisted,
    Won,
    Lost,
    Declined
}

/**
 * Represents a waitlist for a campsite.
 *
 * @property campsite The campsite being waited on.
 * @property entrantList The list of entrants waiting for the campsite.
 * @property id Stable waitlist document ID.
 * @property lotteryId Stable lottery document ID.
 * @property campsiteId Campsite document ID.
 * @property entrantIds Entrant profile document IDs.
 */
data class Waitlist (
    val campsite : Campsite = Campsite(),
    val entrantList : List<Profile> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
    val lotteryId: String = "",
    val campsiteId: String = "",
    val entrantIds: List<String> = emptyList()
)


/**
 * Represents a lottery for a campsite.
 *
 * @property campsites Campsite details associated with the lottery.
 * @property date Legacy display date for the lottery.
 * @property status Current owner-facing lottery status.
 * @property id Stable lottery document ID.
 * @property campOwnerId Owner profile document ID.
 * @property campsiteIds Campsite document IDs associated with the lottery.
 * @property registrationStartDate Registration period start.
 * @property registrationEndDate Registration period end.
 * @property bookingStartDate Winner booking period start.
 * @property bookingEndDate Winner booking period end.
 * @property winnerCount Number of winners to draw.
 * @property waitlistCapacity Optional maximum number of entrants.
 * @property waitlistEntrantIds Entrant profile IDs on the waitlist.
 */
data class Lottery (
    val campsites : List<Campsite> = emptyList(),
    val date : String = "",
    val status : CampOwnerLotteryStatus = CampOwnerLotteryStatus.Active,
    val id: String = UUID.randomUUID().toString(),
    val campOwnerId: String = "",
    val campsiteIds: List<String> = emptyList(),
    val registrationStartDate: String = "",
    val registrationEndDate: String = "",
    val bookingStartDate: String = "",
    val bookingEndDate: String = "",
    val winnerCount: Int = 1,
    val waitlistCapacity: Int? = null,
    val waitlistEntrantIds: List<String> = emptyList(),
    val participatingOwnerIds: List<String> = emptyList(),
    val invitedOwnerIds: List<String> = emptyList(),
    val allowOtherOwners: Boolean = false,
    val availabilityStartDate: String = "",
    val availabilityEndDate: String = "",

    // Stores the IDs of entrants selected as winners.
    val winnerEntrantIds: List<String> = emptyList(),

    // True once the lottery draw is completed.
    val drawCompleted: Boolean = false,

    // Stores the date each entrant joined the waitlist.
    val waitlistJoinedDates: Map<String, String> = emptyMap(),
    // Stores the start and end times for each lottery period.
    val availabilityStartTime: String = "",
    val availabilityEndTime: String = "",
    val registrationStartTime: String = "",
    val registrationEndTime: String = "",
    val bookingStartTime: String = "",
    val bookingEndTime: String = "",
    val timeZoneId: String = ""

)

// The following function was added using OpenAI, Codex, "Implement US 01.01.06: allow an
// entrant to join an active lottery from campsite details", 2026-11-27.
/**
 * Returns whether entrants can currently register for this lottery.
 *
 * A lottery is open only while it has [CampOwnerLotteryStatus.Active] status, has not been
 * drawn, and the supplied time is within its registration period. Invalid or missing
 * dates or times are treated as closed so older incomplete records cannot accept entries.
 */
fun Lottery.isRegistrationOpen(now: LocalDateTime? = null): Boolean {
    if (status != CampOwnerLotteryStatus.Active || drawCompleted) {
        return false
    }

    val registrationStartDate = runCatching {
        LocalDate.parse(registrationStartDate)
    }.getOrNull() ?: return false
    val registrationEndDate = runCatching {
        LocalDate.parse(registrationEndDate)
    }.getOrNull() ?: return false

    val registrationStartTime = if (registrationStartTime.isBlank()) {
        LocalTime.MIDNIGHT
    } else {
        runCatching { LocalTime.parse(registrationStartTime) }.getOrNull() ?: return false
    }
    val registrationEndTime = if (registrationEndTime.isBlank()) {
        LocalTime.MAX
    } else {
        runCatching { LocalTime.parse(registrationEndTime) }.getOrNull() ?: return false
    }

    val registrationStart = LocalDateTime.of(registrationStartDate, registrationStartTime)
    val registrationEnd = LocalDateTime.of(registrationEndDate, registrationEndTime)
    val currentTime = now ?: LotteryClock.now() ?: return false
    return !currentTime.isBefore(registrationStart) && currentTime.isBefore(registrationEnd)
}

// The following messages and function were added using Anthropic, Claude Code, "Implement
// US 01.02.01: allow an entrant to join the waiting list for an active campsite lottery",
// 2026-11-27.
/** Reasons an entrant cannot join a lottery's waiting list, shown to the entrant as-is. */
object WaitlistJoinErrors {
    const val MISSING_ENTRANT = "Sign in to join the waiting list."
    const val LOTTERY_MANAGER = "You cannot join the waiting list for a lottery you manage."
    const val INACTIVE = "This lottery is not active or registration is closed."
    const val ALREADY_JOINED = "You are already on this lottery's waiting list."
    const val FULL = "The lottery waitlist is full."
}

/**
 * Returns why [entrantId] cannot join this lottery's waiting list, or `null` when they can.
 *
 * Shared by [LotteryRepo.joinWaitlist], which enforces it inside a transaction, and the
 * campsite details screen, which uses it to decide whether the join button is enabled.
 *
 * @param entrantId The profile ID of the entrant trying to join.
 * @param now The time to check the registration period against.
 * @return One of the [WaitlistJoinErrors] messages, or `null` if joining is allowed.
 */
fun Lottery.waitlistJoinError(
    entrantId: String,
    now: LocalDateTime? = null
): String? = when {
    entrantId.isBlank() -> WaitlistJoinErrors.MISSING_ENTRANT
    entrantId == campOwnerId || entrantId in participatingOwnerIds ->
        WaitlistJoinErrors.LOTTERY_MANAGER
    !isRegistrationOpen(now) -> WaitlistJoinErrors.INACTIVE
    entrantId in waitlistEntrantIds -> WaitlistJoinErrors.ALREADY_JOINED
    waitlistCapacity != null && waitlistEntrantIds.distinct().size >= waitlistCapacity ->
        WaitlistJoinErrors.FULL
    else -> null
}

// The following enum and function were added using Anthropic, Claude Code, "Implement
// US 01.02.01: allow an entrant to join the waiting list for an active campsite lottery",
// 2026-11-27.
/** Where an entrant stands on a lottery waiting list they have joined. */
enum class EntrantWaitlistStatus {
    /** Registration is still open, so the waiting list can still grow. */
    RegistrationOpen,
    /** Registration has closed and the owner has not drawn winners yet. */
    AwaitingDraw,
    /** Winners were drawn and the entrant is one of them. */
    Selected,
    /** Winners were drawn and the entrant is not one of them. */
    NotSelected
}

/**
 * Returns where [entrantId] stands on this lottery's waiting list.
 *
 * @param entrantId The profile ID of an entrant on the waiting list.
 * @param now The time to check the registration period against.
 */
fun Lottery.entrantWaitlistStatus(
    entrantId: String,
    now: LocalDateTime? = null
): EntrantWaitlistStatus = when {
    drawCompleted || status == CampOwnerLotteryStatus.Drawn ->
        if (entrantId in winnerEntrantIds) {
            EntrantWaitlistStatus.Selected
        } else {
            EntrantWaitlistStatus.NotSelected
        }
    isRegistrationOpen(now) -> EntrantWaitlistStatus.RegistrationOpen
    else -> EntrantWaitlistStatus.AwaitingDraw
}

// The following messages and function were added using Anthropic, Claude Code, "Implement
// US 01.02.02: allow an entrant to leave a campsite lottery waiting list", 2026-11-28.
/** Reasons an entrant cannot leave a lottery's waiting list, shown to the entrant as-is. */
object WaitlistLeaveErrors {
    const val MISSING_ENTRANT = "Sign in to leave the waiting list."
    const val NOT_ON_WAITLIST = "You are not on this lottery's waiting list."
    const val ALREADY_DRAWN = "You cannot leave after winners have been drawn."
}

/**
 * Returns why [entrantId] cannot leave this lottery's waiting list, or `null` when they can.
 *
 * Entrants can leave any time before winners are drawn, but only a waiting list they are on.
 * Shared by [LotteryRepo.leaveWaitlist] and the Waitlists screen.
 *
 * @param entrantId The profile ID of the entrant trying to leave.
 * @return One of the [WaitlistLeaveErrors] messages, or `null` if leaving is allowed.
 */
fun Lottery.waitlistLeaveError(entrantId: String): String? = when {
    entrantId.isBlank() -> WaitlistLeaveErrors.MISSING_ENTRANT
    entrantId !in waitlistEntrantIds -> WaitlistLeaveErrors.NOT_ON_WAITLIST
    drawCompleted || status == CampOwnerLotteryStatus.Drawn -> WaitlistLeaveErrors.ALREADY_DRAWN
    else -> null
}



/**
 * Provides Firebase operations for lotteries and lottery waitlists.
 *
 * @property lotteryRef The reference to the lottery collection in the database.
 * @property db The database.
 */
class LotteryRepo {
    private val db = Firebase.firestore
    private val lotteryRef = db.collection("lottery")
    /**
     * Checks that lottery settings are valid.
     *
     * @param lottery The lottery to check.
     * @return True if the settings are valid.
     */
    fun validateLottery(lottery: Lottery): Boolean {
        if (lottery.winnerCount <= 0) {
            return false
        }

        if (lottery.waitlistCapacity != null &&
            lottery.waitlistCapacity <= 0) {
            return false
        }

        val times = listOf(
            lottery.availabilityStartTime,
            lottery.availabilityEndTime,
            lottery.registrationStartTime,
            lottery.registrationEndTime,
            lottery.bookingStartTime,
            lottery.bookingEndTime
        )

        // Preserve compatibility with older lotteries.
        if (times.all { it.isBlank() }) {
            return true
        }

        return try {
            val availabilityStart = LocalDateTime.parse(
                "${lottery.availabilityStartDate}T${lottery.availabilityStartTime}"
            )

            val availabilityEnd = LocalDateTime.parse(
                "${lottery.availabilityEndDate}T${lottery.availabilityEndTime}"
            )

            val registrationStart = LocalDateTime.parse(
                "${lottery.registrationStartDate}T${lottery.registrationStartTime}"
            )

            val registrationEnd = LocalDateTime.parse(
                "${lottery.registrationEndDate}T${lottery.registrationEndTime}"
            )

            val bookingStart = LocalDateTime.parse(
                "${lottery.bookingStartDate}T${lottery.bookingStartTime}"
            )

            val bookingEnd = LocalDateTime.parse(
                "${lottery.bookingEndDate}T${lottery.bookingEndTime}"
            )

            availabilityEnd.isAfter(availabilityStart) &&
                    registrationEnd.isAfter(registrationStart) &&
                    bookingEnd.isAfter(bookingStart) &&
                    bookingStart.isAfter(registrationEnd)

        } catch (error: Exception) {
            false
        }
    }


    /**
     * Saves a new lottery using its stable document ID.
     *
     * @param lottery The lottery record to save or add.
     * @param onComplete Called with `null` on success or the error on failure.
     */

    fun addLottery(lottery: Lottery, onComplete: (Exception?) -> Unit = {}) {
        if (!validateLottery(lottery)) {
            onComplete(IllegalArgumentException("Invalid lottery settings."))
            return
        }

        val record = withRelationshipIds(lottery)
        lotteryRef.document(record.id).set(record)
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }


    fun joinOwnerLottery(
        lotteryId: String,
        ownerId: String,
        campsiteIds: List<String>,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val lotteryDocument = lotteryRef.document(lotteryId)

        db.runTransaction { transaction ->
            val lotterySnapshot = transaction.get(lotteryDocument)

            if (!lotterySnapshot.exists()) {
                throw IllegalArgumentException("Lottery not found.")
            }

            val lottery = lotterySnapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Invalid lottery.")

            if (!lottery.allowOtherOwners) {
                throw IllegalStateException("This lottery does not allow other owners.")
            }

            if (lottery.campOwnerId == ownerId) {
                throw IllegalStateException("You cannot join your own lottery.")
            }

            if (ownerId in lottery.participatingOwnerIds) {
                throw IllegalStateException("You already joined this lottery.")
            }

            if (campsiteIds.isEmpty()) {
                throw IllegalArgumentException("Select at least one campsite.")
            }

            val campsiteSnapshots = campsiteIds.distinct().map { id ->
                transaction.get(db.collection("campsites").document(id))
            }

            for (snapshot in campsiteSnapshots) {
                if (!snapshot.exists() ||
                    snapshot.getString("campOwnerId") != ownerId
                ) {
                    throw IllegalArgumentException(
                        "You can only add campsites that you own."
                    )
                }
            }

            transaction.update(
                lotteryDocument,
                mapOf(
                    "campsiteIds" to
                            (lottery.campsiteIds + campsiteIds).distinct(),
                    "participatingOwnerIds" to
                            (lottery.participatingOwnerIds +
                                    lottery.campOwnerId + ownerId)
                                .filter { it.isNotBlank() }
                                .distinct()
                )
            )

            true
        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }

    /**
     * Removes an invited owner from a lottery without deleting it.
     *
     * @param lotteryId ID of the lottery.
     * @param ownerId ID of the owner leaving.
     * @param onComplete Called when the operation succeeds or fails.
     */
    fun leaveOwnerLottery(
        lotteryId: String,
        ownerId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val lotteryDocument = lotteryRef.document(lotteryId)

        db.runTransaction { transaction ->

            val snapshot = transaction.get(lotteryDocument)

            val lottery = snapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Lottery not found.")

            if (ownerId.isBlank()) {
                throw IllegalStateException("Please sign in.")
            }

            if (lottery.campOwnerId == ownerId) {
                throw IllegalStateException("You cannot leave your own lottery.")
            }

            if (lottery.drawCompleted ||
                lottery.status != CampOwnerLotteryStatus.Active
            ) {
                throw IllegalStateException("This lottery is no longer active.")
            }

            if (ownerId !in lottery.invitedOwnerIds &&
                ownerId !in lottery.participatingOwnerIds
            ) {
                throw IllegalStateException("You are not part of this lottery.")
            }

            val remainingCampsites = lottery.campsiteIds.filter { campsiteId ->

                val campsite = transaction.get(
                    db.collection("campsites").document(campsiteId)
                )

                campsite.getString("campOwnerId") != ownerId
            }

            transaction.update(
                lotteryDocument,
                mapOf(
                    "campsiteIds" to remainingCampsites,
                    "invitedOwnerIds" to lottery.invitedOwnerIds.filter {
                        it != ownerId
                    },
                    "participatingOwnerIds" to lottery.participatingOwnerIds.filter {
                        it != ownerId
                    }
                )
            )

            true

        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }


    /**
     * Updates a lottery only before registration closes.
     *
     * @param lottery The lottery with updated settings.
     * @param onComplete Called with null on success or an error on failure.
     */
    fun updateLottery(lottery: Lottery, onComplete: (Exception?) -> Unit = {}) {
        if (!validateLottery(lottery)) {
            onComplete(IllegalArgumentException("Invalid lottery settings."))
            return
        }

        val record = withRelationshipIds(lottery)
        val lotteryDocument = lotteryRef.document(record.id)

        db.runTransaction { transaction ->
            val snapshot = transaction.get(lotteryDocument)

            if (!snapshot.exists()) {
                throw IllegalArgumentException("Lottery not found.")
            }

            val existing = snapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Invalid lottery.")

            if (existing.drawCompleted) {
                throw IllegalStateException("Cannot edit a completed lottery.")
            }

            val registrationEndDate = snapshot.getString("registrationEndDate")
                ?: throw IllegalStateException("Registration end date is missing.")

            val closingDate = LocalDate.parse(registrationEndDate)

            // Check both the registration closing date and time.
            val closingTime = if (existing.registrationEndTime.isBlank()) {
                LocalTime.MIDNIGHT
            } else {
                LocalTime.parse(existing.registrationEndTime)
            }

            val closingDateTime = LocalDateTime.of(closingDate, closingTime)

            val now = LotteryClock.now()
                ?: throw IllegalStateException("Unable to verify current time. Connect and try again.")
            if (!now.isBefore(closingDateTime)) {
                throw IllegalStateException("Registration has already ended.")
            }

            transaction.update(
                lotteryDocument,
                mapOf(
                    "campsiteIds" to record.campsiteIds,
                    "registrationStartDate" to record.registrationStartDate,
                    "registrationEndDate" to record.registrationEndDate,
                    "bookingStartDate" to record.bookingStartDate,
                    "bookingEndDate" to record.bookingEndDate,
                    "winnerCount" to record.winnerCount,
                    "waitlistCapacity" to record.waitlistCapacity,
                    "availabilityStartDate" to record.availabilityStartDate,
                    "availabilityEndDate" to record.availabilityEndDate,
                    "allowOtherOwners" to record.allowOtherOwners,

                    // Save the updated lottery times.
                    "availabilityStartTime" to record.availabilityStartTime,
                    "availabilityEndTime" to record.availabilityEndTime,
                    "registrationStartTime" to record.registrationStartTime,
                    "registrationEndTime" to record.registrationEndTime,
                    "bookingStartTime" to record.bookingStartTime,
                    "bookingEndTime" to record.bookingEndTime,
                    "timeZoneId" to record.timeZoneId
                )
            )

            true
        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }



    /**
     * Fetches one lottery by ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with the result and no error, or `null` and the error.
     */
    fun getLotteryById(id: String, onComplete: (Lottery?, Exception?) -> Unit) {
        lotteryRef.document(id).get()
            .addOnSuccessListener { document -> onComplete(lotteryFromDocument(document), null) }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Observes lotteries owned by one profile.
     *
     * @param ownerId The owner profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForOwnerLotteries(
        ownerId: String,
        onUpdate: (List<Lottery>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = lotteryRef.whereEqualTo("campOwnerId", ownerId)
        .listenForDecodedDocuments(::lotteryFromDocument, onUpdate, onError)

    /**
     * Observes lotteries an entrant has joined.
     *
     * @param entrantId The entrant profile ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForEntrantLotteries(
        entrantId: String,
        onUpdate: (List<Lottery>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = lotteryRef.whereArrayContains("waitlistEntrantIds", entrantId)
        .listenForDecodedDocuments(::lotteryFromDocument, onUpdate, onError)

    /**
     * Observes all lotteries, for administrative browsing.
     *
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForAllLotteries(
        onUpdate: (List<Lottery>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = lotteryRef.listenForDecodedDocuments(::lotteryFromDocument, onUpdate, onError)

    /**
     * Observes lotteries that include the campsite.
     *
     * @param campsiteId The campsite document ID.
     * @param onUpdate Called with the current data after it loads or changes.
     * @param onError Called when the Firestore listener reports an error.
     * @return The listener registration, which can be removed to stop listening.
     */
    fun listenForCampsiteLotteries(
        campsiteId: String,
        onUpdate: (List<Lottery>) -> Unit,
        onError: (Exception) -> Unit = {}
    ): ListenerRegistration = lotteryRef.whereArrayContains("campsiteIds", campsiteId)
        .listenForDecodedDocuments(::lotteryFromDocument, onUpdate, onError)

    /**
     * Adds an entrant to a lottery waitlist.
     *
     * Fails with a [WaitlistJoinErrors] message when the lottery is inactive, the entrant is
     * already on the waitlist, the entrant manages the lottery, or the waitlist is full.
     *
     * @param lotteryId The lottery document ID.
     * @param entrantId The entrant profile ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */

    // The following function was modified using OpenAI, Codex, "Implement US 01.01.06: allow an
    // entrant to join an active lottery from campsite details", 2026-11-27.
    fun joinWaitlist(
        lotteryId: String,
        entrantId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        if (lotteryId.isBlank() || entrantId.isBlank()) {
            onComplete(IllegalArgumentException("Lottery and entrant IDs are required."))
            return
        }

        val lotteryDocument = lotteryRef.document(lotteryId)

        db.runTransaction { transaction ->
            val snapshot = transaction.get(lotteryDocument)

            if (!snapshot.exists()) {
                throw IllegalArgumentException("Lottery not found.")
            }

            val lottery = snapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Invalid lottery.")

            // The following check was modified using Anthropic, Claude Code, "Implement
            // US 01.02.01: allow an entrant to join the waiting list for an active campsite
            // lottery", 2026-11-27.
            // Rejects inactive lotteries, duplicate joins, lottery managers, and full
            // waitlists. The transaction re-reads the document, so double taps can't add twice.
            val now = LotteryClock.now()
                ?: throw IllegalStateException("Unable to verify current time. Connect and try again.")
            lottery.waitlistJoinError(entrantId, now)?.let { message ->
                throw IllegalStateException(message)
            }

            // Add entrant and save joining date together.
            transaction.update(
                lotteryDocument,
                mapOf(
                    "waitlistEntrantIds" to FieldValue.arrayUnion(entrantId),
                    "waitlistJoinedDates" to
                            (lottery.waitlistJoinedDates + (entrantId to now.toLocalDate().toString()))
                )
            )

            true
        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }


    /**
     * Removes an entrant from a lottery waitlist.
     *
     * Fails with a [WaitlistLeaveErrors] message when the entrant is not on the waitlist or
     * winners have already been drawn.
     *
     * @param lotteryId The lottery document ID.
     * @param entrantId The entrant profile ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */

    // The following function was modified using Anthropic, Claude Code, "Implement US 01.02.02:
    // allow an entrant to leave a campsite lottery waiting list", 2026-11-28.
    fun leaveWaitlist(
        lotteryId: String,
        entrantId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        if (lotteryId.isBlank() || entrantId.isBlank()) {
            onComplete(IllegalArgumentException("Lottery and entrant IDs are required."))
            return
        }

        val lotteryDocument = lotteryRef.document(lotteryId)

        db.runTransaction { transaction ->
            val snapshot = transaction.get(lotteryDocument)

            if (!snapshot.exists()) {
                throw IllegalArgumentException("Lottery not found.")
            }

            val lottery = snapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Invalid lottery.")

            // Rejects entrants who aren't on this waitlist and leaving after the draw.
            lottery.waitlistLeaveError(entrantId)?.let { message ->
                throw IllegalStateException(message)
            }

            transaction.update(
                lotteryDocument,
                mapOf(
                    "waitlistEntrantIds" to FieldValue.arrayRemove(entrantId),
                    "waitlistJoinedDates" to
                            (lottery.waitlistJoinedDates - entrantId)
                )
            )

            true
        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }



    /**
     * Randomly selects winners after lottery registration closes.
     */
    fun drawWinners(
        lotteryId: String,
        ownerId: String,
        onComplete: (Exception?) -> Unit = {}
    ) {
        val lotteryDocument = lotteryRef.document(lotteryId)

        db.runTransaction { transaction ->

            // 1. Get the lottery from Firebase.
            val snapshot = transaction.get(lotteryDocument)

            if (!snapshot.exists()) {
                throw IllegalArgumentException("Lottery not found.")
            }

            val lottery = snapshot.toObject(Lottery::class.java)
                ?: throw IllegalArgumentException("Invalid lottery.")

            // 2. Make sure the correct owner is drawing winners.
            if (lottery.campOwnerId != ownerId) {
                throw IllegalStateException("Only the lottery owner can draw winners.")
            }

            // 3. Prevent drawing winners twice.
            if (lottery.drawCompleted) {
                throw IllegalStateException("Winners have already been drawn.")
            }

            // 4. Make sure registration has ended.
            val endDate = LocalDate.parse(lottery.registrationEndDate)

            val closingDateTime = if (lottery.registrationEndTime.isBlank()) {
                endDate.plusDays(1).atStartOfDay()
            } else {
                LocalDateTime.of(
                    endDate,
                    LocalTime.parse(lottery.registrationEndTime)
                )
            }

            val now = LotteryClock.now()
                ?: throw IllegalStateException("Unable to verify current time. Connect and try again.")
            if (now.isBefore(closingDateTime)) {
                throw IllegalStateException("Registration has not ended yet.")
            }

            // 5. Get all entrants.
            val entrants = lottery.waitlistEntrantIds
                .filter(String::isNotBlank)
                .distinct()

            if (entrants.isEmpty()) {
                throw IllegalStateException("No entrants are on the waitlist.")
            }

            if (lottery.winnerCount <= 0) {
                throw IllegalStateException("Winner count must be positive.")
            }

            // 6. Randomly select winners.
            val winners = entrants
                .shuffled()
                .take(lottery.winnerCount)
            if (entrants.size >= 500) {
                throw IllegalStateException("This waitlist is too large to finalize in one draw.")
            }
            val winnerIds = winners.toSet()
            val notifications = db.collection("notification")

            // 7. Save the results to Firebase.
            transaction.update(
                lotteryDocument,
                mapOf(
                    "winnerEntrantIds" to winners,
                    "drawCompleted" to true,
                    "status" to CampOwnerLotteryStatus.Drawn.name
                )
            )

            // Send each entrant their result as part of the same draw transaction.
            entrants.forEach { entrantId ->
                val won = entrantId in winnerIds
                val notificationId = UUID.nameUUIDFromBytes(
                    "lottery-result:$lotteryId:$entrantId".toByteArray()
                ).toString()
                transaction.set(
                    notifications.document(notificationId),
                    Notification(
                        title = if (won) "Lottery Won!" else "Lottery Result",
                        content = if (won) {
                            "You were selected in the campsite lottery. Check your reservations for the pending offer."
                        } else {
                            "You were not selected in the campsite lottery. Better luck next time!"
                        },
                        date = LocalDate.now().toString(),
                        id = notificationId,
                        recipientId = entrantId,
                        senderId = ownerId
                    )
                )
            }

            true

        }.addOnSuccessListener {
            onComplete(null)
        }.addOnFailureListener { error ->
            onComplete(error)
        }
    }


    /**
     * Sends an owner-authored notification to every entrant on one of the owner's lottery waitlists.
     *
     * @param ownerId The signed-in campsite owner's profile ID.
     * @param lotteryId The lottery document ID.
     * @param title Notification title.
     * @param content Notification message.
     * @param onComplete Receives the number of recipients and no error, or `null` and the error.
     */
    fun sendWaitlistNotification(
        ownerId: String,
        lotteryId: String,
        title: String,
        content: String,
        onComplete: (Int?, Exception?) -> Unit
    ) {
        if (ownerId.isBlank() || lotteryId.isBlank() || title.isBlank() || content.isBlank()) {
            onComplete(null, IllegalArgumentException("Owner, lottery, title, and message are required."))
            return
        }

        lotteryRef.document(lotteryId).get()
            .addOnSuccessListener { snapshot ->
                val lottery = snapshot.toObject(Lottery::class.java)?.copy(id = snapshot.id)
                if (lottery == null) {
                    onComplete(null, IllegalArgumentException("Lottery not found."))
                    return@addOnSuccessListener
                }
                if (lottery.campOwnerId != ownerId) {
                    onComplete(null, SecurityException("You can only message entrants on your own lotteries."))
                    return@addOnSuccessListener
                }

                val entrantIds = lottery.waitlistEntrantIds.filter(String::isNotBlank).distinct()
                if (entrantIds.size > 500) {
                    onComplete(null, IllegalStateException("This waitlist is too large to notify in one send."))
                    return@addOnSuccessListener
                }
                if (entrantIds.isEmpty()) {
                    onComplete(0, null)
                    return@addOnSuccessListener
                }

                val batch = db.batch()
                val notificationCollection = db.collection("notification")
                val sendGroupId = UUID.randomUUID().toString()

                entrantIds.forEach { entrantId ->
                    val notification = Notification(
                        title = title.trim(),
                        content = content.trim(),
                        date = java.time.LocalDate.now().toString(),
                        recipientId = entrantId,
                        senderId = ownerId,
                        sendGroupId = sendGroupId
                    )
                    batch.set(notificationCollection.document(notification.id), notification)
                }
                batch.commit()
                    .addOnSuccessListener { onComplete(entrantIds.size, null) }
                    .addOnFailureListener { error -> onComplete(null, error) }
            }
            .addOnFailureListener { error -> onComplete(null, error) }
    }

    /**
     * Deletes a lottery by ID.
     *
     * @param id The stable document ID.
     * @param onComplete Called with `null` on success or the error on failure.
     */
    fun deleteLottery(id: String, onComplete: (Exception?) -> Unit = {}) {
        lotteryRef.document(id).delete()
            .addOnSuccessListener { onComplete(null) }
            .addOnFailureListener { error -> onComplete(error) }
    }

    /**
     * Fills missing campsite relationship IDs from embedded campsite details.
     *
     * @param lottery The lottery record to save or add.
     * @return The lottery with its campsite IDs filled.
     */
    private fun withRelationshipIds(lottery: Lottery): Lottery = lottery.copy(
        campsiteIds = (lottery.campsiteIds + lottery.campsites.map { it.id })
            .filter(String::isNotBlank)
            .distinct(),
        timeZoneId = LOTTERY_TIME_ZONE_ID
    )

    /**
     * Converts a Firestore document into a lottery using its document ID.
     *
     * @param document The Firestore document to convert.
     * @return The decoded lottery, or `null` if conversion fails.
     */
    private fun lotteryFromDocument(document: DocumentSnapshot): Lottery? =
        document.toObject(Lottery::class.java)?.copy(id = document.id)

}