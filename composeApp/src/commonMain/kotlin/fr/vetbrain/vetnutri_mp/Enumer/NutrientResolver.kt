package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.sansCrochets

/**
 * Nutriment d'une étiquette lue dans un fichier ou une base. `NutrientResolverTableauTest` fige ce que ce fichier rend
 * pour toutes les étiquettes connues : un changement ici doit le garder vert.
 */
object NutrientResolver {

    /** Nutriments de l'application, sans ceux que l'utilisateur a déclarés ([CustomNutrientRegistry]). */
    val nutrimentsStandard: List<Nutrient> = listOf(
        NutrientMain.entries, NutrientMacro.entries, NutrientMin.entries, NutrientLipid.entries, NutrientVitam.entries,
        NutrientOther.entries, AAEnum.entries, NutrientEnergy.entries, NutrientAnalysis.entries
    ).flatten()

    /** Nutriments à valeur saisie (ni énergies, ni rapports), par étiquette, dans l'ordre où ils sont proposés. */
    private val saisissables: Map<String, Nutrient> = listOf(
        NutrientMain.entries, NutrientLipid.entries, NutrientVitam.entries, NutrientMacro.entries, NutrientMin.entries,
        NutrientOther.entries, AAEnum.entries
    ).flatten().associateBy { it.label }

    /** Nutriment d'une étiquette en majuscules ; une étiquette l'emporte sur l'écriture de rechange d'une vitamine. */
    private val parEtiquette: Map<String, Nutrient> by lazy {
        buildMap {
            for (vitamine in NutrientVitam.entries) for (autre in vitamine.altLabels) put(autre.uppercase(), vitamine)
            nutrimentsStandard.forEach { put(it.label.uppercase(), it) }
        }
    }

    private val lettresVitamines = listOf("A", "C", "D", "E", "K", "B1", "B2", "B3", "B5", "B6", "B8", "B9", "B12")

    /**
     * Écriture en majuscules → étiquette normalisée. Celles que le retrait des signes ramène déjà à l'étiquette
     * (« VIT_A », « ZN/CU ») n'y sont pas.
     */
    private val ecritures: Map<String, String> = buildMap {
        for (lettre in lettresVitamines) for (prefixe in listOf("VITAMINE", "VITAMIN", "VITAMIN_", "VITAMIN ")) {
            put(prefixe + lettre, "VIT$lettre")
        }
        for ((etiquette, autres) in autresEcritures()) for (autre in autres) put(autre, etiquette)
    }

