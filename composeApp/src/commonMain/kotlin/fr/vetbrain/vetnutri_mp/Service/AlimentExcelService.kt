package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentExcelRow
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ValeurInconnue
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.DataB
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/** Nombre de lignes citées dans le message d'une colonne aux valeurs ignorées. */
private const val LIGNES_CITEES = 10

/** Marque d'ordre des octets, que les tableurs écrivent en tête d'un fichier UTF-8. */
private const val BOM = "\uFEFF"

/** Unité d'une colonne de nutriment : « CA (g/kg) », « Thiamine (B1) (mg) ». */
private val UNITE = Regex("""\(([^)]*)\)""")

/** Aliments ↔ tableur : une ligne par aliment, en CSV à points-virgules. */
class AlimentExcelService {

    /**
     * Aliments lus, messages à montrer (lignes refusées, valeurs ignorées, lignes sans nom) et valeurs des colonnes
     * dont le nutriment est inconnu.
     */
    data class ImportResult(
        val aliments: List<AlimentEv>,
        val errors: List<String>,
        val inconnues: List<ValeurInconnue> = emptyList()
    )

    /** Une ligne d'en-têtes, puis une ligne par aliment ; les nutriments sont donnés pour 100 g. */
    fun exportToCsv(aliments: List<AlimentEv>): String {
        val entetes = COLONNES_GENERALES + AlimentExcelRow.ALL_NUTRIENTS.map {
            "$it (${AlimentExcelRow.nutrimentExact(it)?.ue?.displayName.orEmpty()})"
        }
        val lignes = aliments.map { ligneCsv(AlimentExcelRow.fromAlimentEv(it)) }
        return (listOf(entetes.joinToString(";")) + lignes).joinToString("\n")
    }

    /** Cellules dans l'ordre de [COLONNES_GENERALES], puis une par nutriment. */
    private fun ligneCsv(row: AlimentExcelRow): String {
        val generales = listOf(
            row.uuid,
            row.nom,
            row.brand,
            row.gamme,
            row.ingredients,
            row.groupAlim,
            row.typeAliment,
            row.contEnum,
            row.price?.toString(),
            row.categPrice,
            row.quantInt?.toString(),
            row.consistent.toString(),
            row.deprecated.toString(),
            row.lastUpdateDate ?: aujourdhui().toString(),
            row.dataB,
            row.especes,
            AlimentExcelRow.encodeEnergieParEspece(row.energieParEspece),
            row.indications,
            row.rationUUID,
            row.biblioRefsJson
        ).map { Csv.champ(it.orEmpty()) }
        val nutriments = AlimentExcelRow.ALL_NUTRIENTS.map { row.nutriments[it]?.toString().orEmpty() }
        return (generales + nutriments).joinToString(";")
    }

    /**
     * Lit les aliments de [csvContent], une ligne refusée n'arrêtant pas les autres. [dataB] : base de données
     * donnée à tous les aliments ; null pour garder celle du fichier.
     */
    fun importFromCsv(csvContent: String, dataB: String? = null): ImportResult {
        // Cellules sans espaces autour, ni l'apostrophe posée à l'export (Csv.neutraliser)
        val lignes = Csv.lignes(csvContent.removePrefix(BOM)).map { ligne ->
            ligne.map { Csv.retirerNeutralisation(it.trim()) }
        }
        if (lignes.isEmpty()) return ImportResult(emptyList(), listOf(translate("csvAliments.vide")))

        val colonnes = ColonnesAliments(lignes.first().map { it.removePrefix(BOM).trim() })
        val baseImposee = dataB?.ifBlank { null }?.let(::codeBase)
        val aliments = mutableListOf<AlimentEv>()
        val inconnues = mutableListOf<ValeurInconnue>()
        val erreurs = mutableListOf<String>()
        val sansNom = mutableListOf<String>()
        val ignorees = linkedMapOf<String, MutableList<ValeurIgnoree>>()

        lignes.drop(1).forEachIndexed { index, valeurs ->
            // Un tableur exporte ses lignes vides en « ;;;;… » : ce ne sont pas des aliments
            if (valeurs.all { it.isEmpty() }) return@forEachIndexed
            val numero = index + 2
            try {
                val row = colonnes.lire(valeurs, numero, baseImposee, ignorees)
                // Seules des colonnes recopiées (marque, groupe, type) sont remplies : ce n'est pas un aliment
                if (row.nom == null) sansNom += translate("csvAliments.ligneSansNom", "$numero")
                else {
                    aliments += AlimentExcelRow.toAlimentEv(row)
                    inconnues += colonnes.valeursInconnues(valeurs, row.uuid)
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w("AlimentExcelService", "Ligne $numero refusée : ${e.message}", e)
                erreurs += translate("csvAliments.erreurLigne", "$numero", e.messageLisible())
            }
        }
        return ImportResult(aliments, erreurs + messagesValeursIgnorees(ignorees) + sansNom, inconnues)
    }

    /** Un message par colonne : « 12 % » ou « < 0,1 » n'est pas un nombre, la valeur manque à l'aliment. */
    private fun messagesValeursIgnorees(ignorees: Map<String, List<ValeurIgnoree>>): List<String> =
        ignorees.map { (colonne, valeurs) ->
            val lignes = valeurs.take(LIGNES_CITEES).joinToString(", ") { it.ligne.toString() } +
                if (valeurs.size > LIGNES_CITEES) "…" else ""
            val exemple = valeurs.first().texte.take(30)
            if (valeurs.size == 1) {
                translate("csvAliments.valeurIgnoree", colonne, exemple, lignes)
            } else {
                translate("csvAliments.valeursIgnorees", colonne, "${valeurs.size}", lignes, exemple)
            }
        }

    companion object {
        /** Colonnes du fichier avant celles des nutriments (en français : format du fichier). */
        val COLONNES_GENERALES = listOf(
            "UUID",
            "Nom",
            "Marque",
            "Gamme",
            "Ingrédients",
            "Groupe Alimentaire",
            "Type Aliment",
            "Conditionnement",
            "Prix",
            "Catégorie Prix",
            "Quantité Interne",
            "Consistant",
            "Obsolète",
            "Date dernière mise à jour",
            "Données Base",
            "Espèces",
            "Énergie par Espèce",
            "Indications",
            "UUID Ration",
            "Bibliographie"
        )
    }
}

/** Valeur de nutriment qui n'est pas un nombre, et sa ligne dans le fichier. */
private class ValeurIgnoree(val ligne: Int, val texte: String)

/** Rôle de chaque colonne d'un fichier, établi une fois sur sa ligne d'en-têtes. */
private class ColonnesAliments(private val entetes: List<String>) {

