package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.yield

/*
 * Exploration multiration : pour une grille de profils (référentiel × poids × K), toutes les rations obtenues en
 * prenant un aliment dans chaque liste. Les quantités s'ajustent l'une après l'autre, puis chaque ration est jugée avec
 * les fonctions de l'écran d'analyse. Besoin total = BEE standard × K ; les seuils par 1000 kcal restent rapportés au
 * BEE standard, comme dans l'analyse d'une consultation.
 */

/** Durée de calcul entre deux mises à jour de la barre de progression (et deux annulations possibles). */
private val PAUSE_AFFICHAGE = 40.milliseconds

/** Liste d'aliments de l'exploration, et nutriment qu'elle couvre à défaut d'un autre choix. */
data class RoleExploration(val name: String, val nutrimentParDefaut: Nutrient) {
    val libelle: String get() = translate("multiration.role." + if (supplementaire) "SUPPLEMENT" else name)
    val estEnergie: Boolean get() = this == ENERGIE
    val supplementaire: Boolean get() = name.startsWith("SUPPLEMENT_")

    /** Sel et suppléments : quelques décigrammes suffisent. */
    val aPetitesDoses: Boolean get() = this == SODIUM || supplementaire
    val doseParDefaut: Double get() = if (aPetitesDoses) 0.1 else 5.0

    companion object {
        val PROTEINES = RoleExploration("PROTEINES", NutrientMain.PROTEINE)
        val FIBRES = RoleExploration("FIBRES", NutrientMain.CELLULOSE)
        val CALCIUM = RoleExploration("CALCIUM", NutrientMacro.CAL)
        val OMEGA6 = RoleExploration("OMEGA6", NutrientLipid.O6)
        val SODIUM = RoleExploration("SODIUM", NutrientMacro.NA)
        val ENERGIE = RoleExploration("ENERGIE", NutrientMain.ENERGIE)
        val entries = listOf(PROTEINES, FIBRES, CALCIUM, OMEGA6, SODIUM, ENERGIE)

        fun supplement(name: String = "SUPPLEMENT_" + genUUID()) = RoleExploration(name, NutrientLipid.EPADHA)

        /** Ordre d'ajustement : les suppléments après les rôles fixes, l'énergie en dernier. */
        fun ordonner(listes: Map<RoleExploration, List<AlimentEv>>): List<RoleExploration> =
            entries.filterNot { it.estEnergie } + listes.keys.filter { it.supplementaire } + ENERGIE

        /** Nutriments proposés pour l'ajustement des fibres. */
        val nutrimentsFibres: List<Nutrient> = listOf(
            NutrientMain.CELLULOSE, NutrientMain.FIBRETOT, NutrientMain.FIBRESOL, NutrientMain.NDF, NutrientMain.ADF,
            NutrientMain.ADL
        )
    }
}

/** Cible d'ajustement d'un rôle : niveau du référentiel × facteur. */
data class CibleExploration(
    val nutriment: Nutrient,
    val niveau: Reflevel = Reflevel.OPTIMIN,
    val facteur: Double = adjustmentNeedMultiplier(nutriment)
)

internal fun ciblesParDefaut(roles: List<RoleExploration> = RoleExploration.entries) =
    roles.filterNot { it.estEnergie }.associateWith { CibleExploration(it.nutrimentParDefaut) }

internal fun dosesParDefaut(roles: List<RoleExploration> = RoleExploration.entries) =
    roles.associateWith { it.doseParDefaut }

internal fun pasParDefaut(roles: List<RoleExploration> = RoleExploration.entries) =
    roles.filter { it.aPetitesDoses }.associateWith { 0.1 }

