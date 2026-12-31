package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** Configuration d'exploration multiration enregistrée en base (table MULTI_RATION_EXPLORATIONS). */
data class ExplorationEnregistree(
    val uuid: String,
    val nom: String,
    /** Nom de l'enum Espece (CHIEN, CHAT...). */
    val espece: String,
    val configurationJson: String,
    val updatedAt: Long
)

/** Cible d'un rôle, par label de nutriment et nom de niveau (Reflevel). */
@Serializable
data class CibleExplorationJson(val nutriment: String, val niveau: String, val facteur: Double)

/**
 * Contenu JSON d'une configuration : identifiants seulement (référentiels, aliments), pour rester
 * valable quand le catalogue évolue. Les rôles sont indexés par le nom de RoleExploration.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ConfigurationExplorationJson(
    val version: Int = 1,
    val espece: String = "CHIEN",
    val referenceIds: List<String> = emptyList(),
    val poidsDe: String = "5",
    val poidsA: String = "30",
    val poidsPas: String = "5",
    val kDe: String = "0.8",
    val kA: String = "1.2",
    val kPas: String = "0.1",
    val listes: Map<String, List<String>> = emptyMap(),
    val cibles: Map<String, CibleExplorationJson> = emptyMap(),
    val doseMinimale: Map<String, Double> = emptyMap(),
    val pasArrondiManuel: Map<String, Double> = emptyMap(),
    val arrondir: Boolean = true,
    val ignorerOptimax: Boolean = true,
    val maxScenarios: String = "2000",
    val besoinsIgnores: Set<String> = emptySet(),
    val arrondirAuSuperieur: Boolean = false,
    val corrections: List<CorrectionRationExploration> = emptyList(),
    /** Écrit seulement s'il est rempli : le texte d'une configuration identifie ses corrections. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val variables: Map<String, Double> = emptyMap()
) {
    fun versJson(): String = jsonStocke.encodeToString(serializer(), this)

    companion object {
        fun depuisJson(json: String): ConfigurationExplorationJson = jsonStocke.decodeFromString(serializer(), json)
    }
}

/** Paramètres saisis par l'utilisateur (texte pour les champs numériques). */
data class ParametresExploration(
    /** Espèce explorée : seuls ses référentiels généraux sont proposés. */
    val espece: Espece = Espece.CHIEN,
    val referenceIds: Set<String> = emptySet(),
    val poidsDe: String = "5",
    val poidsA: String = "30",
    val poidsPas: String = "5",
    val kDe: String = "0.8",
    val kA: String = "1.2",
    val kPas: String = "0.1",
    val listes: Map<RoleExploration, List<AlimentEv>> = RoleExploration.entries.associateWith { emptyList() },
    val cibles: Map<RoleExploration, CibleExploration> = ciblesParDefaut(),
    val doseMinimale: Map<RoleExploration, Double> = dosesParDefaut(),
    val pasArrondiManuel: Map<RoleExploration, Double> = pasParDefaut(),
    val arrondir: Boolean = true,
    val ignorerOptimax: Boolean = true,
    val maxScenarios: String = "2000",
    val besoinsIgnores: Set<String> = emptySet(),
    val arrondirAuSuperieur: Boolean = false,
    /** Variables des équations des référentiels choisis, par nom court (« wG », « AW »). */
    val variables: Map<String, Double> = emptyMap()
)

/** Variables que les équations d'énergie et de besoin des référentiels choisis demandent, hors poids. */
fun ParametresExploration.variablesDemandees(references: List<ReferenceEv>): List<VariableKind> {
    val noms = references.filter { it.uuid in referenceIds }.flatMap { variablesEquationsTroupeau(it) }.toSet()
    return VariableKind.entries.filter { it.label in noms }
}

/** Saisie absente sans laquelle l'énergie d'un référentiel choisi n'est pas calculable ; null si rien ne manque. */
fun ParametresExploration.texteVariablesManquantes(references: List<ReferenceEv>): String? {
    val supplementaires = variablesSupplementaires(variables)
    return references.filter { it.uuid in referenceIds }
        .flatMap { BesoinsCalcules.energieNonCalculee(it, 1.0, supplementaires) }.flatMap { it.manquantes }
        .mapNotNull(VariableKind::parNom).filter { it !in BesoinsCalcules.calculees }.distinct()
        .takeIf { it.isNotEmpty() }?.joinToString { translate("variable.nom.${it.name}") }
        ?.let { translate("multiration.probleme.variables", it) }
}

/** Grilles de poids et de K saisies ; null pour un intervalle illisible ou vide. */
fun grilleExploration(p: ParametresExploration): Pair<List<Double>?, List<Double>?> {
    fun nombre(texte: String): Double = texte.enNombre() ?: Double.NaN
    fun intervalle(de: String, a: String, pas: String): List<Double>? =
        try {
            intervalleExploration(nombre(de), nombre(a), nombre(pas))
        } catch (_: ExplorationException) {
            null
        }
    return intervalle(p.poidsDe, p.poidsA, p.poidsPas) to intervalle(p.kDe, p.kA, p.kPas)
}

/** Ordre fixe : deux saisies identiques s'enregistrent sous le même texte, quel que soit l'ordre de frappe. */
internal fun Map<String, Double>.triees(): Map<String, Double> = entries.sortedBy { it.key }.associate { it.toPair() }

