package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.spec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** What one read of the flag means; what each meaning does to stored state is in [CampaignRepositoryTest]. */
class CampaignFlagReadTest {
    private fun interpret(flag: Any?, payload: Any?) = CampaignFlagRead.interpret(flag, payload, CampaignFixtures.VERSION_CODE)

    @Test
    fun nullIsUnknownWhateverThePayloadSays() {
        assertEquals(CampaignFlagRead.Unknown, interpret(null, spec()))
        assertEquals(CampaignFlagRead.Unknown, interpret(null, null))
    }

    @Test
    fun falseIsOff() {
        assertEquals(CampaignFlagRead.Off, interpret(false, spec()))
    }

    @Test
    fun anEnabledFlagOrAVariantReadsThePayload() {
        assertInstanceOf(CampaignFlagRead.Valid::class.java, interpret(true, spec()))
        assertInstanceOf(CampaignFlagRead.Valid::class.java, interpret("preview", spec()))
    }

    @Test
    fun aMissingOrUnreadablePayloadIsInvalidWithAStableDigest() {
        val missing = interpret(true, null) as CampaignFlagRead.Invalid
        val garbled = interpret(true, "{not json") as CampaignFlagRead.Invalid

        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, missing.reason)
        assertEquals(missing, interpret("other_variant", null))
        assertNotEquals(missing.digest, garbled.digest)
        assertEquals(garbled, interpret(true, "{not json"))
    }

    @Test
    fun aRevBumpWithTheSameContentIsANewDigest() {
        val first = interpret(true, spec(rev = 1)) as CampaignFlagRead.Valid
        val bumped = interpret(true, spec(rev = 2)) as CampaignFlagRead.Valid

        assertEquals(first.spec.copy(rev = 2), bumped.spec)
        assertNotEquals(first.digest, bumped.digest)
    }
}
