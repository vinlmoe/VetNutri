package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.AlimentBiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Utils.LegacyV2Mappings

/** Date donnée à l'aliment dont seule une copie de ration a été retrouvée. */
private const val DATE_ALIMENT_COPIE = "2021-12-20"

private val COLONNES_ALIMENT = arrayOf("reffood", "idFood", "UUID", "refAlim", "foodId")
private val COLONNES_ESPECE = arrayOf("specie", "espece", "categorie", "specieRef", "value")

/** Vrai si la table FOOD contient aussi les aliments des rations, copies des aliments de base. */
internal fun BaseV2.rangeAlimentsDesRations(): Boolean =
    colonnes("FOOD").any { it.equals("RefRation", ignoreCase = true) }

/** Condition SQL qui ne garde de la table FOOD que les aliments de base. */
internal fun BaseV2.conditionAlimentsDeBase(): String =
    if (rangeAlimentsDesRations()) "WHERE (RefRation IS NULL OR RefRation = '')" else ""

/** Aliment [uuid] décrit par une copie de ration, qui n'a ni version, ni base d'origine, ni conditionnement. */
internal fun LigneV2.aliment(uuid: String) = FoodEntity(
    uuid = uuid,
    groupAlim = entier("groupAlim") ?: 0,
    typeAlim = entier("typeAlim") ?: 0,
    ingredients = texte("ingredients").orEmpty(),
    price = reel("price") ?: 0.0,
    categPrice = texte("categPrice").orEmpty(),
    brand = texte("brand").orEmpty(),
    gamme = texte("gamme").orEmpty(),
    cont = "",
    unitPres = entier("unitPres") ?: 0,
    quantityPres = reel("quantityPres") ?: 0.0,
    version = 1,
    date = DATE_ALIMENT_COPIE,
    nameDef = texte("nameDef").orEmpty(),
    consistent = 1,
    deprecated = 0,
    DataB = "",
    name = texte("nameDef")
)

/** Aliments de [v2] (Data-Food.db) et leurs liens avec les références bibliographiques. */
internal class ImportAlimentsV2(private val v2: BaseV2, private val reprise: RepriseV2) {
    private val foodDao = reprise.base.foodDao()
    private val nutrientValueDao = reprise.base.nutrientValueDao()

    /** Reprend les aliments absents de l'application ; rend les couples (aliment, référence) à relier ensuite. */
    suspend fun importer(): List<Pair<String, String>> {
        reprise.journal("Tables Data-Food.db: ${v2.tables.joinToString()}")
        if (!v2.contient("FOOD")) return emptyList()
        reprise.journal("Colonnes FOOD: ${v2.colonnes("FOOD").joinToString()}")
        reprise.journal("Colonne RefRation présente: ${v2.rangeAlimentsDesRations()}")
        val lignes = v2.lignes("SELECT * FROM FOOD ${v2.conditionAlimentsDeBase()}")
        reprise.journal("${lignes.size} aliments base trouvés")

        val especes = especes()
        val indications = indications()
        val noms = nomsFrancais("NAMEFOOD") + nomsFrancais("NAME")
        val presents = foodDao.getAllFoodIds().mapTo(HashSet()) { it.lowercase() }
        val liens = LinkedHashSet<Pair<String, String>>()
        lignes.forEach { l ->
            reprise.essayer({ "Aliment ${l["UUID"]}" }) {
                val uuid = l.texte("UUID") ?: return@essayer
                if (uuid.lowercase() in presents) {
                    reprise.aliments.ecartes++
                    return@essayer
                }
                foodDao.insertFood(
                    l.aliment(uuid).copy(
                        cont = l.texteParmi("cont", "presentation").orEmpty(),
                        version = l.entierParmi("version") ?: 1,
                        date = l.texteParmi("date").orEmpty(),
                        consistent = l.entier("consistent") ?: 1,
                        deprecated = l.entier("deprecated") ?: 0,
                        DataB = l.texte("DataB").orEmpty(),
                        name = noms[uuid] ?: l.texte("nameDef"),
                        lastUpdateDate = l.texteParmi("lastUpdateDate", "dateMaj", "last_update_date"),
                        imageRef = l.texteParmi("imageRef", "image", "imagePath"),
                        especesJson = especes[uuid]?.joinToString(","),
                        indicationsJson = indications[uuid]?.joinToString(",")
                    )
                )
                reprise.aliments.repris++
                l.listeParmi("refBiblio", "biblioRef", "biblioRefId", "bibRef", "bib_ref", "bibliography")
                    .mapTo(liens) { uuid to it }
                val teneurs = v2.teneurs(source = uuid, aliment = uuid)
                if (teneurs.isNotEmpty()) nutrientValueDao.insertNutrientValues(teneurs)
            }
        }
        reprise.journal("Aliments importés: ${reprise.aliments.repris}, ignorés: ${reprise.aliments.ecartes}")
        return liens.toList()
    }

