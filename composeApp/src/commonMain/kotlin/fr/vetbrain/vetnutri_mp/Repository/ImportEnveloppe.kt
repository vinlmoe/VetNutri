package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.BiblioRefApi
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ReferenceEvApi
import fr.vetbrain.vetnutri_mp.Data.ReferenceNutrientApi
import fr.vetbrain.vetnutri_mp.Data.SeuilNonReconnu
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.nutrimentDuFichier
import fr.vetbrain.vetnutri_mp.Data.toDomain
import fr.vetbrain.vetnutri_mp.EnLigne.SuiviImport
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.LignesJournal
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/**
 * Import d'une [ApiEnvelope] dans les dépôts, dans l'ordre des dépendances : une instance par import, qui en tient
 * le décompte. Un élément refusé est compté et journalisé sans arrêter les autres ; un dépôt absent est sauté.
 */
internal class ImportEnveloppe(
    private val animalRepository: AnimalRepository,
    private val foodRepository: FoodRepository?,
    private val equationRepository: EquationRepository?,
    private val referenceRepository: ReferenceEvRepositoryInterface?,
    private val biblioRepository: BiblioRefRepository?,
    private val consultationRepository: ConsultationRepository?,
    private val recipeRepository: RecipeRepository?,
    private val conseilRepository: ConseilRepository?,
    private val listener: ExportImportRepository.ImportProgressListener?
) {
    private var total = 1
    private var traites = 0
    private var erreurs = 0
    private var aliments = 0
    private var rations = 0

    /** Aliments en base, lus au premier besoin, une fois ceux du fichier importés. */
    private var alimentsConnus: MutableSet<String>? = null

    suspend fun importer(envelope: ApiEnvelope): ExportImportRepository.ImportCounts {
        total = with(envelope) {
            foods.size + equations.size + biblioRefs.size + animals.size + references.size + recipes.size +
                conseils.size + consultationKeywords.size
        }.coerceAtLeast(1)
        avancer(0)

        val biblio = biblioRepository?.let { depot ->
            chacun("biblio", envelope.biblioRefs, { it.firstAuthor }) { depot.insertBiblioRef(it.toDomain()) }
        } ?: 0
        consultationRepository?.let { depot ->
            chacun("motsCles", envelope.consultationKeywords, { it.label }) {
                depot.saveKeyword(ConsultationKeyword(uuid = it.uuid, label = it.label))
            }
        }
        // Une publication absente du fichier et de la base laisserait un lien mort : elle n'est pas rattachée
        val publications = biblioRepository?.getAllBiblioRefs()?.first().orEmpty().associateBy { it.uuid }
        val equations = importerEquations(envelope, publications)
        importerAliments(envelope.foods, publications)
        val references = importerReferences(envelope.references, publications)
        val animaux = importerAnimaux(envelope.animals)
        val recettes = recipeRepository?.let { depot ->
            chacun("recettes", envelope.recipes, { it.name }) { recette ->
                val lue = recette.toDomain()
                lue.aliments.forEach { creerAlimentAbsent(it.refAlimUnif) }
                depot.importRecipe(lue)
            }
        } ?: 0
        val conseils = conseilRepository?.let { depot ->
            chacun("conseils", envelope.conseils, { it.title }) { depot.saveConseil(it.toDomain()).getOrThrow() }
        } ?: 0

        return ExportImportRepository.ImportCounts(
            animals = animaux,
            foods = aliments,
            equations = equations,
            references = references,
            biblios = biblio,
            rations = rations,
            recipes = recettes,
            conseils = conseils,
            errorCount = erreurs
        )
    }

    // --- Suivi ---------------------------------------------------------------------------------

    private fun avancer(unites: Int = 1) {
        traites += unites
        listener?.onProgress?.invoke((0.1 + 0.9 * (traites.toDouble() / total)).coerceIn(0.0, 1.0))
    }

    private fun debut(type: String, nombre: Int) = noter("${translate("import.journal.$type")} ($nombre)…")

    private fun bilan(type: String, faits: Int, nombre: Int) =
        noter("${translate("import.journal.$type")}${deuxPoints()} $faits / $nombre")

    private fun noter(texte: String) {
        listener?.onLog?.invoke(texte)
    }

    /** Ligne reprise dans le résultat de l'import, en plus du journal. */
    private fun noterErreur(texte: String) = noter(LignesJournal.erreur(texte))

    /** Exécute [action] ; un échec est compté et journalisé sous [type] et [nom]. Vrai si elle a abouti. */
    private suspend fun tenter(type: String, nom: String?, action: suspend () -> Unit): Boolean = try {
        action()
        true
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        erreurs++
        val element = listOfNotNull(translate("import.journal.$type"), nom?.ifBlank { null }).joinToString(", ")
        noterErreur("$element${deuxPoints()} ${e.messageLisible()}")
        false
    }

    /** Importe [elements] un par un ; [interrompre] arrête la suite. Renvoie le nombre d'éléments importés. */
    private suspend fun <T> chacun(
        type: String,
        elements: List<T>,
        nom: (T) -> String?,
        interrompre: suspend () -> Boolean = { false },
        importer: suspend (T) -> Unit
    ): Int {
        if (elements.isEmpty()) return 0
        debut(type, elements.size)
        var faits = 0
        for (element in elements) {
            if (interrompre()) break
            if (tenter(type, nom(element)) { importer(element) }) faits++
            avancer()
        }
        bilan(type, faits, elements.size)
        return faits
    }

    // --- Catalogue -----------------------------------------------------------------------------

    /** Une équation refusée arrête l'import : les référentiels qui suivent la citeraient sans elle. */
    private suspend fun importerEquations(envelope: ApiEnvelope, publications: Map<String, BiblioRef>): Int {
        if (equationRepository == null || envelope.equations.isEmpty()) return 0
        val nombre = envelope.equations.size
        debut("equations", nombre)
        for (lue in envelope.equations) {
            // Fichier d'avant la publication des équations : celle déjà connue ici reste
            val equation = lue.toDomain(
                publications[lue.biblioRefId]
                    ?: equationRepository.getEquationById(lue.uuid)?.bib?.uuid?.let { publications[it] }
            )
            if (equation.specie == Espece.INCONNUE) {
                noterErreur(translate("import.journal.especeInconnue", lue.specie.orEmpty(), lue.name))
            }
            equation.nutrientCode?.let { noterErreur(translate("import.journal.nutrimentInconnu", it, lue.name)) }
            equationRepository.saveEquation(equation)
            avancer()
        }
        bilan("equations", nombre, nombre)
        return nombre
    }

    private suspend fun importerAliments(lus: List<FoodApi>, publications: Map<String, BiblioRef>) {
        if (foodRepository == null || lus.isEmpty()) return
        debut("aliments", lus.size)
        // Un aliment sans identifiant (anciennes sauvegardes) en reçoit un stable, tiré de sa position et de son nom
        val identifies = lus.mapIndexed { index, aliment ->
            if (aliment.uuid.isNotBlank()) aliment
            else aliment.copy(uuid = "legacy-food-${index + 1}-${aliment.name.orEmpty().hashCode().toString(16)}")
        }
        val inconnues = valeursInconnues(identifies)
        tenter("aliments", null) {
            val bilan = foodRepository.importFoodsDomain(
                identifies.map { lu ->
                    lu.toDomain().copy(biblioRefs = lu.biblioRefIds.mapNotNull { publications[it] })
                },
                inconnues = inconnues
            )
            aliments += bilan.importedCount + bilan.updatedCount
            erreurs += bilan.errorCount
            avancer(lus.size)
        }
        bilan("aliments", aliments, lus.size)
    }

    /**
     * Valeurs dont cette version ne connaît pas le nutriment : signalées, une fois par code, et proposées à
     * l'utilisateur. Aucune si l'import n'est pas suivi à l'écran.
     */
    private fun valeursInconnues(lus: List<FoodApi>): List<ValeurInconnue> {
        if (listener == null) return emptyList()
        val inconnues = lus.flatMap { aliment ->
            aliment.nutrients.filterKeys { nutrimentDuFichier(it) == null }
                .map { (code, valeur) -> ValeurInconnue(CustomNutrient.fromLabel(code), aliment.uuid, valeur) }
        }
        inconnues.groupingBy { it.nutriment.nameToString() }.eachCount().toList().sortedBy { it.first }
            .forEach { (code, nombre) ->
                noterErreur(translate("import.journal.nutrimentAlimentsInconnu", code, nombre.toString()))
            }
        return inconnues
    }

    private suspend fun importerReferences(lues: List<ReferenceEvApi>, publications: Map<String, BiblioRef>): Int {
        if (referenceRepository == null || lues.isEmpty()) return 0
        val equations = equationRepository?.getAllEquations().orEmpty().associateBy { it.uuid }
        return chacun("referentiels", lues, { it.nom }) {
            referenceRepository.saveReferenceEv(it.versReference(equations, publications))
        }
    }

    private fun ReferenceEvApi.versReference(
        equations: Map<String, Equation>,
        publications: Map<String, BiblioRef>
    ): ReferenceEv {
        val especeLue = Espece.getFromString(espece) ?: Espece.INCONNUE
        val reference = ReferenceEv(
            uuid = uuid,
            nom = nom,
            description = description,
            maladie = maladie,
            nomMaladie = nomMaladie,
            nomEnergie = nomEnergie,
            consistent = consistent,
            espece = especeLue,
            stadePhysio = StadePhysio.valueOf(stadePhysio)
        )
        if (especeLue == Espece.INCONNUE) {
            reference.especeCode = espece
            noterErreur(translate("import.journal.especeInconnue", espece, nom))
        }
        reference.equationBW = equations[equationBW]
        reference.equationBEE = equations[equationBEE]
        reference.equationDEcom = equations[equationDEcom]
        reference.equationDEraw = equations[equationDEraw]
        reference.equationME = equations[equationME]
        equationsNut.mapNotNullTo(reference.equationsNut) { equations[it] }
        nutrients.forEach { reference.ajouterSeuil(it, publications[it.biblioRefId]) }
        if (coefficients.isNotEmpty()) {
            // Ceux du fichier remplacent les coefficients « Normal » qu'un référentiel neuf porte déjà
            val groupes = reference.coefficientsParGroupe()
            groupes.values.forEach { it.clear() }
            coefficients.forEach { groupes[it.groupType]?.add(CoefP(it.uuid, it.description, it.coef, it.groupUUID)) }
        }
        return reference
    }

    /** Un seuil que cette version ne sait pas lire est gardé tel quel, hors des calculs. */
    private fun ReferenceEv.ajouterSeuil(seuil: ReferenceNutrientApi, publication: BiblioRef?) {
        val nutriment = nutrimentDuFichier(seuil.nutrientLabel)
        val niveau = Reflevel.entries.find { it.name == seuil.reflevel }
        val unite = UnitReqEnum.getByIdOrNull(seuil.uniteReqId)
        if (nutriment != null && niveau != null && unite != null) {
            definirNutriment(seuil.quantity, nutriment, niveau, unite, publication ?: BiblioRef())
            return
        }
        seuilsNonReconnus.add(
            SeuilNonReconnu(
                seuil.nutrientLabel, seuil.reflevel, seuil.quantity, nutriment?.ue?.getID() ?: 0, seuil.uniteReqId,
                publication?.uuid
            )
        )
        noterErreur(
            if (nutriment == null) translate("import.journal.nutrimentInconnu", seuil.nutrientLabel, nom)
            else translate("import.journal.uniteInconnue", nomTraduitNutriment(nutriment), nom)
        )
    }

    // --- Animaux -------------------------------------------------------------------------------

    /** Importe les animaux, leurs consultations et leurs rations. */
    private suspend fun importerAnimaux(lus: List<AnimalApi>): Int {
        if (lus.isEmpty()) return 0
        // Restaurer par-dessus la même base : `saveAnimal` insère, et un identifiant déjà pris serait refusé
        val connus = mutableSetOf<String>()
        tenter("animaux", null) { animalRepository.getAllAnimals().mapTo(connus) { it.uuid } }
        // Identifiants pris par un autre espace : inutile d'essayer les suivants, tout l'import est à reprendre
        val aReprendre: suspend () -> Boolean = { currentCoroutineContext()[SuiviImport]?.espaceDuRefus != null }
        return chacun("animaux", lus, { it.name }, aReprendre) { lu ->
            val animal = lu.toDomain()
            // Le fichier ne porte pas le lien vers l'animal, et `updateAnimal` ne le renseigne pas
            animal.consultations.forEach { it.idAnim = animal.uuid }
            if (animal.uuid in connus) {
                animalRepository.updateAnimal(animal)
            } else {
                animalRepository.saveAnimal(animal)
                connus += animal.uuid
            }
            if (consultationRepository != null) {
                animal.consultations.forEach { consultation ->
                    consultation.rations.flatMap { it.alimentMutableList }
                        .forEach { creerAlimentAbsent(it.refAlimUnif) }
                    consultationRepository.saveConsultation(consultation)
                }
            }
            rations += animal.consultations.sumOf { it.rations.size }
        }
    }

    /** Crée une fiche réduite à un nom pour l'aliment [id] s'il manque : la base refuse une ligne sans son aliment. */
    private suspend fun creerAlimentAbsent(id: String?) {
        if (foodRepository == null || id.isNullOrEmpty()) return
        val connus = alimentsConnus ?: foodRepository.getAllFoodIds().toMutableSet().also { alimentsConnus = it }
        if (id in connus) return
        val nom = "Aliment importé $id"
        if (tenter("aliments", nom) { foodRepository.insertFood(AlimentEv(uuid = id, nom = nom)) }) {
            connus += id
            aliments++
        }
    }
}

private fun BiblioRefApi.toDomain() = BiblioRef(
    uuid = uuid,
    firstAuthor = firstAuthor,
    year = year,
    completeRef = completeRef,
    comments = comments,
    bibtex = bibtex,
    consistent = consistent
)