    private fun autresEcritures(): Map<String, List<String>> = mapOf(
        // Constituants
        "HUMIDITE" to listOf("HUMIDITÉ", "WATER", "H2O", "AGUA", "EAU", "MOISTURE"),
        "PROTEINE" to listOf("PROTÉINE", "PROTEINES", "PROTÉINES", "PROTEIN", "PROTEINS", "MAT", "PROT", "CP"),
        "LIPIDE" to listOf("LIPIDES", "FAT", "FATS", "EE", "MATIERE_GRASSE", "MATIÈRES_GRASSES"),
        "GLUCIDE" to listOf("GLUCIDES", "CARBOHYDRATE", "CARBOHYDRATES", "CARBS", "CHO"),
        "CENDRE" to listOf("CENDRES", "ASH", "ASHES", "MM", "MINERALS"),
        "ENERGIE" to listOf("ÉNERGIE", "ENERGY", "CALORIES", "EB", "ED", "EM", "ME", "DE", "GE"),
        "CELLULOSE" to listOf(
            "FIBRE", "FIBRES", "FIBER", "FIBERS", "FB", "TDF", "FIBRA", "CELLULOSES", "CRUDE_FIBER", "FIBRE_BRUTE",
            "FIBRA_BRUTA"
        ),
        "AMIDON" to listOf("STARCH", "STARCHES", "ALMIDON"),
        "SUCRE" to listOf("SUCRES", "SUGAR", "SUGARS", "AZUCAR", "AZUCARES"),
        "ENA" to listOf("NFE", "EXTRACTIF_NON_AZOTE", "NITROGEN_FREE_EXTRACT", "CARBOHIDRATOS"),
        "FIBRETOT" to listOf("FIBRE_TOTALE", "TOTAL_FIBER", "DIETARY_FIBER", "FIBRETOTALE"),
        "FIBRESOL" to listOf("FIBRSOL", "FIBRE_SOLUBLE", "SOLUBLE_FIBER", "FIBRESOLUBLE"),
        "DM" to listOf("MATIERE_SECHE", "MATIÈRE_SÈCHE", "DRY_MATTER", "MATERIA_SECA", "MS"),
        // Vitamines : leurs noms, les écritures avec la lettre étant ajoutées par [ecritures]
        "VITA" to listOf("VITAMINAA", "RETINOL", "RETINOLA"),
        "VITC" to listOf("ASCORBIC_ACID", "AC_ASCORBIQUE"),
        "VITD" to listOf("CALCIFEROL", "CHOLECALCIFEROL"),
        "VITE" to listOf("TOCOPHEROL", "TOCOFEROL"),
        "VITK" to listOf("PHYLLOQUINONE"),
        "VITB1" to listOf("THIAMINE"),
        "VITB2" to listOf("RIBOFLAVINE", "RIBOFLAVIN"),
        "VITB3" to listOf("NIACINE", "NIACIN", "PP"),
        "VITB5" to listOf("PANTOTHENIQUE", "PANTOTHENIC", "PANTOTHENATE", "PANTOTHENIC_ACID", "ACIDE_PANTOTHENIQUE"),
        "VITB6" to listOf("PYRIDOXINE", "PYRIDOXAL"),
        "VITB8" to listOf("BIOTINE", "BIOTIN", "VITAMIN H"),
        "VITB9" to listOf("FOLATE", "FOLIC", "ACIDE_FOLIQUE", "FOLIC_ACID"),
        "VITB12" to listOf("COBALAMINE", "COBALAMIN"),
        // Minéraux
        "CAL" to listOf("CA", "CALCIUM", "CALCIO"),
        "PHOS" to listOf("P", "PHOSPHORE", "PHOSPHORUS", "FOSFORO"),
        "NA" to listOf("SODIUM", "SODIO", "NATRIUM"),
        "K" to listOf("POTASSIUM", "POTASIO", "KALIUM"),
        "CHL" to listOf("CL", "CHLORURE", "CHLORIDE", "CHLORE", "CHLORO"),
        "MG" to listOf("MAGNESIUM", "MAGNESIO", "MAGNÉSIUM"),
        "FE" to listOf("FER", "IRON", "HIERRO", "FERRUM"),
        "ZN" to listOf("ZINC", "ZINK", "ZINCUM"),
        "CU" to listOf("CUIVRE", "COPPER", "COBRE", "CUPRUM"),
        "MN" to listOf("MANGANESE", "MANGANESO", "MANGANUM", "MANGANÈSE"),
        "I" to listOf("IODE", "IODINE", "YODO", "IODUM"),
        "SE" to listOf("SELENIUM", "SELENIO", "SELEN"),
        // Lipides
        "CHOLES" to listOf("CHOLESTEROL", "CHOLESTÉROL", "CHOLEST", "CHOL"),
        "O3" to listOf("OMEGA3", "OMEGA_3", "OMEGA-3", "N3", "OM3", "OMEGA_TROIS", "OMEGA_3_TOTAL", "N-3", "OMEGA 3"),
        "O6" to listOf("OMEGA6", "OMEGA_6", "OMEGA-6", "N6", "OM6", "OMEGA_SIX", "OMEGA_6_TOTAL", "N-6", "OMEGA 6"),
        "AG205" to listOf("EPA", "EICOSAPENTAENOIC", "EICOSAPENTAENOIQUE", "C20_5", "C20:5"),
        "AG226" to listOf("DHA", "DOCOSAHEXAENOIC", "DOCOSAHEXAENOIQUE", "C22_6", "C22:6"),
        "EPADHA" to listOf("EPA_PLUS_DHA", "EPA_ET_DHA"),
        "AG180" to listOf("C18_0", "C18:0", "STEARIC", "STEARIQUE"),
        "AG181" to listOf("C18_1", "C18:1", "OLEIC", "OLEIQUE"),
        "AG182" to listOf("C18_2", "C18:2", "LINOLEIC", "LINOLEIQUE"),
        "AG183" to listOf("C18_3", "C18:3", "LINOLENIC", "LINOLENIQUE", "ALA"),
        "AG204" to listOf("C20_4", "C20:4", "ARACHIDONIC", "ARACHIDONIQUE", "AA"),
        "AGSATURE" to listOf(
            "AGS", "SATURES", "SATURATED", "ACIDE_GRAS_SATURES", "SATURATED_FAT", "SFA", "ACIDES_GRAS_SATURES"
        ),
        "AGMONO" to listOf(
            "AGMI", "MONO_INSATURES", "MONOUNSATURATED", "ACIDE_GRAS_MONO_INSATURES", "MUFA",
            "ACIDES_GRAS_MONO_INSATURES"
        ),
        "AGPOLY" to listOf(
            "AGPI", "POLY_INSATURES", "POLYUNSATURATED", "ACIDE_GRAS_POLY_INSATURES", "PUFA",
            "ACIDES_GRAS_POLY_INSATURES"
        ),
        // Acides aminés
        "ALANINE" to listOf("A"),
        "ARGININE" to listOf("ARG", "R"),
        "ASPARATE" to listOf("ASPARTIC_ACID", "ASPARTATE", "ASP", "D", "ACIDE_ASPARTIQUE"),
        "CYSTEINE" to listOf("CYS", "C"),
        "GLUTAMATE" to listOf("GLUTAMIC_ACID", "GLU", "E", "ACIDE_GLUTAMIQUE"),
        "GLYCINE" to listOf("GLY", "G"),
        "HISTIDINE" to listOf("HIS", "H"),
        "ISOLEUCINE" to listOf("ILE"),
        "LEUCINE" to listOf("LEU", "L"),
        "LYSINE" to listOf("LYS"),
        "METHIONINE" to listOf("MET", "M"),
        "PHENYLALANINE" to listOf("PHE", "F", "PHÉNYLALANINE"),
        "PROLINE" to listOf("PRO"),
        "SERINE" to listOf("SER", "S", "SÉRINE"),
        "THREONINE" to listOf("THR", "T", "THRÉONINE"),
        "TRYPTOPHANE" to listOf("TRYPTOPHAN", "TRP", "W"),
        "TYROSINE" to listOf("TYR", "Y"),
        "VALINE" to listOf("VAL", "V"),
        // Rapports et sommes
        "CAP" to listOf("PCA", "P/CA", "PHOSPHOCALCIUM", "RAPPORT_PHOSPHOCALCIQUE"),
        "ZNCU" to listOf("ZINCCOPPER", "RAPPORT_ZINC_CUIVRE"),
        "O6O3" to listOf("OMEGA6OMEGA3", "RAPPORT_OMEGA6_OMEGA3"),
        "KNA" to listOf("POTASSIUMSODIUM", "RAPPORT_K_NA"),
        "PROTP" to listOf("PROTEINPHOSPHORE", "RAPPORT_PROT_P"),
        "METHCYS" to listOf("METHIONINE_CYSTEINE"),
        "PHENTYR" to listOf("PHENYLALANINE_TYROSINE"),
        // Autres
        "CARNITINE" to listOf("CARNITIN", "L-CARNITINE", "L_CARNITINE"),
        "TAURINE" to listOf("TAURIN", "TAUR"),
        "CHOLINE" to listOf("CHOLIN"),
        "BETACAR" to listOf("BETA_CAROTENE", "BETA-CAROTENE", "CAROTENE", "BETA_CAROTÈNE")
    )

