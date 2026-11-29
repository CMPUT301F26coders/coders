package com.example.coders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

// The following test class was added using Anthropic, Claude Code, "Implement US 01.04.02: let a
// multi-campsite lottery winner choose a campsite and dates", 2026-11-28.
/**
 * Unit tests for US 01.04.02: a multi-campsite lottery winner chooses one campsite and dates.
 */
class LotteryCampsiteBookingTest {

    private val entrantId = "winner1"
    private val lakeSite = "campsiteA"
    private val forestSite = "campsiteB"
    private val now = LocalDateTime.of(2026, 12, 1, 12, 0)

    /** A drawn two-campsite lottery [entrantId] won, bookable around [now]. */
    private fun wonLottery() = Lottery(
        id = "lottery1",
        campOwnerId = "ownerA",
        campsiteIds = listOf(lakeSite, forestSite),
        participatingOwnerIds = listOf("ownerA", "ownerB"),
        status = CampOwnerLotteryStatus.Drawn,
        drawCompleted = true,
        waitlistEntrantIds = listOf(entrantId, "entrant2"),
        winnerEntrantIds = listOf(entrantId, "entrant2"),
        availabilityStartDate = "2027-01-05",
        availabilityEndDate = "2027-01-10",
        bookingStartDate = "2026-11-30",
        bookingStartTime = "09:00",
        bookingEndDate = "2026-12-05",
        bookingEndTime = "17:00"
    )


    private fun otherReservation(
        campsiteId: String,
        start: String,
        end: String,
        status: ReservationStatus = ReservationStatus.Active
    ) = Reservation(
        campsiteId = campsiteId,
        startDate = start,
        endDate = end,
        status = status,
        entrantIds = listOf("entrant2")
    )

    private fun date(text: String) = LocalDate.parse(text)

    private fun errorFor(
        campsiteId: String?,
        checkIn: String?,
        checkOut: String?,
        reservations: List<Reservation> = emptyList(),
        existing: Reservation? = null,
        lottery: Lottery = wonLottery(),
        at: LocalDateTime = now,
        entrant: String = entrantId
    ): String? = lottery.bookingSelectionError(
        entrantId = entrant,
        campsiteId = campsiteId,
        checkIn = checkIn?.let(::date),
        checkOut = checkOut?.let(::date),
        reservations = reservations,
        existing = existing,
        now = at
    )

    // AC: The winner can pick one campsite from the lottery's list and open dates for it.
    @Test
    fun winner_canConfirmEitherCampsiteWithOpenDates() {
        assertNull(errorFor(lakeSite, "2027-01-05", "2027-01-07"))
        assertNull(errorFor(forestSite, "2027-01-08", "2027-01-11"))
    }

    @Test
    fun campsiteOutsideTheLottery_cannotBeChosen() {
        assertEquals(
            LotteryBookingErrors.CAMPSITE_NOT_IN_LOTTERY,
            errorFor("someOtherCampsite", "2027-01-05", "2027-01-07")
        )
        assertEquals(LotteryBookingErrors.NO_CAMPSITE, errorFor(null, "2027-01-05", "2027-01-07"))
    }

    // AC: Booked and unavailable dates cannot be chosen.
    @Test
    fun rangeOverAnotherEntrantsActiveOrPendingNights_isRejected() {
        val active = listOf(otherReservation(lakeSite, "2027-01-07", "2027-01-09"))
        val pending = listOf(
            otherReservation(lakeSite, "2027-01-07", "2027-01-09", ReservationStatus.Pending)
        )

        assertEquals(
            LotteryBookingErrors.DATES_UNAVAILABLE,
            errorFor(lakeSite, "2027-01-06", "2027-01-08", active)
        )
        assertEquals(
            LotteryBookingErrors.DATES_UNAVAILABLE,
            errorFor(lakeSite, "2027-01-06", "2027-01-08", pending)
        )
        // Checking out on the morning another entrant checks in is allowed.
        assertNull(errorFor(lakeSite, "2027-01-05", "2027-01-07", active))
        // The other campsite is unaffected.
        assertNull(errorFor(forestSite, "2027-01-06", "2027-01-08", active))
    }

