package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** Une matière première saisie. NaN : champ illisible, null : champ vide. */
data class MatiereSaisie(
    val aliment: AlimentEv,
    val min: Double? = null,
    val max: Double? = null,
    val cible: Double? = null,
    val prix: Double? = null,
    /** Étape d'incorporation ; null (ou étape disparue) : la première. */
    val etapeId: String? = null
) {
    val nom: String
        get() = aliment.nom ?: aliment.uuid

    val valable: Boolean
        get() = listOf(min, max, cible, prix).all { it == null || (it.isFinite() && it >= 0.0) } &&
            (min ?: 0.0) <= (max ?: 100.0) && (max ?: 100.0) <= 100.0 && (cible ?: 0.0) <= 100.0
}

/** Saisie de l'écran de fabrication d'un aliment complet. */
data class ParametresFabrication(
    /** Animaux à nourrir : seuls l'espèce, les référentiels, la grille et les seuils ignorés servent. */
    val animaux: ParametresExploration = ParametresExploration(),
    val matieres: List<MatiereSaisie> = emptyList(),
    val procede: ProcedeFabrication = procedeType(ProcedeType.CROQUETTES),
    val cinetiques: List<CinetiqueNutriment> = CinetiqueNutriment.PAR_DEFAUT,
    val mode: ModeFormule = ModeFormule.PROCHE_RECETTE,
    val energie: ModeEnergie = ModeEnergie.EQUATION_COMPLET,
    val margeSecurite: Double = 0.0,
    val tailleLot: Double = 100.0,
    val conservation: ConservationProduit = ConservationProduit(),
    val contaminationDepart: Double = AnalyseBacteries.CONTAMINATION_PROPOSEE
)

/** Rang de l'étape où entre une matière. */
fun ParametresFabrication.rangEtape(m: MatiereSaisie): Int =
    procede.etapes.indexOfFirst { it.id == m.etapeId }.coerceAtLeast(0)

/** Saisie prête à calculer, avec les [references] de la base et les fiches complètes des [aliments], par identifiant. */
internal fun ParametresFabrication.configuration(
    references: List<ReferenceEv>, aliments: Map<String, AlimentEv>
): ConfigurationFabrication {
    val (poids, k) = grilleExploration(animaux)
    return ConfigurationFabrication(
        references = references.filter { it.espece.memeEspece(animaux.espece) && it.uuid in animaux.referenceIds },
        poids = poids.orEmpty(),
        coefficientsK = k.orEmpty(),
        matieres = matieres.map { m ->
            MatierePremiere(
                aliment = aliments[m.aliment.uuid] ?: m.aliment,
                minPct = m.min ?: 0.0,
                maxPct = m.max ?: 100.0,
                ciblePct = m.cible,
                prixKg = m.prix,
                etape = rangEtape(m)
            )
        },
        procede = procede,
        cinetiques = cinetiques,
        mode = mode,
        energie = energie,
        margeSecurite = margeSecurite,
        tailleLot = tailleLot,
        besoinsIgnores = animaux.besoinsIgnores,
        ignorerOptimax = animaux.ignorerOptimax,
        conservation = conservation,
        contaminationDepart = contaminationDepart,
        variables = variablesSupplementaires(animaux.variables)
    )
}

/**
 * Étape d'incorporation proposée : une graisse ou une huile se met à l'enrobage quand il y en a un
 * (trop de matière grasse empêche l'expansion à l'extrusion), le reste au début.
 */
fun etapeProposee(aliment: AlimentEv, etapes: List<EtapeFabrication>): String? =
    (etapes.firstOrNull { it.type == TypeEtape.ENROBAGE }.takeIf { aliment.estGras } ?: etapes.firstOrNull())?.id

private val AlimentEv.estGras: Boolean
    get() = (valMap[NutrientMain.LIPIDE]?.value ?: 0.0) >= 80.0

/** Une [MatiereSaisie] enregistrée ; null : champ vide ou illisible. */
@Serializable
data class MatiereJson(
    val alimentId: String,
    val min: Double? = null,
    val max: Double? = null,
    val cible: Double? = null,
    val prix: Double? = null,
    val etapeId: String? = null
)

/** Une [EtapeFabrication] enregistrée. */
@Serializable
data class EtapeJson(
    val id: String,
    val type: String,
    val nom: String = "",
    val consigne: Double? = null,
    val montee: Double? = null,
    val duree: Double? = null,
    val inertie: Double? = null,
    val humiditeSortie: Double? = null,
    /** Absent d'un ancien enregistrement : produit homogène, comme il a été calculé. */
    val retard: Double? = 1.0,
    val tempsCongelation: Double? = null
)

