package cx.aswin.boxlore.core.network

/** The kind of device a request comes from, as [ClientIdentity] names it on the wire. Never rename a [wire] value. */
enum class ClientForm(val wire: String) {
    Phone("phone"),
    Tablet("tablet"),
    Tv("tv"),
    Watch("watch"),
    ;

    companion object {
        /** The form a [wire] value names, or null for anything else. */
        fun fromWire(wire: String?): ClientForm? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * What a request through [NetworkModule]'s clients, session exchanges included, says about the app
 * that sent it, in the [HEADER] header: the device [form] (left out when not known yet), the release
 * [build] number shared by the phone, TV and watch apps, and the feature level [caps] the server may
 * check before sending something new.
 *
 * Caps levels are counted separately for each app: phone and tablet share one count, the TV and the
 * watch each have their own. A missing form means the phone app; the TV and watch always send one.
 *
 * Wire grammar: `;`-separated `key=value` pairs, keys `[a-z]{1,8}`, values `[a-z0-9]{1,12}`, for
 * example `form=phone;build=35;caps=1`. Receivers ignore unknown keys and treat a missing key as
 * unknown; a request without the header comes from a build older than caps 1. The value is
 * client-asserted and the same for everyone on a build and device type, so it is never used for trust.
 */
data class ClientIdentity(val form: ClientForm?, val build: Int, val caps: Int) {
    init {
        require(build > 0) { "build must be positive" }
        require(caps >= 1) { "caps starts at 1" }
    }

    /** The header value, for example `form=tablet;build=35;caps=1`. */
    fun headerValue(): String = listOfNotNull(form?.let { "form=${it.wire}" }, "build=$build", "caps=$caps").joinToString(";")

    companion object {
        /** The request header carrying [headerValue]. Never rename. */
        const val HEADER = "X-App-Client"
    }
}
