package com.example.fram.data.settings

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * PIN hashing for the hidden-items lock. The PIN itself is never stored:
 * only a random salt and SHA-256(salt + PIN). Pure Kotlin (unit-tested).
 */
object PinHash {

    /** Allowed PIN length (digits). */
    val LENGTH = 4..8

    fun isValid(pin: String): Boolean = pin.length in LENGTH && pin.all(Char::isDigit)

    fun newSalt(): String = ByteArray(16).also(SecureRandom()::nextBytes).toHex()

    fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).toHex()

    /** Constant-time comparison of [pin] against a stored hash. */
    fun matches(pin: String, salt: String, storedHash: String): Boolean =
        MessageDigest.isEqual(hash(pin, salt).toByteArray(), storedHash.toByteArray())

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
