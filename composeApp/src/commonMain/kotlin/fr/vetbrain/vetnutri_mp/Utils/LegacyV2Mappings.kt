package fr.vetbrain.vetnutri_mp.Utils

/** Correspondances des numéros et des noms de la base VetNutri V2 avec ceux de l'application. */
internal object LegacyV2Mappings {
    /** Étiquettes des nutriments de chaque table de valeurs V2, dans l'ordre de leur numéro. */
    val nutrientTableLabels: Map<String, Array<String>> = mapOf(
        "VALUEBASE" to arrayOf(
            "HUMIDITE", "PROTEINE", "LIPIDE", "ENA", "CELLULOSE", "CENDRE",
            "SUCRE", "AMIDON", "FIBRESOL", "FIBRETOT", "NDF", "ADF"
        ),
        "VALUEAA" to arrayOf(
            "ALANINE", "ARGININE", "ASPARAGINE", "ASPARATE", "CYSTEINE",
            "GLUTAMATE", "GLUTAMINE", "GLYCINE", "HISTIDINE", "ISOLEUCINE",
            "LEUCINE", "LYSINE", "METHIONINE", "PHENYLALANINE", "PROLINE",
            "PYRROLYSINE", "SELENOCYSTEINE", "SERINE", "THREONINE", "TRYPTOPHANE",
            "TYROSINE", "VALINE"
        ),
        "VALUEMACRO" to arrayOf("CAL", "PHOS", "MG", "NA", "K", "CHL"),
        "VALUEMIN" to arrayOf("FE", "CU", "ZN", "MN", "I", "SE"),
        "VALUEVITAM" to arrayOf(
            "VITA", "VITC", "VITD", "VITE", "VITK", "VITB1", "VITB2", "VITB3",
            "VITB5", "VITB6", "VITB8", "VITB9", "VITB12", "CHOLINE", "RETINOL",
            "BETACAR"
        ),
        "VALUELIPID" to arrayOf(
            "AGSATURE", "AGMONO", "AGPOLY", "AG40", "AG60", "AG80", "AG100",
            "AG120", "AG140", "AG160", "AG180", "AG181", "AG182", "AG183",
            "AG204", "AG205", "AG226", "CHOL", "O3", "O6", "EPADHA"
        ),
        "VALUEOTHER" to arrayOf(
            "TAURINE", "CARNITINE", "FOS", "MOS", "SUCR", "FRUCT", "LACT",
            "MALT", "AcOx", "GAL", "GLUCOSE", "DEXTROSE"
        )
    )

    /** Stade physiologique par numéro V2. */
    val stageLabels = mapOf(
        0 to "ADULTE",
        1 to "CROISSANCE",
        2 to "LACTATION",
        3 to "GESTATION",
        4 to "HOSPIT"
    )

    /** Nature d'équation (nom de EquationKind) par numéro V2. */
    val equationKindNames = mapOf(
        0 to "ENERGYNEED",
        1 to "ENERGYDENSITY",
        2 to "MW",
        3 to "INDICATOR",
        4 to "NEED",
        5 to "COMPLEMENTARY_NUTRIENT",
        6 to "ENERCOMP"
    )

    /** Niveau de référence (nom de Reflevel) par numéro V2. */
    val referenceLevelNames = mapOf(
        0 to "MIN",
        1 to "MAX",
        2 to "OPTIMIN",
        3 to "OPTIMAX"
    )

    /** Base de calcul d'un besoin : identifiant de UnitReqEnum par numéro V2. */
    val unitRequirementIds = mapOf(
        0 to 1,
        1 to 0,
        2 to 2,
        3 to 6,
        4 to 5
    )

    /** Étiquette d'espèce par numéro V2. */
    val speciesLabels = mapOf(
        0 to "DOG",
        1 to "CAT",
        2 to "ALL",
        3 to "PRIMATE",
        4 to "RAT",
        5 to "SOURIS",
        6 to "FURET",
        7 to "LAPIN",
        8 to "CHEVAL",
        9 to "FELIN",
        10 to "CANIN",
        11 to "HERBIVORE",
        12 to "FOLIVORE"
    )

    /** Nom de l'énumération Espece par numéro V2 ; null pour « toutes ». */
    val speciesEnumNames: Map<Int, String?> = mapOf(
        0 to "CHIEN",
        1 to "CHAT",
        2 to null,
        3 to "PRIMATE",
        4 to "RAT",
        5 to "SOURIS",
        6 to "FURET",
        7 to "LAPIN",
        8 to "CHEVAL",
        9 to "FELIN",
        10 to "CANIN",
        11 to "HERBIVORE",
        12 to "FOLIVORE"
    )

    /** Nom de l'énumération Espece d'une espèce V2, étiquette ou nom ; null pour « toutes » ou une espèce inconnue. */
    fun speciesEnumName(rawValue: String): String? {
        val code = rawValue.trim().uppercase()
        return speciesEnumNames.entries.find { (numero, nom) -> nom == code || speciesLabels[numero] == code }?.value
    }

    private val PREFIXE_MATH = Regex("\\bMath\\.")
    private val ESPACES = Regex("[ \t]+")
    private val FIN_INSTRUCTION = Regex("[;\n]")
    private val VALEUR = Regex("^value\\s*=\\s*(?!value\\b)(.+)$")
    private val AJOUT = Regex("^value\\s*=\\s*value\\s*\\+\\s*(.+)$")
    private val SI = Regex("^if\\s*\\((.+)\\)\\s*\\{?\\s*$")
    private val SINON = Regex("^[}]?\\s*else\\s*\\{?\\s*$")

    /** Script d'équation V2 (JavaScript) réécrit en une expression que lit l'application. */
    fun transpileScript(script: String): String {
        val expression = script.trim().replace(PREFIXE_MATH, "").replace("**", "^").replace("|", "+")
        val repliee = expression.takeIf { '\n' in it || ';' in it }?.let(::foldValueScript)
        return (repliee ?: expression).replace(ESPACES, " ").trim()
    }

    /**
     * Replie « value = a; value = value + b; if (c) {…} else {…} » en « a+b+if(c,…,…) » ; null si rien n'est reconnu.
     * Un seul « if » est repris : le dernier.
     */
    private fun foldValueScript(script: String): String? {
        val termes = mutableListOf<String>()
        val termesSi = mutableListOf<String>()
        val termesSinon = mutableListOf<String>()
        var condition = ""
        var enCours = termes

        val instructions = script.replace(ESPACES, " ").split(FIN_INSTRUCTION)
            .map { it.trim().trimEnd('{').trim() }
            .filter { it.isNotBlank() && it != "value" && it != "}" }
        for (instruction in instructions) {
            val si = SI.find(instruction)
            val ajout = AJOUT.find(instruction)
            val valeur = VALEUR.find(instruction)
            when {
                SINON.matches(instruction) -> enCours = termesSinon
                si != null -> {
                    condition = si.groupValues[1].trim()
                    termesSi.clear()
                    termesSinon.clear()
                    enCours = termesSi
                }
                ajout != null -> enCours.add(ajout.groupValues[1].trim())
                valeur != null && enCours === termes -> termes.add(valeur.groupValues[1].trim())
            }
        }

        if (condition.isNotBlank()) {
            termes.add("if($condition,${termesSi.joinToString("+")},${termesSinon.joinToString("+").ifBlank { "0" }})")
        }
        return termes.joinToString("+").takeIf { it.isNotBlank() }
    }
}
