package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvLight
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.TroupeauJson
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Data.jsonStocke
import fr.vetbrain.vetnutri_mp.Data.nutrimentDuFichier
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.datetime.LocalDate
import kotlinx.serialization.encodeToString

/** Contenu d'une colonne JSON ; null si elle est vide ou illisible : la fiche s'ouvre alors sans lui. */
private inline fun <reified T> String?.lireColonneJson(): T? =
    if (isNullOrBlank()) null
    else lireOuNull("Mappers", "Colonne JSON illisible") { jsonStocke.decodeFromString<T>(this) }

private inline fun <reified T> String?.lireListeJson(): MutableList<T> =
    lireColonneJson<List<T>>().orEmpty().toMutableList()

/** Identifiants séparés par des virgules. */
private fun String?.lireIdentifiants(): MutableList<String> =
    if (isNullOrBlank()) mutableListOf() else split(",").toMutableList()

/** Date ISO d'une colonne ; null si elle est vide ou illisible. */
internal fun String?.lireDate(): LocalDate? = this?.let(LocalDate.Formats.ISO::parseOrNull)

// Les colonnes numériques de CONSULTATIONS ne sont pas nullables : 0 y veut dire « non renseigné ».
private fun Double.siRenseigne(): Double? = takeIf { it != 0.0 }
private fun Int.siRenseigne(): Int? = takeIf { it != 0 }

/** Noms des espèces écrites sous un ancien format, sans les textes vides. */
private fun nomsEspeces(textes: List<String>): MutableList<String> =
    textes.map(Espece::nomOuTexte).filterTo(mutableListOf()) { it.isNotEmpty() }

/** Indications d'un aliment ; un texte inconnu est écarté, sauf « AUTRE » écrit en toutes lettres. */
private fun lireIndications(colonne: String?): MutableList<AlimIndic> =
    colonne.lireIdentifiants().mapNotNullTo(mutableListOf()) { texte ->
        AlimIndic.getFromString(texte).takeIf { it != AlimIndic.AUTRE || texte.trim().uppercase() == "AUTRE" }
    }

/**
 * Conversions entre les entités de la base et les modèles du domaine.
 * Aliments (utilisés par tous les imports), consultations, animaux et pesées : figés par `MappersTest`.
 */
object Mappers {

    fun AnimalEv.toEntity(): AnimalEntity = AnimalEntity(
        uuid = uuid,
        nom = nom,
        dead = dead,
        id = id ?: "",
        sexId = sexId,
        specieId = specieId,
        ownerName = ownerName,
        birthdate = birthdate?.toString() ?: "",
        race = race,
        summary = summary,
        jsonbinId = jsonbinId,
        exam = exam,
        examStudentId = examStudentId,
        examStudentNumber = examStudentNumber,
        examExerciseId = examExerciseId,
        herdTypesJson = TroupeauJson.typesVersJson(typesTroupeau)
    )

    fun AnimalEntity.toData(
        consultations: List<ConsultationEntity> = emptyList(),
        weights: List<WeightEntity> = emptyList()
    ): AnimalEv = AnimalEv(
        uuid = uuid,
        nom = nom ?: "",
        dead = dead,
        id = id?.takeIf { it.isNotEmpty() },
        sexId = sexId,
        specieId = specieId ?: "",
        ownerName = ownerName ?: "",
        birthdate = birthdate.lireDate(),
        race = race ?: "",
        summary = summary ?: "",
        jsonbinId = jsonbinId,
        exam = exam,
        examStudentId = examStudentId,
        examStudentNumber = examStudentNumber,
        examExerciseId = examExerciseId,
        consultations = consultations.mapTo(mutableListOf()) { it.toData() },
        weightHistory = weights.mapTo(mutableListOf()) { it.toData() },
        typesTroupeau = TroupeauJson.typesDepuisJson(herdTypesJson)
    )

