package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide

/** Une ligne du tableau de synthèse d'un plan évolutif : un ingrédient et sa masse par étape. */
data class LigneSynthese(
    val refAlimUnif: String,
    val nom: String,
    val aliment: AlimentEv?,
    /** Masse (g/j) par ration du plan, dans l'ordre de [PlanEvolutif.planTrie] ; null = absent. */
    val quantites: List<Double?>
)

/**
 * Logique pure des plans évolutifs. Un plan est rangé sous une ration existante (la ration
 * parente, calculée au poids de la consultation) : ses étapes sont des rations enfants, chacune
 * avec son propre poids et ses propres variables d'énergie, et un nom fixe qui en découle.
 * Ne touche ni la base ni l'état : les fonctions renvoient de nouvelles rations à enregistrer.
 */
object PlanEvolutif {

    private const val SEPARATEUR = " · "

    /** Vrai si la ration porte un plan (au moins une étape rangée dessous). */
    fun aUnPlan(consultation: ConsultationEv, ration: Ration): Boolean =
        consultation.rations.any { it.refRationParente == ration.uuid }

    /** Rations principales (hors étapes), celles qu'on liste et qu'on sélectionne. */
    fun rationsPrincipales(consultation: ConsultationEv): List<Ration> = consultation.rations.filter(::estRationParente)

    /** Vrai pour une ration principale, calculée au poids de la consultation ; faux pour une étape. */
    fun estRationParente(etape: Ration): Boolean = etape.refRationParente == null

    /** Ration parente d'une étape, ou la ration elle-même si c'est une ration principale. */
    fun parentDe(consultation: ConsultationEv, ration: Ration): Ration =
        ration.refRationParente?.let { id -> consultation.rations.firstOrNull { it.uuid == id } } ?: ration

    /**
     * Statut de couleur d'une ration dans les graphiques : une étape hérite toujours du statut
     * actuel/proposé de sa ration parente, afin que tout le plan ait le même repère visuel.
     */
    fun estActuelle(consultation: ConsultationEv, ration: Ration): Boolean = parentDe(consultation, ration).actual

    /** Étapes rangées sous [parent] (ordre de stockage). */
    fun etapesDe(consultation: ConsultationEv, parent: Ration): List<Ration> =
        consultation.rations.filter { it.refRationParente == parent.uuid }

    /** Rations du plan : la ration parente et ses étapes (ordre de stockage). */
    fun membresDuPlan(consultation: ConsultationEv, parent: Ration): List<Ration> =
        listOf(parent) + etapesDe(consultation, parent)

    /** Variables dont la valeur diffère d'une ration du plan à l'autre (tri et libellés). */
    fun variablesDistinctives(consultation: ConsultationEv, parent: Ration): List<VariableKind> {
        val membres = membresDuPlan(consultation, parent)
        if (membres.size < 2) return emptyList()
        val valeurs = membres.map { valeursDesVariables(consultation, it) }
        return valeurs.flatMap { it.keys }.distinct()
            .filter { variable -> valeurs.map { it[variable] }.distinct().size > 1 }
            .sortedBy { it.label }
    }

    private fun valeursDesVariables(consultation: ConsultationEv, etape: Ration): Map<VariableKind, Double?> =
        VariablesEtape.variablesFusionnees(consultation, etape)
            .mapNotNull { saisie -> saisie.variable?.let { it to saisie.varue } }.toMap()

    /**
     * Ration parente et étapes, triées par poids croissant puis par variables distinctives : ce
     * sont les colonnes de la synthèse et de l'ordonnance.
     */
    fun planTrie(consultation: ConsultationEv, parent: Ration): List<Ration> {
        val distinctives = variablesDistinctives(consultation, parent)
        fun cle(etape: Ration): List<Double> {
            val valeurs = valeursDesVariables(consultation, etape)
            val poids = VariablesEtape.poidsEtape(consultation, etape) ?: 0.0
            return listOf(poids) + distinctives.map { valeurs[it] ?: 0.0 }
        }
        return membresDuPlan(consultation, parent).map { it to cle(it) }
            .sortedWith { (_, a), (_, b) -> a.zip(b, Double::compareTo).firstOrNull { it != 0 } ?: 0 }
            .map { it.first }
    }

    /**
     * Libellé de colonne : « Croissance · 8 kg · D 12 » (nom libre éventuel, poids, variables
     * distinctives ; mention « actuel » ajoutée par l'appelant).
     */
    fun libelleEtape(
        consultation: ConsultationEv,
        etape: Ration,
        distinctives: List<VariableKind> = variablesDistinctives(consultation, parentDe(consultation, etape))
    ): String {
        val poids = VariablesEtape.poidsEtape(consultation, etape)?.let(::nombreLisible) ?: "?"
        val valeurs = valeursDesVariables(consultation, etape)
        val variables = distinctives.mapNotNull { variable -> valeurs[variable]?.let { variableCourte(variable, it) } }
        return (listOfNotNull(libelleNormalise(etape.nomLibre), "$poids kg") + variables).joinToString(SEPARATEUR)
    }

