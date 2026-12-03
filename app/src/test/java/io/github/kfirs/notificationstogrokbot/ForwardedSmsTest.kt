package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.notify.ForwardedSms
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ForwardedSmsTest {
    @Before
    fun reset() = ForwardedSms.clear()

    @Test
    fun matchesOnlyForwardedBodies() {
        ForwardedSms.add("Your code is  123456, do not share it with anyone", "+972501234567")
        assertTrue(ForwardedSms.covers("Your code is 123456, do not share it with anyone", "+972501234567"))
        assertTrue(ForwardedSms.covers("Your code is 123456, do not share…", "+972501234567"))
        assertFalse(ForwardedSms.covers("code", "+972501234567"))
        assertFalse(ForwardedSms.covers("Some other message", "+972501234567"))
        assertFalse(ForwardedSms.covers("   ", "+972501234567"))
    }

    @Test
    fun senderMustMatch() {
        ForwardedSms.add("Your code is 123456, do not share it with anyone", "+972501234567")
        val text = "Your code is 123456, do not share it with anyone"
        assertFalse(ForwardedSms.covers(text, "+972509999999"))
        assertFalse(ForwardedSms.covers(text, null))
        assertFalse(ForwardedSms.covers(text, ""))
        assertTrue(ForwardedSms.covers(text, "050-123-4567"))
        assertTrue(ForwardedSms.covers(text, "+972 50 123 4567"))
    }

    @Test
    fun sameTextFromAnotherSenderIsNotCovered() {
        ForwardedSms.add("Running late, see you soon", "+972501234567")
        assertFalse(ForwardedSms.covers("Running late, see you soon", "+972508888888"))
    }

    @Test
    fun alphanumericSenderAndContactNameMatch() {
        ForwardedSms.add("Your parcel 8841 arrives tomorrow between 9 and 12", "PostIL", listOf("Post Office"))
        assertTrue(ForwardedSms.covers("Your parcel 8841 arrives tomorrow between 9 and 12", "postil"))
        assertTrue(ForwardedSms.covers("Your parcel 8841 arrives tomorrow between 9 and 12", "Post Office"))
        assertFalse(ForwardedSms.covers("Your parcel 8841 arrives tomorrow between 9 and 12", "Someone"))
    }

    @Test
    fun shortTruncatedPrefixIsNotEnough() {
        ForwardedSms.add("Your code is 123456, do not share it with anyone", "BANK")
        assertFalse(ForwardedSms.covers("Your code is…", "BANK"))
        assertFalse(ForwardedSms.covers("Your code is 12…", "BANK"))
    }

    @Test
    fun templateSharedByTwoSmsDoesNotCoverTheUnforwardedOne() {
        // Only the first one was forwarded.
        ForwardedSms.add("Your verification code is 111111. Do not share it with anyone.", "BANK")
        // The notification for the second one was cut off before its own code.
        assertFalse(ForwardedSms.covers("Your verification code is…", "BANK"))
        assertFalse(ForwardedSms.covers("Your verification code is 2…", "BANK"))
        // Cut off after the code: that text differs from what was forwarded.
        assertFalse(ForwardedSms.covers("Your verification code is 222222. Do not…", "BANK"))
        assertFalse(ForwardedSms.covers("Your verification code is 222222. Do not share it with anyone.", "BANK"))
        // Cut off inside the shared tail only: the hidden rest holds no digit, so it is the same message.
        assertTrue(ForwardedSms.covers("Your verification code is 111111. Do not…", "BANK"))
    }

    @Test
    fun truncationBeforeTheUniquePartIsNotCovered() {
        ForwardedSms.add("Your verification code is 111111. Do not share it with anyone.", "BANK")
        // The visible part is long enough, but the hidden rest contains the digits that tell messages apart.
        assertFalse(ForwardedSms.covers("Your verification code is…", "BANK"))
        assertFalse(ForwardedSms.covers("Your verification code is", "BANK"))
    }

    @Test
    fun ambiguousTruncatedPrefixIsNotCovered() {
        ForwardedSms.add("Meeting moved to the big room, bring the slides", "+972501234567")
        ForwardedSms.add("Meeting moved to the big room, bring your laptop", "+972501234567")
        assertFalse(ForwardedSms.covers("Meeting moved to the big room, bring…", "+972501234567"))
        assertTrue(ForwardedSms.covers("Meeting moved to the big room, bring your lap…", "+972501234567"))
    }

    @Test
    fun truncatedPrefixFromAnotherSenderIsNotCovered() {
        ForwardedSms.add("Meeting moved to the big room, bring the slides", "+972501234567")
        assertFalse(ForwardedSms.covers("Meeting moved to the big room, bring…", "+972507777777"))
    }
}