    fun ConsultationEv.toEntity(): ConsultationEntity = ConsultationEntity(
        uuid = uuid,
        idAnim = idAnim,
        date = date?.toString() ?: "",
        objectConsult = objectConsult,
        observation = observation,
        cRendu = cRendu,
        weight = weight ?: 0.0,
        idealWeight = idealWeight ?: 0.0,
        water = water ?: 0.0,
        bodyFat = bodyFat ?: 0.0,
        methodAnalysis = methodAnalysis,
        BCS = BCS ?: 0,
        k1Id = k1Id ?: "",
        k1Value = k1Value ?: 0.0,
        k2Id = k2Id ?: "",
        k2Value = k2Value ?: 0.0,
        k3Id = k3Id ?: "",
        k3Value = k3Value ?: 0.0,
        k4Id = k4Id ?: "",
        k4Value = k4Value ?: 0.0,
        k5Id = k5Id ?: "",
        k5Value = k5Value ?: 0.0,
        nLittle = nLittle ?: 0,
        pAdult = pAdult ?: 0.0,
        coefGes = coefGes ?: 0,
        coefLact = coefLact ?: 0,
        MCS = MCS ?: 0,
        referenceGeneraleId = referenceGeneraleId,
        referencesMaladiesJson = referencesMaladies.joinToString(","),
        keywordsJson = keywordIds.joinToString(","),
        coefficientAjustement = coefficientAjustement,
        prescriptionAnamnese = prescriptionAnamnese.ifBlank { "" },
        prescriptionExamenClinique = prescriptionExamenClinique.ifBlank { "" },
        prescriptionFacteurNutritionnelClef = prescriptionFacteurNutritionnelClef.ifBlank { "" },
        prescriptionAdditionalText = prescriptionAdditionalText.ifBlank { "" },
        prescriptionSelectedConseilIdsJson = jsonStocke.encodeToString(prescriptionSelectedConseilIds),
        prescriptionLocalHtmlSectionsJson = jsonStocke.encodeToString(prescriptionLocalHtmlSections),
        prescriptionSelectedRationIdsJson = jsonStocke.encodeToString(prescriptionSelectedRationIds),
        typeConsultation = typeConsultation.name,
        profilEvolutif = profilEvolutif?.name,
        herdParamsJson = TroupeauJson.parametresVersJson(parametresTroupeau),
        weightForecastJson = selectionPrevisionPoids?.let { jsonStocke.encodeToString(it) }
    )

    fun ConsultationEntity.toData(
        rations: List<RationEntity> = emptyList(),
        suppVars: List<SupplementalVariableEntity> = emptyList()
    ): ConsultationEv = ConsultationEv(
        uuid = uuid,
        idAnim = idAnim,
        date = date.lireDate(),
        objectConsult = objectConsult ?: "",
        observation = observation ?: "",
        cRendu = cRendu ?: "",
        weight = weight.siRenseigne(),
        idealWeight = idealWeight.siRenseigne(),
        water = water.siRenseigne(),
        bodyFat = bodyFat.siRenseigne(),
        methodAnalysis = methodAnalysis ?: "",
        BCS = BCS.siRenseigne(),
        k1Id = k1Id?.ifBlank { null },
        k1Value = k1Value.siRenseigne(),
        k2Id = k2Id?.ifBlank { null },
        k2Value = k2Value.siRenseigne(),
        k3Id = k3Id?.ifBlank { null },
        k3Value = k3Value.siRenseigne(),
        k4Id = k4Id?.ifBlank { null },
        k4Value = k4Value.siRenseigne(),
        k5Id = k5Id?.ifBlank { null },
        k5Value = k5Value.siRenseigne(),
        nLittle = nLittle.siRenseigne(),
        pAdult = pAdult.siRenseigne(),
        coefGes = coefGes.siRenseigne(),
        coefLact = coefLact.siRenseigne(),
        MCS = MCS.siRenseigne(),
        suppVarp = suppVars.mapTo(mutableListOf()) { it.toData() },
        rations = rations.mapTo(mutableListOf()) { it.toData() },
        referenceGeneraleId = referenceGeneraleId,
        referencesMaladies = referencesMaladiesJson.lireIdentifiants(),
        keywordIds = keywordsJson.lireIdentifiants(),
        coefficientAjustement = coefficientAjustement,
        prescriptionAnamnese = prescriptionAnamnese ?: "",
        prescriptionExamenClinique = prescriptionExamenClinique ?: "",
        prescriptionFacteurNutritionnelClef = prescriptionFacteurNutritionnelClef ?: "",
        prescriptionAdditionalText = prescriptionAdditionalText ?: "",
        prescriptionSelectedConseilIds = prescriptionSelectedConseilIdsJson.lireListeJson(),
        prescriptionLocalHtmlSections = prescriptionLocalHtmlSectionsJson.lireListeJson(),
        prescriptionSelectedRationIds = prescriptionSelectedRationIdsJson.lireListeJson(),
        typeConsultation = TypeConsultation.fromName(typeConsultation),
        profilEvolutif = ProfilEvolutif.fromName(profilEvolutif),
        parametresTroupeau = TroupeauJson.parametresDepuisJson(herdParamsJson),
        selectionPrevisionPoids = weightForecastJson.lireColonneJson()
    )

    fun ConsultationKeyword.toEntity(): ConsultationKeywordEntity = ConsultationKeywordEntity(uuid, label)

