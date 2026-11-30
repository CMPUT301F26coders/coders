package com.example.coders.ui.screens

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.io.IOException

object AddressGeocoder {

    suspend fun findCoordinates(
        context: Context,
        address: String
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {

        if (address.isBlank()) {
            return@withContext null
        }

        val geocoder = Geocoder(context, Locale.getDefault())

        @Suppress("DEPRECATION")
        val results = try {
            geocoder.getFromLocationName(address.trim(), 1)
        } catch (e: IOException) {
            return@withContext null
        }

        val result = results?.firstOrNull()

        if (result == null) {
            null
        } else {
            result.latitude to result.longitude
        }
    }
}