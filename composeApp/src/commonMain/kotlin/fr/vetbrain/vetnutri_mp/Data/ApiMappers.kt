package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKindResolver
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Export.TextAlignment
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Export.TextFormatting
import kotlin.time.Instant

// Passage du domaine au fichier d'échange (ApiModels.kt) et retour.

/** Fiche « sans source » que porte une équation ou un besoin importé sans référence. */
const val BIBLIO_PAR_DEFAUT = "default-biblio"

private const val DESCRIPTION_COEF_PAR_DEFAUT = "Normal"

/** Fiche complète, pesées et consultations comprises. */
fun AnimalEv.toApi(): AnimalApi =
    AnimalApi(
        uuid = uuid,
        name = nom,
        isDead = dead,
        externalId = id,
        sexId = sexId,
        specieId = specieId,
        ownerName = ownerName,
        birthdate = birthdate,
        breed = race,
        summary = summary,
        exam = exam,
        examStudentId = examStudentId,
        examStudentNumber = examStudentNumber,
        examExerciseId = examExerciseId,
        weights = weightHistory.map { it.toApi() },
        consultations = consultations.map { it.toApi() },
        herdTypes = typesTroupeau
    )

/** Fiche complète ; les aliments des rations restent à rattacher par leur UUID. */
fun AnimalApi.toDomain(): AnimalEv =
    AnimalEv(
        uuid = uuid,
        nom = name,
        dead = isDead,
        id = externalId,
        sexId = sexId,
        specieId = specieId,
        ownerName = ownerName,
        birthdate = birthdate,
        race = breed,
        summary = summary,
        exam = exam,
        examStudentId = examStudentId,
        examStudentNumber = examStudentNumber,
        examExerciseId = examExerciseId,
        consultations = consultations.map { it.toDomain() }.toMutableList(),
        weightHistory = weights.map { it.toDomain() }.toMutableList(),
        typesTroupeau = herdTypes?.toMutableList()
    )

/** Pesée. */
fun WeightDate.toApi(): WeightEntryApi = WeightEntryApi(uuid = uuid, date = date, valueKg = value)

/** Pesée, sans l'UUID de l'animal, que le fichier ne répète pas. */
fun WeightEntryApi.toDomain(): WeightDate = WeightDate(uuid = uuid, refAnimal = "", date = date, value = valueKg)

/** Consultation, avec ses rations et l'état de son ordonnance. */
fun ConsultationEv.toApi(): ConsultationApi =
    ConsultationApi(
        uuid = uuid,
        date = date,
        objective = objectConsult,
        observation = observation,
        report = cRendu,
        weightKg = weight,
        idealWeightKg = idealWeight,
        waterMl = water,
        bodyFatPercent = bodyFat,
        bcs = BCS,
        mcs = MCS,
        methodAnalysis = methodAnalysis,
        k1Id = k1Id,
        k1Value = k1Value,
        k2Id = k2Id,
        k2Value = k2Value,
        k3Id = k3Id,
        k3Value = k3Value,
        k4Id = k4Id,
        k4Value = k4Value,
        k5Id = k5Id,
        k5Value = k5Value,
        nLittle = nLittle,
        pAdult = pAdult,
        coefGes = coefGes,
        coefLact = coefLact,
        referenceGeneraleId = referenceGeneraleId,
        diseaseReferences = referencesMaladies,
        coefficientAjustement = coefficientAjustement,
        keywords = keywordIds.toList(),
        prescriptionAnamnese = prescriptionAnamnese,
        prescriptionExamenClinique = prescriptionExamenClinique,
        prescriptionFacteurNutritionnelClef = prescriptionFacteurNutritionnelClef,
        prescriptionAdditionalText = prescriptionAdditionalText,
        prescriptionSelectedConseilIds = prescriptionSelectedConseilIds.toList(),
        prescriptionLocalHtmlSections = prescriptionLocalHtmlSections.toList(),
        prescriptionSelectedRationIds = prescriptionSelectedRationIds.toList(),
        supplementalVariables = suppVarp.toSupplementalVariablesApi(),
        rations = rations.map { it.toApi() },
        consultationType = typeConsultation.name,
        evolutiveProfile = profilEvolutif?.name,
        herdParameters = parametresTroupeau,
        weightForecastSelection = selectionPrevisionPoids
    )

