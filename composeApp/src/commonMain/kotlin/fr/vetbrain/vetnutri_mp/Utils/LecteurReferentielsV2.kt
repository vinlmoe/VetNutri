package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AlimentExcelRow
import fr.vetbrain.vetnutri_mp.Data.BIBLIO_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Lecture des référentiels de VetNutri V2 (.vbnr.json) : { reference, allEquations, allBibliographicReferences,
 * nutrientRequirements }. Un besoin dont le nutriment ou la base de calcul ne sont pas connus est écarté et ajouté
 * à [ecartes], plutôt que deviné.
 */
internal class LecteurReferentielsV2(private val ecartes: MutableList<String>) {

    /** Référentiels de [racine] (liste ou référentiel seul), dont [texte] est le contenu ; vide si ce n'en sont pas. */
    fun lire(racine: JsonElement, texte: String): List<ReferenceEv> {
        if (!estFichierDeReferentiels(racine, texte)) return emptyList()
        val fiches = if (racine is JsonArray) racine else listOf(racine)
        return fiches.mapIndexedNotNull { index, fiche -> (fiche as? JsonObject)?.let { referentiel(it, index) } }
    }

    private fun estFichierDeReferentiels(racine: JsonElement, texte: String): Boolean {
        val fiche = (if (racine is JsonArray) racine.firstOrNull() else racine) as? JsonObject
        if (fiche != null && CLES_REFERENTIEL.count(fiche::containsKey) >= 3) return true
        val minuscules = texte.lowercase()
        return MOTS_REFERENTIEL.count { it in minuscules } >= 4
    }

    private fun referentiel(fiche: JsonObject, index: Int): ReferenceEv? {
        val source = fiche["reference"] as? JsonObject ?: return null
        val nom = source.texte("nom") ?: "Référence importée ${index + 1}"
        val codeEspece = source.texte("species") ?: Espece.CHIEN.name
        val espece = espece(codeEspece)
        val maladie = maladie(nom, source.booleen("disease") ?: false, source.texte("nameDisease").orEmpty())
        val reference = ReferenceEv(
            uuid = source.texte("UUID") ?: genUUID(),
            nom = nom,
            description = source.texte("description") ?: "Référence nutritionnelle importée automatiquement",
            maladie = maladie != null,
            nomMaladie = maladie.orEmpty(),
            nomEnergie = source.texte("nameEnergy") ?: "Énergie métabolisable",
            consistent = source.entier("consistent") ?: 1,
            espece = espece,
            stadePhysio = stade(nom, source.texte("sPhysio"))
        )
        reference.especeCode = codeEspece.takeIf { espece == Espece.INCONNUE }
        fiche.objets("allEquations").forEach { ranger(equation(it), reference) }
        val biblios = fiche.objets("allBibliographicReferences").map(::biblio).associateBy { it.uuid }
        fiche.objets("nutrientRequirements").forEach { ajouterBesoin(reference, it, biblios) }
        ajouterCoefficients(reference, source)
        return reference
    }

    /** Range l'équation dans le rôle que donnent sa nature et son nom. */
    private fun ranger(equation: Equation, reference: ReferenceEv) {
        fun nomContient(mot: String) = equation.name.contains(mot, ignoreCase = true)
        when {
            equation.kind == EquationKind.ENERGYNEED && (nomContient("BEE") || nomContient("energy")) ->
                reference.equationBEE = equation
            equation.kind == EquationKind.MW -> reference.equationBW = equation
            equation.kind == EquationKind.ENERGYDENSITY ->
                if (nomContient("commercial")) reference.equationDEcom = equation
                else reference.equationDEraw = equation
            else -> reference.equationsNut.add(equation)
        }
    }

    private fun equation(source: JsonObject): Equation {
        val codeEspece = source.texte("Specie") ?: source.texte("specie") ?: Espece.CHIEN.name
        val espece = espece(codeEspece)
        return Equation(
            uuid = source.texte("UUID") ?: genUUID(),
            name = source.texte("name") ?: "Équation importée",
            description = source.texte("Description") ?: source.texte("description").orEmpty(),
            equationScript = source.texte("equationScript") ?: "0",
            kind = nature(source.texte("kind").orEmpty().trim()),
            specie = espece,
            bib = (source["bib"] as? JsonObject)?.let(::biblio)
                ?: biblioParDefaut("Aucune référence bibliographique fournie pour l'équation"),
            consistent = source.booleen("consistent") ?: true,
            specieCode = codeEspece.takeIf { espece == Espece.INCONNUE }
        )
    }

