package fr.vetbrain.vetnutri_mp.Enumer

/** Type d'aliment écrit dans un fichier ancien ou importé : nom, libellé, synonyme, code ou mot reconnu. */
object FoodKindResolver {

    private val AUTRES_ECRITURES = mapOf(
        FoodKind.COMPLET to listOf("complète", "complete food"),
        FoodKind.COMPLEMENTAIRE to
            listOf("complémentaire", "complement", "complément", "supplement", "supplementary"),
        FoodKind.MEN to listOf(
            "menager", "ménager", "menagere", "ménagère", "maison", "fait maison", "home cooked", "homemade"
        ),
        FoodKind.BARF to listOf("raw", "cru"),
        FoodKind.FOURRAGE to listOf("fourrages", "forages"),
        // « raw material » serait lu BARF par ses mots
        FoodKind.MATIERE_PREMIERE to listOf(
            "matiere premiere", "matière première", "matieres premieres", "matières premières", "raw material"
        ),
        FoodKind.ALL to listOf("tous", "toutes")
    )

    /** Écriture en minuscules → type. */
    private val PAR_ECRITURE: Map<String, FoodKind> = buildMap {
        AUTRES_ECRITURES.forEach { (type, ecritures) -> ecritures.forEach { put(it, type) } }
        FoodKind.entries.forEach { put(it.label.lowercase(), it) }
        FoodKind.entries.forEach { put(it.name.lowercase(), it) }
    }

    /** Mots cherchés dans un texte inconnu, dans cet ordre : « complement » commence comme « complet ». */
    private val PAR_MOT = listOf(
        "complement" to FoodKind.COMPLEMENTAIRE, "complément" to FoodKind.COMPLEMENTAIRE,
        "complet" to FoodKind.COMPLET,
        "home" to FoodKind.MEN, "maison" to FoodKind.MEN, "ménag" to FoodKind.MEN, "menag" to FoodKind.MEN,
        "raw" to FoodKind.BARF, "cru" to FoodKind.BARF, "barf" to FoodKind.BARF
    )

    /** Type de [valeurBrute] ; null si rien ne le dit. */
    fun resoudreFoodKindBrut(valeurBrute: String?): FoodKind? {
        if (valeurBrute.isNullOrBlank()) return null
        val texte = valeurBrute.trim().replace('-', ' ').replace('_', ' ').lowercase()
        return PAR_ECRITURE[texte]
            ?: texte.toIntOrNull()?.let(FoodKind::byCoef)
            ?: PAR_MOT.firstOrNull { (mot, _) -> mot in texte }?.second
    }
}