    /** Espèces de chaque aliment, écrites en nombre ou en texte selon la version. */
    private suspend fun especes(): Map<String, List<String>> =
        parAliment("ESPECE", "ESPECE pré-chargée", exemples = 5) { l ->
            val numero = l.entierParmi(*COLONNES_ESPECE) ?: l.texteParmi(*COLONNES_ESPECE)?.toIntOrNull()
            numero?.let(LegacyV2Mappings.speciesLabels::get)
        }

    private suspend fun indications(): Map<String, List<String>> =
        parAliment("INDICATION", "INDICATION pré-chargée") { l ->
            l.entierParmi("indication", "indic", "indicRef", "value", "indicValue")
                ?.let(AlimIndic::byCoef)?.takeIf { it != AlimIndic.AUTRE }?.name
        }

    /** Valeurs de [table] par aliment, lues en une fois ; rien si la table manque. [exemples] : lignes journalisées. */
    private suspend fun parAliment(
        table: String, intitule: String, exemples: Int = 0, valeur: (LigneV2) -> String?
    ): Map<String, List<String>> {
        if (!v2.contient(table)) return emptyMap()
        reprise.journal("Colonnes $table: ${v2.colonnes(table).joinToString()}")
        val lignes = v2.lignesOuVide("SELECT * FROM $table")
        lignes.take(exemples).forEachIndexed { i, l -> reprise.journal("  $table[$i]: ${l.decrire(avecTypes = true)}") }
        val valeurs = lignes.mapNotNull { l ->
            val aliment = l.texteParmi(*COLONNES_ALIMENT) ?: return@mapNotNull null
            valeur(l)?.let { aliment to it }
        }.groupBy({ it.first }, { it.second })
        reprise.journal("$intitule: ${valeurs.size} aliments")
        return valeurs
    }

    /** Nom français de chaque aliment dans [table] : le premier si elle en a plusieurs. */
    private fun nomsFrancais(table: String): Map<String, String> {
        if (!v2.contient(table)) return emptyMap()
        val noms = HashMap<String, String>()
        v2.lignesOuVide("SELECT reffood AS aliment, value AS nom FROM $table WHERE lang = 'FR'").forEach { l ->
            val aliment = l.texte("aliment") ?: return@forEach
            l["nom"]?.let { noms.putIfAbsent(aliment, it.toString()) }
        }
        return noms
    }
}

/** Relie les aliments aux références, une fois les deux repris ; un lien vers un élément absent est une erreur. */
internal suspend fun RepriseV2.relierBiblios(liens: List<Pair<String, String>>) {
    if (liens.isEmpty()) {
        journal("Aucun lien aliment-bibliographie détecté dans Data-Food.db")
        return
    }
    val aliments = base.foodDao().getAllFoodIds().toSet()
    val biblios = base.biblioRefDao().getAllBiblioRefs().mapTo(HashSet()) { it.uuid }
    val (valides, perdus) = liens.partition { (aliment, biblio) -> aliment in aliments && biblio in biblios }
    perdus.mapTo(erreurs) { (aliment, biblio) -> "Lien aliment-bibliographie non résolu: $aliment -> $biblio" }
    base.alimentBiblioRefDao().insertAll(valides.map { AlimentBiblioRefEntity(it.first, it.second) })
    journal("Liens aliment-bibliographie importés: ${valides.size}, non résolus: ${perdus.size}")
}
