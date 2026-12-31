package org.kagaz.scanner

/**
 * When to show the quiet "Rate on Play" card on the home screen (the org's rule, copied from Photo Resizer).
 * Never a pop-up and never in the middle of a scan: it asks only after the app has been opened a few times and has
 * really helped (scans saved). "Not now" waits a few more opens; after two "Not now"s, or once they tap Rate,
 * it never asks again. Plain Kotlin, so the rule is tested on the JVM ([RateAskTest]).
 */
data class RateAsk(
    val sessions: Int = 0,      // times the app was opened
    val done: Int = 0,          // scans saved
    val rated: Boolean = false, // tapped "Rate on Play" (on the card or in Settings)
    val notNow: Int = 0,        // times they said "Not now"
    val nextAt: Int = 0,        // don't ask again before this many opens
) {
    val shouldAsk: Boolean
        get() = !rated && notNow < MAX_NOT_NOW && sessions >= MIN_SESSIONS && done >= MIN_DONE && sessions >= nextAt

    fun opened() = copy(sessions = sessions + 1)
    fun didSomething() = copy(done = done + 1)
    fun rate() = copy(rated = true)
    fun later() = copy(notNow = notNow + 1, nextAt = sessions + WAIT_SESSIONS)

    companion object {
        const val MIN_SESSIONS = 3
        const val MIN_DONE = 2
        const val WAIT_SESSIONS = 5
        const val MAX_NOT_NOW = 2
    }
}