/** Une [MesureTemperature] enregistrée. */
@Serializable
data class MesureJson(val temps: Double, val temperature: Double)

/** Une [CinetiqueNutriment] enregistrée. */
@Serializable
data class CinetiqueJson(
    val nutriment: String,
    val dReference: Double? = null,
    val temperatureReference: Double? = null,
    val z: Double? = null,
    val perteExtrusion: Double? = null,
    val fiabilite: String = FiabiliteCinetique.SAISIE.name,
    val active: Boolean = true,
    val biblioRefId: String? = null,
    val note: String = "",
    val modePerte: String = ModePerte.CALCULEE.name,
    val perteTotale: Double? = null,
    val pertesEtapes: Map<String, Double> = emptyMap(),
    val pertePressage: Double? = 0.0
)

/**
 * Fabrication enregistrée dans la même table que les explorations (MULTI_RATION_EXPLORATIONS, JSON
 * libre) : [nature] les distingue, et chaque écran ne montre que les siennes.
 */
@Serializable
data class FabricationJson(
    val nature: String = NATURE,
    val version: Int = 1,
    val espece: String = "CHIEN",
    val referenceIds: List<String> = emptyList(),
    val poidsDe: String = "5",
    val poidsA: String = "30",
    val poidsPas: String = "5",
    val kDe: String = "0.8",
    val kA: String = "1.2",
    val kPas: String = "0.1",
    val besoinsIgnores: Set<String> = emptySet(),
    val ignorerOptimax: Boolean = true,
    val matieres: List<MatiereJson> = emptyList(),
    val temperatureInitiale: Double? = 20.0,
    val etapes: List<EtapeJson> = emptyList(),
    val mesures: List<MesureJson> = emptyList(),
    val etapeMesures: String? = null,
    val cinetiques: List<CinetiqueJson> = emptyList(),
    val mode: String = ModeFormule.PROCHE_RECETTE.name,
    val energie: String = ModeEnergie.EQUATION_COMPLET.name,
    val margeSecurite: Double? = 0.0,
    val tailleLot: Double? = 100.0,
    /** Absents d'un ancien enregistrement : jugé à la sortie de l'usine, comme il a été calculé. */
    val conservationMois: Double? = 0.0,
    val conservationTemperature: Double? = ConservationProduit.TEMPERATURE_REFERENCE,
    val contaminationDepart: Double? = AnalyseBacteries.CONTAMINATION_PROPOSEE,
    val variables: Map<String, Double> = emptyMap()
) {
    /** Texte à enregistrer. */
    fun versJson(): String = jsonStocke.encodeToString(serializer(), this)

    companion object {
        const val NATURE = "FABRICATION"

        /** Lit un texte de [versJson] ; lance [SerializationException] s'il n'est pas lisible. */
        fun depuisJson(json: String): FabricationJson = jsonStocke.decodeFromString(serializer(), json)

        /** Une fabrication, et non une configuration d'exploration des rations. */
        fun estFabrication(exploration: ExplorationEnregistree): Boolean =
            try {
                jsonStocke.decodeFromString(NatureJson.serializer(), exploration.configurationJson).nature == NATURE
            } catch (e: SerializationException) {
                false
            }
    }
}

/** Le seul champ à lire pour reconnaître une [FabricationJson]. */
@Serializable
private data class NatureJson(val nature: String = "")

/** Un nombre illisible (NaN) s'enregistre comme un champ vide : le JSON ne connaît pas NaN. */
private fun Double?.fini(): Double? = this?.takeIf { it.isFinite() }

/** L'inverse de [fini] : un champ obligatoire enregistré vide redevient illisible. */
private fun Double?.ouIllisible(): Double = this ?: Double.NaN

/** Valeur de l'énumération qui porte ce [nom] ; null s'il n'existe pas (enregistrement d'une autre version). */
private inline fun <reified E : Enum<E>> enumDe(nom: String): E? = enumValues<E>().firstOrNull { it.name == nom }

