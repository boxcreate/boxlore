package cx.aswin.boxlore.feature.history.story

/**
 * Makes a story from everything a month tells: up to three shows, each as what it was to the listener,
 * then what the month says about them. Nothing is told twice, and any month with listening has something.
 */
internal object StoryPicks {
    /** The most cards about shows, and about the listener. */
    private const val SHOWS = 3
    private const val FACTS = 3

    /** A month without many shows to tell about says more about the listener. */
    private const val FACTS_ALONE = 4

    /** Weaker than this, a fact is what everyone's month is like. */
    private const val WEAKEST = 0.2f

    /** The most cards one show may be on. */
    private const val SAME_SHOW = 2

    fun of(data: StoryMonthData): List<StoryInsight> = pick(StoryShowRoles.all(data), StoryFacts.all(data)).ifEmpty { listOf(StoryFacts.mostPlayed(data)) }

    /** The strongest of [roles] and [facts], in card order. An episode to finish or a show to go back to comes last, right before the share card. */
    fun pick(roles: List<StoryInsight>, facts: List<StoryInsight>): List<StoryInsight> {
        val shows = roles.sortedByDescending { it.strength }.fold(emptyList<StoryInsight>()) { picked, role ->
            // Each show once, and no two shows for the same reason.
            if (picked.size < SHOWS && picked.none { it.card == role.card || it.mainShow() == role.mainShow() }) picked + role else picked
        }
        return shows + pickFacts(facts, shows).sortedBy { it is StoryInsight.WentQuiet || it is StoryInsight.Nearly }
    }

    private fun pickFacts(facts: List<StoryInsight>, shows: List<StoryInsight>): List<StoryInsight> {
        val most = if (shows.size < 2) FACTS_ALONE else FACTS
        return facts.filter { it.strength >= WEAKEST }.sortedByDescending { it.strength }.fold(emptyList()) { picked, fact ->
            if (picked.size < most && isNew(fact, shows, shows + picked)) picked + fact else picked
        }
    }

    /** Whether [fact] adds something to what is already [told], [shows] being its cards about shows. */
    private fun isNew(fact: StoryInsight, shows: List<StoryInsight>, told: List<StoryInsight>): Boolean {
        val show = fact.mainShow()
        return when {
            told.any { card -> topics(card).any { it in topics(fact) } } -> false
            fact is StoryInsight.OneShow && shows.any { it.mainShow() == show } -> false
            else -> show == null || told.count { it.mainShow() == show } < SAME_SHOW
        }
    }

    /** The show a card is mainly about; a card about all of the listening has none. */
    private fun StoryInsight.mainShow(): String? = when (this) {
        is StoryInsight.Compared, is StoryInsight.Changed, is StoryInsight.Week, is StoryInsight.Length, is StoryInsight.DayParts, is StoryInsight.Tried -> null
        else -> shows.firstOrNull()?.podcastId
    }

    /** What a card is about. A fact never repeats a topic; cards about shows differ in show and role only. */
    private enum class Topic { TIME, GENRE, SHOWS, NEW_SHOWS, FINISHING, DAY_HOURS, WHEN, DAY, RELEASE, LENGTH, LEFT }

    @Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
    private fun topics(insight: StoryInsight): Set<Topic> = when (insight) {
        is StoryInsight.ShowIs -> when (insight.role) {
            ShowRole.ARCHIVE, ShowRole.DAY_ONE -> setOf(Topic.RELEASE)
            ShowRole.CLOCK -> setOf(Topic.DAY_HOURS)
            ShowRole.TO_THE_END, ShowRole.DIP_IN -> setOf(Topic.FINISHING)
            ShowRole.FOUND -> setOf(Topic.NEW_SHOWS)
            ShowRole.HABIT, ShowRole.CAME_BACK -> emptySet()
        }
        is StoryInsight.Changed -> if (insight.main.isGenre) setOf(Topic.TIME, Topic.GENRE) else setOf(Topic.TIME)
        is StoryInsight.Compared -> when (insight.kind) {
            ComparedKind.USUAL -> setOf(Topic.TIME)
            ComparedKind.GENRE -> setOf(Topic.GENRE)
            ComparedKind.SHOW_COUNT -> setOf(Topic.SHOWS)
            ComparedKind.FINISH_RATE -> setOf(Topic.FINISHING)
            ComparedKind.EPISODE_LENGTH -> setOf(Topic.LENGTH)
            ComparedKind.FRESH -> setOf(Topic.RELEASE)
        }
        is StoryInsight.OneShow -> setOf(Topic.SHOWS)
        is StoryInsight.Tried -> setOf(Topic.NEW_SHOWS)
        is StoryInsight.Holds -> setOf(Topic.FINISHING)
        is StoryInsight.Length -> setOf(Topic.FINISHING, Topic.LENGTH)
        is StoryInsight.DayParts, is StoryInsight.DayClock -> setOf(Topic.DAY_HOURS, Topic.WHEN)
        is StoryInsight.Week -> setOf(Topic.WHEN)
        is StoryInsight.Binge, is StoryInsight.BigDay -> setOf(Topic.DAY)
        is StoryInsight.WentQuiet, is StoryInsight.Nearly -> setOf(Topic.LEFT)
        is StoryInsight.Milestone -> emptySet()
    }
}
