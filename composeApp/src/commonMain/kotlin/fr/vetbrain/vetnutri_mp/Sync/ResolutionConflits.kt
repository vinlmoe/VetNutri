package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Data.TroupeauJson
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.lireDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** Ce que l'utilisateur décide d'un conflit. */
enum class ChoixConflit {
    /** La version enregistrée reste ; l'autre est abandonnée (seconde ration supprimée). */
    GARDER,
    /** La version écartée remplace la version enregistrée. */
    REPRENDRE,
    /** Les deux rations restent dans la consultation. */
    GARDER_LES_DEUX
}

/** Un champ dans les deux versions, en texte lisible. */
data class DifferenceDeChamp(val libelle: String, val actuelle: String, val ecartee: String)

/** Champs qui se choisissent ensemble ([colonnes]), avec ceux qui diffèrent. */
data class ChoixDeChamps(val colonnes: Set<String>, val differences: List<DifferenceDeChamp>)

/** Aliment ou variable dans les deux rations ; null : absent de cette version. */
data class LigneDeRation(val libelle: String, val actuelle: String?, val ecartee: String?) {
    val differe: Boolean get() = actuelle != ecartee
}

/** Où en est un conflit au moment où il est affiché. */
enum class EtatConflit {
    A_TRANCHER,
    /** Plus aucune différence : quelqu'un a déjà choisi, ou saisi la même chose. */
    IDENTIQUES,
    /** La fiche (ou l'une des deux rations) a été supprimée depuis. */
    DISPARUE,
    /** Rien à choisir : une information. */
    INFORMATION
}

/** Ce que montre l'écran d'un conflit. */
data class DetailConflit(
        val etat: EtatConflit,
        val champs: List<ChoixDeChamps> = emptyList(),
        /** Ration composée des deux côtés : la composition des deux, ligne à ligne. */
        val composition: List<LigneDeRation> = emptyList()
)

/**
 * Conflits montrés à l'utilisateur et application de son choix, sur les lignes de l'appareil
 * (applications installées) ou de l'espace en ligne (version web).
 */
object ResolutionConflits {

    /** Colonnes que personne ne saisit : une différence n'y est pas un choix. */
    private val TECHNIQUES = setOf(
            "updatedAt", "updatedAtEpochMs", "createdAt", "lastUsed", "usageCount", "lastUpdateDate", "version",
            "jsonbinId"
    )

    /** Les deux versions du conflit [c], telles que les [lignes] sont maintenant. */
    suspend fun detail(c: ConflitSync, lignes: LignesLisibles): DetailConflit = when {
        c.type == TypeConflit.RATION_DOUBLE && c.copie != null -> detailRation(c, c.copie, lignes)
        c.champs.isEmpty() -> DetailConflit(EtatConflit.INFORMATION)
        else -> detailChamps(c, lignes)
    }

    private suspend fun detailChamps(c: ConflitSync, lignes: LignesLisibles): DetailConflit {
        val actuelle = lignes.lire(c.table, c.cle) ?: return DetailConflit(EtatConflit.DISPARUE)
        val ecartee = ligneEcartee(c) ?: return DetailConflit(EtatConflit.DISPARUE)
        val groupes = c.champs.map { Fusion.colonnesLiees(c.table, it, ecartee) }.distinct()
        val champs = groupes.mapNotNull { groupe ->
            val differences = differences(c.table, groupe, actuelle, ecartee, lignes)
            if (differences.isEmpty()) null else ChoixDeChamps(groupe, differences)
        }
        return DetailConflit(if (champs.isEmpty()) EtatConflit.IDENTIQUES else EtatConflit.A_TRANCHER, champs)
    }

    private suspend fun detailRation(c: ConflitSync, cleCopie: String, lignes: LignesLisibles): DetailConflit {
        val actuelle = lignes.lire(c.table, c.cle) ?: return DetailConflit(EtatConflit.DISPARUE)
        val copie = lignes.lire(c.table, cleCopie) ?: return DetailConflit(EtatConflit.DISPARUE)
        val reglages = Fusion.reglagesDeBloc(c.table) + "description"
        val differences = differences(c.table, reglages, actuelle, copie, lignes)
        val cote1 = composition(c.table, actuelle, lignes)
        val cote2 = composition(c.table, copie, lignes)
        val composition = (cote1.keys + cote2.keys).map { (table, element) ->
            LigneDeRation(libelleElement(table, element, lignes), cote1[table to element], cote2[table to element])
        }
        val identiques = differences.isEmpty() && composition.none { it.differe }
        return DetailConflit(
                if (identiques) EtatConflit.IDENTIQUES else EtatConflit.A_TRANCHER,
                if (differences.isEmpty()) emptyList() else listOf(ChoixDeChamps(reglages, differences)),
                composition
        )
    }