    /**
     * Colonne d'un nutriment ; [inconnu] : celui à créer si l'application ne le connaît pas. [certaine] : le fichier
     * désigne bien un nutriment, un texte y est une erreur.
     */
    private class ColonneNutriment(
        val position: Int,
        val entete: String,
        val libelle: String,
        val inconnu: CustomNutrient?,
        val parKg: Boolean,
        val certaine: Boolean
    ) {
        /** Valeur pour 100 g ; null si [texte] n'est pas un nombre. Une unité « …/kg » est convertie. */
        fun valeur(texte: String): Double? = texte.enNombre()?.let { if (parKg) it / 10.0 else it }
    }

    private val parNom = entetes.withIndex().associate { it.value to it.index }
    private val parNomSimplifie = entetes.withIndex().associate { simplifier(it.value) to it.index }

    // Ces en-têtes varient d'un tableur à l'autre ; les autres colonnes générales sont lues à leur nom exact.
    // « ï»¿ » : marque d'ordre des octets d'un fichier UTF-8 relu dans un autre encodage.
    private val uuid = colonne("UUID", "ï»¿UUID")
    private val nom = colonne("Nom", "Name")
    private val marque = colonne("Marque", "Brand", "Fabricant")
    private val gamme = colonne("Gamme", "Range")
    private val ingredients = colonne("Ingrédients")
    private val quantite = colonne("Quantité Interne")
    private val dateMaj = colonne("Date dernière mise à jour", "Date mise à jour", "Date MAJ")
    private val base = colonne("Données Base", "DataB", "Base de données")
    private val especes = colonne("Espèces")
    private val energies = colonne("Énergie par Espèce")

    /** Nutriments par nom affiché dans la langue courante, sans ses parenthèses ; un nom ambigu n'y est pas. */
    private val parNomAffiche: Map<String, Nutrient> by lazy {
        AlimentExcelRow.ALL_NUTRIENTS.mapNotNull(AlimentExcelRow::nutrimentExact)
            .groupBy { simplifier(nomTraduitNutriment(it).substringBefore("(")) }
            .filterValues { it.size == 1 }.mapValues { it.value.single() }
    }

    private val nutriments: List<ColonneNutriment> = run {
        val generales = setOf(uuid, nom, marque, gamme, ingredients, quantite, dateMaj, base, especes, energies)
        entetes.indices.filter { it !in generales && entetes[it] !in AlimentExcelService.COLONNES_GENERALES }
            .mapNotNull(::colonneNutriment)
    }

    private fun colonne(vararg noms: String): Int? = noms.firstNotNullOfOrNull { parNomSimplifie[simplifier(it)] }

    /** « CA (g/kg) » : libellé, puis unité entre parenthèses ; null si la colonne n'est pas un nutriment. */
    private fun colonneNutriment(position: Int): ColonneNutriment? {
        val entete = entetes[position]
        val libelle = entete.substringBefore("(").trim()
        if (libelle.isEmpty() || libelle.uppercase() in COLONNES_SANS_NUTRIMENT) return null
        val nutriment = AlimentExcelRow.getNutrientFromLabel(libelle) ?: parNomAffiche[simplifier(libelle)]
        val parentheses = UNITE.findAll(entete).map { it.groupValues[1] }.toList()
        val unite = parentheses.lastOrNull()
        val inconnu = if (nutriment == null) nutrimentACreer(libelle, unite) else null
        return ColonneNutriment(
            position = position,
            entete = entete,
            libelle = (nutriment ?: inconnu)?.label ?: return null,
            inconnu = inconnu,
            parKg = parentheses.any { it.contains("/kg", ignoreCase = true) },
            certaine = unite != null || nutriment != null
        )
    }

