package cx.aswin.boxlore.core.network

/**
 * Marks a route whose response must decode exactly as sent: a null in a field with a default
 * fails the response instead of taking the default ([StreamingJsonConverterFactory]).
 *
 * Every cloud sync route carries it. Sync rows have defaults such as `isSubscribed = true`, and
 * last-push-wins merging must never read a damaged row as a real value.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
internal annotation class StrictJson
