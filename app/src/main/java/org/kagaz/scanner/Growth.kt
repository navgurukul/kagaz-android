package org.kagaz.scanner

import android.content.Context
import android.content.Intent

/**
 * Honest, opt-out growth hooks:
 *  - a one-line "Scanned with Kagaz" credit + Play link added to share captions (never inside the PDF)
 *  - "Share Kagaz with family" invite
 *  - a quiet "Rate on Play" card on the home screen, never a pop-up (when: [RateAsk])
 *  - WhatsApp drops the caption of a shared PDF or Word file, so after such a share the document screen offers
 *    to send the link as its own message (see [onShareTarget])
 */
object Growth {
    /** Kept bare, with no tracking tags, so it stays short in a chat. */
    const val PLAY = "https://play.google.com/store/apps/details?id=org.navgurukul.kagaz"
    private fun credit(ctx: Context) = ctx.getString(R.string.credit, PLAY)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun creditOn(ctx: Context) = prefs(ctx).getBoolean("share_credit", true)

    fun setCredit(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("share_credit", on).apply()

    /** Caption line for shares, or null if the user turned it off. */
    fun caption(ctx: Context): String? =
        if (creditOn(ctx)) credit(ctx) else null

    // ---- WhatsApp follow-up ----
    private val WHATSAPP = setOf("com.whatsapp", "com.whatsapp.w4b")
    private const val FOLLOW_UP_MS = 30 * 60 * 1000L

    fun isWhatsApp(pkg: String?) = pkg in WHATSAPP

    /** Still worth offering at [now] for a file shared at [sharedAt]? Old or future times are ignored. */
    fun followUpDue(sharedAt: Long, now: Long) = sharedAt > 0 && now - sharedAt in 0..FOLLOW_UP_MS

    /** The app picked in the share sheet for a PDF or Word file. Saved, as Android may close Kagaz meanwhile. */
    fun onShareTarget(ctx: Context, pkg: String?) {
        if (isWhatsApp(pkg)) prefs(ctx).edit().putString("follow_up_app", pkg).putLong("follow_up_at", System.currentTimeMillis()).apply()
    }

    /** The WhatsApp app to offer the link for, once per share, or null. */
    fun takeFollowUp(ctx: Context): String? {
        val p = prefs(ctx)
        val pkg = p.getString("follow_up_app", null) ?: return null
        val due = followUpDue(p.getLong("follow_up_at", 0), System.currentTimeMillis())
        p.edit().remove("follow_up_app").remove("follow_up_at").apply()
        return if (due && creditOn(ctx)) pkg else null
    }

    fun sendFollowUp(ctx: Context, pkg: String) {
        Analytics.event("follow_up_share")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, credit(ctx))
        try { ctx.startActivity(Intent(send).setPackage(pkg)) } catch (e: android.content.ActivityNotFoundException) {
            ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.share_app)))
        }
    }

    fun invite(ctx: Context) {
        Analytics.event("invite_share")
        val text = ctx.getString(R.string.invite, PLAY)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), ctx.getString(R.string.share_app)))
    }

    /** Opens the Play listing (the Play Store app if present, else the web page) and stops the Rate card for good. */
    fun openPlayListing(ctx: Context) {
        Analytics.event("rate_click")
        saveRate(ctx, rateAsk(ctx).rate())
        val market = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=org.navgurukul.kagaz"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(market) } catch (e: android.content.ActivityNotFoundException) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(PLAY)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    // ---- Rate card ----

    /** Where the Rate card stands. Scans saved count as finished tasks. Someone who already saw Play's own rating
     *  sheet (versions before 1.7.3 showed it after the 3rd scan) starts with one "Not now", so at most one card. */
    fun rateAsk(ctx: Context): RateAsk {
        val p = prefs(ctx)
        return RateAsk(
            sessions = p.getInt("opens", 0),
            done = p.getInt("scans_saved", 0),
            rated = p.getBoolean("rated", false),
            notNow = p.getInt("rate_not_now", if (p.getBoolean("review_asked", false)) 1 else 0),
            nextAt = p.getInt("rate_next_at", 0),
        )
    }

    private fun saveRate(ctx: Context, r: RateAsk) {
        prefs(ctx).edit().putInt("opens", r.sessions).putInt("scans_saved", r.done).putBoolean("rated", r.rated)
            .putInt("rate_not_now", r.notNow).putInt("rate_next_at", r.nextAt).apply()
    }

    /** Once per app start (not on rotation). */
    fun onOpened(ctx: Context) = saveRate(ctx, rateAsk(ctx).opened())

    /** A scan was saved: one more finished task for the Rate card. */
    fun onScanSaved(ctx: Context) = saveRate(ctx, rateAsk(ctx).didSomething())

    /** "Not now" on the card: wait a few more opens; after the second time it never comes back. */
    fun rateLater(ctx: Context) {
        Analytics.event("rate_later")
        saveRate(ctx, rateAsk(ctx).later())
    }
}
