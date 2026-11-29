package com.example.coders.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.ProfileRepo
import com.example.coders.ReservationStatus
import com.example.coders.SignedInProfile
import com.example.coders.Reservation
import com.example.coders.ReservationRepo
import com.example.coders.Campsite
import com.example.coders.CampsiteRepo
import com.example.coders.Profile
import com.example.coders.Notification
import com.example.coders.confirmationError
import com.example.coders.confirmedWithRulesAcknowledgement
import com.example.coders.rulesAndPolicies
import java.time.LocalDateTime
import com.example.coders.ConversationRepo

private enum class EntrantReservationTab(
    val label: String,
    val status: ReservationStatus
) {
    Pending("Pending", ReservationStatus.Pending),
    Active("Active", ReservationStatus.Active)
}

@Composable
fun EntrantReservationsScreen(navController: NavController) {

    var isNavigating by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(EntrantReservationTab.Active) }

    var reservationToCancel by remember { mutableStateOf<Reservation?>(null) }
    var isCancelling by remember { mutableStateOf(false) }
    var cancellationError by remember { mutableStateOf<String?>(null) }

    var reservationToDecline by remember { mutableStateOf<Reservation?>(null) }
    var isUpdatingOffer by remember { mutableStateOf(false) }
    var offerUpdateError by remember { mutableStateOf<String?>(null) }
    // IDs of pending reservations whose rules and policies box is checked (US 02.11.01).
    var rulesAcceptedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val profileRepo = remember { ProfileRepo() }

    val profile by SignedInProfile().rememberSignedInProfile()
    val entrantId = profile?.id

    val campsiteRepo = remember { CampsiteRepo() }
    val reservationRepo = remember { ReservationRepo() }


    var campsites by remember {
        mutableStateOf<Map<String, Campsite>>(emptyMap())
    }

    var campOwners by remember {
        mutableStateOf<Map<String, Profile>>(emptyMap())
    }

    var reservations by remember(entrantId) {
        mutableStateOf<List<Reservation>>(emptyList())
    }

    var isLoading by remember(entrantId) {
        mutableStateOf(true)
    }


    DisposableEffect(entrantId, reservationRepo) {

        val listener = entrantId?.let { id ->
            reservationRepo.listenForEntrantReservations(
                entrantId = id,

                onUpdate = { updatedReservations ->
                    reservations = updatedReservations
                    isLoading = false
                },

                onError = {
                    isLoading = false
                }
            )
        }

        onDispose {
            listener?.remove()
        }
    }

    DisposableEffect(campsiteRepo) {
        onDispose {
            campsiteRepo.close()
        }
    }
    DisposableEffect(profileRepo) {
        onDispose {
            profileRepo.close()
        }
    }

    DisposableEffect(reservations, campsiteRepo) {
        var disposed = false

        campsites = emptyMap()

        reservations.map { it.campsiteId }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { campsiteId ->

                campsiteRepo.getCampsiteById(campsiteId) { campsite, _ ->

                    if (!disposed && campsite != null) {
                        campsites = campsites + (campsiteId to campsite)
                    }
                }
            }

        onDispose {
            disposed = true
        }
    }

    DisposableEffect(reservations, profileRepo) {
        var disposed = false

        campOwners = emptyMap()

        reservations.map { it.campOwnerId }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { ownerId ->
                profileRepo.getProfileById(ownerId) { owner, _ ->
                    if (!disposed && owner != null) {
                        campOwners = campOwners + (ownerId to owner)
                    }
                }
            }

        onDispose {
            disposed = true
        }
    }

    val visibleReservations = reservations.filter { it.status == selectedTab.status }

    /** Resolves a reservation's campsite name from the campsite document loaded by ID. */
    fun campsiteName(reservation: Reservation): String =
        campsites[reservation.campsiteId]?.name ?: "this campsite"

    /**
     * Updates the matching reservation in both the entrant profile and reservation document.
     *
     * @param reservation Reservation whose status should change.
     * @param status Target status to save.
     * @param onComplete Receives `null` when both updates succeed, or the first error.
     */
    fun updateReservationStatus(
        reservation: Reservation,
        status: ReservationStatus,
        onComplete: (Exception?) -> Unit
    ) {
        if (entrantId == null || entrantId !in reservation.entrantIds) {
            onComplete(
                IllegalStateException("You do not own this reservation.")
            )
            return
        }

        val currentEntrant = profile

        if (currentEntrant != null) {
            val updatedEntrant = currentEntrant.copy(
                reservations = currentEntrant.reservations.map {
                    if (it.id == reservation.id) {
                        it.copy(status = status)
                    } else {
                        it
                    }
                }
            )

            profileRepo.updateProfile(
                currentEntrant,
                updatedEntrant
            ) { profileError ->
                if (profileError != null) {
                    onComplete(profileError)
                    return@updateProfile
                }

                val confirmation = if (status == ReservationStatus.Cancelled) {
                    Notification(
                        title = "Cancellation Confirmed",
                        content = "Your reservation at ${campsiteName(reservation)} for ${reservation.dates} has been cancelled.",
                        date = java.time.LocalDate.now().toString(),
                        id = java.util.UUID.nameUUIDFromBytes(
                            "cancellation:${reservation.id}:${currentEntrant.id}".toByteArray()
                        ).toString(),
                        recipientId = currentEntrant.id
                    )
                } else {
                    null
                }
                reservationRepo.updateReservationStatus(
                    reservationId = reservation.id,
                    status = status,
                    notification = confirmation,
                    onComplete = onComplete
                )
            }
        } else {
            reservationRepo.updateReservationStatus(
                reservation.id,
                status,
                onComplete = onComplete
            )
        }
    }

    // The following function was added using Anthropic, Claude Code, "Implement US 02.11.01:
    // require entrants to acknowledge campsite rules and policies before confirming a
    // reservation", 2026-11-28.
    /**
     * Confirms a pending reservation with the entrant's rules and policies acknowledgement,
     * saving it to both the entrant profile and the reservation document.
     *
     * @param reservation Pending reservation being confirmed.
     * @param onComplete Receives `null` when both updates succeed, or the first error.
     */
    fun confirmReservation(
        reservation: Reservation,
        onComplete: (Exception?) -> Unit
    ) {
        val rulesAccepted = reservation.id in rulesAcceptedIds
        reservation.confirmationError(entrantId.orEmpty(), rulesAccepted)?.let { message ->
            onComplete(IllegalStateException(message))
            return
        }

        val acknowledgedAt = LocalDateTime.now()
        val saveReservation = {
            reservationRepo.confirmReservation(
                reservation = reservation,
                entrantId = entrantId.orEmpty(),
                rulesAccepted = rulesAccepted,
                acknowledgedAt = acknowledgedAt,
                campsiteName = campsiteName(reservation),
                onComplete = onComplete
            )
        }

        val currentEntrant = profile
        if (currentEntrant == null) {
            saveReservation()
            return
        }

        val updatedEntrant = currentEntrant.copy(
            reservations = currentEntrant.reservations.map {
                if (it.id == reservation.id) {
                    it.confirmedWithRulesAcknowledgement(acknowledgedAt)
                } else {
                    it
                }
            }
        )
        profileRepo.updateProfile(currentEntrant, updatedEntrant) { profileError ->
            if (profileError != null) {
                onComplete(profileError)
            } else {
                saveReservation()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {

        TextButton(
            onClick = {
                if (!isNavigating) {
                    isNavigating = true
                    navController.popBackStack()
                }
            }
        ) {
            Text("Back")
        }

        Text(
            text = "Your Reservations",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EntrantReservationTab.entries.forEach { tab ->
                Button(
                    onClick = { selectedTab = tab },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTab == tab) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (selectedTab == tab) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                ) {
                    Text(tab.label)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        when {
            profile == null || isLoading -> {
                CircularProgressIndicator()
            }

            visibleReservations.isEmpty() -> {
                Text("No reservations in this tab.")
            }

            else -> visibleReservations.forEach { summary ->

                val campsite = campsites[summary.campsiteId]
                val campOwner = campOwners[summary.campOwnerId]
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp)
                    ) {

                        Text("Campsite Name", fontWeight = FontWeight.Bold)
                        Text(campsite?.name ?: "Loading...")

                        Spacer(modifier = Modifier.height(20.dp))

                        Text("Location", fontWeight = FontWeight.Bold)
                        Text(campsite?.location ?: "Loading...")

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = {
                                navController.navigate("reservationmap/${summary.campsiteId}")
                            },
                            enabled = summary.campsiteId.isNotBlank(),
                            modifier = Modifier.align(androidx.compose.ui.Alignment.End)
                        ) {
                            Text("View on Map")
                        }

                        if (
                            summary.status == ReservationStatus.Pending &&
                            summary.lotteryId.isNotBlank()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    navController.navigate(
                                        "lotteryavailabledates/${android.net.Uri.encode(summary.lotteryId)}"
                                    )
                                },
                                modifier = Modifier.align(androidx.compose.ui.Alignment.End)
                            ) {

                                Text("Change Campsite or Dates")
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Text("Dates", fontWeight = FontWeight.Bold)
                        Text(summary.dates)

                        Spacer(modifier = Modifier.height(20.dp))

                        Text("Guests", fontWeight = FontWeight.Bold)
                        Text(summary.guestNumber.toString())

                        Spacer(modifier = Modifier.height(20.dp))

                        if (summary.status == ReservationStatus.Pending) {
                            // The following rules and policies section, checkbox, and Confirm
                            // Reservation gating were added using Anthropic, Claude Code,
                            // "Implement US 02.11.01: require entrants to acknowledge campsite
                            // rules and policies before confirming a reservation", 2026-11-28.
                            val rules = campsite?.rulesAndPolicies().orEmpty()
                            val rulesAccepted = summary.id in rulesAcceptedIds

                            Text("Campsite Rules & Policies", fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    campsite == null -> "Loading..."
                                    rules.isNotBlank() -> rules
                                    else -> "This campsite has not listed additional rules. " +
                                            "The app's Policies & Guidelines still apply."
                                }
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = rulesAccepted,
                                    enabled = !isUpdatingOffer && campsite != null,
                                    onCheckedChange = { checked ->
                                        rulesAcceptedIds = if (checked) {
                                            rulesAcceptedIds + summary.id
                                        } else {
                                            rulesAcceptedIds - summary.id
                                        }
                                    },
                                    modifier = Modifier
                                        .testTag("rulesCheckbox")
                                        .semantics {
                                            contentDescription =
                                                "Agree to rules for ${campsiteName(summary)}"
                                        }
                                )
                                Text("I have read and agree to the campsite rules and policies")
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                enabled = !isUpdatingOffer && rulesAccepted,
                                onClick = {
                                    offerUpdateError = null
                                    isUpdatingOffer = true
                                    confirmReservation(
                                        reservation = summary,
                                        onComplete = { error ->
                                            isUpdatingOffer = false
                                            if (error == null) {
                                                rulesAcceptedIds = rulesAcceptedIds - summary.id
                                                selectedTab = EntrantReservationTab.Active
                                            } else {
                                                offerUpdateError =
                                                    error.message ?: "Unable to update the lottery offer."
                                            }
                                        }
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            "Confirm reservation for ${campsiteName(summary)}"
                                    }
                            ) {
                                Text(if (isUpdatingOffer) "Confirming…" else "Confirm Reservation")
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            OutlinedButton(
                                enabled = !isUpdatingOffer,
                                onClick = {
                                    offerUpdateError = null
                                    reservationToDecline = summary
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            "Decline offer for ${campsiteName(summary)}"
                                    }
                            ) {
                                Text("Decline Offer")
                            }

                            offerUpdateError?.let { error ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(error, color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Button(
                                onClick = {
                                    cancellationError = null
                                    reservationToCancel = summary
                                },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = "Cancel reservation for ${campsiteName(summary)}"
                                }
                            ) {
                                Text("Cancel Reservation")
                            }
                        }

                        Spacer(modifier = Modifier.height(25.dp))
                        Text(
                            text = "Campsite Owner",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = campOwner?.name?: "Loading... ",
                            fontSize = 20.sp
                        )


                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = { navController.navigate("entrantpastreservations") },
            colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray, contentColor = Color.Black),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("Past Reservations", fontWeight = FontWeight.Bold)
        }
    }

// The following AlertDialog is from OpenAI, Codex, "in my [EntrantReservationsScreen.kt](code/app/src/main/java/com/example/coders/ui/screens/EntrantReservationsScreen.kt) I've already added the cancel reservation feature to each card. I need you to create the AlertDialog; confirmation updates that reservation in entrant.reservations to cancelled through ProfileRepo.updateProfile(...). Then Remove it from the active display after saving. This should go after the main Column in [EntrantReservationsScreen.kt](code/app/src/main/java/com/example/coders/ui/screens/EntrantReservationsScreen.kt)"
    reservationToCancel?.let { reservation ->
        AlertDialog(
            onDismissRequest = {
                if (!isCancelling) reservationToCancel = null
            },
            title = { Text("Cancel reservation?") },
            text = {
                Column {
                    Text(
                        "Cancel your reservation for ${campsiteName(reservation)}? " +
                                "This action cannot be undone."
                    )

                    cancellationError?.let { error ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isCancelling,
                    onClick = {
                        isCancelling = true
                        updateReservationStatus(
                            reservation = reservation,
                            status = ReservationStatus.Cancelled,
                            onComplete = { error ->
                                isCancelling = false

                                if (error == null) {
                                    reservationToCancel = null
                                } else {
                                    cancellationError =
                                        error.message ?: "Unable to cancel reservation."
                                }
                            }
                        )
                    }
                ) {
                    Text(if (isCancelling) "Cancelling…" else "Confirm cancellation")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isCancelling,
                    onClick = { reservationToCancel = null }
                ) {
                    Text("Keep reservation")
                }
            }
        )
    }

    reservationToDecline?.let { reservation ->
        AlertDialog(
            onDismissRequest = {
                if (!isUpdatingOffer) reservationToDecline = null
            },
            title = { Text("Decline lottery offer?") },
            text = {
                Column {
                    Text(
                        "Decline your reservation offer for ${campsiteName(reservation)}? " +
                                "This action cannot be undone."
                    )

                    offerUpdateError?.let { error ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isUpdatingOffer,
                    onClick = {
                        offerUpdateError = null
                        isUpdatingOffer = true
                        updateReservationStatus(
                            reservation = reservation,
                            status = ReservationStatus.Rejected,
                            onComplete = { error ->
                                isUpdatingOffer = false
                                if (error == null) {
                                    reservationToDecline = null
                                } else {
                                    offerUpdateError =
                                        error.message ?: "Unable to update the lottery offer."
                                }
                            }
                        )
                    }
                ) {
                    Text(if (isUpdatingOffer) "Declining…" else "Decline offer")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isUpdatingOffer,
                    onClick = { reservationToDecline = null }
                ) {
                    Text("Keep offer")
                }
            }
        )
    }
}

