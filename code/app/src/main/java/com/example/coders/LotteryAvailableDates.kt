/**
 * Works out which days of a lottery campsite a winning entrant can still reserve.
 *
 * A day is available when it falls inside the lottery's availability window and no active
 * reservation for that campsite covers it. Shared by the entrant's available-dates screen
 * and its unit tests.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID

// The following enum, messages, and functions were added using Anthropic, Claude Code,
// "Implement US 01.04.01: show lottery winners the available dates for the campsite they won",
// 2026-11-28.

/** How one day of a lottery campsite is shown to a winning entrant. */
enum class CampsiteDateStatus(val label: String) {
    /** Inside the availability window and not reserved. */
    Available("Available"),
    /** Covered by another entrant's active or pending reservation. */
    Booked("Booked"),
    /** Outside the lottery's availability window. */
    Unavailable("Unavailable"),
    /** Covered by the signed-in entrant's own pending or active reservation. */
    Yours("Your reservation")
}

/** Reasons the available-dates calendar is not shown, displayed to the entrant as-is. */
object LotteryAvailableDatesErrors {
    const val NOT_WINNER = "Available dates are shown once you have won this lottery."
    const val NO_AVAILABILITY = "The owner has not set available dates for this lottery yet."
}

/**
 * Returns why [entrantId] cannot view this lottery's available dates, or `null` when they can.
 *
 * Only winners see the calendar, decided by [entrantWaitlistStatus].
 *
 * @param entrantId The profile ID of the signed-in entrant.
 */
fun Lottery.availableDatesError(entrantId: String): String? = when {
    entrantId.isBlank() || entrantWaitlistStatus(entrantId) != EntrantWaitlistStatus.Selected ->
        LotteryAvailableDatesErrors.NOT_WINNER
    availabilityRange() == null -> LotteryAvailableDatesErrors.NO_AVAILABILITY
    else -> null
}

/**
 * Returns the days the lottery's campsites can be reserved, with both ends included, or
 * `null` when the availability dates are missing, invalid, or reversed.
 */
fun Lottery.availabilityRange(): ClosedRange<LocalDate>? {
    val start = runCatching { LocalDate.parse(availabilityStartDate) }.getOrNull() ?: return null
    val end = runCatching { LocalDate.parse(availabilityEndDate) }.getOrNull() ?: return null
    return if (start.isAfter(end)) null else start..end
}

/**
 * Returns the nights this reservation occupies: check-in is included and checkout is not,
 * so November 11 to November 13 occupies November 11 and 12.
 *
 * Uses [Reservation.startDate] and [Reservation.endDate], falling back to the
 * `"yyyy-MM-dd - yyyy-MM-dd"` [Reservation.dates] text that lottery offers store.
 * Missing or invalid dates occupy no nights.
 */
fun Reservation.reservedNights(): List<LocalDate> {
    val (startText, endText) = if (startDate.isNotBlank() && endDate.isNotBlank()) {
        startDate to endDate
    } else {
        val parts = dates.split(" - ")
        if (parts.size != 2) return emptyList()
        parts[0].trim() to parts[1].trim()
    }
    val start = runCatching { LocalDate.parse(startText) }.getOrNull() ?: return emptyList()
    val end = runCatching { LocalDate.parse(endText) }.getOrNull() ?: return emptyList()

    return generateSequence(start) { it.plusDays(1) }
        .takeWhile { it.isBefore(end) }
        .toList()
}

/**
 * Returns how [date] of [campsiteId] should be shown to [entrantId].
 *
 * The entrant's own pending or active reservation wins over everything, then other entrants'
 * active or pending reservations, then the availability window. Cancelled, rejected, and past
 * reservations never block a date.
 *
 * @param date The day being shown.
 * @param campsiteId The lottery campsite being viewed.
 * @param reservations Reservations for that campsite.
 * @param entrantId The signed-in entrant's profile ID.
 */
fun Lottery.campsiteDateStatus(
    date: LocalDate,
    campsiteId: String,
    reservations: List<Reservation>,
    entrantId: String
): CampsiteDateStatus {
    val covering = reservations.filter { it.campsiteId == campsiteId && date in it.reservedNights() }

    return when {
        covering.any {
            entrantId.isNotBlank() && entrantId in it.entrantIds &&
                (it.status == ReservationStatus.Active || it.status == ReservationStatus.Pending)
        } -> CampsiteDateStatus.Yours
        // Pending reservations also block a date (US 01.04.02) so two winners cant choose the same nights while both offers await confirmation.
        covering.any {
            it.status == ReservationStatus.Active || it.status == ReservationStatus.Pending
        } -> CampsiteDateStatus.Booked
        availabilityRange()?.let { date in it } != true -> CampsiteDateStatus.Unavailable
        else -> CampsiteDateStatus.Available
    }
}

