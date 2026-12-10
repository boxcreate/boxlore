package cx.aswin.boxlore.navigation

import android.os.Bundle
import cx.aswin.boxlore.feature.settings.feedback.FeedbackTopic

/** Feedback's route: every argument is optional, so plain `feedback` and older links still match. */
internal const val FEEDBACK_ROUTE = "feedback?thread={thread}&category={category}&prompt={prompt}&source={source}"
internal val FEEDBACK_ROUTE_ARGUMENTS = listOf("thread", "category", "prompt", "source")

/** The topic Feedback's route [arguments] ask for; null when they name none. */
internal fun feedbackTopicFrom(arguments: Bundle?): FeedbackTopic? = FeedbackTopic.from(
    category = arguments?.getString("category"),
    prompt = arguments?.getString("prompt"),
    source = arguments?.getString("source"),
)
