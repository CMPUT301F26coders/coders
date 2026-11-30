/**
 * Lists an entrant's past reservations with options to rate, review, and view on a map.
 *
 * Outstanding issues: None known.
 */

package com.example.coders.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.coders.Campsite
import com.example.coders.CampsiteRepo
import com.example.coders.Profile
import com.example.coders.Reservation
import com.example.coders.ReservationStatus
import com.example.coders.SignedInProfile
import com.example.coders.ReservationRating
import com.example.coders.ReservationRatingRepo
import com.example.coders.ReservationRepo
import android.util.Log


/**
 * Displays the past reservations of an entrant.
 *
 * Retrieves reservations and campsite information from Firebase
 * and displays reservations with a Past status.
 *
 * Allows entrants to rate campsites, write reviews, export
 * reservation information as a CSV file, and view campsites on a map.
 *
 * Removes reservation listeners and closes the campsite repository
 * when they are no longer needed.
 *
 * @param navController Used to navigate between screens.
 * @param testEntrant Optional entrant profile used to provide mock data for testing.
 */
@Composable
fun EntrantPastReservationsScreen(
    navController: NavController,
    testEntrant: Profile? = null
) {
    val profile by SignedInProfile().rememberSignedInProfile()
    val entrantId = testEntrant?.id ?: profile?.id

    val reservationRepo = remember { ReservationRepo() }

    var reservations by remember(entrantId) {
        mutableStateOf<List<Reservation>>(emptyList())
    }

    var isLoading by remember(entrantId) {
        mutableStateOf(true)
    }

    DisposableEffect(entrantId, reservationRepo) {
        Log.d("PastReservations", "Profile ID: $entrantId")
        Log.d("PastReservations", "Profile type: ${profile?.type}")

        val listener = entrantId?.let { id ->
            reservationRepo.listenForEntrantReservations(
                entrantId = id,

                onUpdate = { updatedReservations ->
                    reservations = updatedReservations
                    isLoading = false

                    Log.d(
                        "PastReservations",
                        "Total reservations: ${updatedReservations.size}"
                    )

                    updatedReservations.forEach {
                        Log.d(
                            "PastReservations",
                            "ID: ${it.id}, Status: ${it.status}"
                        )
                    }
                },

                onError = { error ->
                    isLoading = false
                    Log.e("PastReservations", "Query failed", error)
                }
            )
        }

        onDispose {
            listener?.remove()
        }
    }

    val pastReservations = (testEntrant?.reservations ?: reservations)
        .filter { it.status == ReservationStatus.Past }

    val campsiteRepo = remember { CampsiteRepo() }
    var campsites by remember { mutableStateOf<Map<String, Campsite>>(emptyMap()) }

    val ratingRepo = remember { ReservationRatingRepo() }


    DisposableEffect(pastReservations, campsiteRepo) {
        var disposed = false
        campsites = emptyMap()

        pastReservations.map { it.campsiteId }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { campsiteId ->
                campsiteRepo.getCampsiteById(campsiteId) { campsite, _ ->
                    if (!disposed && campsite != null) {
                        campsites = campsites + (campsiteId to campsite)
                    }
                }
            }

        onDispose { disposed = true }
    }

    DisposableEffect(campsiteRepo) {
        onDispose { campsiteRepo.close() }
    }

    var backClicked by remember {mutableStateOf(false)}
    val context = LocalContext.current
    var reservationToExport by remember { mutableStateOf<Reservation?>(null) }
    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val reservation = reservationToExport
        reservationToExport = null

        if (uri != null && reservation != null) {
            ratingRepo.getRatingByReservation(reservation.id) { rating, error ->
                if (error == null) {
                    runCatching {
                        context.contentResolver
                            .openOutputStream(uri)
                            ?.bufferedWriter()
                            ?.use {
                                it.write(
                                    reservation.asCsv(
                                        campsites[reservation.campsiteId],
                                        rating
                                    )
                                )
                            } ?: error("Unable to open the selected file.")
                    }.onSuccess {
                        Toast.makeText(
                            context,
                            "Reservation CSV exported",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure {
                        Toast.makeText(
                            context,
                            "Unable to export reservation CSV",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        context,
                        "Unable to retrieve rating",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    Scaffold(
        bottomBar = { AppBottomBar(navController = navController) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            IconButton(onClick = {
                if (!backClicked) {
                    backClicked = true
                    navController.popBackStack()
                }
            }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "My Bookings:",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Past Reservations:",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))


            if (pastReservations.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(top = 40.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text("No past reservations found.", color = Color.Gray)
                }
            } else {
                pastReservations.forEach { reservation ->
                    PastReservationCard(
                        reservation = reservation,
                        campsite = campsites[reservation.campsiteId],
                        onRate = {
                            navController.navigate("rate_campsite/${Uri.encode(reservation.id)}")
                        },
                        onReview = {
                            navController.navigate("review_campsite/${Uri.encode(reservation.id)}")
                        },
                        onExportCsv = {
                            reservationToExport = reservation
                            csvExportLauncher.launch("reservation-${reservation.id}.csv")
                        },
                        onViewOnMap = {
                            if (reservation.campsiteId.isNotBlank()) {
                                navController.navigate(
                                    "reservationmap/${Uri.encode(reservation.campsiteId)}"
                                )
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { navController.popBackStack() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray, contentColor = Color.Black),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Current Reservations", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Displays a summary card for an individual past reservation.
 *
 * Shows the campsite name, location, and number of guests.
 * Provides buttons to rate, review, export the reservation
 * as a CSV file, and view the campsite on a map.
 *
 * @param reservation The past reservation to display.
 * @param campsite The campsite associated with the reservation, or null if unavailable.
 * @param onRate Called when the rating button is pressed.
 * @param onReview Called when the review button is pressed.
 * @param onExportCsv Called when the CSV export button is pressed.
 * @param onViewOnMap Called when the View on Map button is pressed.
 */
@Composable
fun PastReservationCard(
    reservation: Reservation,
    campsite: Campsite?,
    onRate: () -> Unit,
    onReview: () -> Unit,
    onExportCsv: () -> Unit,
    onViewOnMap: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Gray),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Landscape, contentDescription = "Image", tint = Color.White)
            }

            Spacer(modifier = Modifier.width(12.dp))


            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = campsite?.name ?: "Loading campsite…",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = campsite?.location ?: "",
                    fontSize = 12.sp,
                    color = Color.DarkGray
                )
                Text(text = "${reservation.guestNumber} guests", fontSize = 12.sp, color = Color.DarkGray)
            }

            Column(horizontalAlignment = Alignment.End) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {

                    Button(
                        onClick = onRate,
                        modifier = Modifier.height(28.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)
                    ) {
                        Text("Rate", fontSize = 10.sp, color = Color.White)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = onReview,
                        modifier = Modifier.height(28.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)
                    ) {
                        Text("Review", fontSize = 10.sp, color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onExportCsv,
                    modifier = Modifier.height(28.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = "CSV", modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("CSV", fontSize = 10.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onViewOnMap,
                    enabled = reservation.campsiteId.isNotBlank(),
                    modifier = Modifier.height(28.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("View on Map", fontSize = 10.sp)
                }
            }
        }
    }
}


//Functions for CSVs created by Google, Gemini "How do i convert a Reservation object into a CSV format" 2026-11-05

/**
 * Converts a reservation and its associated information into CSV format.
 *
 * Includes the reservation ID, campsite ID, campsite name,
 * location, reservation dates, number of guests, status, and rating.
 *
 * Missing campsite information or ratings are stored as empty values.
 *
 * @receiver The reservation being converted into CSV format.
 * @param campsite The campsite associated with the reservation.
 * @param rating The rating associated with the reservation.
 * @return A formatted CSV string containing a header and reservation record.
 */
fun Reservation.asCsv(
    campsite: Campsite?,
    rating: ReservationRating?
): String = buildString {
    appendLine("reservation_id,campsite_id,campsite_name,location,dates,guests,status,rating")
    appendCsvValue(id)
    append(',')
    appendCsvValue(campsiteId)
    append(',')
    appendCsvValue(campsite?.name.orEmpty())
    append(',')
    appendCsvValue(campsite?.location.orEmpty())
    append(',')
    appendCsvValue(dates)
    append(',')
    append(guestNumber)
    append(',')
    appendCsvValue(status.name)
    append(',')
    appendCsvValue(rating?.score?.toString().orEmpty())
    appendLine()
}

//Functions for CSVs created by Google, Gemini "How do i convert a Reservation object into a CSV format" 2026-11-05
/**
 * Appends a string value in CSV format.
 *
 * Wraps the value in double quotes and escapes existing
 * double quotes to maintain valid CSV formatting.
 *
 * @receiver The StringBuilder used to construct the CSV.
 * @param value The string value to append.
 */
private fun StringBuilder.appendCsvValue(value: String) {
    append('"')
    append(value.replace("\"", "\"\""))
    append('"')
}