/**
 * Returns every day in the availability window that is still [CampsiteDateStatus.Available].
 *
 * @param campsiteId The lottery campsite being viewed.
 * @param reservations Reservations for that campsite.
 * @param entrantId The signed-in entrant's profile ID.
 */
fun Lottery.availableDates(
    campsiteId: String,
    reservations: List<Reservation>,
    entrantId: String
): List<LocalDate> {
    val range = availabilityRange() ?: return emptyList()
    return generateSequence(range.start) { it.plusDays(1) }
        .takeWhile { !it.isAfter(range.endInclusive) }
        .filter {
            campsiteDateStatus(it, campsiteId, reservations, entrantId) ==
                CampsiteDateStatus.Available
        }
        .toList()
}

// The following functions, messages, and selection model were added using Anthropic, Claude
// Code, "Implement US 01.04.02: let a multi-campsite lottery winner choose a campsite and dates",
// 2026-11-28.

/**
 * Returns whether winners can currently confirm a campsite and dates for this lottery.
 *
 * Mirrors [isRegistrationOpen]: blank times mean the start or end of the day, invalid dates or
 * times are treated as closed, and the current time comes from [LotteryClock] unless supplied.
 *
 * @param now The time to check against, or `null` to use the synchronized lottery clock.
 */
fun Lottery.isBookingOpen(now: LocalDateTime? = null): Boolean {
    val startDate = runCatching { LocalDate.parse(bookingStartDate) }.getOrNull() ?: return false
    val endDate = runCatching { LocalDate.parse(bookingEndDate) }.getOrNull() ?: return false
    val startTime = if (bookingStartTime.isBlank()) {
        LocalTime.MIDNIGHT
    } else {
        runCatching { LocalTime.parse(bookingStartTime) }.getOrNull() ?: return false
    }
    val endTime = if (bookingEndTime.isBlank()) {
        LocalTime.MAX
    } else {
        runCatching { LocalTime.parse(bookingEndTime) }.getOrNull() ?: return false
    }

    val currentTime = now ?: LotteryClock.now() ?: return false
    return !currentTime.isBefore(LocalDateTime.of(startDate, startTime)) &&
        currentTime.isBefore(LocalDateTime.of(endDate, endTime))
}

/** Reasons a winner cannot confirm a campsite and dates, shown to the entrant as-is. */
object LotteryBookingErrors {
    const val NOT_WINNER = "Only lottery winners can choose a campsite and dates."
    const val BOOKING_NOT_OPEN = "Booking is not open for this lottery right now."
    const val NO_CAMPSITE = "Choose a campsite."
    const val CAMPSITE_NOT_IN_LOTTERY = "That campsite is not part of this lottery."
    const val NO_DATES = "Choose a check-in date and a later checkout date."
    const val DATES_UNAVAILABLE = "Some of the chosen dates are booked or unavailable."
    const val ALREADY_CONFIRMED = "You have already confirmed your reservation for this lottery."
    const val OFFER_CLOSED = "Your reservation for this lottery was declined or cancelled."
}

/**
 * Returns the stable reservation ID for [entrantId]'s booking from lottery [lotteryId], so each
 * winner has at most one booking per lottery and changing a choice overwrites it.
 */
fun lotteryBookingReservationId(lotteryId: String, entrantId: String): String =
    UUID.nameUUIDFromBytes("lottery-booking:$lotteryId:$entrantId".toByteArray()).toString()

/**
 * Returns whether [entrantId] may choose the night of [date] at [campsiteId].
 *
 * The entrant's own booking from this lottery is ignored, so they can keep or move its nights
 * while changing their selection.
 */
fun Lottery.isNightSelectable(
    date: LocalDate,
    campsiteId: String,
    reservations: List<Reservation>,
    entrantId: String
): Boolean {
    val bookingId = lotteryBookingReservationId(id, entrantId)
    return campsiteDateStatus(
        date,
        campsiteId,
        reservations.filterNot { it.id == bookingId },
        entrantId
    ) == CampsiteDateStatus.Available
}

/**
 * Returns why [entrantId] cannot confirm [campsiteId] from [checkIn] to [checkOut], or `null`
 * when they can.
 *
 * Shared by [ProfileRepo.bookLotteryCampsite], which enforces it inside a transaction, and the
 * available dates screen, which uses it to decide whether Confirm is enabled.
 *
 * @param entrantId The profile ID of the winner.
 * @param campsiteId The chosen campsite, or `null` if none is chosen.
 * @param checkIn The first night, or `null` if not chosen.
 * @param checkOut The checkout day, which is not a booked night, or `null` if not chosen.
 * @param reservations Reservations for the chosen campsite.
 * @param existing The winner's current booking from this lottery, if any.
 * @param now The time to check the booking period against, or `null` for [LotteryClock].
 * @return One of the [LotteryBookingErrors] messages, or `null` if confirming is allowed.
 */
