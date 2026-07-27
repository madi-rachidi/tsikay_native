package yt.mycompany.inforoutemayotte.driving

/**
 * Contenu prêt à être affiché dans la notification de rappel conduite.
 *
 * @param type nearby | commune | logged_out | no_nearby | total_no_local | generic
 *             (repris tel quel dans l'event analytics driving_notif_sent)
 */
internal data class NotifContent(
    val title: String,
    val body: String,
    val type: String,
    val count: Int,
)

/**
 * Portée d'une détection locale d'incidents.
 *
 * Porte à la fois la formulation affichée et la clé analytics, pour qu'elles ne
 * puissent pas diverger : les passer séparément permettait d'émettre un contenu
 * incohérent (type "nearby" avec le texte de la commune).
 */
internal enum class LocalScope(val where: String, val type: String) {
    NEARBY("près de vous", "nearby"),
    COMMUNE("dans votre commune", "commune"),
}

/**
 * Décide et formate le contenu de la notification.
 *
 * Volontairement pur : aucune dépendance Android, Firebase ou WorkManager, pour
 * rester testable en JVM. Toute l'IO (Firestore, localisation, auth) reste dans
 * DrivingNotificationWorker.
 */
internal object DrivingContentBuilder {

    private const val CTA = "Ouvrez Tsikay pour voir ce qui se passe sur votre route."

    fun generic() = NotifContent(
        title = "Tsikay — Info route",
        body = "✅ Aucun incident signalé sur les routes autour de vous. Bonne route !",
        type = "generic",
        count = 0,
    )

    /**
     * Repli quand aucun incident local n'a été trouvé.
     *
     * @param localChecked true si on a réellement pu vérifier la zone (fix GPS
     *        obtenu OU commune connue). Quand c'est false, on n'affirme rien sur
     *        la proximité : dire « rien près de vous » serait faux.
     */
    fun fallback(loggedIn: Boolean, localChecked: Boolean, total: Int): NotifContent = when {
        total <= 0 -> generic()
        !loggedIn -> totalOnly(total, "logged_out")
        localChecked -> noNearby(total)
        else -> totalOnly(total, "total_no_local")
    }

    private fun totalOnly(count: Int, type: String) = NotifContent(
        title = "🚦 $count signalement${pluralSuffix(count)} en cours à Mayotte",
        body = CTA,
        type = type,
        count = count,
    )

    private fun noNearby(count: Int) = NotifContent(
        title = "✅ Rien près de vous",
        body = "Aucun incident dans votre zone. $count signalement${pluralSuffix(count)} ailleurs à Mayotte.",
        type = "no_nearby",
        count = count,
    )

    /** Contenu quand des incidents locaux ont été trouvés (nearby ou commune). */
    fun localIncident(
        count: Int,
        scope: LocalScope,
        libele: String,
        place: String,
    ): NotifContent {
        val detail = if (count > 1) " et ${count - 1} autre${pluralSuffix(count - 1)}" else ""
        return NotifContent(
            title = "⚠️ $count incident${pluralSuffix(count)} ${scope.where}",
            body = "$libele à ${place.trim().ifBlank { "Mayotte" }}$detail. Ouvrez Tsikay avant de partir.",
            type = scope.type,
            count = count,
        )
    }

    private fun pluralSuffix(n: Int) = if (n > 1) "s" else ""
}