    fun ConsultationKeywordEntity.toData(): ConsultationKeyword = ConsultationKeyword(uuid, label)

    fun Ration.toEntity(): RationEntity = RationEntity(
        uuid = uuid,
        idConsult = idConsult,
        name = name,
        coef = coef,
        actual = actual,
        number = number,
        espece = espece ?: "",
        recette = recette,
        description = description,
        etapeEvolutive = etapeEvolutive,
        poids = poids,
        refRationParente = refRationParente,
        nomLibre = nomLibre
    )

    fun RationEntity.toData(
        aliments: List<AlimentRationEntity> = emptyList(),
        suppVars: List<RationSupplementalVariableEntity> = emptyList()
    ): Ration = Ration(
        uuid = uuid,
        idConsult = idConsult,
        name = name ?: "",
        coef = coef,
        actual = actual,
        number = number,
        espece = espece ?: "",
        recette = recette,
        description = description ?: "",
        alimentMutableList = aliments.mapTo(mutableListOf()) { it.toData() },
        etapeEvolutive = etapeEvolutive,
        poids = poids,
        refRationParente = refRationParente,
        suppVarp = suppVars.mapTo(mutableListOf()) { it.toData() },
        nomLibre = nomLibre
    )

    /** Variables d'énergie de la consultation, prêtes à être enregistrées ; sans variable choisie, écartées. */
    fun ConsultationEv.toSupplementalVariableEntities(): List<SupplementalVariableEntity> =
        suppVarp.mapNotNull { v -> v.variable?.let { SupplementalVariableEntity(uuid, it.uuid, v.varue ?: 0.0) } }

    /** Variables d'énergie propres à l'étape, prêtes à être enregistrées ; sans variable choisie, écartées. */
    fun Ration.toSupplementalVariableEntities(): List<RationSupplementalVariableEntity> =
        suppVarp.mapNotNull { v -> v.variable?.let { RationSupplementalVariableEntity(uuid, it.uuid, v.varue ?: 0.0) } }

    fun SupplementalVariableEntity.toData(): SupplementalvariableP =
        SupplementalvariableP(VariableKind.getById(variableKind), value)

    fun RationSupplementalVariableEntity.toData(): SupplementalvariableP =
        SupplementalvariableP(VariableKind.getById(variableKind), value)

    fun AlimentRation.toEntity(): AlimentRationEntity = AlimentRationEntity(
        uuid = uuid,
        refAlimUnif = refAlimUnif ?: "",
        refRation = refRation ?: "",
        quantity = quantite,
        refTarget = refTarget ?: 0
    )

    /** Ligne de ration sans sa fiche ([AlimentRation.aliment]), que l'appelant charge à part. */
    fun AlimentRationEntity.toData(): AlimentRation = AlimentRation(
        uuid = uuid,
        uuidUnif = refAlimUnif,
        quantite = quantity,
        refAlimUnif = refAlimUnif,
        refRation = refRation,
        refTarget = refTarget
    )

    /** `RefRation` vaut "" sans ration, or la colonne est une clé étrangère : l'appelant la fixe avant d'écrire. */
    fun AlimentEv.toFoodEntity(): FoodEntity = FoodEntity(
        uuid = uuid,
        groupAlim = group?.ordinal ?: 0,
        typeAlim = typeAliment?.ordinal ?: 0,
        ingredients = ingredients ?: "",
        price = price ?: 0.0,
        categPrice = categPrice ?: "",
        brand = brand ?: "",
        gamme = gamme ?: "",
        cont = (cont ?: ContEnum.NO).name,
        unitPres = 0,
        quantityPres = quantInt ?: 0.0,
        version = 1,
        date = "",
        nameDef = nom ?: "",
        consistent = if (consistent) 1 else 0,
        deprecated = if (deprecated) 1 else 0,
        DataB = dataB ?: "",
        RefRation = rationUUID?.ifBlank { null } ?: "",
        name = nom,
        quantite = quantInt ?: 0.0,
        lastUpdateDate = lastUpdateDate,
        imageRef = imageRef,
        especesJson = especes.ifEmpty { null }?.joinToString(","),
        indicationsJson = indicat.ifEmpty { null }?.joinToString(",") { it.name }
    )