/** Grille à explorer et règles d'ajustement. */
data class ConfigurationExploration(
    val references: List<ReferenceEv>,
    val poids: List<Double>,
    val coefficientsK: List<Double>,
    val listes: Map<RoleExploration, List<AlimentEv>>,
    val cibles: Map<RoleExploration, CibleExploration> = ciblesParDefaut(),
    /** Arrondi des quantités comme l'application (contenants, 1 / 5 / 25 g). */
    val arrondir: Boolean = true,
    /** Dose minimale d'un ingrédient utilisé, par rôle (g). */
    val doseMinimale: Map<RoleExploration, Double> = dosesParDefaut(),
    /** Pas d'arrondi manuel par liste (g) ; le conditionnement garde toujours la priorité. */
    val pasArrondiManuel: Map<RoleExploration, Double> = pasParDefaut(),
    /** Seuls les MAX limitent les apports ; les dépassements d'OPTIMAX sont tolérés. */
    val ignorerOptimax: Boolean = true,
    val maxScenarios: Int = 2000,
    val besoinsIgnores: Set<String> = emptySet(),
    val arrondirAuSuperieur: Boolean = false,
    /** Ce que les équations des référentiels demandent en plus du poids (poids adulte, semaine de gestation…). */
    val variables: List<SupplementalvariableP> = emptyList()
) {
    val roles: List<RoleExploration> = rolesExplorationActifs(listes, cibles, besoinsIgnores)

    val nombreCombinaisons: Long
        get() = roles.fold(1L) { acc, role -> acc * (listes[role]?.size ?: 0) }

    val nombreScenarios: Long
        get() = nombreCombinaisons * poids.size * coefficientsK.size * references.size

    /** Aliment de chaque rôle dans une combinaison, numérotée à partir de 1 ; la première liste varie le plus vite. */
    internal fun selection(combinaison: Int): List<AlimentEv> {
        var reste = combinaison - 1
        return roles.map { role ->
            val liste = listes.getValue(role)
            liste[reste % liste.size].also { reste /= liste.size }
        }
    }
}

/** Issue du calcul d'une ration, de la meilleure à la moins bonne. */
enum class StatutScenario {
    CONFORME,
    CONFORME_SOUS_RESERVE,
    SEUILS_NON_RESPECTES,
    ENERGIE_DEPASSEE,
    CIBLE_ABSENTE,
    NON_CALCULABLE;

    /** Tous les seuils connus sont respectés. */
    val conforme: Boolean get() = this == CONFORME || this == CONFORME_SOUS_RESERVE

    /** Une ration a pu être calculée et comparée. */
    val evaluable: Boolean get() = this != CIBLE_ABSENTE && this != NON_CALCULABLE
}

/** Ration calculée pour une combinaison d'aliments et un profil. */
data class ScenarioExploration(
    val id: String,
    val combinaison: Int,
    val reference: ReferenceEv,
    val poids: Double,
    val k: Double,
    val besoinStandard: Double?,
    val besoinTotal: Double?,
    val poidsMetabolique: Double?,
    /** Ration ajustée : un AlimentRation par rôle (quantité éventuellement nulle). */
    val ration: Ration,
    val roles: List<RoleExploration>,
    val energie: Double?,
    val statut: StatutScenario,
    /** Seuils non respectés renseignés (« Nutriment MIN »...). */
    val seuilsManques: List<String> = emptyList(),
    /** Seuils non respectés uniquement à cause de valeurs absentes. */
    val seuilsNonRenseignes: List<String> = emptyList(),
    val message: String = "",
    val valeursNutritionnelles: Map<String, ValeurNutritionnelle> = emptyMap()
) {
    val ecartEnergie: Double?
        get() = if (energie != null && besoinTotal != null) energie - besoinTotal else null

    val composition: String
        get() = ration.alimentMutableList.filter { it.quantite > 0.0 }.joinToString(" + ") {
            "${it.aliment?.nom ?: "?"}${deuxPoints()} ${formaterQuantite(it.quantite)} g"
        }
}

/** État d'une case de la carte : il en donne la couleur et le libellé. */
enum class ZoneEquilibre { EQUILIBRABLE, SEUILS_NON_RESPECTES, ENERGIE_DEPASSEE, NON_EVALUABLE }

/** Une case de la carte : référentiel × poids × K, toutes combinaisons confondues. */
data class CaseEquilibre(
    val reference: ReferenceEv,
    val poids: Double,
    val k: Double,
    val zone: ZoneEquilibre,
    val combinaisons: Int,
    val conformes: Int,
    val sousReserve: Int,
    /** Nombre minimal de seuils renseignés manqués par une combinaison évaluable. */
    val minSeuilsManques: Int?,
    /** Seuils renseignés les plus souvent manqués dans la case. */
    val seuilsLimitants: String,
    /** Scénarios de la case, du meilleur au moins bon. */
    val scenarios: List<ScenarioExploration>
) {
    val meilleurScenario: ScenarioExploration? get() = scenarios.firstOrNull()

    /** Combinaisons conformes, y compris sous réserve de données manquantes. */
    val conformesOuSousReserve: Int get() = conformes + sousReserve

    /** Même référentiel, même poids et même K : la case peut avoir été recalculée ou filtrée. */
    fun memeCellule(autre: CaseEquilibre): Boolean =
        reference.uuid == autre.reference.uuid && poids == autre.poids && k == autre.k
}