    /** « mg » de « mg/kg » ; une unité que l'application ne connaît pas devient le gramme. */
    private fun nutrimentACreer(libelle: String, unite: String?): CustomNutrient {
        val nutriment = CustomNutrient.fromRaw(libelle, unite.orEmpty().substringBefore('/'))
        return if (UnitEnum.fromDisplayName(nutriment.unite) == UnitEnum.NO) CustomNutrient.fromRaw(libelle)
        else nutriment
    }

    /** Valeurs d'une ligne, celle de l'[aliment], dans les colonnes dont le nutriment est inconnu. */
    fun valeursInconnues(valeurs: List<String>, aliment: String): List<ValeurInconnue> =
        nutriments.mapNotNull { colonne ->
            val nutriment = colonne.inconnu ?: return@mapNotNull null
            colonne.valeur(valeurs[colonne.position])?.let { ValeurInconnue(nutriment, aliment, it) }
        }

    /** Aliment d'une ligne ; les valeurs qui ne sont pas des nombres sont ajoutées à [ignorees], par colonne. */
    fun lire(
        valeurs: List<String>,
        numero: Int,
        baseImposee: String?,
        ignorees: MutableMap<String, MutableList<ValeurIgnoree>>
    ): AlimentExcelRow {
        require(valeurs.size == entetes.size) {
            translate("csvAliments.colonnesIncorrectes", "${entetes.size}", "${valeurs.size}")
        }
        fun valeur(position: Int?): String? = position?.let { valeurs[it] }?.ifBlank { null }
        fun valeur(entete: String): String? = valeur(parNom[entete])

        return AlimentExcelRow(
            uuid = valeur(uuid) ?: genUUID(),
            nom = valeur(nom),
            brand = valeur(marque),
            gamme = valeur(gamme),
            ingredients = valeur(ingredients),
            groupAlim = valeur("Groupe Alimentaire"),
            typeAliment = valeur("Type Aliment"),
            contEnum = valeur("Conditionnement"),
            price = valeur("Prix")?.enNombre(),
            categPrice = valeur("Catégorie Prix"),
            quantInt = valeur(quantite)?.enNombre(),
            consistent = valeur("Consistant")?.toBooleanStrictOrNull() ?: false,
            deprecated = valeur("Obsolète")?.toBooleanStrictOrNull() ?: false,
            dataB = baseImposee ?: valeur(base)?.let(::codeBase),
            especes = valeur(especes),
            indications = valeur("Indications"),
            rationUUID = valeur("UUID Ration"),
            lastUpdateDate = valeur(dateMaj) ?: aujourdhui().toString(),
            nutriments = lireNutriments(valeurs, numero, ignorees),
            energieParEspece = AlimentExcelRow.decodeEnergieParEspece(valeur(energies)),
            biblioRefsJson = valeur("Bibliographie")
        )
    }

    /** Valeurs pour 100 g par libellé de nutriment connu. */
    private fun lireNutriments(
        valeurs: List<String>,
        numero: Int,
        ignorees: MutableMap<String, MutableList<ValeurIgnoree>>
    ): Map<String, Double> = buildMap {
        for (colonne in nutriments) {
            val texte = valeurs[colonne.position]
            val valeur = colonne.valeur(texte)
            when {
                valeur != null -> if (colonne.inconnu == null) put(colonne.libelle, valeur)
                texte.isNotEmpty() && colonne.certaine ->
                    ignorees.getOrPut(colonne.entete) { mutableListOf() }.add(ValeurIgnoree(numero, texte))
            }
        }
    }

    private companion object {
        /** En-têtes courants d'un tableur qui ne nomment pas un nutriment. */
        val COLONNES_SANS_NUTRIMENT = setOf(
            "UUID", "ID", "REF", "REFERENCE", "CODE", "SKU",
            "VERSION", "DATE", "TIMESTAMP", "CREATED", "UPDATED",
            "USER", "AUTHOR", "SOURCE", "FILE", "PATH", "URL",
            "STATUS", "STATE", "FLAG", "TYPE", "CATEGORY",
            "DESCRIPTION", "COMMENT", "NOTE", "REMARK",
            "TAG", "LABEL", "NAME", "TITLE"
        )
    }
}

/** En-tête sans casse, accent ni séparateur ; « � » est un « é » perdu dans un changement d'encodage. */
private fun simplifier(entete: String): String =
    Recherche.sansAccents(entete.replace('\uFFFD', 'e')).uppercase().filterNot { it in " _-$BOM" }

/** Code de la base de données nommée par [texte] (code ou nom affiché) ; un nom inconnu reste tel quel. */
private fun codeBase(texte: String): String {
    val nom = texte.trim()
    val base = DataB.fromCode(nom) ?: DataB.entries.find { it.displayName.equals(nom, ignoreCase = true) }
    return base?.code ?: nom
}
