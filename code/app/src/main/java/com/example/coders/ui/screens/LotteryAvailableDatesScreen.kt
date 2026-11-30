/**
 * Defines the screen a lottery winner uses to see the open dates of the campsites they won and
 * to choose one campsite and the dates they want.
 *
 * Opened from a selected lottery on the Waitlists screen or from a pending lottery booking in
 * My Bookings. Each day is shown as available, booked, unavailable, or the entrant's own
 * reservation, and updates live as reservations change. Confirming saves a pending reservation
 * that the entrant finishes from My Bookings.
 *
 * Outstanding issues: Two winners confirming the same nights at the same moment are not fully
 * prevented, because the campsite's reservations are read just before the saving transaction.
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.AuthManager
import com.example.coders.Campsite
import com.example.coders.CampsiteDateStatus
import com.example.coders.CampsiteRepo
import com.example.coders.DateSelection
import com.example.coders.LOTTERY_TIME_ZONE_LABEL
import com.example.coders.Lottery
import com.example.coders.LotteryBookingErrors
import com.example.coders.LotteryClock
import com.example.coders.LotteryRepo
import com.example.coders.ProfileRepo
import com.example.coders.Reservation
import com.example.coders.ReservationRepo
import com.example.coders.ReservationStatus
import com.example.coders.afterTap
import com.example.coders.availabilityRange
import com.example.coders.availableDates
import com.example.coders.availableDatesError
import com.example.coders.bookingSelectionError
import com.example.coders.campsiteDateStatus
import com.example.coders.isNightSelectable
import com.example.coders.lotteryBookingReservationId
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// The following screen was added using Anthropic, Claude Code, "Implement US 01.04.01: show
// lottery winners the available dates for the campsite they won", 2026-11-28
/**
 * Displays the lottery's campsites and a calendar of their dates to the lottery's winner, and
 * lets them choose one campsite and a check-in and checkout date before confirming.
 *
 * Entrants who did not win see an explanation instead of the calendar. Reservation details of
 * other entrants are never shown, only whether a date is booked.
 *
 * @param navController Used to go back and to open My Bookings after confirming.
 * @param lotteryId The lottery the entrant won.
 */
