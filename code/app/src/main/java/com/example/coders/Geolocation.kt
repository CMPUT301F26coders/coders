/**
 * Parses campsite map locations stored as "latitude,longitude" strings into coordinates.
 *
 * Outstanding issues: None known.
 */

package com.example.coders

/**
 * Parses a campsite map location stored as "latitude,longitude".
 *
 * @param mapLocation The stored coordinate string.
 * @return The latitude and longitude, or null if invalid.
 */
fun parseMapCoordinates(mapLocation: String): Pair<Double, Double>? {
    val parts = mapLocation.split(",")
    if (parts.size != 2) return null

    val latitude = parts[0].trim().toDoubleOrNull() ?: return null
    val longitude = parts[1].trim().toDoubleOrNull() ?: return null

    if (latitude !in -90.0..90.0 ||
        longitude !in -180.0..180.0) {
        return null
    }

    return latitude to longitude
}