/** Consultation ; les aliments des rations restent à rattacher par leur UUID. */
fun ConsultationApi.toDomain(): ConsultationEv =
    ConsultationEv(
        uuid = uuid,
        date = date,
        objectConsult = objective,
        observation = observation,
        cRendu = report,
        weight = weightKg,
        idealWeight = idealWeightKg,
        water = waterMl,
        bodyFat = bodyFatPercent,
        BCS = bcs,
        MCS = mcs,
        methodAnalysis = methodAnalysis,
        k1Id = k1Id,
        k1Value = k1Value,
        k2Id = k2Id,
        k2Value = k2Value,
        k3Id = k3Id,
        k3Value = k3Value,
        k4Id = k4Id,
        k4Value = k4Value,
        k5Id = k5Id,
        k5Value = k5Value,
        nLittle = nLittle,
        pAdult = pAdult,
        coefGes = coefGes,
        coefLact = coefLact,
        suppVarp = supplementalVariables.toSupplementalVariablesDomain(),
        rations = rations.map { it.toDomain() }.toMutableList(),
        referenceGeneraleId = referenceGeneraleId,
        referencesMaladies = diseaseReferences.toMutableList(),
        keywordIds = keywords.toMutableList(),
        coefficientAjustement = coefficientAjustement,
        prescriptionAnamnese = prescriptionAnamnese,
        prescriptionExamenClinique = prescriptionExamenClinique,
        prescriptionFacteurNutritionnelClef = prescriptionFacteurNutritionnelClef,
        prescriptionAdditionalText = prescriptionAdditionalText,
        prescriptionSelectedConseilIds = prescriptionSelectedConseilIds.toMutableList(),
        prescriptionLocalHtmlSections = prescriptionLocalHtmlSections.toMutableList(),
        prescriptionSelectedRationIds = prescriptionSelectedRationIds.toMutableList(),
        typeConsultation = TypeConsultation.fromName(consultationType),
        profilEvolutif = ProfilEvolutif.fromName(evolutiveProfile),
        parametresTroupeau = herdParameters.toMutableList(),
        selectionPrevisionPoids = weightForecastSelection
    )

private fun List<SupplementalvariableP>.toSupplementalVariablesApi(): List<SupplementalVariableApi> =
    mapNotNull { sv -> sv.variable?.let { SupplementalVariableApi(it.name, sv.varue ?: 0.0) } }

/** Une variable que cette version ne connaît pas est ignorée. */
private fun List<SupplementalVariableApi>.toSupplementalVariablesDomain(): MutableList<SupplementalvariableP> =
    mapNotNull { api ->
        VariableKind.entries.find { it.name == api.variable }?.let { SupplementalvariableP(it, api.value) }
    }.toMutableList()

/** Ration ; une ligne dont l'aliment n'est pas chargé n'est pas écrite. */
fun Ration.toApi(): RationApi =
    RationApi(
        uuid = uuid,
        consultationId = idConsult,
        name = name,
        coef = coef,
        isCurrent = actual,
        number = number,
        specie = espece,
        isRecipe = recette,
        description = description,
        items = alimentMutableList.mapNotNull { item ->
            item.aliment?.let { aliment ->
                RationItemApi(
                    uuid = item.uuid,
                    foodId = aliment.uuid,
                    quantity = item.quantite,
                    proportion = item.proportion,
                    weight = item.weight,
                    category = item.category,
                    density = item.densiteEnergetique
                )
            }
        },
        isEvolutiveStep = etapeEvolutive,
        weightKg = poids,
        supplementalVariables = suppVarp.toSupplementalVariablesApi(),
        parentRationId = refRationParente,
        customName = nomLibre
    )