@Composable
fun LotteryAvailableDatesScreen(navController: NavController, lotteryId: String) {
    val context = LocalContext.current
    val authManager = remember { AuthManager(context.applicationContext) }
    val lotteryRepo = remember { LotteryRepo() }
    val campsiteRepo = remember { CampsiteRepo() }
    val reservationRepo = remember { ReservationRepo() }
    val profileRepo = remember { ProfileRepo() }

    var entrantId by remember { mutableStateOf<String?>(null) }
    var lottery by remember { mutableStateOf<Lottery?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var campsites by remember { mutableStateOf<Map<String, Campsite>>(emptyMap()) }
    var reservationsByCampsite by remember {
        mutableStateOf<Map<String, List<Reservation>>>(emptyMap())
    }
    var selectedCampsiteId by remember { mutableStateOf<String?>(null) }
    var shownMonth by remember { mutableStateOf(YearMonth.now()) }
    var tappedDate by remember { mutableStateOf<LocalDate?>(null) }

    // The winner's choice, their saved booking from this lottery, and the save in progress.
    var selection by remember { mutableStateOf(DateSelection()) }
    var existingBooking by remember { mutableStateOf<Reservation?>(null) }
    var existingApplied by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var clockNow by remember { mutableStateOf<LocalDateTime?>(LotteryClock.now()) }

    LaunchedEffect(Unit) {
        entrantId = authManager.getCurrentUserId().orEmpty()
    }

    // Refreshes the synchronized time so the booking period opens and closes on screen.
    LaunchedEffect(Unit) {
        while (true) {
            clockNow = LotteryClock.now()
            delay(5_000)
        }
    }

    DisposableEffect(lotteryId) {
        var disposed = false
        lotteryRepo.getLotteryById(lotteryId) { loaded, error ->
            if (disposed) return@getLotteryById
            when {
                error != null -> loadError = error.message ?: "Unable to load this lottery."
                loaded == null -> loadError = "Lottery not found."
                else -> {
                    lottery = loaded
                    if (selectedCampsiteId == null) {
                        selectedCampsiteId = loaded.campsiteIds.firstOrNull()
                    }
                    loaded.availabilityRange()?.let { shownMonth = YearMonth.from(it.start) }
                }
            }
        }
        onDispose { disposed = true }
    }

    // loads winners existing booking from this lottery if they already chose one
    DisposableEffect(lotteryId, entrantId) {
        var disposed = false
        val id = entrantId
        if (!id.isNullOrBlank()) {
            reservationRepo.getReservationById(lotteryBookingReservationId(lotteryId, id)) { booking, _ ->
                if (!disposed) existingBooking = booking
            }
        }
        onDispose { disposed = true }
    }

    // pending booking so the winner can change it.
    LaunchedEffect(existingBooking) {
        val booking = existingBooking ?: return@LaunchedEffect
        if (!existingApplied && booking.status == ReservationStatus.Pending) {
            existingApplied = true
            selectedCampsiteId = booking.campsiteId
            val checkIn = runCatching { LocalDate.parse(booking.startDate) }.getOrNull()
            val checkOut = runCatching { LocalDate.parse(booking.endDate) }.getOrNull()
            selection = DateSelection(checkIn, checkOut)
            checkIn?.let { shownMonth = YearMonth.from(it) }
        }
    }

    DisposableEffect(campsiteRepo, profileRepo) {
        onDispose {
            campsiteRepo.close()
            profileRepo.close()
        }
    }

    val campsiteIds = lottery?.campsiteIds.orEmpty()
    LaunchedEffect(campsiteIds) {
        campsiteIds.filterNot { it in campsites }.forEach { campsiteId ->
            campsiteRepo.getCampsiteById(campsiteId) { campsite, _ ->
                if (campsite != null) {
                    campsites = campsites + (campsiteId to campsite)
                }
            }
        }
    }

    // listens to every lottery campsites reservations so each card shows its open dates.
    DisposableEffect(campsiteIds) {
        val listeners = campsiteIds.map { campsiteId ->
            reservationRepo.listenForCampsiteReservations(
                campsiteId = campsiteId,
                onUpdate = { updated ->
                    reservationsByCampsite = reservationsByCampsite + (campsiteId to updated)
                },
                onError = { error ->
                    loadError = error.message ?: "Unable to load reservations."
                }
            )
        }
        onDispose { listeners.forEach { it.remove() } }
    }

    val id = entrantId.orEmpty()
    val currentLottery = lottery
    val campsiteId = selectedCampsiteId
    val reservations = campsiteId?.let { reservationsByCampsite[it] }.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        TextButton(onClick = { navController.popBackStack() }) {
            Text("Back")
        }

        Text(
            text = "Available Dates",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text("Choose your campsite and dates.")

        Spacer(modifier = Modifier.height(20.dp))

        val accessError = currentLottery?.availableDatesError(id)
        when {
            loadError != null -> {
                Text(loadError.orEmpty(), color = MaterialTheme.colorScheme.error)
            }

            entrantId == null || currentLottery == null -> {
                CircularProgressIndicator()
            }

            accessError != null -> {
                Text(accessError, color = MaterialTheme.colorScheme.error)
            }

            campsiteId == null -> {
                Text("This lottery has no campsites.", color = MaterialTheme.colorScheme.error)
            }

            else -> {
                val bookingError = currentLottery.bookingSelectionError(
                    entrantId = id,
                    campsiteId = campsiteId,
                    checkIn = selection.checkIn,
                    checkOut = selection.checkOut,
                    reservations = reservations,
                    existing = existingBooking,
                    now = clockNow
                )
                val bookingClosedForGood = bookingError == LotteryBookingErrors.ALREADY_CONFIRMED ||
                    bookingError == LotteryBookingErrors.OFFER_CLOSED

                Text(
                    text = bookingPeriodText(currentLottery),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("bookingPeriod")
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text("Choose a campsite", fontSize = 20.sp, fontWeight = FontWeight.Bold)

                Spacer(modifier = Modifier.height(8.dp))

                currentLottery.campsiteIds.forEach { optionId ->
                    CampsiteOptionCard(
                        campsite = campsites[optionId],
                        availableCount = currentLottery.availableDates(
                            optionId,
                            reservationsByCampsite[optionId].orEmpty(),
                            id
                        ).size,
                        selected = optionId == campsiteId,
                        enabled = !isSaving && !bookingClosedForGood,
                        testTag = "campsiteOption_$optionId",
                        onSelect = {
                            if (optionId != campsiteId) {
                                selectedCampsiteId = optionId
                                selection = DateSelection()
                                tappedDate = null
                                saveError = null
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = campsites[campsiteId]?.name ?: "Loading...",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                val range = currentLottery.availabilityRange()
                val openDates = currentLottery.availableDates(campsiteId, reservations, id)
                val dayNoun = if (openDates.size == 1) "date" else "dates"
                Text(
                    text = "Available: ${openDates.size} $dayNoun between " +
                        "${range?.start} and ${range?.endInclusive}",
                    modifier = Modifier.testTag("availableDatesSummary")
                )

                Spacer(modifier = Modifier.height(16.dp))

                val isSelectable = { date: LocalDate ->
                    currentLottery.isNightSelectable(date, campsiteId, reservations, id)
                }

                AvailabilityCalendar(
                    month = shownMonth,
                    onPreviousMonth = { shownMonth = shownMonth.minusMonths(1) },
                    onNextMonth = { shownMonth = shownMonth.plusMonths(1) },
                    statusFor = { date ->
                        currentLottery.campsiteDateStatus(date, campsiteId, reservations, id)
                    },
                    isSelected = { date -> selection.covers(date) },
                    onDateClick = { date ->
                        tappedDate = date
                        saveError = null
                        if (!isSaving && !bookingClosedForGood) {
                            selection = selection.afterTap(date, isSelectable)
                        }
                    }
                )

                Text("Green = Available")
                Text("Red = Booked")
                Text("Grey = Unavailable")
                Text("Blue = Your reservation")
                Text("Dark green = Your selection")

                tappedDate?.let { date ->
                    val status = currentLottery.campsiteDateStatus(date, campsiteId, reservations, id)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Selected Date: $date", fontWeight = FontWeight.Bold)
                    Text("Status: ${status.label}", color = statusTextColor(status))
                    if (!isSelectable(date) && !selection.covers(date)) {
                        Text(
                            "That date is ${status.label.lowercase()}. Choose another date.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                SelectionSummary(
                    campsiteName = campsites[campsiteId]?.name,
                    selection = selection
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (bookingClosedForGood) {
                    Text(bookingError.orEmpty(), color = MaterialTheme.colorScheme.error)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isSaving && selection.checkIn != null,
                            onClick = {
                                selection = DateSelection()
                                tappedDate = null
                                saveError = null
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Clear Dates")
                        }

                        Button(
                            enabled = !isSaving && bookingError == null,
                            onClick = {
                                val campsite = campsites[campsiteId]
                                val checkIn = selection.checkIn
                                val checkOut = selection.checkOut
                                if (campsite == null || checkIn == null || checkOut == null) {
                                    return@Button
                                }
                                isSaving = true
                                saveError = null
                                profileRepo.bookLotteryCampsite(
                                    lotteryId = currentLottery.id,
                                    entrantId = id,
                                    campsite = campsite,
                                    checkIn = checkIn,
                                    checkOut = checkOut
                                ) { error ->
                                    isSaving = false
                                    if (error == null) {
                                        navController.navigate("mystuff") {
                                            popUpTo("mystuff") { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    } else {
                                        saveError = error.message
                                            ?: "Unable to save your choice. Please try again."
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("confirmBooking")
                        ) {
                            Text(
                                when {
                                    isSaving -> "Saving…"
                                    existingBooking?.status == ReservationStatus.Pending ->
                                        "Update Selection"
                                    else -> "Confirm"
                                }
                            )
                        }
                    }

                    val hint = saveError ?: bookingError
                    if (hint != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = hint,
                            color = if (saveError != null ||
                                hint == LotteryBookingErrors.BOOKING_NOT_OPEN ||
                                hint == LotteryBookingErrors.DATES_UNAVAILABLE
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("bookingHint")
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "After confirming, review the campsite rules and finish your " +
                            "reservation in My Bookings.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

/**
 * Displays one lottery campsite the winner can choose.
 *
 * @param campsite The campsite, or `null` while it loads.
 * @param availableCount How many dates of the campsite are still available.
 * @param selected Whether this campsite is the current choice.
 * @param enabled Whether the choice can change right now.
 * @param testTag Test tag for the card.
 * @param onSelect Chooses this campsite.
 */
@Composable
private fun CampsiteOptionCard(
    campsite: Campsite?,
    availableCount: Int,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onSelect: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(enabled = enabled, onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
            Column {
                Text(campsite?.name ?: "Loading...", fontWeight = FontWeight.Bold)
                campsite?.location?.takeIf(String::isNotBlank)?.let { Text(it) }
                val dayNoun = if (availableCount == 1) "date" else "dates"
                Text(
                    "$availableCount available $dayNoun",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

/** Shows the chosen campsite, check-in, checkout, and number of nights. */
@Composable
private fun SelectionSummary(campsiteName: String?, selection: DateSelection) {
    Text("Your selection", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text("Campsite: ${campsiteName ?: "Loading..."}")
    Text(
        "Check-in: ${selection.checkIn ?: "Tap an available date"}",
        modifier = Modifier.testTag("selectionCheckIn")
    )
    Text(
        "Checkout: ${selection.checkOut ?: "Tap a later date"}",
        modifier = Modifier.testTag("selectionCheckOut")
    )
    if (selection.nights > 0) {
        val nightNoun = if (selection.nights == 1L) "night" else "nights"
        Text("${selection.nights} $nightNoun")
    }
}

/** Describes when winners can confirm, in the lottery's time zone. */
private fun bookingPeriodText(lottery: Lottery): String =
    if (lottery.bookingStartDate.isBlank() || lottery.bookingEndDate.isBlank()) {
        "Booking period: not set by the owner yet"
    } else {
        "Booking period: ${lottery.bookingStartDate} ${lottery.bookingStartTime}".trim() +
            " – " +
            "${lottery.bookingEndDate} ${lottery.bookingEndTime}".trim() +
            " ($LOTTERY_TIME_ZONE_LABEL)"
    }

/**
 * Displays one month with each day coloured and described by its [CampsiteDateStatus].
 *
 * @param month The month being shown.
 * @param onPreviousMonth Moves the calendar back one month.
 * @param onNextMonth Moves the calendar forward one month.
 * @param statusFor Returns how a day should be shown.
 * @param isSelected Returns whether a day is part of the winner's selection.
 * @param onDateClick Called when a day is tapped.
 */
@Composable
private fun AvailabilityCalendar(
    month: YearMonth,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    statusFor: (LocalDate) -> CampsiteDateStatus,
    isSelected: (LocalDate) -> Boolean,
    onDateClick: (LocalDate) -> Unit
) {
    val monthName = "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}"
    // matching the owners booked dates calendar.
    val emptyDays = month.atDay(1).dayOfWeek.value % 7

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(onClick = onPreviousMonth) { Text("<") }
        Text(text = monthName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Button(onClick = onNextMonth) { Text(">") }
    }

    Spacer(modifier = Modifier.height(16.dp))

    LazyVerticalGrid(
        columns = GridCells.Fixed(7),
        modifier = Modifier.height(330.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("S", "M", "T", "W", "T", "F", "S").forEach { day ->
            item { Text(day) }
        }

        items(emptyDays) {
            Spacer(modifier = Modifier.size(40.dp))
        }

        items(month.lengthOfMonth()) { index ->
            val date = month.atDay(index + 1)
            val status = statusFor(date)
            val selected = isSelected(date)
            val isoDate = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val description = if (selected) {
                "$isoDate ${status.label}, selected"
            } else {
                "$isoDate ${status.label}"
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (selected) SELECTED_DAY_COLOR else dayBackgroundColor(status),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { onDateClick(date) }
                    .testTag("day_$isoDate")
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = (index + 1).toString(),
                    color = if (selected) Color.White else Color.Black
                )
            }
        }
    }
}

/** Background colour of a day in the winner's selection. */
private val SELECTED_DAY_COLOR = Color(0xFF1B5E20)

/** Background colour of a calendar day for [status]. */
private fun dayBackgroundColor(status: CampsiteDateStatus): Color = when (status) {
    CampsiteDateStatus.Available -> Color(0xFFC8E6C9)
    CampsiteDateStatus.Booked -> Color(0xFFFFCDD2)
    CampsiteDateStatus.Unavailable -> Color(0xFFE0E0E0)
    CampsiteDateStatus.Yours -> Color(0xFFBBDEFB)
}

/** Text colour used when describing a selected day's [status]. */
private fun statusTextColor(status: CampsiteDateStatus): Color = when (status) {
    CampsiteDateStatus.Available -> Color(0xFF2E7D32)
    CampsiteDateStatus.Booked -> Color.Red
    CampsiteDateStatus.Unavailable -> Color.DarkGray
    CampsiteDateStatus.Yours -> Color(0xFF1565C0)
}