/** Scénarios d'une exploration, et la carte qui les résume. */
data class ResultatExploration(
    val configuration: ConfigurationExploration,
    val scenarios: List<ScenarioExploration>,
    val cases: List<CaseEquilibre>
)

/** Configuration incomplète ou trop vaste ; le message est affiché. */
class ExplorationException(message: String) : Exception(message)

/** Séquence inclusive de bornes (le maximum est toujours inclus). */
fun intervalleExploration(debut: Double, fin: Double, pas: Double): List<Double> {
    if (!debut.isFinite() || !fin.isFinite() || !pas.isFinite() || debut <= 0.0 || fin < debut || pas <= 0.0)
        throw ExplorationException(translate("multiration.exception.intervalle"))
    if ((fin - debut) / pas > 10_000) throw ExplorationException(translate("multiration.exception.intervalleFin"))
    val tolerance = 1e-9 * maxOf(1.0, fin)
    val valeurs = generateSequence(0) { it + 1 }.map { debut + it * pas }.takeWhile { it <= fin + tolerance }
        .map { round(it * 1e6) / 1e6 }.toMutableList()
    if (valeurs.last() < fin - tolerance) valeurs += fin
    return valeurs.distinct()
}

/** Calcule les rations d'une exploration ; à garder d'un appel à l'autre pour la mémoire des teneurs. */
class ExplorateurMultiration(private val equations: EquationSource) {

    /** Animal d'un poids de la grille ; [reference] porte ses besoins calculés. */
    private class Animal(
        val reference: ReferenceEv,
        val poids: Double,
        val poidsMetabolique: Double?,
        val besoinStandard: Double?
    )

    /** Teneur ou énergie pour 100 g, par (aliment, référentiel, nutriment). */
    private val cacheTeneurs = mutableMapOf<Triple<String, String, String>, Double>()

    private suspend fun teneur(aliment: AlimentEv, reference: ReferenceEv, nutriment: Nutrient): Double =
        cacheTeneurs.getOrPut(Triple(aliment.uuid, reference.uuid, nutriment.label)) {
            val pour100g = AlimentRation(aliment = aliment, quantite = 100.0)
            if (nutriment == NutrientMain.ENERGIE) pour100g.getEnergie(reference, equations)
            // Valeur absente = 0, comme l'ajustement multi-nutriments de l'application
            else pour100g.getNutrientWithComplementary(nutriment, equations, reference) ?: 0.0
        }

    /**
     * Calcule toutes les rations. [progression] reçoit (scénarios traités, total). Lance
     * [ExplorationException] si la configuration est incomplète ou dépasse la limite.
     */
    suspend fun explorer(
        config: ConfigurationExploration,
        progression: (Int, Int) -> Unit = { _, _ -> }
    ): ResultatExploration {
        verifier(config)
        val total = config.nombreScenarios.toInt()
        val scenarios = mutableListOf<ScenarioExploration>()
        // Main rendue à l'affichage selon le temps écoulé, pas à chaque scénario : dans le navigateur
        // (un seul fil), une reprise par scénario coûtait plus que le calcul lui-même.
        var dernierePause = TimeSource.Monotonic.markNow()
        for (reference in config.references) {
            val animaux = config.poids.map { animal(reference, it, config.variables) }
            for (k in config.coefficientsK) for (animal in animaux) {
                for (combinaison in 1..config.nombreCombinaisons.toInt()) {
                    val id = "S" + (scenarios.size + 1).toString().padStart(6, '0')
                    scenarios += calculerScenario(id, combinaison, animal, k, config)
                    if (scenarios.size == total || dernierePause.elapsedNow() >= PAUSE_AFFICHAGE) {
                        progression(scenarios.size, total)
                        yield()
                        dernierePause = TimeSource.Monotonic.markNow()
                    }
                }
            }
        }
        return ResultatExploration(config, scenarios, construireCases(scenarios))
    }