private fun RationApi.toDomain(): Ration =
    Ration(
        uuid = uuid,
        idConsult = consultationId,
        name = name,
        coef = coef,
        actual = isCurrent,
        number = number,
        espece = specie,
        recette = isRecipe,
        description = description,
        etapeEvolutive = isEvolutiveStep,
        poids = weightKg,
        refRationParente = parentRationId,
        nomLibre = customName,
        suppVarp = supplementalVariables.toSupplementalVariablesDomain(),
        alimentMutableList = items.map { item ->
            AlimentRation(
                uuid = item.uuid,
                uuidUnif = item.foodId,
                quantite = item.quantity,
                proportion = item.proportion,
                aliment = null,
                weight = item.weight ?: 1.0,
                category = item.category ?: 0,
                densiteEnergetique = item.density ?: 0.0,
                refAlimUnif = item.foodId,
                refRation = uuid
            )
        }.toMutableList()
    )

/** Aliment ; ses références sont citées par leur UUID. */
fun AlimentEv.toApi(): FoodApi =
    FoodApi(
        uuid = uuid,
        name = nom,
        group = group?.name,
        kind = typeAliment?.name,
        brand = brand,
        price = price,
        categoryPrice = categPrice,
        ingredients = ingredients,
        gamme = gamme,
        presentation = cont?.name,
        presentationQuantity = quantInt,
        deprecated = deprecated,
        dataB = dataB,
        consistent = consistent,
        lastUpdateDate = lastUpdateDate,
        imageRef = imageRef,
        rationId = rationUUID,
        species = especes,
        indications = indicat.map { it.name },
        nutrients = valMap.entries.associate { (nutriment, quantite) -> nutriment.label to quantite.value },
        energyPerSpecies = energieParEspece,
        biblioRefIds = biblioRefs.map { it.uuid }
    )

/** Aliment ; ses références ne portent que leur UUID, l'import les remplace par les fiches complètes. */
fun FoodApi.toDomain(): AlimentEv {
    val aliment = AlimentEv(
        uuid = uuid,
        nom = name,
        group = GroupAlim.entries.find { it.name == group },
        typeAliment = kind?.let(FoodKindResolver::resoudreFoodKindBrut),
        ingredients = ingredients,
        price = price,
        categPrice = categoryPrice,
        brand = brand,
        gamme = gamme,
        // « YES » : ancien nom de la boîte
        cont = presentation?.let { ContEnum.getByName(if (it == "YES") "CAN" else it) },
        quantInt = presentationQuantity,
        deprecated = deprecated ?: false,
        dataB = dataB,
        consistent = consistent ?: false,
        lastUpdateDate = lastUpdateDate,
        imageRef = imageRef,
        especes = species.mapTo(mutableListOf(), Espece::nomOuTexte),
        indicat = indications.map(AlimIndic::getFromString).toMutableList(),
        rationUUID = rationId,
        biblioRefs = biblioRefIds.map { BiblioRef(it) }
    )
    nutrients.forEach { (label, value) ->
        val nutrient = nutrimentDuFichier(label) ?: return@forEach
        // Une seconde écriture du même nutriment ne remplace pas la valeur donnée sous son code exact
        if (nutrient.label == label || nutrient.label !in nutrients) aliment.setNutrient(nutrient, value)
    }
    aliment.energieParEspece = energyPerSpecies.filterValues { it > 0.0 }
    return aliment
}

/** Équation ; une espèce ou un nutriment inconnus de cette version repartent sous leur code d'origine. */
fun Equation.toApi(): EquationApi =
    EquationApi(
        uuid = uuid,
        name = name,
        specie = codeEspece(),
        kind = kind.name,
        nutrient = codeNutriment(),
        script = equationScript,
        variables = variables.map { it.variable },
        ratio = ratio,
        // Une équation lue sans publication porte une fiche vide, d'identifiant tiré au hasard
        biblioRefId = bib.takeIf { it.uuid != BIBLIO_PAR_DEFAUT && !it.estVide() }?.uuid
    )

