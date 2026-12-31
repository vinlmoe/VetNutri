package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Aliment tel qu'il s'écrit sur une ligne du fichier CSV : énumérations par leur libellé, listes dans une cellule. */
data class AlimentExcelRow(
    val uuid: String = genUUID(),
    val nom: String? = null,
    val brand: String? = null,
    val gamme: String? = null,
    val ingredients: String? = null,
    val groupAlim: String? = null,
    val typeAliment: String? = null,
    val contEnum: String? = null,
    val price: Double? = null,
    val categPrice: String? = null,
    val quantInt: Double? = null,
    val consistent: Boolean = false,
    val deprecated: Boolean = false,
    val dataB: String? = null,
    /** Espèces, séparées par des virgules. */
    val especes: String? = null,
    /** Indications, séparées par des virgules. */
    val indications: String? = null,
    val rationUUID: String? = null,
    /** Format libre, idéalement ISO 8601. */
    val lastUpdateDate: String? = null,
    /** Étiquette du nutriment → valeur : une colonne chacun. */
    val nutriments: Map<String, Double?> = emptyMap(),
    val energieParEspece: Map<String, Double> = emptyMap(),
    /** En JSON : un format à séparateurs casserait sur les champs libres (auteur, commentaires, bibtex). */
    val biblioRefsJson: String? = null
) {

    companion object {
        /** Étiquettes des nutriments du fichier, dans l'ordre de leurs colonnes. */
        val ALL_NUTRIENTS = listOf(
            // Nutriments principaux (NutrientMain)
            "HUMIDITE", "PROTEINE", "LIPIDE", "GLUCIDE", "ENA", "CELLULOSE", "CENDRE", "ENERGIE", "SUCRE", "AMIDON",
            "FIBRESOL", "FIBRETOT", "NDF", "ADF", "ADL",
            // Vitamines (NutrientVitam)
            "VITA", "VITC", "VITD", "VITE", "VITK", "VITB1", "VITB2", "VITB3", "VITB5", "VITB6", "VITB8", "VITB9",
            "VITB12", "CHOLINE", "RETINOL", "BETACAR",
            // Minéraux (NutrientMin)
            "FE", "CU", "ZN", "MN", "I", "SE",
            // Macroéléments (NutrientMacro)
            "CAL", "PHOS", "MG", "NA", "K", "CHL",
            // Lipides (NutrientLipid)
            "AGSATURE", "AGMONO", "AGPOLY", "AG40", "AG60", "AG80", "AG100", "AG120", "AG140", "AG160", "AG180",
            "AG181", "AG182", "AG183", "AG204", "AG205", "AG226", "CHOLES", "O3", "O6", "EPADHA",
            // Acides aminés (AAEnum)
            "ALANINE", "ARGININE", "ASPARAGINE", "ASPARATE", "CYSTEINE", "GLUTAMATE", "GLUTAMINE", "GLYCINE",
            "HISTIDINE", "ISOLEUCINE", "LEUCINE", "LYSINE", "METHIONINE", "PHENYLALANINE", "PROLINE", "PYRROLYSINE",
            "SELENOCYSTEINE", "SERINE", "THREONINE", "TRYPTOPHANE", "TYROSINE", "VALINE",
            // Autres (NutrientOther)
            "TAURINE", "CARNITINE", "FOS", "MOS", "SACC", "FRUCT", "LACTO", "MALT", "AcOx", "GAL", "GLUCOSE",
            "DEXTROSE"
        )

        private val nutrimentsParLabel: Map<String, Nutrient> by lazy {
            (NutrientMain.entries + NutrientMacro.entries + NutrientMin.entries + NutrientVitam.entries +
                NutrientLipid.entries + AAEnum.entries + NutrientOther.entries)
                .associateBy { it.label.uppercase() }
        }

        /** Référence bibliographique de l'ancien format : « titre (AAAA) ». */
        private val REFERENCE_ANCIENNE = Regex("^(.*?)\\s*\\((\\d{4})\\)$")
        private val ESPACES = Regex("\\s+")

        /** Ligne du fichier pour cet aliment. */
        fun fromAlimentEv(alimentEv: AlimentEv): AlimentExcelRow =
            AlimentExcelRow(
                uuid = alimentEv.uuid,
                nom = alimentEv.nom,
                brand = alimentEv.brand,
                gamme = alimentEv.gamme,
                ingredients = alimentEv.ingredients,
                groupAlim = alimentEv.group?.label,
                typeAliment = alimentEv.typeAliment?.label,
                contEnum = alimentEv.cont?.label,
                price = alimentEv.price,
                categPrice = alimentEv.categPrice,
                quantInt = alimentEv.quantInt,
                consistent = alimentEv.consistent,
                deprecated = alimentEv.deprecated,
                dataB = alimentEv.dataB,
                lastUpdateDate = alimentEv.lastUpdateDate,
                especes = alimentEv.especes.joinToString(", "),
                indications = alimentEv.indicat.joinToString(", ") { it.name },
                rationUUID = alimentEv.rationUUID,
                nutriments = alimentEv.valMap.entries.associate { (nutrient, quantite) ->
                    nutrient.label to quantite.value
                },
                energieParEspece = alimentEv.energieParEspece,
                biblioRefsJson = encodeBiblioRefs(alimentEv.biblioRefs)
            )

        /** Aliment d'une ligne du fichier ; un nutriment inconnu est ignoré. */
        fun toAlimentEv(row: AlimentExcelRow): AlimentEv {
            val aliment = AlimentEv(
                uuid = row.uuid,
                nom = row.nom,
                brand = row.brand,
                gamme = row.gamme,
                ingredients = row.ingredients,
                group = row.groupAlim?.let(GroupAlim::byName),
                typeAliment = FoodKind.entries.find { it.label == row.typeAliment },
                cont = row.contEnum?.let(ContEnum::getByLabel),
                price = row.price,
                categPrice = row.categPrice,
                quantInt = row.quantInt,
                consistent = row.consistent,
                deprecated = row.deprecated,
                dataB = row.dataB,
                lastUpdateDate = row.lastUpdateDate,
                especes = row.especes?.split(",").orEmpty().map { it.trim() }.toMutableList(),
                indicat = row.indications?.split(",").orEmpty().map(AlimIndic::getFromString).toMutableList(),
                rationUUID = row.rationUUID,
                energieParEspece = row.energieParEspece,
                biblioRefs = decodeBiblioRefs(row.biblioRefsJson)
            )
            row.nutriments.forEach { (label, valeur) ->
                if (valeur != null) getNutrientFromLabel(label)?.let { aliment.setNutrient(it, valeur) }
            }
            return aliment
        }

        /** Nutriment dont [label] est exactement le libellé d'export, ou null. */
        fun nutrimentExact(label: String): Nutrient? = nutrimentsParLabel[label.trim().uppercase()]

        /**
         * Nutriment d'une colonne : libellé exact d'abord, sinon les variantes de [NutrientResolver].
         * Le résolveur seul prend RETINOL pour un synonyme de VITA : la colonne du rétinol (µg)
         * écrasait alors celle de la vitamine A (UI).
         */
        fun getNutrientFromLabel(label: String): Nutrient? =
            nutrimentExact(label) ?: NutrientResolver.AllNutrientResolver(label)

        /** Énergies par espèce dans une cellule : "CHIEN:340;CHAT:330". */
        fun encodeEnergieParEspece(energieParEspece: Map<String, Double>): String =
            energieParEspece.entries.joinToString(";") { (espece, valeur) -> "$espece:$valeur" }

        /** Inverse de [encodeEnergieParEspece] ; une entrée mal formée est ignorée. */
        fun decodeEnergieParEspece(value: String?): Map<String, Double> =
            value.orEmpty().split(";").mapNotNull { entree ->
                val parts = entree.split(":")
                if (parts.size != 2) return@mapNotNull null
                val espece = parts[0].trim()
                val valeur = parts[1].enNombre()
                if (espece.isEmpty() || valeur == null) null else espece to valeur
            }.toMap()

        /** Références en JSON pour une cellule ; null s'il n'y en a pas. */
        fun encodeBiblioRefs(biblioRefs: List<BiblioRef>): String? =
            if (biblioRefs.isEmpty()) null
            else Json.encodeToString(ListSerializer(BiblioRef.serializer()), biblioRefs)

        /** Inverse de [encodeBiblioRefs] ; lit aussi l'ancien format « Titre (2026); Autre titre (2024) ». */
        fun decodeBiblioRefs(value: String?): List<BiblioRef> {
            if (value.isNullOrBlank()) return emptyList()
            return try {
                Json.decodeFromString(ListSerializer(BiblioRef.serializer()), value)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                value.split(';').mapNotNull(::decodeLegacyBiblioRef).distinctBy { it.uuid }
            }
        }

        /** L'année est exigée : sans elle, un JSON abîmé ou un texte quelconque passerait pour une référence. */
        private fun decodeLegacyBiblioRef(rawValue: String): BiblioRef? {
            val completeRef = rawValue.trim()
            val (titre, annee) = REFERENCE_ANCIENNE.matchEntire(completeRef)?.destructured ?: return null
            val title = titre.trim().ifEmpty { return null }
            val year = annee.toInt()
            val identite = "$title|$year".lowercase().replace(ESPACES, " ")
            return BiblioRef(
                uuid = "csv-biblio-${stableHashHex(identite)}",
                firstAuthor = title,
                year = year,
                completeRef = completeRef,
                consistent = 1
            )
        }

        /** Hash FNV-1a, le même sur toutes les plateformes : deux imports du même texte donnent la même référence. */
        private fun stableHashHex(value: String): String {
            var hash = 0x811c9dc5u
            value.encodeToByteArray().forEach { byte ->
                hash = (hash xor byte.toUByte().toUInt()) * 0x01000193u
            }
            return hash.toString(16).padStart(8, '0')
        }
    }
}