    private suspend fun differences(
            table: String,
            colonnes: Collection<String>,
            actuelle: JsonObject,
            ecartee: JsonObject,
            lignes: LignesLisibles
    ): List<DifferenceDeChamp> = colonnes
            .filter { it !in TECHNIQUES && !Fusion.memeValeur(table, it, actuelle[it], ecartee[it]) }
            .map {
                DifferenceDeChamp(
                        libelleChamp(table, it), valeur(table, it, actuelle, lignes), valeur(table, it, ecartee, lignes)
                )
            }

    /** Quantité de chaque aliment et valeur de chaque variable de la ration ou de la recette. */
    private suspend fun composition(
            table: String,
            racine: JsonObject,
            lignes: LignesLisibles
    ): Map<Pair<String, String>, String> {
        val id = racine.texte("uuid") ?: return emptyMap()
        val resultat = LinkedHashMap<Pair<String, String>, String>()
        for ((enfant, colonne) in Fusion.lignesDeBloc(table)) for (l in lignes.lireEnfants(enfant, colonne, id)) {
            val variable = l.texte("variableKind")
            val cle = enfant to (variable ?: l.texte("refAlimUnif") ?: l.texte("uuid").orEmpty())
            val nombre = l.texte(if (variable != null) "value" else "quantity")?.toDoubleOrNull() ?: 0.0
            resultat[cle] = nombreLisible(nombre) + if (variable != null) "" else " g"
        }
        return resultat
    }

    private suspend fun libelleElement(table: String, element: String, lignes: LignesLisibles): String =
            if (table == "RATION_SUPPLEMENTAL_VARIABLES") {
                VariableKind.entries.firstOrNull { it.name == element || it.label == element || it.variable == element }
                        ?.translateEnum() ?: element
            } else nomDe("FOOD", element, lignes)

    /** Fiche en conflit et fiches dont elle dépend : « Consultation du 01/12/2026 · Rex ». */
    suspend fun titre(c: ConflitSync, lignes: LignesLisibles): String {
        val parties = mutableListOf<String>()
        var table = c.table
        var ligne = lignes.lire(c.table, c.cle) ?: ligneEcartee(c)
        while (ligne != null) {
            parties += nomDeFiche(table, ligne)
            val parent = Fusion.parent(table, ligne) ?: break
            table = parent.table
            ligne = lignes.lire(parent.table, parent.cle)
        }
        return parties.joinToString(" · ").ifBlank { translate("sync.table.${c.table}") }
    }

    private fun nomDeFiche(table: String, ligne: JsonObject): String {
        val libelle = LibellesSync.libelle(table, ligne).orEmpty()
        val nom = lireDate(libelle)?.enTexte() ?: libelle
        return when (table) {
            "ANIMALS" -> nom
            "CONSULTATIONS", "WEIGHT", "RATIONS", "RECETTES" -> {
                // « Ration A » plutôt que « Ration « Ration A » ».
                val genre = translate("sync.fiche.$table", "").takeWhile { it.isLetter() }
                if (genre.isNotEmpty() && nom.startsWith(genre, ignoreCase = true)) nom
                else translate("sync.fiche.$table", nom)
            }
            else -> translate("sync.table.$table") + if (nom.isEmpty()) "" else " — $nom"
        }
    }

    private fun ligneEcartee(c: ConflitSync): JsonObject? = c.ligneEcartee?.let { json(it) } as? JsonObject

