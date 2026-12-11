package cx.aswin.boxlore.feature.onboarding

import cx.aswin.boxlore.core.network.model.GuidedOnboardingTurn
import cx.aswin.boxlore.core.network.model.OnboardingNextTurnResponse

/** A malformed guided answer must never accidentally start feed construction. */
internal object GuidedOnboardingLogic {
    /** Opt-in that makes the API send `guided.finish` without enabling the show deck. */
    const val FINISH_HINT_FEATURE = "finish_hint"

    /** The API's cap on listener answers; the last one goes straight to building. */
    const val MAX_ANSWERS = 7

    /**
     * The turn to show for [turn], or an exception when it can't be shown safely (a failed turn).
     * A newer API only adds to version 1: a newer `version` is read as version 1, and an `intent`
     * this build doesn't know keeps its kind. A `kind` this build doesn't know becomes a plain
     * question, never a finish, when it carries a usable question and [QUESTION_CHOICES] valid
     * choices, the only shape the answer layout is built for. Each fallback goes to [onFallback] once.
     */
    fun accept(turn: GuidedOnboardingTurn, onFallback: (String) -> Unit = {}): GuidedOnboardingTurn {
        require(turn.version >= 1)
        val response = turn.response
        require(response == null || (response.isNotBlank() && response.codePointCount(0, response.length) <= 120))
        require(turn.choices.all { it.isNotBlank() && it.codePointCount(0, it.length) <= 80 })
        require(turn.choices.map { it.trim().lowercase() }.distinct().size == turn.choices.size)
        if (turn.version > 1) onFallback("version ${turn.version} read as version 1")
        val intents = KNOWN_INTENTS[turn.kind]
        if (intents == null) {
            requireQuestion(turn)
            require(turn.choices.size == QUESTION_CHOICES)
            onFallback("kind ${turn.kind} shown as a plain question")
            return turn.copy(kind = QUESTION, actions = emptyList())
        }
        when (turn.kind) {
            QUESTION -> {
                requireQuestion(turn)
                require(turn.choices.size == QUESTION_CHOICES && turn.actions.isEmpty())
            }
            READY -> require(turn.question == null && turn.choices.isEmpty() && turn.actions.isEmpty())
            RECOVERY -> {
                requireQuestion(turn)
                require(turn.choices.isEmpty() && turn.actions.isNotEmpty())
                require(turn.actions.map { it.id }.distinct().size == turn.actions.size)
                require(turn.actions.all { it.id in setOf("build_feed", "continue_preferences") })
            }
        }
        if (turn.intent !in intents) onFallback("intent ${turn.intent} kept as ${turn.kind}")
        return turn
    }

    fun isReady(response: OnboardingNextTurnResponse): Boolean =
        response.guided?.let { accept(it).kind == READY } ?: response.options.isEmpty()

    fun suggestedAnswers(state: OnboardingUiState): List<String> = state.aiGuidedTurn?.choices ?: state.aiOptions

    fun submittedAnswer(state: OnboardingUiState): String =
        (
            state.aiSelectedOptions.toList() +
                if (state.aiCustomInputText.isNotBlank()) listOf(state.aiCustomInputText) else emptyList()
            ).joinToString(". ")

    fun answeredTurns(state: OnboardingUiState): Int = state.aiHistory.count { it.role == "user" }

    fun showBuildNudge(state: OnboardingUiState): Boolean = answeredTurns(state) >= 4

    /** Questions Echo can still ask, counting the one on screen; Echo often stops sooner. */
    fun questionsLeftAtMost(state: OnboardingUiState): Int = (MAX_ANSWERS - answeredTurns(state)).coerceAtLeast(1)

    fun hasAnswer(state: OnboardingUiState, manual: Boolean): Boolean =
        if (manual) state.aiCustomInputText.isNotBlank() else state.aiSelectedOptions.isNotEmpty()

    fun shouldBuildBeforeSending(state: OnboardingUiState): Boolean =
        state.aiCurrentTurn >= MAX_ANSWERS || (state.aiGuidedTurn?.let { it.kind == "ready" } ?: state.aiOptions.isEmpty())

    private fun requireQuestion(turn: GuidedOnboardingTurn) {
        val question = requireNotNull(turn.question)
        require(question.isNotBlank() && question.codePointCount(0, question.length) <= 180)
    }

    private const val QUESTION = "question"
    private const val READY = "ready"
    private const val RECOVERY = "recovery"

    /** A question turn's choices, also required of an unknown kind shown as a plain question. */
    private const val QUESTION_CHOICES = 4

    /** The intents this build was written for, by kind; any other kind is unknown. */
    private val KNOWN_INTENTS = mapOf(
        QUESTION to setOf("preferences", "named_show", "guardrail_refusal", "fallback"),
        READY to setOf("enough_context", "explicit_finish", "max_turns"),
        RECOVERY to setOf("repeated_answer", "frustration"),
    )
}
