package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Animaux d'un ancien fichier, et aliments de leurs rations. */
data class ImportResult(val animals: List<AnimalEvJson>, val foods: List<AlimentEvJson>)

/** Lecture des fichiers de VetNutri V2 et des premières versions : animaux, aliments, référentiels (.vbnr.json). */
object ImportUtils {
    private const val TAG = "ImportUtils"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        explicitNulls = false
    }

    /** Clés qui distinguent une fiche d'animal d'une fiche d'aliment. */
    private val CLES_ANIMAL =
        listOf("listWeight", "sex", "race", "dateNaiss", "nomProprio", "consultations", "list")
    private val CLES_ALIMENT =
        listOf("ingredients", "prix", "marque", "categoriePrix", "quantInt", "presentation")

    /** Nutriments qu'un aliment porte toujours, à 0 si le fichier ne les donne pas. */
    private val ESSENTIELS = listOf("PROTEINE", "LIPIDE", "HUMIDITE", "CENDRE", "ENA", "CELLULOSE")

    /** Autres noms du champ « value » d'une teneur. */
    private val CLES_VALEUR = listOf("val", "v", "valeur")
    private val NOMBRE = Regex("""[-+]?[0-9]*\.?[0-9]+(?:[eE][-+]?[0-9]+)?""")
    private val SEPARATEURS = Regex("""[\[\]"_\-\s.]""")

    /** Besoins écartés depuis le dernier [clearResolutionsProblematiques]. */
    private val besoinsEcartes = mutableListOf<String>()

    /** Oublie les besoins écartés des imports précédents. */
    fun clearResolutionsProblematiques() = besoinsEcartes.clear()

    /** Nutriments du fichier que l'application ne connaît pas : leurs besoins ne sont pas repris. */
    fun nutrimentsNonReconnus(): List<String> = besoinsEcartes.distinct()

    /** Animaux d'un ancien fichier (liste ou fiche seule) ; résultat vide si ce n'en est pas un. */
    fun importAnimalsFromJson(content: String): ImportResult {
        val racine = analyser(content)?.takeIf(::decritUnAnimal) ?: return ImportResult(emptyList(), emptyList())
        val animaux = decoder(AnimalEvJson.serializer(), normaliserEspeces(normaliserAliments(racine)))
        val aliments = animaux
            .flatMap { it.consultations.orEmpty() + it.list?.consultations.orEmpty() }
            .flatMap { it.rationList.values }
            .flatMap { ration -> ration.alimentList.map { it.alime } }
            .distinct()
        return ImportResult(animaux, aliments)
    }

    /** Aliments d'un ancien fichier (liste ou aliment seul) ; liste vide si ce n'en est pas un. */
    fun importFoodsFromJson(jsonContent: String): List<AlimentEvJson> {
        val racine = analyser(jsonContent)?.takeUnless(::decritUnAnimal) ?: return emptyList()
        return decoder(AlimentEvJson.serializer(), normaliserAliments(racine))
    }

    /** Élément JSON du texte ; null s'il est vide ou mal formé. */
    private fun analyser(contenu: String): JsonElement? =
        try {
            contenu.takeIf { it.isNotBlank() }?.let(json::parseToJsonElement)
        } catch (e: IllegalArgumentException) {
            AppLog.w(TAG, "JSON illisible : ${e.message}")
            null
        }

    /** Fiches de l'élément, liste ou fiche seule ; aucune si l'une d'elles est illisible. */
    private fun <T> decoder(serializer: KSerializer<T>, element: JsonElement): List<T> =
        try {
            if (element is JsonArray) json.decodeFromJsonElement(ListSerializer(serializer), element)
            else listOf(json.decodeFromJsonElement(serializer, element))
        } catch (e: IllegalArgumentException) {
            AppLog.e(TAG, e.message ?: "Fiche illisible", e)
            emptyList()
        }

    /** Vrai si la première fiche a plus de champs d'un animal que d'un aliment. */
    private fun decritUnAnimal(racine: JsonElement): Boolean {
        val fiche = (if (racine is JsonArray) racine.firstOrNull() else racine) as? JsonObject ?: return false
        return CLES_ANIMAL.count(fiche::containsKey) > CLES_ALIMENT.count(fiche::containsKey)
    }

    /** Met au format actuel les teneurs (« valMap ») et les espèces (« Especes ») des aliments, où qu'ils soient. */
    private fun normaliserAliments(element: JsonElement): JsonElement =
        when (element) {
            is JsonObject -> JsonObject(element.mapValues { (cle, valeur) ->
                when {
                    cle == "valMap" && valeur is JsonObject -> normaliserTeneurs(valeur)
                    cle == "Especes" && valeur is JsonArray -> especesEnEtiquettes(valeur, element["espece"])
                    else -> normaliserAliments(valeur)
                }
            })
            is JsonArray -> JsonArray(element.map(::normaliserAliments))
            else -> element
        }

    /** « vit_a », « [Vit. A] » → « VITA ». */
    private fun normaliserEtiquette(etiquette: String): String = etiquette.replace(SEPARATEURS, "").uppercase()

    private fun normaliserTeneurs(valMap: JsonObject): JsonObject {
        val teneurs = valMap.entries.associate { (cle, valeur) ->
            val etiquette = normaliserEtiquette(cle)
            etiquette to normaliserTeneur(etiquette, valeur)
        }
        return JsonObject(teneurs + (ESSENTIELS - teneurs.keys).associateWith { teneur(JsonPrimitive(0.0), it) })
    }

    /**
     * Teneur au format { value, nut }. Le fichier peut donner ce même objet, un nombre, un texte, une autre clé
     * ([CLES_VALEUR]) ou un objet plus profond, dont le premier nombre est retenu ; sans nombre, elle reste
     * telle quelle.
     */
    private fun normaliserTeneur(etiquette: String, valeur: JsonElement): JsonElement {
        val objet = valeur as? JsonObject
        objet?.get("value")?.let { value ->
            val nut = (objet["nut"] as? JsonPrimitive)?.contentOrNull
            return teneur(value, nut?.let(::normaliserEtiquette) ?: etiquette)
        }
        val nombre = nombre(valeur)
            ?: objet?.let { CLES_VALEUR.firstNotNullOfOrNull { cle -> nombre(it[cle]) } }
            ?: NOMBRE.find(valeur.toString())?.value?.toDoubleOrNull()
            ?: return valeur
        return teneur(JsonPrimitive(nombre), etiquette)
    }

    private fun teneur(value: JsonElement, nut: String) =
        JsonObject(mapOf("value" to value, "nut" to JsonPrimitive(nut)))

    private fun nombre(element: JsonElement?): Double? = (element as? JsonPrimitive)?.content?.toDoubleOrNull()

    /**
     * Espèces d'un aliment : les numéros deviennent des étiquettes, et eux seuls sont gardés dans une liste mêlée.
     * Une liste vide reçoit l'espèce unique [espece] de l'aliment, sauf 0.
     */
    private fun especesEnEtiquettes(especes: JsonArray, espece: JsonElement?): JsonArray {
        fun numero(element: JsonElement?) = (element as? JsonPrimitive)?.content?.toIntOrNull()
        val numeros =
            if (especes.isEmpty()) listOfNotNull(numero(espece)?.takeIf { it > 0 })
            else especes.mapNotNull(::numero)
        if (numeros.isEmpty()) return especes
        // Un numéro inconnu reste tel quel
        return JsonArray(numeros.map { JsonPrimitive(Espece.getFromString("$it")?.label ?: "$it") })
    }

    /** Remplace l'espèce des fiches par son identifiant, et le numéro de race par son nom. */
    private fun normaliserEspeces(element: JsonElement): JsonElement =
        when (element) {
            is JsonObject -> {
                val fiche = element.mapValues { normaliserEspeces(it.value) }.toMutableMap()
                val code = (element["espece"] as? JsonPrimitive)?.content
                // Un code inconnu reste tel quel : il n'est ni un chien ni un chat
                val espece = code?.let(Espece::getFromString)?.id ?: code
                if (espece != code) fiche["espece"] = JsonPrimitive(espece)
                (element["race"] as? JsonPrimitive)?.content
                    ?.let { race -> RaceCodeMapper.resolveRaceCode(espece, race) }
                    ?.let { fiche["race"] = JsonPrimitive(it) }
                JsonObject(fiche)
            }
            is JsonArray -> JsonArray(element.map(::normaliserEspeces))
            else -> element
        }

    /** Référentiels d'un fichier .vbnr.json, sans les enregistrer ; liste vide si ce n'en est pas un. */
    internal fun lireReferencesNutritionnelles(jsonContent: String): List<ReferenceEv> =
        analyser(jsonContent)?.let { LecteurReferentielsV2(besoinsEcartes).lire(it, jsonContent) }.orEmpty()

    /**
     * Importe les référentiels d'un fichier .vbnr.json et les enregistre, avec leurs équations et leurs références,
     * dans les dépôts donnés. Une fiche qui ne s'enregistre pas est journalisée et n'arrête pas les autres.
     */
    suspend fun importNutritionalRequirementsFromJson(
        jsonContent: String,
        referenceRepository: ReferenceEvRepositoryInterface? = null,
        equationRepository: EquationRepository? = null,
        biblioRefRepository: BiblioRefRepository? = null
    ): List<ReferenceEv> {
        val references = lireReferencesNutritionnelles(jsonContent)
        val equations = references.flatMap { it.obtenirToutesEquations() }
        // Les références bibliographiques d'abord, puis les équations : les suivants les citent
        if (biblioRefRepository != null) {
            val biblios = references.flatMap { it.getAllBiblioRefs() } + equations.map { it.bib }
            biblios.filter { it.uuid.isNotBlank() && it.firstAuthor.isNotBlank() }.distinct().forEach { biblio ->
                journaliserEchec("Référence ${biblio.firstAuthor}") {
                    when (biblioRefRepository.getBiblioRefById(biblio.uuid)) {
                        null -> biblioRefRepository.insertBiblioRef(biblio)
                        biblio -> Unit
                        else -> biblioRefRepository.updateBiblioRef(biblio)
                    }
                }
            }
        }
        if (equationRepository != null) {
            equations.filter { it.uuid.isNotBlank() && it.name.isNotBlank() }.distinct().forEach { equation ->
                journaliserEchec("Équation ${equation.name}") {
                    when (equationRepository.getEquationById(equation.uuid)) {
                        null -> equationRepository.saveEquation(equation)
                        equation -> Unit
                        else -> equationRepository.updateEquation(equation)
                    }
                }
            }
        }
        if (referenceRepository != null) {
            references.forEach { reference ->
                journaliserEchec("Référentiel ${reference.nom}") {
                    // Toujours réécrit : son égalité ne porte pas sur les seuils ni les coefficients
                    if (referenceRepository.getReferenceEvById(reference.uuid) == null) {
                        referenceRepository.saveReferenceEv(reference)
                    } else referenceRepository.updateReferenceEv(reference)
                }
            }
        }
        return references
    }

    private inline fun journaliserEchec(fiche: String, enregistrer: () -> Unit) {
        try {
            enregistrer()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "$fiche non enregistré : ${e.message}")
        }
    }
}
