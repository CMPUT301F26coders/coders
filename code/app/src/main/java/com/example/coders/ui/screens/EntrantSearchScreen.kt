/*
 * Purpose/Role:
 * The primary discovery screen for Entrants
 * Integrates the CampsiteFilterDialog and
 * local text search to filter the list of campsites
 *
 * Outstanding Issues:
 * - no critical outstanding issues
 */

package com.example.coders.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.coders.Campsite
import com.example.coders.CampsiteListingImageRepo
import com.example.coders.CampsiteRepo
import com.example.coders.Image as ImageRecord
import com.example.coders.dataUrlToImageBitmap
import com.example.coders.filterCampsites
import com.example.coders.SignedInProfile
import com.example.coders.Reservation
import com.example.coders.ReservationRepo

/**
 * Displays searchable and filterable list of all available campsites for entrants
 *
 * The screen combines a direct text search (matching against campsite names and locations)
 * with a detailed filter dialog (location, dates, guests). Result dataset is
 * displayed in a lis. Allows the user to tap a campsite for more details.
 *
 * @param navController Navigation controller used to route to the campsite details screen
 */
@Composable
fun EntrantSearchScreen(navController: NavController) {


    val signedInProfile by SignedInProfile().rememberSignedInProfile()

    val campsiteRepo = remember { CampsiteRepo() }
    val campsites = campsiteRepo.getAllCampsites()
    val reservationRepo = remember { ReservationRepo() }
    var reservations by remember { mutableStateOf<List<Reservation>>(emptyList()) }
    var reservationsLoaded by remember { mutableStateOf(false) }
    var reservationsError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(reservationRepo) {
        val registration = reservationRepo.listenForAllReservations(
            onUpdate = { currentReservations ->
                reservations = currentReservations
                reservationsLoaded = true
                reservationsError = null
            },
            onError = { error ->
                reservationsError = error.message ?: "Unable to check reservation availability."
                reservationsLoaded = true
            }
        )
        onDispose { registration.remove() }
    }

    var searchText by remember { mutableStateOf("") }

    var showFilterDialog by remember { mutableStateOf(false) }
    var selectedLocation by remember { mutableStateOf("") }
    var selectedStartDate by remember { mutableStateOf("") }
    var selectedEndDate by remember { mutableStateOf("") }
    var selectedGuests by remember { mutableIntStateOf(0) }

    // Apply location, date, and guest filters,
    // then search by campsite name or location.
    val hasAvailabilityDates = selectedStartDate.isNotBlank() || selectedEndDate.isNotBlank()
    val availabilityMessage = when {
        hasAvailabilityDates && reservationsError != null -> reservationsError
        hasAvailabilityDates && !reservationsLoaded -> "Checking reservation availability..."
        else -> null
    }
    val filteredCampsites = if (availabilityMessage == null) filterCampsites(
        campsites = campsites,
        location = selectedLocation,
        guests = selectedGuests,
        startDate = selectedStartDate,
        endDate = selectedEndDate,
        reservations = reservations
    ).filter { campsite ->
        signedInProfile?.id != campsite.campOwnerId &&
            (searchText.isBlank() || campsite.name.contains(
                    searchText.trim(),
                    ignoreCase = true
                ) || campsite.location.contains(
                    searchText.trim(),
                    ignoreCase = true
                ))
    } else emptyList()

    Scaffold(
        bottomBar = {
            AppBottomBar(navController)
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
        ) {

            Text(
                text = "Search Campsites",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                label = {
                    Text("Search Campsites...")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entrantSearchInput"),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {

                Text(
                    text = "Available Campsites",
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedButton(
                    onClick = {
                        showFilterDialog = true
                    }
                ) {
                    Text("Filter")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (availabilityMessage != null) {
                Text(
                    text = availabilityMessage,
                    color = if (reservationsError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            } else if (filteredCampsites.isEmpty()) {

                Text(
                    text = "No campsites available.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

            } else {

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                    items(
                        items = filteredCampsites
                    ) { campsite ->

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                navController.navigate(
                                    "campsiteDetails/${android.net.Uri.encode(campsite.id)}"
                                )
                            }
                        ) {
                            // The following row was modified using Anthropic, Claude Code, "Show
                            // campsite images on the entrant search screen, left of the campsite
                            // details with the QR code on the right", 2026-11-29.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CampsiteSearchImage(
                                    campsite = campsite,
                                    size = 72.dp
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("campsiteSearchDetails_${campsite.id}")
                                ) {
                                    Text(
                                        text = campsite.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(text = "Location: ${campsite.location}")
                                    Text(text = "Maximum Occupancy: ${campsite.capacity} guests")
                                    Text(text = "Rating: ${campsite.rating ?: "Not rated"}")
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                CampsiteQrCodeImage(
                                    campsite = campsite,
                                    size = 72.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }



    if (showFilterDialog) {
        CampsiteFilterDialog(
            initialLocation = selectedLocation,
            initialStartDate = selectedStartDate,
            initialEndDate = selectedEndDate,
            initialGuests = selectedGuests,
            onDismiss = {
                showFilterDialog = false
            },
            onApply = { location, startDate, endDate, guests ->
                selectedLocation = location
                selectedStartDate = startDate
                selectedEndDate = endDate
                selectedGuests = guests
                showFilterDialog = false
            },
            onClear = {
                selectedLocation = ""
                selectedStartDate = ""
                selectedEndDate = ""
                selectedGuests = 0
                showFilterDialog = false
            }
        )
    }

}

// The following composable was added using Anthropic, Claude Code, "Show campsite images on the
// entrant search screen, left of the campsite details with the QR code on the right", 2026-11-29.
/**
 * Shows a campsite's primary listing image as a read-only thumbnail on a search result card.
 *
 * Observes the same deterministic `images/campsite_<id>` document written by campsite
 * registration and the owner listing upload, so new or replaced photos appear live. Falls back
 * to a landscape placeholder when no image is stored or the data URL cannot be decoded.
 *
 * @param campsite The campsite whose listing image should be displayed.
 * @param size The width and height of the square thumbnail.
 */
@Composable
private fun CampsiteSearchImage(campsite: Campsite, size: Dp) {
    val imageRepo = remember { CampsiteListingImageRepo() }
    var image by remember(campsite.id) { mutableStateOf<ImageRecord?>(null) }

    DisposableEffect(campsite.id) {
        val listener = imageRepo.listenForCampsiteImage(
            campsiteId = campsite.id,
            onUpdate = { image = it },
            onError = { image = null }
        )
        onDispose { listener.remove() }
    }

    val bitmap = remember(image?.url) { image?.url?.let(::dataUrlToImageBitmap) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .testTag("campsiteSearchImage_${campsite.id}"),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap == null) {
            Icon(
                imageVector = Icons.Default.Landscape,
                contentDescription = "No image for ${campsite.name}",
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Image(
                bitmap = bitmap,
                contentDescription = "Campsite image for ${campsite.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}