    private fun verifier(config: ConfigurationExploration) {
        if (config.references.isEmpty())
            throw ExplorationException(translate("multiration.exception.aucunReferentiel"))
        if (config.poids.isEmpty() || config.coefficientsK.isEmpty())
            throw ExplorationException(translate("multiration.exception.grilleVide"))
        val vides = config.roles.filter { config.listes[it].isNullOrEmpty() }
        if (vides.isNotEmpty()) {
            val noms = vides.joinToString { it.libelle }
            throw ExplorationException(translate("multiration.exception.listesVides", noms))
        }
        val total = config.nombreScenarios
        if (total > config.maxScenarios) {
            val limite = config.maxScenarios.toString()
            throw ExplorationException(translate("multiration.exception.tropDeScenarios", total.toString(), limite))
        }
    }

    private fun animal(reference: ReferenceEv, poids: Double, variables: List<SupplementalvariableP>): Animal {
        val poidsMetabolique = CalculMetabolique.poidsMetabolique(poids, reference, variables)
        val besoinStandard = CalculMetabolique.besoinEnergetiqueStandard(poids, reference, variables)
        val avecBesoins = reference.avecBesoinsCalcules(poids, poidsMetabolique, besoinStandard, variables)
        return Animal(avecBesoins, poids, poidsMetabolique, besoinStandard)
    }

    private suspend fun calculerScenario(
        id: String,
        combinaison: Int,
        animal: Animal,
        k: Double,
        config: ConfigurationExploration
    ): ScenarioExploration {
        val reference = animal.reference
        val besoinStandard = animal.besoinStandard
        val roles = config.roles
        val selection = config.selection(combinaison)
        var quantites = DoubleArray(roles.size)
        val rationId = genUUID()

        fun ration() = Ration(
            uuid = rationId,
            name = "Exploration $id",
            espece = reference.espece.label,
            alimentMutableList = selection.mapIndexedTo(mutableListOf()) { i, aliment ->
                AlimentRation(
                    aliment = aliment, quantite = quantites[i], refRation = rationId, refAlimUnif = aliment.uuid
                )
            }
        )

        fun resultat(statut: StatutScenario, message: String = "") = ScenarioExploration(
            id, combinaison, reference, animal.poids, k, besoinStandard, besoinStandard?.let { it * k },
            animal.poidsMetabolique, ration(), roles, energie = null, statut = statut, message = message
        )

        if (besoinStandard == null || besoinStandard <= 0.0) {
            val raison = reference.texteEnergieNonCalculee(animal.poids, config.variables)
                ?: translate("multiration.raison.sansBee")
            return resultat(StatutScenario.NON_CALCULABLE, raison)
        }
        // Null : le rôle qui complète l'énergie
        val cibles = roles.map { role ->
            if (role.estEnergie) null else config.cibles[role] ?: CibleExploration(role.nutrimentParDefaut)
        }

        /** Chaque rôle couvre à son tour le manque de son nutriment. Rend l'échec, null si tout est calculé. */
        suspend fun ajuster(matiereSecheKg: Double?, arrondir: Boolean): ScenarioExploration? {
            quantites = DoubleArray(roles.size)
            for ((i, role) in roles.withIndex()) {
                val aliment = selection[i]
                val cible = cibles[i]
                val nutriment = cible?.nutriment ?: NutrientMain.ENERGIE
                val besoin = if (cible == null) besoinStandard * k else {
                    val seuil = reference.obtenirNutrimentRef(nutriment, cible.niveau) ?: return resultat(
                        StatutScenario.CIBLE_ABSENTE,
                        translate(
                            "multiration.raison.sansSeuil", translate("multiration.niveau.${cible.niveau.name}"),
                            nomTraduitNutriment(nutriment), reference.nom
                        )
                    )
                    val absolu = calculerBesoinAbsolu(
                        seuil.quantite, seuil.uniteReq, besoinStandard, animal.poids, animal.poidsMetabolique,
                        matiereSecheKg
                    ) ?: return resultat(
                        StatutScenario.CIBLE_ABSENTE,
                        translate("multiration.raison.nonConvertible", nomTraduitNutriment(nutriment))
                    )
                    absolu * cible.facteur
                }
                var apport = 0.0
                for (j in 0 until i) {
                    if (quantites[j] > 0.0) apport += quantites[j] * teneur(selection[j], reference, nutriment) / 100.0
                }
                val manque = besoin - apport
                if (manque <= 1e-8 * maxOf(1.0, besoin)) continue
                val densite = teneur(aliment, reference, nutriment)
                if (densite <= 0.0) return resultat(
                    StatutScenario.NON_CALCULABLE,
                    translate(
                        "multiration.raison.sansNutriment", aliment.nom ?: aliment.uuid, nomTraduitNutriment(nutriment)
                    )
                )
                val exacte = manque * 100.0 / densite
                quantites[i] = if (!arrondir) exacte else arrondirAvecDoseMinimale(
                    aliment, exacte, config.doseMinimale[role] ?: role.doseParDefaut, fin = role.aPetitesDoses,
                    auSuperieur = config.arrondirAuSuperieur, pasManuel = config.pasArrondiManuel[role]
                )
            }
            return null
        }

        var matiereSecheKg: Double? = null
        if (cibles.any { it != null && reference.parMatiereSeche(it.nutriment, listOf(it.niveau)) }) {
            val inconnus = selection.filter { matiereSechePour100g(it) == null }.map { it.nom ?: it.uuid }.distinct()
            if (inconnus.isNotEmpty()) return resultat(
                StatutScenario.NON_CALCULABLE, translate("matiereSeche.humiditeInconnue", inconnus.joinToString())
            )
            // Avant l'arrondi : la matière sèche dépend des quantités qu'elle sert à calculer. Arrêt quand l'ingrédient
            // énergétique tombe à zéro : l'énergie est dépassée, et une cible hors de portée ferait monter les
            // quantités sans fin
            val (echec, obtenue) = stabiliserMatiereSeche(
                depart = 0.0,
                calculer = { kg -> ajuster(kg, arrondir = false) to ration().matiereSecheKg() }
            ) { (echec, kg) -> kg.takeIf { echec == null && quantites[roles.indexOf(RoleExploration.ENERGIE)] > 0.0 } }
            if (echec != null) return echec
            matiereSecheKg = obtenue
        }
        ajuster(matiereSecheKg, config.arrondir)?.let { return it }

        return reevaluerScenario(resultat(StatutScenario.NON_CALCULABLE), ration(), config)
    }