    private val LIBELLES = mapOf(
            "nom" to "animal.name", "name" to "animal.name", "nameDef" to "animal.name", "nomLibre" to "animal.name",
            "label" to "animal.name", "displayName" to "animal.name", "title" to "animal.name",
            "dead" to "animal.dead", "id" to "animal.id", "sexId" to "animal.sex",
            "specieId" to "animal.species", "espece" to "animal.species", "specie" to "animal.species",
            "ownerName" to "animal.owner", "birthdate" to "animal.birthDate",
            "race" to "animal.breed", "summary" to "animal.summary",
            "examExerciseId" to "animal.examExerciseId", "description" to "animal.description",
            "date" to "consultation.date", "objectConsult" to "consultation.objective",
            "observation" to "consultation.observation",
            "cRendu" to "consultation.report", "weight" to "animal.weight",
            "poids" to "animal.weight", "WEIGHT.value" to "animal.weight",
            "idealWeight" to "consultation.idealWeight", "water" to "consultation.water",
            "bodyFat" to "consultation.bodyFat",
            "BCS" to "consultation.bcs", "MCS" to "consultation.mcs", "nLittle" to "variable.nom.LitterSize",
            "k1Value" to "consultation.edit.coef.k1_fallback", "k2Value" to "consultation.edit.coef.k2_fallback",
            "k3Value" to "consultation.edit.coef.k3_fallback", "k4Value" to "consultation.edit.coef.k4_fallback",
            "k5Value" to "consultation.edit.coef.k5_fallback",
            "coefficientAjustement" to "ration.coefficientAdjustLabel",
            "referenceGeneraleId" to "consultation.edit.ref.general_subtitle",
            "referencesMaladiesJson" to "consultation.edit.ref.disease_subtitle",
            "keywordsJson" to "consultation.edit.keywords.section_title",
            "prescriptionAnamnese" to "documents.valeur.anamnese",
            "prescriptionExamenClinique" to "documents.valeur.examenClinique",
            "prescriptionFacteurNutritionnelClef" to "documents.valeur.facteurCle",
            "prescriptionSelectedConseilIdsJson" to "documents.valeur.conseils",
            "prescriptionLocalHtmlSectionsJson" to "calculationTabs.customAdviceTab",
            "prescriptionSelectedRationIdsJson" to "animalDetail.prescription.rationsTitle",
            "typeConsultation" to "evolutive.typeSectionTitle", "profilEvolutif" to "evolutive.profileLabel",
            "coef" to "ration.coefficient", "actual" to "ration.currentName",
            "brand" to "food_edit.field.brand", "gamme" to "food_edit.field.gamme", "price" to "food_edit.field.price",
            "ingredients" to "food_edit.field.ingredients", "value" to "consultation.edit.var.value_label"
    )

    /** Nutriment ou critère choisi pour un coefficient de la consultation (`k1Id`…). */
    private val COLONNE_COEFFICIENT = Regex("k([1-5])Id")

    /** Nom du champ dans l'interface ; à défaut, celui de la colonne. */
    internal fun libelleChamp(table: String, colonne: String): String {
        (LIBELLES["$table.$colonne"] ?: LIBELLES[colonne])?.let { return translate(it) }
        COLONNE_COEFFICIENT.matchEntire(colonne)?.let { return translate("sync.champ.choixK", it.groupValues[1]) }
        val cle = "sync.champ.$colonne"
        return translate(cle).takeIf { it != cle } ?: colonne
    }

    private val BOOLEENS = setOf(
            "dead", "exam", "actual", "etapeEvolutive", "recette", "deprecated", "isActive", "isTemplate", "maladie"
    )
    private val DATES = setOf("birthdate", "date")
    private val EN_KG = setOf("weight", "idealWeight", "poids", "pAdult", "WEIGHT.value")
    private val ESPECES = setOf("specieId", "espece", "specie")

    private suspend fun valeur(table: String, colonne: String, ligne: JsonObject, lignes: LignesLisibles): String {
        val p = (ligne[colonne] as? JsonPrimitive)?.takeIf { it !is JsonNull }
        val texte = p?.contentOrNull?.trim().orEmpty()
        if (p == null || texte.isEmpty()) return translate("commun.vide")
        return when {
            colonne in BOOLEENS -> {
                val vrai = p.booleanOrNull ?: (texte.toDoubleOrNull() != 0.0)
                translate(if (vrai) "sync.valeur.oui" else "sync.valeur.non")
            }
            colonne == "sexId" ->
                Sex.entries.firstOrNull { it.id == texte.toIntOrNull() }?.translateEnum()
                        ?: translate("animal.sexNotSpecified")
            colonne in ESPECES -> Espece.depuisCode(texte).takeIf { it != Espece.INCONNUE }?.translateEnum() ?: texte
            colonne in DATES -> lireDate(texte)?.enTexte() ?: texte
            colonne == "typeConsultation" -> TypeConsultation.fromName(texte).translateEnum()
            colonne == "profilEvolutif" -> ProfilEvolutif.fromName(texte)?.translateEnum() ?: texte
            colonne == "referenceGeneraleId" -> nomDe("REFERENCE_EV", texte, lignes)
            colonne == "referencesMaladiesJson" -> noms("REFERENCE_EV", texte.split(","), lignes)
            colonne == "keywordsJson" -> noms("CONSULTATION_KEYWORDS", texte.split(","), lignes)
            colonne == "prescriptionSelectedConseilIdsJson" -> noms("HTML_SECTIONS", identifiants(texte), lignes)
            colonne == "prescriptionSelectedRationIdsJson" -> noms("RATIONS", identifiants(texte), lignes)
            colonne == "refRationParente" -> nomDe("RATIONS", texte, lignes)
            colonne == "herdTypesJson" -> TroupeauJson.typesDepuisJson(texte).orEmpty()
                    .joinToString(", ") { "${it.nom.ifBlank { translate("troupeau.groupeSansNom") }} (${it.nombre})" }
                    .ifEmpty { translate("troupeau.troupeauGroupe") }
            colonne.endsWith("Json") ->
                (json(texte) as? JsonArray)?.let { translate("sync.valeur.elements", it.size.toString()) }
                        ?: translate("sync.valeur.contenu")
            !p.isString ->
                texte.toDoubleOrNull()
                        ?.let { nombreLisible(it) + if (colonne in EN_KG || "$table.$colonne" in EN_KG) " kg" else "" }
                        ?: texte
            else -> texte
        }
    }

