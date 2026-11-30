package com.example.coders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tests the shared parser used by campsite map screens. */
class GeolocationTest {
    @Test
    fun validCoordinates_areParsedInLatitudeLongitudeOrder() {
        assertEquals(53.5 to -113.5, parseMapCoordinates("53.5,-113.5"))
        assertEquals(-33.86 to 151.21, parseMapCoordinates("-33.86,151.21"))
        assertEquals(0.0 to 0.0, parseMapCoordinates("0,0"))
    }

    @Test
    fun surroundingWhitespace_isAccepted() {
        assertEquals(53.5 to -113.5, parseMapCoordinates(" 53.5 , -113.5 "))
    }

    @Test
    fun boundaryCoordinates_areAccepted() {
        assertEquals(90.0 to 180.0, parseMapCoordinates("90,180"))
        assertEquals(-90.0 to -180.0, parseMapCoordinates("-90,-180"))
    }

    @Test
    fun outOfRangeCoordinates_areRejected() {
        listOf("90.01,0", "-90.01,0", "0,180.01", "0,-180.01").forEach {
            assertNull(it, parseMapCoordinates(it))
        }
    }

    @Test
    fun missingOrMalformedCoordinates_areRejected() {
        listOf("", " ", "53.5", "53.5,", ",-113.5", "53.5,-113.5,0", "Edmonton", "abc,0", "0,abc").forEach {
            assertNull(it, parseMapCoordinates(it))
        }
    }

    @Test
    fun nonFiniteCoordinates_areRejected() {
        listOf("NaN,0", "0,NaN", "Infinity,0", "0,-Infinity", "-Infinity,0", "0,Infinity").forEach {
            assertNull(it, parseMapCoordinates(it))
        }
    }
}
