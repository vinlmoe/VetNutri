package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Utils.VariablesEnergie
import kotlinx.datetime.LocalDate

/**
 * Ce qui manque à une consultation pour calculer les besoins. Rien n'empêche de l'enregistrer : elle
 * est seulement marquée « à compléter ».
 */
data class ManquesConsultation(
        val date: Boolean = false,
        val poids: Boolean = false,
        val referentiel: Boolean = false,
        val variables: List<VariableKind> = emptyList(),
        /** Troupeau : noms des groupes sans référentiel, sans poids moyen ou au K non positif. */
        val groupes: List<String> = emptyList()
) {
    val complete: Boolean
        get() = !date && !poids && !referentiel && variables.isEmpty() && groupes.isEmpty()
}

/**
 * Ce qui manque à cette consultation. Un référentiel cité mais absent de [references] (liste pas encore lue)
 * n'est pas signalé. [groupesIncomplets] : groupes incomplets d'un troupeau (null = individu), à la place du
 * poids et du référentiel de l'individu.
 */
fun ConsultationEv.manques(
    references: List<ReferenceEv>,
    groupesIncomplets: List<String>? = null
): ManquesConsultation {
    if (groupesIncomplets != null) return ManquesConsultation(date = date == null, groupes = groupesIncomplets)
    val requises =
            VariablesEnergie.variablesRequises(
                    references.firstOrNull { it.uuid == referenceGeneraleId },
                    references.filter { it.uuid in referencesMaladies }
            )
    return ManquesConsultation(
            date = date == null,
            poids = (weight ?: 0.0) <= 0.0,
            referentiel = referenceGeneraleId.isNullOrBlank(),
            // Plan évolutif : une variable renseignée dans toutes les étapes n'est pas manquante
            variables = requises.filter { v ->
                suppVarp.none { it.variable == v } && !PlanEvolutif.variableDansToutesLesEtapes(this, v)
            }
    )
}

/** Dernier poids mesuré avant la consultation [saisie], avec sa date : rappelé pendant la saisie du nouveau. */
fun dernierPoidsConnu(consultations: List<ConsultationEv>, saisie: ConsultationEv): Pair<Double, LocalDate>? {
    val limite = saisie.date
    return consultations
        .filter { it.uuid != saisie.uuid }
        .mapNotNull { c ->
            val poids = c.weight?.takeIf { it > 0.0 } ?: return@mapNotNull null
            c.date?.takeIf { limite == null || it <= limite }?.let { poids to it }
        }
        .maxByOrNull { it.second }
}