    private fun json(texte: String) = try {
        Json.parseToJsonElement(texte)
    } catch (e: IllegalArgumentException) {
        AppLog.d("ResolutionConflits", "Contenu illisible : ${e.message}")
        null
    }

    private fun identifiants(texte: String): List<String> =
            (json(texte) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: texte.split(",")

    private suspend fun noms(table: String, ids: List<String>, lignes: LignesLisibles): String =
            ids.map { it.trim() }.filter { it.isNotEmpty() }.map { nomDe(table, it, lignes) }
                    .joinToString(", ").ifEmpty { translate("commun.vide") }

    private suspend fun nomDe(table: String, id: String, lignes: LignesLisibles): String =
            LibellesSync.libelle(table, lignes.lire(table, CleSync.simple(id))) ?: translate("sync.valeur.introuvable")

    /**
     * Applique le [choix] sur les lignes telles qu'elles sont maintenant. [colonnes] : champs dont
     * la version écartée est reprise. Une fiche supprimée depuis n'est pas recréée.
     */
    suspend fun trancher(c: ConflitSync, choix: ChoixConflit, colonnes: Set<String>, lignes: LignesModifiables) {
        val copie = c.copie
        if (c.type == TypeConflit.RATION_DOUBLE && copie != null) {
            if (choix != ChoixConflit.GARDER_LES_DEUX) {
                trancherRation(c, copie, reprendre = choix == ChoixConflit.REPRENDRE, lignes)
            }
            return
        }
        if (choix != ChoixConflit.REPRENDRE || colonnes.isEmpty()) return
        val actuelle = lignes.lire(c.table, c.cle) ?: return
        val ecartee = ligneEcartee(c) ?: return
        val voulue = JsonObject(actuelle + ecartee.filterKeys { it in colonnes })
        if (!Fusion.memeLigne(c.table, actuelle, voulue)) lignes.ecrire(c.table, voulue)
    }

    private suspend fun trancherRation(
            c: ConflitSync,
            cleCopie: String,
            reprendre: Boolean,
            lignes: LignesModifiables
    ) {
        val originale = CleLigne(c.table, c.cle)
        val copie = CleLigne(c.table, cleCopie)
        // L'une des deux a été supprimée depuis : celle qui reste est la bonne.
        val avant = bloc(originale, lignes) ?: return
        val seconde = bloc(copie, lignes) ?: return
        if (reprendre) {
            val voulues = Fusion.reprendreComposition(originale, copie, avant + seconde) { genUUID() } ?: return
            for (k in avant.keys) if (k !in voulues) lignes.supprimer(k.table, k.cle)
            for ((k, l) in voulues) {
                if (avant[k]?.let { Fusion.memeLigne(k.table, it, l) } != true) lignes.ecrire(k.table, l)
            }
        }
        // Étapes de plan ajoutées depuis à la seconde ration : elles suivent la ration gardée.
        val idCopie = seconde.getValue(copie).texte("uuid")
        val consultation = avant.getValue(originale).texte("idConsult")
        if (idCopie != null && consultation != null) {
            for (r in lignes.lireEnfants("RATIONS", "idConsult", consultation)) {
                if (r.texte("refRationParente") == idCopie) {
                    lignes.ecrire(
                            "RATIONS",
                            JsonObject(r + ("refRationParente" to avant.getValue(originale).getValue("uuid")))
                    )
                }
            }
        }
        for (k in seconde.keys) if (k != copie) lignes.supprimer(k.table, k.cle)
        lignes.supprimer(copie.table, copie.cle)
    }

    /** La ration (ou recette) et ses lignes ; null si elle n'existe plus. */
    private suspend fun bloc(racine: CleLigne, lignes: LignesLisibles): Lignes? {
        val principale = lignes.lire(racine.table, racine.cle) ?: return null
        val id = principale.texte("uuid") ?: return null
        return linkedMapOf(racine to principale) + lignes.lignesDuBloc(racine.table, id)
    }
}

/** Lignes rattachées à la ration ou à la recette [id] de la table [racine]. */
internal suspend fun LignesLisibles.lignesDuBloc(racine: String, id: String): Lignes {
    val resultat = LinkedHashMap<CleLigne, JsonObject>()
    for ((table, colonne) in Fusion.lignesDeBloc(racine)) {
        for (l in lireEnfants(table, colonne, id)) resultat[CleLigne(table, CleSync.deLigne(table, l))] = l
    }
    return resultat
}