    /** Réévalue les quantités éditées sans les réajuster. */
    suspend fun reevaluerScenario(
        scenario: ScenarioExploration,
        rationFinale: Ration,
        config: ConfigurationExploration
    ): ScenarioExploration {
        val reference = scenario.reference
        val besoinStandard = scenario.besoinStandard
        val besoinTotal = scenario.besoinTotal
        if (besoinStandard == null || besoinTotal == null || besoinStandard <= 0.0) {
            return scenario.copy(ration = rationFinale, statut = StatutScenario.NON_CALCULABLE)
        }
        val nutrimentsEvalues = nutrimentsAvecSeuil(reference)
        val roles = rolesDesLignes(rationFinale, scenario.combinaison, config)
        // Seuls les aliments utilisés entrent dans l'analyse : un aliment à 0 g ne doit pas
        // rendre un nutriment « incomplet »
        val rationAnalysee = rationFinale.copy(
            alimentMutableList = rationFinale.alimentMutableList.filterTo(mutableListOf()) { it.quantite > 0.0 }
        )
        val etiquettes = nutrimentsEvalues.map { it.label } + NutrientMain.ENERGIE.label
        val valeurs =
            analyserValeursNutritionnellesRationSelective(rationAnalysee, etiquettes, equations, reference)
        val energie = valeurs[NutrientMain.ENERGIE.label]?.valeur ?: 0.0
        val ligneEnergie = rationFinale.alimentMutableList.getOrNull(roles.indexOf(RoleExploration.ENERGIE))

        // Conformité : mêmes règles que l'écran d'analyse (maladie exclue)
        val matiereSeche = rationAnalysee.matiereSecheKg()
        val manques = mutableListOf<String>()
        val nonRenseignes = mutableListOf<String>()
        for (nutriment in nutrimentsEvalues) {
            if (nutriment.label in config.besoinsIgnores) continue
            val nom = nomTraduitNutriment(nutriment)
            // Humidité d'un aliment inconnue : ce seuil n'est pas comparé, la ration n'est conforme que sous réserve
            if (matiereSeche == null && reference.parMatiereSeche(nutriment)) nonRenseignes += nom
            val valeur = valeurs[nutriment.label] ?: continue
            val conformite = calculerConformite(
                valeur, reference, besoinStandard, scenario.poids, scenario.poidsMetabolique, matiereSeche,
                besoinEnergetiqueCible = besoinTotal
            ) ?: continue
            val carence = conformite.status == ConformiteStatus.CARENCE
            if (config.ignorerOptimax && !carence && !conformite.isCritical) continue
            val niveau = when {
                carence -> if (conformite.isCritical) Reflevel.MIN else Reflevel.OPTIMIN
                else -> if (conformite.isCritical) Reflevel.MAX else Reflevel.OPTIMAX
            }
            val libelle = "$nom · ${translate("multiration.niveau.${niveau.name}")}"
            if (valeur.complete) manques += libelle else nonRenseignes += libelle
        }

        val statut = when {
            energie - besoinTotal > toleranceEnergie(ligneEnergie, reference, besoinTotal, config) ->
                StatutScenario.ENERGIE_DEPASSEE
            manques.isNotEmpty() -> StatutScenario.SEUILS_NON_RESPECTES
            nonRenseignes.isNotEmpty() -> StatutScenario.CONFORME_SOUS_RESERVE
            else -> StatutScenario.CONFORME
        }
        val message = when {
            statut != StatutScenario.ENERGIE_DEPASSEE -> ""
            (ligneEnergie?.quantite ?: 0.0) > 0.0 -> translate("multiration.message.energieDepassee")
            else -> translate("multiration.message.ingredientsDepassent")
        }
        return scenario.copy(
            ration = rationFinale, roles = roles, energie = energie, statut = statut, seuilsManques = manques,
            seuilsNonRenseignes = nonRenseignes, message = message, valeursNutritionnelles = valeurs
        )
    }

