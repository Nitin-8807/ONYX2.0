package com.example.core.accessibility

/**
 * Optional, user-entered, NON-SENSITIVE profile stored locally for live voice form filling.
 * Explicitly excludes Aadhaar numbers, PAN, OTPs, passwords, bank accounts, and card details.
 */
data class OnyxFormProfile(
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val city: String = "",
    val state: String = "",
    val pincode: String = "",
    val address: String = "",
) {
    fun hasAnyField(): Boolean =
        listOf(fullName, email, phone, city, state, pincode, address).any { it.isNotBlank() }

    fun filledCount(): Int =
        listOf(fullName, email, phone, city, state, pincode, address).count { it.isNotBlank() }
}