    /** Nutriment d'une étiquette ou d'une écriture connue, lues sans accent ni signe : « Matière sèche ». */
    private val sansSigne: Map<String, Nutrient> by lazy {
        buildMap {
            for ((ecriture, etiquette) in ecritures) put(simplifier(ecriture), parEtiquette.getValue(etiquette))
            for ((etiquette, nutriment) in parEtiquette) put(simplifier(etiquette), nutriment)
        }
    }

    /** [texte] en majuscules, sans accent, signe ni espace ; les lettres non latines restent. */
    private fun simplifier(texte: String): String =
        Recherche.sansAccents(texte).filter(Char::isLetterOrDigit).uppercase()

    /** Nutriment de [label] : étiquette, écriture connue ou nutriment personnel déclaré ; null s'il est inconnu. */
    fun AllNutrientResolver(label: String): Nutrient? {
        val brut = label.trim().sansCrochets()
        return parEtiquette[normalizeLabel(brut)]
            ?: parEtiquette[brut.uppercase()]
            ?: CustomNutrientRegistry.getByLabel(CustomNutrient.fromLabel(brut).label)
            ?: sansSigne[simplifier(brut)]
    }

    /**
     * Nutriment d'une étiquette enregistrée : une étiquette inconnue devient un nutriment personnel. Les nutriments
     * déjà déclarés passent d'abord.
     */
    fun resolveStoredLabel(label: String): Nutrient {
        val brut = label.trim().sansCrochets()
        val etiquette = normalizeLabel(brut)
        return CustomNutrientRegistry.getByLabel(brut)
            ?: CustomNutrientRegistry.getByLabel(etiquette)
            ?: parEtiquette[brut.uppercase()]
            ?: parEtiquette[etiquette]
            ?: CustomNutrientRegistry.register(CustomNutrient.fromLabel(brut))
    }

    /**
     * Étiquette de l'application pour une écriture connue ; sinon [label] en majuscules, sans signes ni lettres
     * accentuées.
     */
    fun normalizeLabel(label: String): String {
        val brut = label.trim().sansCrochets()
        val majuscules = brut.uppercase()
        // Appelée pour chaque valeur nutritionnelle lue : l'étiquette courante, sans signe, ne se recopie pas
        return ecritures[majuscules]
            ?: if (brut.all(::estCourant)) majuscules
            else brut.filter { estCourant(it) || CustomNutrient.estChinois(it) }.uppercase()
    }

    private fun estCourant(c: Char): Boolean = c in 'A'..'Z' || c in '0'..'9' || c in 'a'..'z'

    /** Étiquettes des nutriments à valeur saisie, dans l'ordre où ils sont proposés. */
    fun getAllNutrientLabels(): Set<String> = saisissables.keys

    /** Nutriment à valeur saisie dont l'étiquette est exactement [label]. */
    fun findNutrientByLabel(label: String): Nutrient? = saisissables[label]
}
