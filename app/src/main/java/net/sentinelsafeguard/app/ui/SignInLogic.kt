package net.sentinelsafeguard.app.ui

/**
 * SOC2-G07-2026-11-25 (Command App 1.7.28): pure helpers for
 * the sign-in surface — kept free of Compose so the unit suite
 * can pin the exact words a failed sign-in renders and the
 * forgot-password flow's prefill/gate rules.
 */
object SignInLogic {

    /** The generic mismatch sentence the first leg shows when
     *  the server's refusal names the passphrase (or a bare
     *  401) — the wording the sign-in screen has always used. */
    const val MISMATCH_MESSAGE: String =
        "That name and passphrase did not match. Check them and try again."

    /**
     * What a failed sign-in renders — the screen's standing
     * mapping, unchanged:
     *  - the TOTP leg always gets the retry sentence (the
     *    typed code clears and the leg stays open);
     *  - a first-leg refusal naming the passphrase (or a bare
     *    401) gets the generic mismatch sentence;
     *  - every other refusal renders the server's own message
     *    verbatim. That includes the PAUSED sign-in: while a
     *    recovery link is outstanding the account carries an
     *    activation token, so the login handler answers the
     *    unified refusal {"ok": false, "authorized": false,
     *    "message": "Invalid credentials."} at HTTP 403 — the
     *    G-07 account lock answers identically — and the
     *    screen shows exactly those words through this same
     *    plain-error path: no crash, no dead-end, and no
     *    oracle about which state the account is in.
     */
    fun failureMessage(serverMessage: String, needsTotp: Boolean): String = when {
        needsTotp -> InteractionLogic.TOTP_RETRY_MESSAGE
        serverMessage.contains("passphrase", ignoreCase = true) ||
            serverMessage.contains("401") -> MISMATCH_MESSAGE
        else -> serverMessage
    }

    /** True when [value] is shaped like an email address:
     *  one @, a non-empty local part, and a dotted domain.
     *  Used ONLY to prefill the forgot-password field — the
     *  server's unified answer never confirms a match, so a
     *  wrong guess costs nothing and reveals nothing. */
    fun looksLikeEmail(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty() || v.any { it.isWhitespace() }) return false
        val at = v.indexOf('@')
        if (at <= 0 || at != v.lastIndexOf('@')) return false
        val domain = v.substring(at + 1)
        return domain.length >= 3 && domain.contains('.') &&
            !domain.startsWith('.') && !domain.endsWith('.')
    }

    /** The forgot-password email prefill: the sign-in form's
     *  display-name value, but only when it actually looks
     *  like an email address — a display name is not an email
     *  and is never offered as one. */
    fun forgotPrefill(displayName: String): String {
        val value = displayName.trim()
        return if (looksLikeEmail(value)) value else ""
    }

    /** The forgot-password submit gate: any non-blank value
     *  goes to the server (its unified answer covers every
     *  outcome); a blank one is an inline prompt, never a
     *  call. */
    fun forgotCanSubmit(email: String): Boolean = email.isNotBlank()
}
