package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.Utils.LegacyV2Mappings
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/** Étiquette du journal technique de la reprise. */
internal const val JOURNAL_V2 = "LegacyV2Migration"

/** Fichier SQLite de VetNutri 2, lu sans jamais être modifié. Ouvrir un fichier absent le créerait. */
internal class BaseV2(fichier: File) : AutoCloseable {
    private val connexion: Connection

    init {
        Class.forName("org.sqlite.JDBC")
        connexion = DriverManager.getConnection("jdbc:sqlite:${fichier.absolutePath}")
    }

    /** Tables, par ordre alphabétique. */
    val tables: List<String> by lazy {
        lignes("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").mapNotNull { it.texte("name") }
    }

    override fun close() = connexion.close()

    /** Lignes de [sql], dont chaque « ? » est remplacé par un des [parametres]. */
    fun lignes(sql: String, vararg parametres: String): List<LigneV2> =
        connexion.prepareStatement(sql).use { requete ->
            parametres.forEachIndexed { i, parametre -> requete.setString(i + 1, parametre) }
            requete.executeQuery().use { resultat ->
                val noms = (1..resultat.metaData.columnCount).map(resultat.metaData::getColumnLabel)
                buildList {
                    while (resultat.next()) {
                        add(LigneV2(noms.withIndex().associate { (i, nom) -> nom to resultat.getObject(i + 1) }))
                    }
                }
            }
        }

    /** Comme [lignes] ; rien si la table n'a pas le format attendu, qui change d'une version à l'autre. */
    fun lignesOuVide(sql: String, vararg parametres: String): List<LigneV2> =
        lireOuNull(JOURNAL_V2, "Requête refusée ($sql)") { lignes(sql, *parametres) }.orEmpty()

    /** Vrai si [table] existe ; faux aussi quand le fichier n'est pas une base lisible. */
    fun contient(table: String): Boolean = lireOuNull(JOURNAL_V2, "Base illisible") { table in tables } ?: false

    /** Première table portant un des noms [candidats], sans tenir compte de la casse. */
    fun trouver(candidats: List<String>): String? =
        candidats.firstNotNullOfOrNull { nom -> tables.firstOrNull { it.equals(nom, ignoreCase = true) } }

    /** Colonnes de [table]. */
    fun colonnes(table: String): List<String> =
        lignesOuVide("PRAGMA table_info($table)").mapNotNull { it.texte("name") }

    /** Nombre de lignes de [table] ; 0 si elle n'existe pas. */
    fun compter(table: String?, condition: String = ""): Int =
        if (table == null || !contient(table)) 0
        else lignes("SELECT COUNT(*) AS nombre FROM $table $condition").first().entier("nombre") ?: 0

    /** Teneurs non nulles de l'aliment V2 [source], à enregistrer sous [aliment]. */
    fun teneurs(source: String, aliment: String): List<NutrientValueEntity> =
        LegacyV2Mappings.nutrientTableLabels.filterKeys(::contient).flatMap { (table, etiquettes) ->
            lignesOuVide("SELECT kind, value FROM $table WHERE reffood = ?", source).mapNotNull { ligne ->
                val etiquette = ligne.entier("kind")?.let(etiquettes::getOrNull) ?: return@mapNotNull null
                val valeur = ligne.reel("value")?.takeIf { it != 0.0 } ?: return@mapNotNull null
                NutrientValueEntity(refAliment = aliment, nutrientLabel = etiquette, value = valeur)
            }
        }
}

/**
 * Ligne d'une table V2. [texte], [entier] et [reel] veulent le nom exact d'une colonne ; les fonctions « parmi »
 * prennent la première colonne renseignée de plusieurs noms, qui ont changé avec les versions, sans tenir compte de
 * la casse.
 */
internal class LigneV2(val colonnes: Map<String, Any?>) {
    private val sansCasse by lazy(LazyThreadSafetyMode.NONE) { colonnes.mapKeys { it.key.lowercase() } }

    operator fun get(colonne: String): Any? = colonnes[colonne]
    fun texte(colonne: String): String? = this[colonne] as? String
    fun entier(colonne: String): Int? = (this[colonne] as? Number)?.toInt()
    fun reel(colonne: String): Double? = (this[colonne] as? Number)?.toDouble()

    private fun parmi(noms: Array<out String>): Any? = noms.firstNotNullOfOrNull { sansCasse[it.lowercase()] }

    fun texteParmi(vararg noms: String): String? = parmi(noms) as? String
    fun entierParmi(vararg noms: String): Int? = (parmi(noms) as? Number)?.toInt()
    fun reelParmi(vararg noms: String): Double? = (parmi(noms) as? Number)?.toDouble()

    /** Texte renseigné, ou nombre écrit ; un texte vide ou « null » ne compte pas. */
    fun renseigneParmi(vararg noms: String): String? = parmi(noms).renseigne()

    /** Liste écrite « a,b;c », avec ou sans crochets et guillemets. */
    fun listeParmi(vararg noms: String): List<String> =
        renseigneParmi(*noms).orEmpty().removePrefix("[").removeSuffix("]").split(',', ';')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            .distinct()

    /** Contenu de la ligne, pour le journal. */
    fun decrire(avecTypes: Boolean = false): String = colonnes.entries.joinToString { (colonne, valeur) ->
        "$colonne=$valeur" + if (avecTypes) "(${valeur?.javaClass?.simpleName})" else ""
    }
}

/** Valeur d'une colonne écrite en texte ; null si elle est vide ou vaut « null ». */
internal fun Any?.renseigne(): String? = when (this) {
    is String -> trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    is Number -> toString()
    else -> null
}