    /** Aliment complet ; [especes] (table ESPECES_ALIMENTS) ne sert que si la fiche n'a pas sa propre liste. */
    fun FoodEntity.toAlimentEv(
        especes: List<EspeceAlimentEntity> = emptyList(),
        nutrientValues: List<NutrientValueEntity> = emptyList(),
        biblioRefs: List<BiblioRef> = emptyList(),
        energyPerSpecies: List<EnergyPerSpeciesEntity> = emptyList()
    ): AlimentEv = AlimentEv(
        uuid = uuid,
        nom = nameDef,
        typeAliment = FoodKind.entries.getOrNull(typeAlim),
        group = GroupAlim.entries.getOrNull(groupAlim),
        consistent = consistent == 1,
        deprecated = deprecated == 1,
        price = price,
        categPrice = categPrice,
        ingredients = ingredients,
        brand = brand,
        gamme = gamme,
        quantInt = quantityPres,
        dataB = DataB,
        lastUpdateDate = lastUpdateDate,
        imageRef = imageRef,
        especes = nomsEspeces(especesJson?.ifEmpty { null }?.split(",") ?: especes.map { it.espece }),
        indicat = lireIndications(indicationsJson),
        valMap = nutrientValues.toNutrientValueMap(),
        cont = ContEnum.getByName(cont),
        rationUUID = RefRation ?: "",
        biblioRefs = biblioRefs,
        energieParEspece = energyPerSpecies.associate { it.espece to it.value }
    )

    /** Ce que les listes et la recherche montrent d'un aliment, sans ses valeurs nutritionnelles. */
    fun FoodEntity.toAlimentEvLight(): AlimentEvLight = AlimentEvLight(
        uuid = uuid,
        nom = nameDef,
        typeAliment = FoodKind.entries.getOrNull(typeAlim),
        group = GroupAlim.entries.getOrNull(groupAlim),
        brand = brand,
        gamme = gamme,
        especes = nomsEspeces(especesJson.orEmpty().split(",")),
        indicat = lireIndications(indicationsJson),
        deprecated = deprecated == 1,
        dataB = DataB
    )

    /** Zéro est gardé (valeur connue, à distinguer d'une absence) ; une valeur négative est écartée. */
    fun Map<Nutrient, NutrientQuantity>.toNutrientValueEntities(alimentUuid: String): List<NutrientValueEntity> =
        mapNotNull { (nutriment, quantite) ->
            if (quantite.value >= 0) NutrientValueEntity(alimentUuid, nutriment.label, quantite.value) else null
        }

    /** Un libellé inconnu devient un nutriment personnel ; la quantité garde le libellé enregistré. */
    fun List<NutrientValueEntity>.toNutrientValueMap(): MutableMap<Nutrient, NutrientQuantity> =
        associateTo(mutableMapOf()) {
            NutrientResolver.resolveStoredLabel(it.nutrientLabel) to NutrientQuantity(it.value, it.nutrientLabel)
        }

    fun WeightDate.toEntity(): WeightEntity = WeightEntity(uuid, refAnimal, date.toString(), value)

    /** Une pesée à la date illisible est datée du 1er janvier 2000 plutôt que perdue. */
    fun WeightEntity.toData(): WeightDate =
        WeightDate(uuid, refAnimal, date.lireDate() ?: LocalDate(2000, 1, 1), value)

    fun Equation.toEntity(): EquationEntity = EquationEntity(
        uuid = uuid,
        name = name,
        description = description,
        equationScript = equationScript,
        specie = codeEspece(),
        kind = kindCode?.takeIf { kind == EquationKind.INDICATOR } ?: kind.colonneNature(),
        consistent = consistent,
        bibRef = bib.uuid.ifEmpty { null },
        variables = kind.colonneVariables(),
        nutrient = codeNutriment(),
        ratio = ratio
    )

    /** Un code d'espèce, de nature ou de nutriment inconnu (version plus récente) est gardé à côté, puis réécrit. */
    fun EquationEntity.toDomain(biblioRef: BiblioRef? = null): Equation {
        val nutriment = nutrient?.let(::nutrimentDuFichier)
        val espece = Equation.especeLue(specie)
        val nature = EquationKind.deColonnes(kind, variables)
        return Equation(
            uuid = uuid,
            name = name,
            description = description,
            equationScript = equationScript,
            kind = nature ?: EquationKind.INDICATOR,
            kindCode = kind.takeIf { nature == null },
            specie = espece,
            specieCode = specie.takeIf { espece == Espece.INCONNUE },
            nutrientCode = nutrient.takeIf { nutriment == null },
            nutrient = nutriment,
            bib = biblioRef ?: BiblioRef(),
            consistent = consistent,
            ratio = ratio,
            variables = mutableListOf()
        )
    }

    fun BiblioRef.toEntity(): BiblioRefEntity =
        BiblioRefEntity(uuid, firstAuthor, year, completeRef, comments, bibtex, consistent)

    fun BiblioRefEntity.toDomain(): BiblioRef =
        BiblioRef(uuid, firstAuthor, year, completeRef, comments, bibtex, consistent)
}