fun Lottery.bookingSelectionError(
    entrantId: String,
    campsiteId: String?,
    checkIn: LocalDate?,
    checkOut: LocalDate?,
    reservations: List<Reservation>,
    existing: Reservation? = null,
    now: LocalDateTime? = null
): String? = when {
    entrantId.isBlank() ||
        entrantWaitlistStatus(entrantId, now) != EntrantWaitlistStatus.Selected ->
        LotteryBookingErrors.NOT_WINNER
    existing?.status == ReservationStatus.Active || existing?.status == ReservationStatus.Past ->
        LotteryBookingErrors.ALREADY_CONFIRMED
    existing?.status == ReservationStatus.Cancelled ||
        existing?.status == ReservationStatus.Rejected -> LotteryBookingErrors.OFFER_CLOSED
    !isBookingOpen(now) -> LotteryBookingErrors.BOOKING_NOT_OPEN
    campsiteId.isNullOrBlank() -> LotteryBookingErrors.NO_CAMPSITE
    campsiteId !in campsiteIds -> LotteryBookingErrors.CAMPSITE_NOT_IN_LOTTERY
    checkIn == null || checkOut == null || !checkIn.isBefore(checkOut) ->
        LotteryBookingErrors.NO_DATES
    !nightsBetween(checkIn, checkOut).all {
        isNightSelectable(it, campsiteId, reservations, entrantId)
    } -> LotteryBookingErrors.DATES_UNAVAILABLE
    else -> null
}

/**
 * Builds the pending reservation a winner creates by confirming [campsite] from [checkIn] to
 * [checkOut]. The campsite's own owner is used because multi-owner lotteries mix owners.
 */
fun Lottery.winnerBooking(
    entrantId: String,
    campsite: Campsite,
    checkIn: LocalDate,
    checkOut: LocalDate
): Reservation = Reservation(
    id = lotteryBookingReservationId(id, entrantId),
    campsiteId = campsite.id,
    campOwnerId = campsite.campOwnerId.ifBlank { campOwnerId },
    entrantIds = listOf(entrantId),
    lotteryId = id,
    startDate = checkIn.toString(),
    endDate = checkOut.toString(),
    dates = "$checkIn - $checkOut",
    guestNumber = 1,
    status = ReservationStatus.Pending
)

/**
 * A winner's in-progress date choice: [checkIn] is the first night and [checkOut] is the day
 * they leave, which is not a booked night.
 */
data class DateSelection(
    val checkIn: LocalDate? = null,
    val checkOut: LocalDate? = null
) {
    /** Number of nights chosen, or 0 until both dates are set. */
    val nights: Long
        get() = if (checkIn != null && checkOut != null) {
            ChronoUnit.DAYS.between(checkIn, checkOut)
        } else {
            0
        }

    /** Whether [date] is one of the chosen nights, or the chosen check-in. */
    fun covers(date: LocalDate): Boolean = when {
        checkIn == null -> false
        checkOut == null -> date == checkIn
        else -> !date.isBefore(checkIn) && date.isBefore(checkOut)
    }
}

/**
 * Returns the selection after the winner taps [date].
 *
 * The first tap chooses check-in and a later tap chooses checkout, as long as every night in
 * between is selectable. The checkout day itself is not a night, so it may be booked by
 * someone else. Tapping after a full selection, or on an earlier date, starts over. Taps that
 * cannot start or finish a valid selection leave it unchanged.
 *
 * @param date The tapped day.
 * @param isSelectable Whether a night can be chosen.
 */
fun DateSelection.afterTap(date: LocalDate, isSelectable: (LocalDate) -> Boolean): DateSelection {
    val start = checkIn
    return when {
        start == null || checkOut != null || !date.isAfter(start) ->
            if (isSelectable(date)) DateSelection(checkIn = date) else this
        nightsBetween(start, date).all(isSelectable) -> copy(checkOut = date)
        isSelectable(date) -> DateSelection(checkIn = date)
        else -> this
    }
}

/** Nights from [checkIn] up to, but not including, [checkOut]. */
private fun nightsBetween(checkIn: LocalDate, checkOut: LocalDate): List<LocalDate> =
    generateSequence(checkIn) { it.plusDays(1) }
        .takeWhile { it.isBefore(checkOut) }
        .toList()
