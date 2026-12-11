package cx.aswin.boxlore.core.catalog.campaign

/**
 * What this listener did with one campaign, kept by campaign id so a new rev never resets it: the
 * sessions the hero was the main card in, whether the page was opened (from any entry), where the
 * hero is now ([hero]), whether the pill's × was tapped and whether reaching `maxSessions` was
 * reported ([capReported]; once per campaign, whatever later revs set). Stored with the campaign
 * state, never backed up, and pruned with the campaign's records once it is off screen.
 */
data class CampaignListener(
    val sessions: Int = 0,
    val opened: Boolean = false,
    val hero: CampaignHeroOutcome = CampaignHeroOutcome.FIRST,
    val pillHidden: Boolean = false,
    val capReported: Boolean = false,
)

/** A Home element with a ×. [wire] is the analytics name. */
enum class CampaignSurface(val wire: String) {
    HERO("hero"),
    PILL("pill"),
}

/**
 * What Home shows of the active campaign: where its hero is ([hero]; [CampaignHeroOutcome.HIDE] when
 * it has none), where the hero's × sends it ([heroOnClose]; [hero] itself when the × would change
 * nothing), whether its pill shows and whether the spec lists the pill in its entries ([pillListed]),
 * so it is there from the start whatever the hero's rules do. It changes at presentation boundaries,
 * and at once after a × or its Undo.
 */
data class CampaignPresence(
    val key: CampaignSpecKey,
    val hero: CampaignHeroOutcome,
    val pill: Boolean,
    val heroOnClose: CampaignHeroOutcome = hero,
    val pillListed: Boolean = false,
) {
    /** The hero is one of the hero's cards (first or at the end). */
    val heroShown: Boolean get() = hero.inHero
}

/** A × that changed something: the campaign it closed ([key]) and where the element went ([outcome]). */
data class CampaignClosed(val key: CampaignSpecKey, val outcome: CampaignHeroOutcome)

/** The pure rules behind [CampaignListener]; nothing here reads files or the clock. */
internal object CampaignListenerRules {
    /**
     * [listener] at a presentation boundary: an open moves the hero as `afterOpen` says, and reaching
     * `maxSessions` as `afterCap` says. A hero never moves back ([later]).
     */
    fun atBoundary(spec: CampaignSpec, listener: CampaignListener): CampaignListener {
        val rules = spec.hero?.rules ?: return listener
        var hero = listener.hero
        if (listener.opened) hero = later(hero, rules.afterOpen)
        if (listener.sessions >= rules.maxSessions) hero = later(hero, rules.afterCap)
        return listener.copy(hero = hero)
    }

    fun presence(key: CampaignSpecKey, spec: CampaignSpec, listener: CampaignListener): CampaignPresence =
        CampaignPresence(
            key,
            heroOf(spec, listener),
            pillShows(spec, listener),
            if (spec.hero != null) closedHero(spec, listener) else CampaignHeroOutcome.HIDE,
            pillListed = spec.pill != null && CampaignEntry.PILL in spec.entries,
        )

    private fun heroOf(spec: CampaignSpec, listener: CampaignListener): CampaignHeroOutcome =
        if (spec.hero != null) listener.hero else CampaignHeroOutcome.HIDE

    /** The pill shows from the start when listed, or once the hero turned into it, until its ×. */
    private fun pillShows(spec: CampaignSpec, listener: CampaignListener): Boolean {
        val wanted = CampaignEntry.PILL in spec.entries || heroOf(spec, listener) == CampaignHeroOutcome.PILL
        return spec.pill != null && wanted && !listener.pillHidden
    }

    /**
     * Where the hero's × sends it from where [listener] has it; the same place when the × would change
     * nothing. `onClose` "pill" hides it instead once the pill can't show (its × was tapped), so the ×
     * never promises a pill that isn't there.
     */
    fun closedHero(spec: CampaignSpec, listener: CampaignListener): CampaignHeroOutcome {
        val next = spec.hero?.rules?.onClose?.let { later(listener.hero, it) } ?: return listener.hero
        val noPill = next == CampaignHeroOutcome.PILL && next != listener.hero && !pillShows(spec, listener.copy(hero = next))
        return if (noPill) CampaignHeroOutcome.HIDE else next
    }

    /** [listener] after [surface]'s ×, or null when that element is not showing or the × changes nothing. */
    fun close(spec: CampaignSpec, listener: CampaignListener, surface: CampaignSurface): CampaignListener? =
        when (surface) {
            CampaignSurface.HERO -> {
                val next = closedHero(spec, listener)
                if (!heroOf(spec, listener).inHero || next == listener.hero) null else listener.copy(hero = next)
            }
            CampaignSurface.PILL -> if (pillShows(spec, listener)) listener.copy(pillHidden = true) else null
        }

    /**
     * One more counted session; [Seen.capped] is true for the first count at or past `maxSessions`,
     * once per campaign: a later rev with a higher limit never reports the cap again.
     */
    fun seen(spec: CampaignSpec, listener: CampaignListener): Seen {
        val limit = spec.hero?.rules?.maxSessions
        val counted = listener.copy(sessions = listener.sessions + 1)
        val capped = !listener.capReported && limit != null && counted.sessions >= limit
        return Seen(if (capped) counted.copy(capReported = true) else counted, capped)
    }

    data class Seen(val listener: CampaignListener, val capped: Boolean)

    private fun later(a: CampaignHeroOutcome, b: CampaignHeroOutcome): CampaignHeroOutcome = if (b.ordinal > a.ordinal) b else a
}
