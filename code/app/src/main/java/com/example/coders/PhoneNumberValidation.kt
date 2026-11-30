/**
 * Validates phone numbers entered during sign-up and profile editing.
 *
 * Outstanding issues: Only 10-digit North American numbers are accepted.
 */

package com.example.coders

/** Validates the North American phone formats accepted by the sign-up phone prompt. */
object PhoneNumberValidation {
    const val INVALID_MESSAGE =
        "Enter a valid 10-digit phone number, optionally with a leading +1 country code."

    /** Used to enable or disable saving a phone number in the signed-in profile editor. */
    fun isValid(phone: String): Boolean = errorFor(phone) == null

    /** Returns an error message when [phone] is blank or is not a 10-digit number. */
    fun errorFor(phone: String): String? {
        if (phone.isBlank()) return "Phone is empty"

        val trimmed = phone.trim()
        if (!trimmed.matches(Regex("^\\+?[0-9() .-]+$"))) return INVALID_MESSAGE

        val digits = trimmed.filter(Char::isDigit)
        val nationalNumber = if (digits.length == 11 && digits.startsWith('1')) {
            digits.drop(1)
        } else {
            digits
        }
        return if (nationalNumber.length == 10) null else INVALID_MESSAGE
    }
}