    @Test
    fun rangeOutsideAvailabilityWindow_isRejected() {
        assertEquals(
            LotteryBookingErrors.DATES_UNAVAILABLE,
            errorFor(lakeSite, "2027-01-04", "2027-01-06")
        )
        assertEquals(
            LotteryBookingErrors.DATES_UNAVAILABLE,
            errorFor(lakeSite, "2027-01-09", "2027-01-12")
        )
        // The last available night is January 10, so checkout on January 11 is allowed.
        assertNull(errorFor(lakeSite, "2027-01-09", "2027-01-11"))
    }

    @Test
    fun missingOrReversedDates_areRejected() {
        assertEquals(LotteryBookingErrors.NO_DATES, errorFor(lakeSite, null, null))
        assertEquals(LotteryBookingErrors.NO_DATES, errorFor(lakeSite, "2027-01-06", null))
        assertEquals(LotteryBookingErrors.NO_DATES, errorFor(lakeSite, "2027-01-06", "2027-01-06"))
        assertEquals(LotteryBookingErrors.NO_DATES, errorFor(lakeSite, "2027-01-07", "2027-01-06"))
    }

    // Supporting rules: only winners, only during the booking period.
    @Test
    fun nonWinner_cannotChoose() {
        val lottery = wonLottery().copy(winnerEntrantIds = listOf("entrant2"))

        assertEquals(
            LotteryBookingErrors.NOT_WINNER,
            errorFor(lakeSite, "2027-01-05", "2027-01-07", lottery = lottery)
        )
    }

    @Test
    fun outsideBookingPeriod_cannotConfirm() {
        assertEquals(
            LotteryBookingErrors.BOOKING_NOT_OPEN,
            errorFor(lakeSite, "2027-01-05", "2027-01-07", at = LocalDateTime.of(2026, 11, 30, 8, 59))
        )
        assertEquals(
            LotteryBookingErrors.BOOKING_NOT_OPEN,
            errorFor(lakeSite, "2027-01-05", "2027-01-07", at = LocalDateTime.of(2026, 12, 5, 17, 0))
        )
    }

    @Test
    fun isBookingOpen_handlesBoundariesBlankAndInvalidTimes() {
        val lottery = wonLottery()
        assertTrue(lottery.isBookingOpen(LocalDateTime.of(2026, 11, 30, 9, 0)))
        assertTrue(lottery.isBookingOpen(LocalDateTime.of(2026, 12, 5, 16, 59)))
        assertFalse(lottery.isBookingOpen(LocalDateTime.of(2026, 12, 5, 17, 0)))

        val wholeDays = lottery.copy(bookingStartTime = "", bookingEndTime = "")
        assertTrue(wholeDays.isBookingOpen(LocalDateTime.of(2026, 11, 30, 0, 0)))
        assertTrue(wholeDays.isBookingOpen(LocalDateTime.of(2026, 12, 5, 23, 59)))

        assertFalse(lottery.copy(bookingEndTime = "late").isBookingOpen(now))
        assertFalse(lottery.copy(bookingStartDate = "").isBookingOpen(now))
    }

    // AC: The winner can change campsite and dates before finalizing.
    @Test
    fun pendingBooking_canBeChangedIncludingOverItsOwnNights() {
        val lottery = wonLottery()
        val existing = lottery.winnerBooking(
            entrantId,
            Campsite(id = lakeSite, campOwnerId = "ownerA"),
            date("2027-01-05"),
            date("2027-01-07")
        )

        assertNull(
            errorFor(lakeSite, "2027-01-06", "2027-01-08", listOf(existing), existing)
        )
        assertNull(errorFor(forestSite, "2027-01-05", "2027-01-07", emptyList(), existing))
    }