    /** Nature d'une équation : numéro V2 (0 à 6) ou nom (« ENERGYNEED »…) ; besoin énergétique à défaut. */
    private fun nature(code: String): EquationKind {
        val nom = code.toIntOrNull()?.let(LegacyV2Mappings.equationKindNames::get) ?: code.uppercase()
        return EquationKind.entries.find { it.name == nom } ?: EquationKind.ENERGYNEED
    }

    /** Référence bibliographique ; la référence par défaut si elle est incomplète. */
    private fun biblio(source: JsonObject): BiblioRef {
        val uuid = source.texte("UUID")
        val auteur = source.texte("firstAuthor")
        val annee = source.entier("year") ?: 0
        val consistent = source.entier("consistent") ?: 1
        if (uuid.isNullOrBlank() || auteur.isNullOrBlank() || annee < 1900 || consistent == 0) {
            return biblioParDefaut("Données incomplètes dans JSON")
        }
        return BiblioRef(
            uuid = uuid,
            firstAuthor = auteur,
            year = annee,
            completeRef = source.texte("completeRef").orEmpty(),
            comments = source.texte("comment").orEmpty(),
            consistent = consistent
        )
    }

    /** Une seule fiche « sans source » pour toute la base : une équation ou un besoin en exige une. */
    private fun biblioParDefaut(motif: String) =
        BiblioRef(
            uuid = BIBLIO_PAR_DEFAUT,
            firstAuthor = "Système VetNutri",
            year = 2024,
            completeRef = "Référence par défaut générée automatiquement lors de l'import",
            comments = "Créée automatiquement - $motif",
            consistent = 1
        )

    private fun ajouterBesoin(reference: ReferenceEv, source: JsonObject, biblios: Map<String, BiblioRef>) {
        val nom = source.texte("nutrient") ?: return
        val nutriment = nutriment(nom)
        if (nutriment == null) {
            ecartes += nom
            return
        }
        val base = source.texte("unitRequirement") ?: "MCAL"
        val uniteBesoin = uniteBesoin(base)
        if (uniteBesoin == null) {
            ecartes += "$nom (unité de besoin inconnue : $base)"
            return
        }
        val quantite = source.nombre("quantity") ?: 0.0
        val unite = unite(source.texte("unit") ?: "G")
        reference.definirNutriment(
            valeur = enUniteDuNutriment(quantite, unite, nutriment.ue),
            nutrient = nutriment,
            niveauRef = niveau(source.texte("referenceLevel").orEmpty().trim()),
            uniteReq = uniteBesoin,
            biblio = when (val biblio = source["bibliographicReference"]) {
                is JsonPrimitive -> biblios[biblio.content]
                is JsonObject -> biblios[biblio.texte("UUID")] ?: biblio(biblio)
                else -> null
            } ?: BiblioRef()
        )
    }

    /** L'application lit la quantité dans l'unité du nutriment : 50 mg de K → 0,05 g. */
    private fun enUniteDuNutriment(quantite: Double, source: UnitEnum?, cible: UnitEnum): Double =
        if (source == null || source.getIDFamily() != cible.getIDFamily() || cible.conv <= 0.0) quantite
        else if (source == cible) quantite
        else quantite * source.conv / cible.conv

    /**
     * Nutriment d'un besoin : libellé exact, écriture connue, nutriment personnel déjà déclaré ou nom d'énumération V2.
     */
    private fun nutriment(nom: String): Nutrient? {
        val libelle = nom.trim().uppercase()
        return AlimentExcelRow.nutrimentExact(libelle)
            ?: nutrimentConnu(ALIAS_NUTRIMENTS[libelle] ?: libelle)
            // « VITPP », « VITBIOTIN »
            ?: libelle.takeIf { it.startsWith("VIT") }?.let { nutrimentConnu(it.removePrefix("VIT")) as? NutrientVitam }
    }