/** Équation ; [biblio] : publication connue de la base, sinon l'équation reste sans source. */
fun EquationApi.toDomain(biblio: BiblioRef? = null): Equation {
    val espece = Equation.especeLue(specie)
    val nutriment = nutrient?.let(::nutrimentDuFichier)
    return Equation(
        uuid = uuid,
        name = name,
        specie = espece,
        kind = natureEquation(kind.trim()),
        nutrient = nutriment,
        equationScript = script,
        variables = variables
            .mapNotNull { nom -> VariableKind.entries.find { it.variable == nom || it.label == nom } }
            .toMutableList(),
        ratio = ratio,
        bib = biblio ?: BiblioRef(uuid = BIBLIO_PAR_DEFAUT),
        specieCode = specie.takeIf { espece == Espece.INCONNUE },
        nutrientCode = nutrient.takeIf { nutriment == null }
    )
}

/** Nature d'une équation par son nom ou un ancien alias, sans égard à la casse ; besoin énergétique à défaut. */
private fun natureEquation(nom: String): EquationKind =
    EquationKind.entries.find { it.name.equals(nom, ignoreCase = true) }
        ?: when (nom.lowercase()) {
            "energycomp", "energycomposition", "energycompdesc" -> EquationKind.ENERCOMP
            "complnut", "complementary", "complementarynutrient" -> EquationKind.COMPLEMENTARY_NUTRIENT
            "metabolicweight" -> EquationKind.MW
            "needeq" -> EquationKind.NEED
            else -> EquationKind.ENERGYNEED
        }

/** Référence bibliographique. */
fun BiblioRef.toApi(): BiblioRefApi =
    BiblioRefApi(
        uuid = uuid,
        firstAuthor = firstAuthor,
        year = year,
        completeRef = completeRef,
        comments = comments,
        bibtex = bibtex,
        consistent = consistent
    )

/** Référentiel : seuils, coefficients K1 à K5, équations citées par leur UUID. */
fun ReferenceEv.toApiRef(): ReferenceEvApi {
    val seuils = listOf(getRefMapMin(), getRefMapMax(), getRefMapOMin(), getRefMapOMax())
        .flatMap { it.values }
        .map { seuil ->
            ReferenceNutrientApi(
                nutrientLabel = seuil.nutrient.label,
                reflevel = seuil.niveauRelatif.name,
                quantity = seuil.quantite,
                uniteReqId = seuil.uniteReq.getID(),
                biblioRefId = seuil.biblio.uuid
            )
        }
    // Tels quels : la version qui les connaît les relira
    val nonReconnus = seuilsNonReconnus.map {
        ReferenceNutrientApi(it.nutrientCode, it.niveau, it.quantite, it.uniteReqId, it.biblioRefId)
    }
    val coefficients = listOf(modk1, modk2, modk3, modk4, modk5).flatMapIndexed { rang, choix ->
        choix.map { coef ->
            ReferenceCoefficientApi(
                uuid = coef.uuid,
                groupType = "k${rang + 1}",
                description = coef.description ?: DESCRIPTION_COEF_PAR_DEFAUT,
                coef = coef.coef ?: 1.0,
                groupUUID = coef.groupUUID ?: rang
            )
        }
    }
    return ReferenceEvApi(
        uuid = uuid,
        nom = nom,
        description = description,
        maladie = maladie,
        nomMaladie = nomMaladie,
        nomEnergie = nomEnergie,
        consistent = consistent,
        espece = codeEspece(),
        stadePhysio = stadePhysio.name,
        equationBW = equationBW?.uuid,
        equationBEE = equationBEE?.uuid,
        equationDEcom = equationDEcom?.uuid,
        equationDEraw = equationDEraw?.uuid,
        equationME = equationME?.uuid,
        equationsNut = equationsNut.map { it.uuid },
        nutrients = seuils + nonReconnus,
        coefficients = coefficients
    )
}

/** Recette et ses aliments. */
fun Recette.toApi(): RecipeApi =
    RecipeApi(
        uuid = uuid,
        name = name ?: "",
        number = number,
        specie = espece,
        description = description,
        aliments = aliments.map { it.toApi() }
    )