    /** Nom libre d'étape nettoyé : null si vide. */
    fun libelleNormalise(libelle: String?): String? = libelle.ouNullSiVide()

    /**
     * Nom fixe d'une étape, déduit de ses propres données et traduit : « Étape 8.0 kg · AW 30.0 »,
     * ou « Étape poids réel » quand l'étape n'a pas de poids propre. Avec un nom libre, il remplace
     * « Étape » : « Croissance 8.0 kg · AW 30.0 ».
     */
    fun nomAutomatique(poids: Double?, suppVarp: List<SupplementalvariableP>, libelle: String? = null): String {
        fun nombre(valeur: Double) = TextUtils.formatDecimal(valeur, 1)
        val base = poids?.let { "${nombre(it)} kg" } ?: translate(LocalizationKeys.Evolutive.REAL_WEIGHT_NAME)
        val tete = libelleNormalise(libelle)?.let { "$it $base" }
            ?: translate(LocalizationKeys.Evolutive.AUTO_STEP_NAME, base)
        val variables = suppVarp.mapNotNull { saisie ->
            saisie.variable?.let { variableCourte(it, saisie.varue ?: 0.0, ::nombre) }
        }
        return (listOf(tete) + variables).joinToString(SEPARATEUR)
    }

    /**
     * Nouvelle étape sous [parent] : copie de ses aliments (nouveaux UUID), poids et variables
     * propres, nom libre facultatif, nom fixe qui en découle.
     */
    fun nouvelleEtape(
        parent: Ration,
        poids: Double?,
        suppVarp: List<SupplementalvariableP>,
        libelle: String? = null
    ): Ration {
        val uuid = genUUID()
        return Ration(
            uuid = uuid,
            idConsult = parent.idConsult,
            name = nomAutomatique(poids, suppVarp, libelle),
            coef = parent.coef,
            actual = false,
            number = parent.number,
            espece = parent.espece,
            recette = false,
            description = "",
            alimentMutableList = parent.alimentMutableList
                .mapTo(mutableListOf()) { it.copy(uuid = genUUID(), refRation = uuid) },
            etapeEvolutive = true,
            poids = poids,
            refRationParente = parent.uuid,
            suppVarp = suppVarp.toMutableList(),
            nomLibre = libelleNormalise(libelle)
        )
    }

    /**
     * Ajoute aux autres rations du même plan (parente comprise) les aliments de [source] qui leur manquent, à 0 g.
     * Rend toutes les rations de la consultation et le nombre d'aliments ajoutés.
     */
    fun propagerAliments(consultation: ConsultationEv, source: Ration): Pair<List<Ration>, Int> {
        val cibles = membresDuPlan(consultation, parentDe(consultation, source)).map { it.uuid }.toSet() - source.uuid
        var ajouts = 0
        val rations = consultation.rations.map { ration ->
            if (ration.uuid !in cibles) return@map ration
            val presents = ration.alimentMutableList.mapNotNull { it.refAlimUnif }.toSet()
            val manquants = source.alimentMutableList.filter { it.refAlimUnif != null && it.refAlimUnif !in presents }
            if (manquants.isEmpty()) return@map ration
            ajouts += manquants.size
            val nouveaux = manquants.map {
                it.copy(uuid = genUUID(), refRation = ration.uuid, quantite = 0.0, proportion = 0.0)
            }
            ration.copy(alimentMutableList = (ration.alimentMutableList + nouveaux).toMutableList())
        }
        return rations to ajouts
    }

    /** Tableau ingrédients × rations du plan (colonnes dans l'ordre de [planTrie]). */
    fun matriceSynthese(consultation: ConsultationEv, parent: Ration): List<LigneSynthese> {
        val etapes = planTrie(consultation, parent)
        return etapes.flatMap { it.alimentMutableList }.filter { it.refAlimUnif != null }.distinctBy { it.refAlimUnif }
            .map { exemple ->
                val ref = exemple.refAlimUnif.orEmpty()
                LigneSynthese(
                    refAlimUnif = ref,
                    nom = exemple.aliment?.nom ?: ref,
                    aliment = exemple.aliment,
                    quantites = etapes.map { etape ->
                        etape.alimentMutableList.filter { it.refAlimUnif == ref }.ifEmpty { null }
                            ?.sumOf { it.quantite }
                    }
                )
            }
    }

    /** Vrai si toutes les étapes de plan de la consultation (au moins une) définissent la variable. */
    fun variableDansToutesLesEtapes(consultation: ConsultationEv, variable: VariableKind): Boolean {
        val etapes = consultation.etapesEvolutives
        return etapes.isNotEmpty() && etapes.all { etape -> etape.suppVarp.any { it.variable == variable } }
    }

    /** Remplace la masse d'un ingrédient dans une étape (première occurrence de l'aliment). */
    fun avecQuantite(etape: Ration, refAlimUnif: String, quantite: Double): Ration {
        val index = etape.alimentMutableList.indexOfFirst { it.refAlimUnif == refAlimUnif }
        if (index < 0) return etape
        val aliments = etape.alimentMutableList.toMutableList()
        aliments[index] = aliments[index].copy(quantite = quantite)
        return etape.copy(alimentMutableList = aliments)
    }
}
