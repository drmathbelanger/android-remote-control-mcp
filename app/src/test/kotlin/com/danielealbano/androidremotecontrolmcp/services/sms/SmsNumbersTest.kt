package com.danielealbano.androidremotecontrolmcp.services.sms

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("SmsNumbers")
class SmsNumbersTest {
    @Test
    fun `matches loosely on the last digits`() {
        assertTrue(SmsNumbers.matches("+1 613 555 0100", "613-555-0100"))
        assertTrue(SmsNumbers.matches("+16135550100", "555-0100"))
        assertFalse(SmsNumbers.matches("+16135550100", "+16135550199"))
        assertFalse(SmsNumbers.matches("+1 613 555 0100", "+1 819 555 0100"))
        assertTrue(SmsNumbers.matches("22000", "22 000"))
        assertFalse(SmsNumbers.matches("22000", "2200"))
        assertTrue(SmsNumbers.matches("GOOGLE", " google "))
        assertFalse(SmsNumbers.matches("GOOGLE", "22000"))
    }

    @Test
    fun `recipients are normalized or refused`() {
        assertEquals("+15555550100", SmsNumbers.recipientOf(" +1 (555) 555-0100 "))
        assertEquals("5550100", SmsNumbers.recipientOf("555.0100"))
        assertEquals("222", SmsNumbers.recipientOf("222"))
        assertNull(SmsNumbers.recipientOf("12"))
        assertNull(SmsNumbers.recipientOf("*123#"))
        assertNull(SmsNumbers.recipientOf("GOOGLE"))
        assertNull(SmsNumbers.recipientOf("+1 555 555 0100 ext 5"))
        assertNull(SmsNumbers.recipientOf("1234567890123456"))
        assertNull(SmsNumbers.recipientOf("5550100; rm -rf"))
    }
}