/** Paramètres → JSON enregistré (identifiants seulement). */
fun ParametresExploration.versJson(): ConfigurationExplorationJson = ConfigurationExplorationJson(
    espece = espece.name,
    referenceIds = referenceIds.toList(),
    poidsDe = poidsDe,
    poidsA = poidsA,
    poidsPas = poidsPas,
    kDe = kDe,
    kA = kA,
    kPas = kPas,
    listes = listes.entries.associate { (role, liste) -> role.name to liste.map { it.uuid } },
    cibles = cibles.entries.associate { (role, cible) ->
        role.name to CibleExplorationJson(cible.nutriment.label, cible.niveau.name, cible.facteur)
    },
    doseMinimale = doseMinimale.mapKeys { (role, _) -> role.name },
    pasArrondiManuel = pasArrondiManuel.mapKeys { (role, _) -> role.name },
    arrondir = arrondir,
    ignorerOptimax = ignorerOptimax,
    maxScenarios = maxScenarios,
    besoinsIgnores = besoinsIgnores,
    arrondirAuSuperieur = arrondirAuSuperieur,
    variables = variables.triees()
)

/**
 * JSON enregistré → paramètres. Les référentiels et aliments absents du catalogue actuel
 * sont ignorés et renvoyés dans la liste des éléments introuvables.
 */
fun ConfigurationExplorationJson.versParametres(
    aliments: Map<String, AlimentEv>,
    referencesConnues: Set<String>
): Pair<ParametresExploration, List<String>> {
    val manquants = mutableListOf<String>()
    val roles = RoleExploration.entries +
        listes.keys.filter { it.startsWith("SUPPLEMENT_") }.map { RoleExploration.supplement(it) }
    val references = referenceIds.filter { it in referencesConnues }
    if (references.size < referenceIds.size) {
        manquants += translate("multiration.manque.referentiels", "${referenceIds.size - references.size}")
    }
    val alimentsParRole = roles.associateWith { role ->
        val ids = listes[role.name].orEmpty()
        val trouves = ids.mapNotNull { aliments[it] }
        if (trouves.size < ids.size) {
            manquants += translate("multiration.manque.aliments", "${ids.size - trouves.size}", role.libelle)
        }
        trouves
    }
    val pasDesRoles = pasParDefaut(roles)
    return ParametresExploration(
        espece = Espece.depuisCode(espece),
        referenceIds = references.toSet(),
        poidsDe = poidsDe,
        poidsA = poidsA,
        poidsPas = poidsPas,
        kDe = kDe,
        kA = kA,
        kPas = kPas,
        listes = alimentsParRole,
        cibles = ciblesParDefaut(roles).mapValues { (role, parDefaut) ->
            val cible = cibles[role.name] ?: return@mapValues parDefaut
            CibleExploration(
                nutriment = NutrientResolver.AllNutrientResolver(cible.nutriment) ?: parDefaut.nutriment,
                niveau = Reflevel.entries.find { it.name == cible.niveau } ?: parDefaut.niveau,
                facteur = cible.facteur
            )
        },
        doseMinimale = dosesParDefaut(roles).mapValues { (role, parDefaut) -> doseMinimale[role.name] ?: parDefaut },
        pasArrondiManuel = roles.mapNotNull { role ->
            (pasArrondiManuel[role.name] ?: pasDesRoles[role])?.let { role to it }
        }.toMap(),
        arrondir = arrondir,
        ignorerOptimax = ignorerOptimax,
        maxScenarios = maxScenarios,
        besoinsIgnores = besoinsIgnores,
        arrondirAuSuperieur = arrondirAuSuperieur,
        variables = variables
    ) to manquants
}

/** Quantité corrigée à la main (g). */
@Serializable
data class LigneCorrectionExploration(val alimentId: String, val quantite: Double)

/** Ration corrigée d'un scénario, propre à une configuration et un profil, jamais à un animal/une consultation. */
@Serializable
data class CorrectionRationExploration(
    /** Texte JSON de la configuration, sans ses corrections. */
    val configuration: String,
    val cleScenario: String,
    val aliments: List<LigneCorrectionExploration>
)

/** Ce qui désigne un scénario d'un calcul à l'autre : référentiel, poids, K et combinaison. */
fun cleScenarioExploration(s: ScenarioExploration): String =
    listOf(s.reference.uuid, s.poids.toString(), s.k.toString(), s.combinaison.toString()).joinToString("|")

/** Remplace les rations corrigées à la main pour cette configuration, et réévalue leurs scénarios. */
suspend fun appliquerCorrectionsExploration(
    resultat: ResultatExploration,
    configuration: String,
    corrections: List<CorrectionRationExploration>,
    aliments: Map<String, AlimentEv>,
    explorateur: ExplorateurMultiration
): ResultatExploration {
    val parCle = corrections.filter { it.configuration == configuration }.associateBy { it.cleScenario }
    val scenarios = resultat.scenarios.map { scenario ->
        val correction = parCle[cleScenarioExploration(scenario)] ?: return@map scenario
        val lignes = correction.aliments.mapTo(mutableListOf()) { ligne ->
            val aliment = aliments[ligne.alimentId]
                ?: throw ExplorationException(translate("multiration.exception.correctionIntrouvable", ligne.alimentId))
            if (!ligne.quantite.isFinite() || ligne.quantite < 0.0)
                throw ExplorationException(translate("multiration.exception.correctionInvalide", aliment.nom.orEmpty()))
            AlimentRation(
                aliment = aliment, quantite = ligne.quantite, refRation = scenario.ration.uuid,
                refAlimUnif = aliment.uuid
            )
        }
        explorateur.reevaluerScenario(
            scenario, scenario.ration.copy(alimentMutableList = lignes), resultat.configuration
        )
    }
    return resultat.copy(scenarios = scenarios, cases = ExplorateurMultiration.construireCases(scenarios))
}
