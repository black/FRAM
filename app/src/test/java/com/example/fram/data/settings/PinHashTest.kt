package com.example.fram.data.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hidden-items PIN is stored only as a salted hash. */
class PinHashTest {

    @Test
    fun `correct PIN matches, wrong PIN does not`() {
        val salt = PinHash.newSalt()
        val stored = PinHash.hash("2468", salt)
        assertTrue(PinHash.matches("2468", salt, stored))
        assertFalse(PinHash.matches("2469", salt, stored))
    }

    @Test
    fun `same PIN with different salts gives different hashes`() {
        assertNotEquals(PinHash.hash("1234", PinHash.newSalt()), PinHash.hash("1234", PinHash.newSalt()))
    }

    @Test
    fun `only 4 to 8 digits are valid`() {
        assertTrue(PinHash.isValid("1234"))
        assertTrue(PinHash.isValid("12345678"))
        assertFalse(PinHash.isValid("123"))
        assertFalse(PinHash.isValid("123456789"))
        assertFalse(PinHash.isValid("12a4"))
    }
}