    /**
     * Rôle de chaque ligne d'une ration éditée, d'après la combinaison calculée : une suppression puis un réajout ne
     * doit pas changer le rôle d'un ingrédient entre l'enregistrement et le rechargement.
     */
    private fun rolesDesLignes(
        ration: Ration,
        combinaison: Int,
        config: ConfigurationExploration
    ): List<RoleExploration> {
        val restants = config.roles.zip(config.selection(combinaison)) { role, aliment -> role to aliment.uuid }
            .toMutableList()
        return ration.alimentMutableList.mapIndexed { i, ligne ->
            val index = restants.indexOfFirst { it.second == ligne.aliment?.uuid }
            if (index >= 0) restants.removeAt(index).first
            else RoleExploration.supplement("SUPPLEMENT_EDIT_" + (ligne.aliment?.uuid ?: "inconnu") + "_" + i)
        }
    }

    /**
     * Dépassement d'énergie accepté (kcal) : ½ pas d'arrondi de l'ingrédient énergétique, un pas arrondi au supérieur.
     */
    private suspend fun toleranceEnergie(
        ligne: AlimentRation?,
        reference: ReferenceEv,
        besoinTotal: Double,
        config: ConfigurationExploration
    ): Double {
        val aliment = ligne?.aliment
        if (!config.arrondir || aliment == null) return 1e-8 * maxOf(1.0, besoinTotal)
        val minimum = doseMinimaleEffective(aliment, config.doseMinimale[RoleExploration.ENERGIE] ?: 0.0)
        val pasNormal = pasImpose(aliment, config.pasArrondiManuel[RoleExploration.ENERGIE])
            ?: pasArrondi(aliment, ligne.quantite)
        val pas = maxOf(pasNormal, if (ligne.quantite <= minimum) minimum else 0.0)
        val part = if (config.arrondirAuSuperieur) 1.0 else 0.5
        return part * pas * teneur(aliment, reference, NutrientMain.ENERGIE) / 100.0
    }