    private fun nutrimentConnu(libelle: String): Nutrient? =
        NutrientResolver.AllNutrientResolver(libelle) ?: parNomEnum[libelle]

    private fun ajouterCoefficients(reference: ReferenceEv, source: JsonObject) {
        reference.nomk1 = source.texte("namek1").orEmpty()
        reference.nomk2 = source.texte("namek2").orEmpty()
        reference.nomk3 = source.texte("namek3").orEmpty()
        reference.nomk4 = source.texte("namek4").orEmpty()
        reference.nomk5 = source.texte("namek5").orEmpty()
        with(reference) { listOf(modk1, modk2, modk3, modk4, modk5) }.forEachIndexed { rang, choix ->
            source.objets("modk${rang + 1}").mapTo(choix) {
                CoefP(
                    description = it.texte("description") ?: it.texte("name").orEmpty(),
                    coef = it.nombre("coef") ?: it.nombre("value") ?: 0.0,
                    groupUUID = rang
                )
            }
        }
        reference.deduplicateCoefficients()
    }

    private fun espece(code: String): Espece = ALIAS_ESPECES[code.uppercase()] ?: Espece.depuisCode(code)

    private fun niveau(code: String): Reflevel {
        val nom = code.toIntOrNull()?.let(LegacyV2Mappings.referenceLevelNames::get) ?: code.uppercase()
        return when (nom) {
            "MAX", "MAXIMUM" -> Reflevel.MAX
            "OPTIMIN", "OPTIMUMMIN" -> Reflevel.OPTIMIN
            "OPTIMAX", "OPTIMUMMAX" -> Reflevel.OPTIMAX
            else -> Reflevel.MIN
        }
    }

    /** Unité de la quantité ; null quand le fichier n'en précise pas d'exploitable (« NO », « % »). */
    private fun unite(code: String): UnitEnum? =
        when (code.trim().uppercase()) {
            "G", "BUG" -> UnitEnum.BUg
            "MG", "BUMG" -> UnitEnum.BUmg
            "UG", "µG", "BUMU" -> UnitEnum.BUmu
            "IU", "UI", "AUUI" -> UnitEnum.AUui
            "DUI", "DUUI" -> UnitEnum.DUui
            "KCAL" -> UnitEnum.KCAL
            else -> null
        }

    /** Base de calcul d'un besoin : code V2, son numéro, ou nom de [UnitReqEnum] ; null pour un code inconnu. */
    private fun uniteBesoin(code: String): UnitReqEnum? {
        code.trim().toIntOrNull()?.let { numero ->
            return LegacyV2Mappings.unitRequirementIds[numero]?.let(UnitReqEnum::getById)
        }
        return when (code.trim().uppercase()) {
            "KGBW", "PERKG" -> UnitReqEnum.PERKG
            "KGMW", "PERMS" -> UnitReqEnum.PERMS
            "MCAL", "PERKCAL" -> UnitReqEnum.PERKCAL
            "PERKJ" -> UnitReqEnum.PERKJ
            "PERKGDM" -> UnitReqEnum.PERKGDM
            "PERC", "PERCENT", "%", "RATIO" -> UnitReqEnum.RATIO
            "NO", "ABSOLUTE" -> UnitReqEnum.ABSOLUTE
            else -> null
        }
    }

    /** Stade du champ [code] ; s'il manque ou dit « adulte », celui que cite le nom du référentiel. */
    private fun stade(nom: String, code: String?): StadePhysio {
        val stade = code?.uppercase() ?: StadePhysio.ADULTE.name
        if (stade != StadePhysio.ADULTE.name) {
            return STADES_PAR_CODE.entries.find { stade in it.value }?.key ?: StadePhysio.ADULTE
        }
        val minuscules = nom.lowercase()
        return STADES_PAR_NOM.entries.find { (_, mots) -> mots.any { it in minuscules } }?.key ?: StadePhysio.ADULTE
    }

    /** Nom de la maladie du référentiel, déclarée ou reconnue à son nom ; null s'il vaut pour l'animal sain. */
    private fun maladie(nom: String, declaree: Boolean, nomDeclare: String): String? {
        if (declaree) return nomDeclare.ifBlank { nom }
        val minuscules = nom.lowercase()
        return nom.takeIf { MOTS_MALADIE.any { it in minuscules } }
    }

