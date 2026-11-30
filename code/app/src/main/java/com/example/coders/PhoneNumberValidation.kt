package com.example.coders

/** Validates the North American phone formats accepted by the sign-up phone prompt. */
object PhoneNumberValidation {
    const val INVALID_MESSAGE =
        "Enter a valid 10-digit phone number, optionally with a leading +1 country code."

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
