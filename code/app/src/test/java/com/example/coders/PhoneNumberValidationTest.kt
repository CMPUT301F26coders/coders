package com.example.coders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberValidationTest {

    @Test
    fun acceptsTenDigitAndFormattedNorthAmericanNumbers() {
        assertNull(PhoneNumberValidation.errorFor("7805550100"))
        assertNull(PhoneNumberValidation.errorFor("(780) 555-0100"))
        assertNull(PhoneNumberValidation.errorFor("+1 780-555-0100"))
        assertNull(PhoneNumberValidation.errorFor("1 (780) 555.0100"))
    }

    @Test
    fun profileEditAllowsSavingOnlyValidPhoneNumbers() {
        assertTrue(PhoneNumberValidation.isValid("(780) 555-0100"))
        assertFalse(PhoneNumberValidation.isValid("780-555"))
        assertFalse(PhoneNumberValidation.isValid(""))
    }

    @Test
    fun rejectsBlankShortLongAndNonNumericPhoneNumbers() {
        assertEquals("Phone is empty", PhoneNumberValidation.errorFor("  "))
        assertEquals(
            PhoneNumberValidation.INVALID_MESSAGE,
            PhoneNumberValidation.errorFor("78055501")
        )
        assertEquals(
            PhoneNumberValidation.INVALID_MESSAGE,
            PhoneNumberValidation.errorFor("27805550100")
        )
        assertEquals(
            PhoneNumberValidation.INVALID_MESSAGE,
            PhoneNumberValidation.errorFor("780-ABC-0100")
        )
    }
}