    private fun JsonObject.texte(cle: String): String? = (this[cle] as? JsonPrimitive)?.content
    private fun JsonObject.booleen(cle: String): Boolean? = texte(cle)?.toBoolean()
    private fun JsonObject.entier(cle: String): Int? = texte(cle)?.toIntOrNull()
    private fun JsonObject.nombre(cle: String): Double? = texte(cle)?.toDoubleOrNull()
    private fun JsonObject.objets(cle: String): List<JsonObject> =
        (this[cle] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private companion object {
        val CLES_REFERENTIEL =
            listOf("reference", "allEquations", "allBibliographicReferences", "nutrientRequirements")

        /** À défaut des clés, quatre de ces mots suffisent. */
        val MOTS_REFERENTIEL = listOf(
            "reference", "nutrient", "equation", "bibliographic", "species", "sphysio", "disease", "allequations",
            "nutritionalrequirement", "reflevel"
        )

        /** Noms que [NutrientResolver.normalizeLabel] ne connaît pas. */
        val ALIAS_NUTRIMENTS = mapOf(
            "MET+CYS" to "METHCYS", "PHE+TYR" to "PHENTYR", "TRY" to "TRYPTOPHANE", "THIAMIN" to "VITB1",
            "PYRIDOXIN" to "VITB6", "CYANOCOBALAMIN" to "VITB12", "ASCORBIC" to "VITC"
        )

        /** Noms d'espèce que [Espece.depuisCode] ne connaît pas. */
        val ALIAS_ESPECES = mapOf(
            Espece.CH to listOf("TOUTES", "TOUS"),
            Espece.CHIEN to listOf("CANINE"),
            Espece.CHAT to listOf("FELINE"),
            Espece.LAPIN to listOf("RABBIT", "LAPINE"),
            Espece.PRIMATE to listOf("PRIMATES", "MONKEY", "APE"),
            Espece.RAT to listOf("RATS"),
            Espece.SOURIS to listOf("MOUSE", "MICE"),
            Espece.FURET to listOf("FERRET", "FURETS"),
            Espece.CHEVAL to listOf("HORSE", "EQUINE", "CHEVAUX"),
            Espece.FELIN to listOf("FELINS", "FELINES"),
            Espece.CANIN to listOf("CANINS", "CANINES"),
            Espece.HERBIVORE to listOf("HERBIVORES"),
            Espece.FOLIVORE to listOf("FOLIVORES")
        ).flatMap { (espece, noms) -> noms.map { it to espece } }.toMap()

        val STADES_PAR_CODE = mapOf(
            StadePhysio.CROISSANCE to listOf("CROISSANCE", "GROWTH"),
            StadePhysio.GESTATION to listOf("GESTATION", "GESTANTE", "PREGNANT"),
            StadePhysio.LACTATION to listOf("LACTATION", "LACTANTE", "LACTATING")
        )

        val STADES_PAR_NOM = mapOf(
            StadePhysio.CROISSANCE to listOf("croissance", "growth", "chiot", "chaton", "jeune"),
            StadePhysio.GESTATION to listOf("gestation", "gestante", "pregnant"),
            StadePhysio.LACTATION to listOf("lactation", "lactante", "lactating", "allaitement")
        )

        val MOTS_MALADIE = listOf(
            "cardio", "cardiac", "heart", "cardiaque", "renal", "kidney", "rénal", "rein", "hepatic", "liver",
            "hépatique", "foie", "diabete", "diabetes", "diabétique", "obese", "obesity", "obésité", "cancer",
            "oncol", "tumeur", "allergi", "allergy", "allergique", "gastro", "digestif", "intestinal", "arthro",
            "joint", "articulaire"
        )

        /** Nutriments par nom d'énumération, que les fichiers V2 écrivent (« PhosphProt » pour « PROTP »). */
        val parNomEnum: Map<String, Nutrient> =
            NutrientResolver.nutrimentsStandard.filterIsInstance<Enum<*>>()
                .groupBy { it.name.uppercase() }
                // Un nom porté par deux énumérations est ambigu
                .filterValues { it.size == 1 }
                .mapValues { it.value.single() as Nutrient }
    }
}