    companion object {
        /** Ordre « du meilleur au moins bon » : statut, seuils manqués, écart énergétique. */
        private val ordreScenarios = compareBy<ScenarioExploration> { it.statut }
            .thenBy { it.seuilsManques.size }
            .thenBy { abs(it.ecartEnergie ?: Double.MAX_VALUE) }

        /** Regroupe les scénarios par case référentiel × poids × K et en déduit la zone. */
        fun construireCases(scenarios: List<ScenarioExploration>): List<CaseEquilibre> =
            scenarios.groupBy { Triple(it.reference.uuid, it.poids, it.k) }.values.map(::construireCase)
                .sortedWith(compareBy({ it.reference.nom }, { it.poids }, { it.k }))

        private fun construireCase(groupe: List<ScenarioExploration>): CaseEquilibre {
            fun nombre(statut: StatutScenario) = groupe.count { it.statut == statut }
            val conformes = nombre(StatutScenario.CONFORME)
            val sousReserve = nombre(StatutScenario.CONFORME_SOUS_RESERVE)
            val seuils = nombre(StatutScenario.SEUILS_NON_RESPECTES)
            val energie = nombre(StatutScenario.ENERGIE_DEPASSEE)
            val nonEvaluables = groupe.count { !it.statut.evaluable }
            return CaseEquilibre(
                reference = groupe.first().reference,
                poids = groupe.first().poids,
                k = groupe.first().k,
                // Des valeurs inconnues restent signalées au détail, sans retirer la case de la zone équilibrable. Sans
                // ration conforme, l'échec dominant nomme la zone (égalité : seuils, énergie)
                zone = when {
                    conformes + sousReserve > 0 -> ZoneEquilibre.EQUILIBRABLE
                    seuils >= energie && seuils >= nonEvaluables -> ZoneEquilibre.SEUILS_NON_RESPECTES
                    energie >= nonEvaluables -> ZoneEquilibre.ENERGIE_DEPASSEE
                    else -> ZoneEquilibre.NON_EVALUABLE
                },
                combinaisons = groupe.size,
                conformes = conformes,
                sousReserve = sousReserve,
                minSeuilsManques = groupe.filter { it.statut.evaluable }.minOfOrNull { it.seuilsManques.size },
                seuilsLimitants = groupe.flatMap { it.seuilsManques }.groupingBy { it }.eachCount().entries
                    .sortedByDescending { it.value }.take(3)
                    .joinToString(", ") { "${it.key} (${it.value}/${groupe.size})" },
                scenarios = groupe.sortedWith(ordreScenarios)
            )
        }
    }
}

/** Seuil dans la même unité absolue que l'apport ; les ratios restent sans conversion. */
fun seuilCourbeExploration(scenario: ScenarioExploration, nutriment: Nutrient, niveau: Reflevel): Double? =
    scenario.reference.seuilAbsolu(
        nutriment, niveau, scenario.besoinStandard, scenario.poids, scenario.poidsMetabolique,
        scenario.ration.matiereSecheKg()
    )

/** Valeur tracée dans les courbes : l'apport connu est utile même si incomplet. */
fun apportCourbeExploration(scenario: ScenarioExploration, nutriment: Nutrient): Double? =
    scenario.valeursNutritionnelles[nutriment.label]?.valeur

/** Un besoin ignoré ne déclenche ni ajustement ni obligation de remplir sa liste. */
fun rolesExplorationActifs(
    listes: Map<RoleExploration, List<AlimentEv>>,
    cibles: Map<RoleExploration, CibleExploration>,
    besoinsIgnores: Set<String>
): List<RoleExploration> = RoleExploration.ordonner(listes).filter {
    it.estEnergie || (cibles[it]?.nutriment ?: it.nutrimentParDefaut).label !in besoinsIgnores
}

/** Copie éditable indépendante du résultat, sans lien vers une consultation. */
fun copierRationExploration(ration: Ration): Ration {
    val id = genUUID()
    return ration.copy(
        uuid = id, idConsult = "", refRationParente = null,
        suppVarp = ration.suppVarp.toMutableList(),
        alimentMutableList = ration.alimentMutableList.filter { it.quantite > 0.0 }
            .mapTo(mutableListOf()) { it.copy(uuid = genUUID(), refRation = id) }
    )
}