/** Recette et ses aliments, cités par leur UUID. */
fun RecipeApi.toDomain(): Recette =
    Recette(
        uuid = uuid,
        name = name,
        number = number,
        espece = specie,
        description = description,
        aliments = aliments.map { it.toDomain() }.toMutableList()
    )

/** Aliment d'une recette. */
fun AlimentRecette.toApi(): RecipeIngredientApi =
    RecipeIngredientApi(uuid = uuid, foodId = refAlimUnif, quantity = quantity, targetRef = refTarget)

/** Aliment d'une recette, dont l'UUID sera posé à l'import. */
fun RecipeIngredientApi.toDomain(): AlimentRecette =
    AlimentRecette(uuid = uuid, refAlimUnif = foodId, refRecipe = "", quantity = quantity, refTarget = targetRef)

/** Conseil nutritionnel et son contenu. */
fun HtmlSection.toApi(): ConseilApi =
    ConseilApi(
        id = id,
        title = title,
        content = content.toApi(),
        category = category.name,
        tags = tags,
        priority = priority,
        isActive = isActive,
        targetSpecies = targetSpecies,
        targetAgeGroups = targetAgeGroups,
        usageCount = usageCount,
        lastUsed = lastUsed?.toEpochMilliseconds(),
        isTemplate = isTemplate,
        createdAt = createdAt.toEpochMilliseconds(),
        updatedAt = updatedAt.toEpochMilliseconds()
    )

/** Conseil nutritionnel ; lève une exception si sa catégorie ou un alignement n'est pas connu. */
fun ConseilApi.toDomain(): HtmlSection =
    HtmlSection(
        id = id,
        title = title,
        content = content.toDomain(),
        category = SectionCategory.valueOf(category),
        tags = tags,
        priority = priority,
        isActive = isActive,
        targetSpecies = targetSpecies,
        targetAgeGroups = targetAgeGroups,
        usageCount = usageCount,
        lastUsed = lastUsed?.let { Instant.fromEpochMilliseconds(it) },
        isTemplate = isTemplate,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        updatedAt = Instant.fromEpochMilliseconds(updatedAt)
    )

private fun RichTextContent.toApi() = RichTextContentApi(blocks = blocks.map { it.toApi() })

private fun RichTextContentApi.toDomain() = RichTextContent(blocks = blocks.map { it.toDomain() })

private fun TextBlock.toApi(): TextBlockApi =
    when (this) {
        is TextBlock.Paragraph -> TextBlockApi.Paragraph(id, text, formatting.toApi())
        is TextBlock.Heading -> TextBlockApi.Heading(id, level, text)
        is TextBlock.ListBlock -> TextBlockApi.ListBlock(id, items, isOrdered)
        is TextBlock.TableBlock -> TextBlockApi.TableBlock(id, headers, rows)
        is TextBlock.RawHtml -> TextBlockApi.RawHtml(id, html)
    }

private fun TextBlockApi.toDomain(): TextBlock =
    when (this) {
        is TextBlockApi.Paragraph -> TextBlock.Paragraph(id, text, formatting.toDomain())
        is TextBlockApi.Heading -> TextBlock.Heading(id, level, text)
        is TextBlockApi.ListBlock -> TextBlock.ListBlock(id, items, isOrdered)
        is TextBlockApi.TableBlock -> TextBlock.TableBlock(id, headers, rows)
        is TextBlockApi.RawHtml -> TextBlock.RawHtml(id, html)
    }

private fun TextFormatting.toApi(): TextFormattingApi =
    TextFormattingApi(
        isBold = isBold,
        isItalic = isItalic,
        isUnderline = isUnderline,
        isStrikethrough = isStrikethrough,
        fontSize = fontSize,
        color = color,
        alignment = alignment.name
    )

private fun TextFormattingApi.toDomain(): TextFormatting =
    TextFormatting(
        isBold = isBold,
        isItalic = isItalic,
        isUnderline = isUnderline,
        isStrikethrough = isStrikethrough,
        fontSize = fontSize,
        color = color,
        alignment = TextAlignment.valueOf(alignment)
    )
