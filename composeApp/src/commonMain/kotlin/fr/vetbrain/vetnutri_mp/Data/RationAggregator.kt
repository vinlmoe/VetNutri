package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

/**
 * Agrégation des rations d'un groupe en une ration virtuelle, jamais enregistrée. Ce sont des **alternatives**, pas des
 * composants à additionner : la quantité d'un aliment est la **moyenne pondérée** par `Ration.coef`,
 * `somme(quantite * coef) / somme(coef)`. Les apports étant linéaires en quantité, l'agrégat donne exactement la
 * moyenne des apports : deux rations qui couvrent chacune 100 % du besoin donnent 100 %, et non 200 %.
 */
object RationAggregator {

    const val UUID_GROUPE_ACTUELLES = "groupe-rations-actuelles"
    const val UUID_GROUPE_PROPOSEES = "groupe-rations-proposees"

    /** Vrai si l'UUID est celui de la ration virtuelle d'une consultation. */
    fun estRationGroupee(uuid: String?): Boolean =
        uuid == UUID_GROUPE_ACTUELLES || uuid == UUID_GROUPE_PROPOSEES

    /**
     * Vrai aussi pour les sommes des graphiques de plusieurs consultations, dont l'UUID porte en plus celui de la
     * consultation.
     */
    fun estSomme(uuid: String): Boolean =
        estRationGroupee(uuid) || uuid.startsWith("$UUID_GROUPE_ACTUELLES-") ||
            uuid.startsWith("$UUID_GROUPE_PROPOSEES-")

    /** UUID de la ration virtuelle associée au périmètre demandé, ou null hors mode groupe. */
    fun uuidPour(scope: RationAnalysisScope): String? = when (scope) {
        RationAnalysisScope.GROUPE_ACTUELLES -> UUID_GROUPE_ACTUELLES
        RationAnalysisScope.GROUPE_PROPOSEES -> UUID_GROUPE_PROPOSEES
        RationAnalysisScope.RATION_UNIQUE -> null
    }

    /**
     * Rations du groupe demandé ; aucune hors mode groupe. Les étapes d'un plan évolutif, calculées chacune à leur
     * propre poids, en sont exclues : les moyenner n'a pas de sens.
     */
    fun rationsDuGroupe(consultation: ConsultationEv?, scope: RationAnalysisScope): List<Ration> {
        if (consultation == null || !scope.estGroupe) return emptyList()
        return consultation.rations.filter {
            it.actual == scope.cibleRationsActuelles && !VariablesEtape.estEtape(it)
        }
    }

    /** Ration virtuelle du groupe demandé, null s'il n'a aucune ration. */
    fun agreger(consultation: ConsultationEv?, scope: RationAnalysisScope): Ration? =
        agregerRations(rationsDuGroupe(consultation, scope), scope, consultation?.uuid.orEmpty())

    /** Même ration virtuelle, d'une liste déjà filtrée ; [scope] en donne le nom et le statut. */
    fun agregerRations(rations: List<Ration>, scope: RationAnalysisScope, idConsult: String = ""): Ration? {
        if (rations.isEmpty()) return null
        val poidsTotal = sommeCoefficients(rations)
        val fusionnes = LinkedHashMap<String, AlimentRation>()
        rations.forEach { ration ->
            val poids = coefficientEffectif(ration) / poidsTotal
            ration.alimentMutableList.forEach { ligne ->
                val quantite = ligne.quantite * poids
                val cle = cleFusion(ligne)
                fusionnes[cle] = fusionnes[cle]?.let { it.copy(quantite = it.quantite + quantite) }
                    ?: ligne.copy(quantite = quantite)
            }
        }
        val quantiteTotale = fusionnes.values.sumOf { it.quantite }
        return Ration(
            uuid = uuidPour(scope) ?: UUID_GROUPE_PROPOSEES,
            idConsult = idConsult,
            name = nomGroupe(scope),
            coef = 1.0,
            actual = scope.cibleRationsActuelles,
            number = 0,
            espece = rations.firstNotNullOfOrNull { it.espece },
            recette = false,
            description = descriptionGroupe(rations, poidsTotal),
            alimentMutableList = fusionnes.values.mapTo(mutableListOf()) {
                it.copy(proportion = if (quantiteTotale > 0.0) (it.quantite / quantiteTotale) * 100.0 else 0.0)
            }
        )
    }

    /** Libellé de la ration virtuelle ; vide hors mode groupe. */
    fun nomGroupe(scope: RationAnalysisScope): String = when (scope) {
        RationAnalysisScope.GROUPE_ACTUELLES -> translate(LocalizationKeys.Ration.GROUP_ACTUAL_NAME)
        RationAnalysisScope.GROUPE_PROPOSEES -> translate(LocalizationKeys.Ration.GROUP_PROPOSED_NAME)
        RationAnalysisScope.RATION_UNIQUE -> ""
    }

    /**
     * Poids d'une ration dans la moyenne. Un coefficient que l'éditeur n'accepterait pas (0 des rations importées de la
     * V2, négatif, NaN, infini) vaut 1 : le diviseur est ainsi toujours strictement positif.
     */
    fun coefficientEffectif(ration: Ration): Double = ration.coef.takeIf { it.isFinite() && it > 0.0 } ?: 1.0

    /** Diviseur de la moyenne pondérée. */
    fun sommeCoefficients(rations: List<Ration>): Double = rations.sumOf(::coefficientEffectif)

    /** « Poulet riz (x2 - 66.67 %), … » : rations agrégées, coefficient et part de chacune. */
    private fun descriptionGroupe(rations: List<Ration>, poidsTotal: Double): String =
        rations.joinToString(", ") { ration ->
            val coefficient = coefficientEffectif(ration)
            val nom = ration.name.ifBlank { translate(LocalizationKeys.Ration.NAME) }
            "$nom (x${nombreCourt(coefficient, 2)} - ${nombreCourt(coefficient / poidsTotal * 100.0, 2)} %)"
        }

    /** Un même aliment présent dans plusieurs rations n'a qu'une ligne : la clé est celle de l'aliment. */
    private fun cleFusion(ligne: AlimentRation): String =
        ligne.uuidUnif.ifBlank { ligne.aliment?.uuid?.ifBlank { null } ?: ligne.uuid }
}