    @Test
    fun finalizedOrDeclinedBooking_cannotBeChanged() {
        val booking = wonLottery().winnerBooking(
            entrantId,
            Campsite(id = lakeSite, campOwnerId = "ownerA"),
            date("2027-01-05"),
            date("2027-01-07")
        )

        assertEquals(
            LotteryBookingErrors.ALREADY_CONFIRMED,
            errorFor(lakeSite, "2027-01-08", "2027-01-09", existing = booking.copy(status = ReservationStatus.Active))
        )
        assertEquals(
            LotteryBookingErrors.OFFER_CLOSED,
            errorFor(lakeSite, "2027-01-08", "2027-01-09", existing = booking.copy(status = ReservationStatus.Rejected))
        )
    }

    // AC: A calendar lets the winner pick dates, and booked days cannot be picked.
    @Test
    fun afterTap_choosesCheckInThenCheckOutThenStartsOver() {
        val open = { _: LocalDate -> true }
        val first = DateSelection().afterTap(date("2027-01-05"), open)
        val second = first.afterTap(date("2027-01-07"), open)
        val third = second.afterTap(date("2027-01-09"), open)

        assertEquals(DateSelection(date("2027-01-05")), first)
        assertEquals(DateSelection(date("2027-01-05"), date("2027-01-07")), second)
        assertEquals(2L, second.nights)
        assertEquals(DateSelection(date("2027-01-09")), third)
        assertEquals(
            DateSelection(date("2027-01-04")),
            first.afterTap(date("2027-01-04"), open)
        )
    }

    @Test
    fun afterTap_ignoresBookedDaysAndRangesAcrossThem() {
        val booked = setOf(date("2027-01-07"), date("2027-01-08"))
        val selectable = { day: LocalDate -> day !in booked }

        assertEquals(DateSelection(), DateSelection().afterTap(date("2027-01-07"), selectable))

        val checkIn = DateSelection(date("2027-01-05"))
        // A range across January 7 and 8 is not accepted, so the tap starts a new check-in.
        assertEquals(
            DateSelection(date("2027-01-09")),
            checkIn.afterTap(date("2027-01-09"), selectable)
        )
        // Checking out on a booked day is fine because it is not a booked night.
        assertEquals(
            DateSelection(date("2027-01-05"), date("2027-01-07")),
            checkIn.afterTap(date("2027-01-07"), selectable)
        )
    }

    @Test
    fun dateSelection_coversOnlyItsNights() {
        val selection = DateSelection(date("2027-01-05"), date("2027-01-07"))

        assertTrue(selection.covers(date("2027-01-05")))
        assertTrue(selection.covers(date("2027-01-06")))
        assertFalse(selection.covers(date("2027-01-07")))
        assertTrue(DateSelection(date("2027-01-05")).covers(date("2027-01-05")))
        assertFalse(DateSelection().covers(date("2027-01-05")))
    }

    // AC: Confirm saves the chosen campsite and dates.
    @Test
    fun winnerBooking_isPendingWithChosenCampsiteOwnerAndDates() {
        val lottery = wonLottery()
        val booking = lottery.winnerBooking(
            entrantId,
            Campsite(id = forestSite, campOwnerId = "ownerB"),
            date("2027-01-08"),
            date("2027-01-10")
        )

        assertEquals(lotteryBookingReservationId("lottery1", entrantId), booking.id)
        assertEquals(ReservationStatus.Pending, booking.status)
        assertEquals(forestSite, booking.campsiteId)
        assertEquals("ownerB", booking.campOwnerId)
        assertEquals(listOf(entrantId), booking.entrantIds)
        assertEquals("lottery1", booking.lotteryId)
        assertEquals("2027-01-08", booking.startDate)
        assertEquals("2027-01-10", booking.endDate)
        assertEquals("2027-01-08 - 2027-01-10", booking.dates)
        assertEquals(
            listOf(date("2027-01-08"), date("2027-01-09")),
            booking.reservedNights()
        )
    }

    @Test
    fun bookingId_isStablePerWinnerAndLottery() {
        assertEquals(
            lotteryBookingReservationId("lottery1", entrantId),
            lotteryBookingReservationId("lottery1", entrantId)
        )
        assertFalse(
            lotteryBookingReservationId("lottery1", entrantId) ==
                lotteryBookingReservationId("lottery1", "entrant2")
        )
    }
}