/** Saisie → enregistrement. */
fun ParametresFabrication.versJson(): FabricationJson =
    FabricationJson(
        espece = animaux.espece.name,
        referenceIds = animaux.referenceIds.toList(),
        poidsDe = animaux.poidsDe, poidsA = animaux.poidsA, poidsPas = animaux.poidsPas,
        kDe = animaux.kDe, kA = animaux.kA, kPas = animaux.kPas,
        besoinsIgnores = animaux.besoinsIgnores,
        ignorerOptimax = animaux.ignorerOptimax,
        matieres = matieres.map {
            MatiereJson(
                it.aliment.uuid, it.min.fini(), it.max.fini(), it.cible.fini(), it.prix.fini(), it.etapeId
            )
        },
        temperatureInitiale = procede.temperatureInitiale.fini(),
        etapes = procede.etapes.map {
            EtapeJson(
                it.id, it.type.name, it.nom, it.consigne.fini(), it.montee.fini(), it.duree.fini(), it.inertie.fini(),
                it.humiditeSortie.fini(), it.retard.fini(), it.tempsCongelation.fini()
            )
        },
        mesures = procede.mesures.map { MesureJson(it.temps, it.temperature) },
        etapeMesures = procede.etapeMesures,
        cinetiques = cinetiques.map {
            CinetiqueJson(
                nutriment = it.nutriment,
                dReference = it.dReference.fini(),
                temperatureReference = it.temperatureReference.fini(),
                z = it.z.fini(),
                perteExtrusion = it.perteExtrusion.fini(),
                fiabilite = it.fiabilite.name,
                active = it.active,
                biblioRefId = it.biblioRefId,
                note = it.note,
                modePerte = it.mode.name,
                perteTotale = it.perteTotale.fini(),
                pertesEtapes = it.pertesEtapes.filterValues { v -> v.isFinite() },
                pertePressage = it.pertePressage.fini()
            )
        },
        mode = mode.name,
        energie = energie.name,
        margeSecurite = margeSecurite.fini(),
        tailleLot = tailleLot.fini(),
        conservationMois = conservation.mois.fini(),
        conservationTemperature = conservation.temperature.fini(),
        contaminationDepart = contaminationDepart.fini(),
        variables = animaux.variables.triees()
    )

/**
 * JSON enregistré → saisie. Renvoie aussi le nombre de référentiels et d'aliments introuvables
 * dans la base actuelle, qui sont ignorés.
 */
fun FabricationJson.versParametres(
    aliments: Map<String, AlimentEv>, referencesConnues: Set<String>
): Triple<ParametresFabrication, Int, Int> {
    val references = referenceIds.filter { it in referencesConnues }.toSet()
    val trouvees = matieres.mapNotNull { m ->
        aliments[m.alimentId]?.let { MatiereSaisie(it, m.min, m.max, m.cible, m.prix, m.etapeId) }
    }
    val defaut = ParametresFabrication()
    val parametres = ParametresFabrication(
        animaux = ParametresExploration(
            espece = Espece.depuisCode(espece),
            referenceIds = references,
            poidsDe = poidsDe, poidsA = poidsA, poidsPas = poidsPas,
            kDe = kDe, kA = kA, kPas = kPas,
            besoinsIgnores = besoinsIgnores,
            ignorerOptimax = ignorerOptimax,
            variables = variables
        ),
        matieres = trouvees,
        procede = ProcedeFabrication(
            temperatureInitiale.ouIllisible(),
            etapes.mapNotNull { e ->
                EtapeFabrication(
                    e.id.ifBlank { genUUID() }, enumDe<TypeEtape>(e.type) ?: return@mapNotNull null, e.nom,
                    e.consigne.ouIllisible(), e.montee.ouIllisible(), e.duree.ouIllisible(), e.inertie.ouIllisible(),
                    e.humiditeSortie, e.retard.ouIllisible(), e.tempsCongelation
                )
            },
            mesures.map { MesureTemperature(it.temps, it.temperature) },
            etapeMesures
        ),
        cinetiques = cinetiques.map { c ->
            CinetiqueNutriment(
                nutriment = c.nutriment,
                dReference = c.dReference,
                temperatureReference = c.temperatureReference.ouIllisible(),
                z = c.z.ouIllisible(),
                perteExtrusion = c.perteExtrusion.ouIllisible(),
                fiabilite = enumDe<FiabiliteCinetique>(c.fiabilite) ?: FiabiliteCinetique.SAISIE,
                active = c.active,
                biblioRefId = c.biblioRefId,
                note = c.note,
                mode = enumDe<ModePerte>(c.modePerte) ?: ModePerte.CALCULEE,
                perteTotale = c.perteTotale,
                pertesEtapes = c.pertesEtapes,
                pertePressage = c.pertePressage.ouIllisible()
            )
        },
        mode = enumDe<ModeFormule>(mode) ?: defaut.mode,
        energie = enumDe<ModeEnergie>(energie) ?: defaut.energie,
        margeSecurite = margeSecurite.ouIllisible(),
        tailleLot = tailleLot.ouIllisible(),
        conservation = ConservationProduit(conservationMois.ouIllisible(), conservationTemperature.ouIllisible()),
        contaminationDepart = contaminationDepart.ouIllisible()
    )
    return Triple(parametres, referenceIds.size - references.size, matieres.size - trouvees.size)
}
