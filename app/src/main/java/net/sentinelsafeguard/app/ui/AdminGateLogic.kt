package net.sentinelsafeguard.app.ui

import net.sentinelsafeguard.app.data.api.User

/**
 * E2 M-4 (1.7.37): the ONE client-side role gate for the
 * admin console's entry points. Before this release the
 * console's routes were registered for every Command-shell
 * session and most sections rendered for anyone who could
 * produce the route — drawer hiding was the only client
 * barrier, with the server's refusal as the real wall (the
 * server half is proven separately: every app admin
 * twin rides the web handler and enforces a gate equal to
 * or stricter than its web classification —
 * ~/workspace/sentinel-live-deploy/
 * AUDIT-M4-L2-SERVER-EVIDENCE-2026-12-01.md).
 *
 * This gate is defense in depth on the client: the Admin
 * console screen, every admin section screen, and the
 * Developer screen refuse at entry unless /me's own facts
 * say the session is privileged. The facts are the same
 * server-supplied ones the rest of the app reads — the
 * Owner/Admin badges, or the OWNER/Admin role spellings
 * (the app's established admin vocabulary, cf.
 * [GrievanceLogic.queueVisible] and [StripeLogic.ownerVisible]).
 * Nothing here is derived locally, and the server still
 * refuses regardless — this gate is presentation, not the
 * wall, exactly like the Stripe/CF owner gates.
 */
object AdminGateLogic {

    /** True when the /me user facts mark the session as
     *  Owner- or Admin-privileged: either badge, or the
     *  OWNER/Admin role in either spelling the server uses. */
    fun adminVisible(user: User?): Boolean =
        user != null && (
            user.ownerBadge || user.adminBadge ||
                user.role.equals("OWNER", ignoreCase = true) ||
                user.role.equals("Admin", ignoreCase = true)
            )
}
