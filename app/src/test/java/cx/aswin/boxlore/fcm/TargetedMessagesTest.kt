package cx.aswin.boxlore.fcm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TargetedMessagesTest {
    internal companion object {
        /** 16 bytes 0..15, unpadded base64url. */
        const val SALT = "AAECAwQFBgcICQoLDA0ODw"
        const val LISTED_ID = "0190c3a4-7b1e-7cc2-9f43-6a1d2b3c4d5e"
        const val OTHER_ID = "0190c3a4-7b1e-7cc2-9f43-000000000000"

        /** The sender's entry for [LISTED_ID] (`test_manual_dispatch.py` checks the same value). */
        const val LISTED_HASH = "VH9srzR1eDg"

        fun payload(mode: String = "include", shownAs: String = "both", hashes: String = "$LISTED_HASH,AAAAAAAAAAA") = mapOf(
            "type" to "targeted",
            "targeted_type" to shownAs,
            "audience_mode" to mode,
            "audience_salt" to SALT,
            "audience_hashes" to hashes,
            "message_id" to "winter-tip",
            "title" to "A tip for you",
            "body" to "Try sleep timer",
            "ends_at" to "2027-01-10T00:00:00Z",
        )
    }

    @Test
    fun theListEntryIsTheSendersSaltedHashOfTheLowercaseId() {
        assertEquals(LISTED_HASH, TargetedMessages.hash("winter-tip", SALT, LISTED_ID))
        assertEquals(LISTED_HASH, TargetedMessages.hash("winter-tip", SALT, LISTED_ID.uppercase()))
    }

    @Test
    fun includeShowsOnlyOnListedPhonesExcludeEverywhereElseAndBothWaitWhileTheIdIsUnknown() {
        val include = TargetedMessages.audience(payload("include"))!!
        val exclude = TargetedMessages.audience(payload("exclude"))!!
        assertEquals(TargetedMessages.Decision.SHOW, TargetedMessages.decide(include, LISTED_ID))
        assertEquals(TargetedMessages.Decision.SHOW, TargetedMessages.decide(include, " ${LISTED_ID.uppercase()} "))
        assertEquals(TargetedMessages.Decision.SKIP, TargetedMessages.decide(include, OTHER_ID))
        assertEquals(TargetedMessages.Decision.SKIP, TargetedMessages.decide(exclude, LISTED_ID))
        assertEquals(TargetedMessages.Decision.SHOW, TargetedMessages.decide(exclude, OTHER_ID))
        listOf(null, "", "  ").forEach { unknown ->
            assertEquals(TargetedMessages.Decision.WAIT, TargetedMessages.decide(include, unknown))
            assertEquals(TargetedMessages.Decision.WAIT, TargetedMessages.decide(exclude, unknown))
        }
    }

    @Test
    fun aListedPhoneShowsTheOrdinaryMessageOfItsTypeWithoutTheList() {
        val data = payload(shownAs = "push") + ("route" to "boxlore://settings")
        val audience = TargetedMessages.audience(data)!!
        assertEquals("push", audience.shownAs)
        assertEquals(setOf(LISTED_HASH, "AAAAAAAAAAA"), audience.hashes)
        val ordinary = TargetedMessages.ordinary(data, audience)
        assertEquals(
            mapOf(
                "type" to "push",
                "message_id" to "winter-tip",
                "title" to "A tip for you",
                "body" to "Try sleep timer",
                "ends_at" to "2027-01-10T00:00:00Z",
                "route" to "boxlore://settings",
            ),
            ordinary,
        )
    }

    @Test
    fun aListThatDoesNotReadIsIgnored() {
        assertNotNull(TargetedMessages.audience(payload(hashes = LISTED_HASH)))
        listOf(
            payload() - "message_id",
            payload() + ("message_id" to "has space"),
            payload() + ("type" to "both"),
            payload() - "targeted_type",
            payload(shownAs = "poll"),
            payload(shownAs = "targeted"),
            payload(mode = "everyone"),
            payload() - "audience_mode",
            payload() - "audience_salt",
            payload() + ("audience_salt" to "AAECAwQFBgcICQoLDA0ODw=="),
            payload() + ("audience_salt" to "AAECAwQFBgcICQoLDA0O"),
            payload() + ("audience_salt" to "AAECAwQFBgcICQoLDA0OD+"),
            payload() - "audience_hashes",
            payload(hashes = ""),
            payload(hashes = "$LISTED_HASH,"),
            payload(hashes = "$LISTED_HASH, AAAAAAAAAAA"),
            payload(hashes = "VH9srzR1eD"),
            payload(hashes = "VH9srzR1eDg="),
            payload(hashes = "VH9srzR1eD/"),
        ).forEach { broken -> assertNull(TargetedMessages.audience(broken), broken.toString()) }
    }
}
