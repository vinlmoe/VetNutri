package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeywordApi
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.avecNutrimentsPersonnels
import fr.vetbrain.vetnutri_mp.Data.nutrimentsPersonnelsCites
import fr.vetbrain.vetnutri_mp.Data.sousNouveauxIdentifiants
import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.Data.toApiRef
import fr.vetbrain.vetnutri_mp.EnLigne.ImportEnCours
import fr.vetbrain.vetnutri_mp.EnLigne.SuiviImport
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.createExportJson
import fr.vetbrain.vetnutri_mp.Utils.encodeEnvelopeToFile
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

private const val VERSION_FORMAT = "2.0.0"

/** Format des enveloppes et des fichiers de sauvegarde. */
internal val jsonEnveloppe = createExportJson()

/**
 * Export et import des données au format [ApiEnvelope] (sauvegardes, envois de cas, base livrée). Une lecture en
 * échec fait échouer l'export : il ne doit pas passer pour complet. L'écriture est dans [ImportEnveloppe].
 */
class ExportImportRepository(
    private val animalRepository: AnimalRepository,
    private val foodRepository: FoodRepository? = null,
    private val equationRepository: EquationRepository? = null,
    private val referenceRepository: ReferenceEvRepositoryInterface? = null,
    private val biblioRepository: BiblioRefRepository? = null,
    private val consultationRepository: ConsultationRepository? = null,
    private val recipeRepository: RecipeRepository? = null,
    private val conseilRepository: ConseilRepository? = null,
    /** Regroupement des écritures d'une opération composée (version web : un seul envoi). */
    val groupe: GroupeEcritures = GroupeEcritures.Direct
) {
    /** Suivi d'un import : avancement de 0 à 1, et lignes du journal montrées à l'utilisateur. */
    class ImportProgressListener(val onProgress: (Double) -> Unit, val onLog: (String) -> Unit)

    /**
     * Contenu d'un export. Un ensemble d'identifiants vide veut dire « tout », sauf pour un export limité à des
     * animaux ([animalIds]) : il ne contient alors que ce qui est demandé et, avec [includeLinkedFromAnimals], ce
     * que ces animaux citent.
     */
    data class ExportSelectionOptions(
        val includeAnimals: Boolean = true,
        val includeFoods: Boolean = true,
        val includeRations: Boolean = false,
        val includeRecipes: Boolean = true,
        val includeEquations: Boolean = true,
        val includeConseils: Boolean = true,
        val includeLinkedFromAnimals: Boolean = true,
        val animalIds: Set<String> = emptySet(),
        val foodIds: Set<String> = emptySet(),
        val recipeIds: Set<String> = emptySet(),
        val referenceIds: Set<String> = emptySet(),
        val equationIds: Set<String> = emptySet(),
        val conseilIds: Set<String> = emptySet()
    )

    /** Éléments importés par type ; [errorCount] : éléments refusés. */
    data class ImportCounts(
        val animals: Int,
        val foods: Int,
        val equations: Int,
        val references: Int,
        val biblios: Int,
        val rations: Int,
        val recipes: Int,
        val conseils: Int,
        val errorCount: Int = 0
    ) {
        /** Échoue si un élément a été refusé. */
        fun requireComplete(): ImportCounts {
            check(errorCount == 0) { translate("import.partielCopie", "$errorCount") }
            return this
        }
    }

    // --- Export --------------------------------------------------------------------------------

    /** Toute la base, en JSON. */
    suspend fun exportAll(): String = exportWithSelection(TOUT)

    /** Toute la base. */
    suspend fun exportAllEnvelope(): ApiEnvelope = exportWithSelectionEnvelope(TOUT)

    suspend fun exportWithSelection(options: ExportSelectionOptions): String =
        withContext(AppDispatchers.IO) { jsonEnveloppe.encodeToString(exportWithSelectionEnvelope(options)) }

    /** Écrit [envelope] au fil de l'eau : la base entière en texte tiendrait mal en mémoire sur un téléphone. */
    suspend fun writeEnvelopeToFile(envelope: ApiEnvelope, file: PlatformFile): Result<Unit> =
        withContext(AppDispatchers.IO) { jsonEnveloppe.encodeEnvelopeToFile(envelope, file) }

    suspend fun exportWithSelectionEnvelope(options: ExportSelectionOptions): ApiEnvelope =
        withContext(AppDispatchers.IO) {
            val selectif = options.animalIds.isNotEmpty()
            val animaux = if (options.includeAnimals) lireAnimaux(options.animalIds) else emptyList()
            val lies = if (options.includeLinkedFromAnimals) animaux else emptyList()

            // Un référentiel ou une équation cités partent même sans avoir été demandés
            val idsReferences = options.referenceIds + lies.referencesCitees()
            val avecReferences = options.includeEquations || idsReferences.isNotEmpty()
            val references = options.choisir(avecReferences, idsReferences, { it.uuid }) {
                referenceRepository?.getAllReferenceEv().orEmpty()
            }
            val citantes = if (idsReferences.isEmpty()) emptyList() else references
            val idsEquations = options.equationIds + citantes.flatMap { it.equationsCitees() }
            val avecEquations = options.includeEquations || idsEquations.isNotEmpty()
            val equations = options.choisir(avecEquations, idsEquations, { it.uuid }) {
                equationRepository?.getAllEquations().orEmpty()
            }.map { it.toApi() }
            val referencesApi = references.map { it.toApiRef() }
            val aliments = lireAliments(options, options.foodIds + lies.alimentsCites()).map { it.toApi() }
            val recettes = options.choisir(options.includeRecipes, options.recipeIds, { it.uuid }) {
                recipeRepository?.getAllRecipesAsRecette().orEmpty()
            }
            val conseils = options.choisir(options.includeConseils, options.conseilIds, { it.id }) {
                conseilRepository?.getConseils()?.getOrThrow().orEmpty()
            }

            val publicationsCitees = equations.mapNotNull { it.biblioRefId } +
                referencesApi.flatMap { reference -> reference.nutrients.mapNotNull { it.biblioRefId } }
            val motsClesCites = animaux.flatMap { animal -> animal.consultations.flatMap { it.keywordIds } }
            val publications = biblioRepository?.getAllBiblioRefs()?.first().orEmpty()
            val motsCles = consultationRepository?.getAllKeywords().orEmpty()

            ApiEnvelope(
                version = VERSION_FORMAT,
                generatedAtEpochMs = maintenantMs(),
                animals = animaux.map { it.toApi() },
                foods = aliments,
                rations = if (!options.includeRations) emptyList() else animaux.flatMap { animal ->
                    animal.consultations.flatMap { consultation -> consultation.rations.map { it.toApi() } }
                },
                recipes = recettes.map { it.toApi() },
                equations = equations,
                biblioRefs = publications.seulement(publicationsCitees, selectif) { it.uuid }.map { it.toApi() },
                references = referencesApi,
                conseils = conseils.map { it.toApi() },
                consultationKeywords = motsCles.seulement(motsClesCites, selectif) { it.uuid }
                    .map { ConsultationKeywordApi(uuid = it.uuid, label = it.label) },
                customNutrients = nutrimentsPersonnelsCites(aliments, referencesApi, equations)
            )
        }

    /** Animaux demandés (tous si [ids] est vide) avec leurs consultations. */
    private suspend fun lireAnimaux(ids: Set<String>): List<AnimalEv> {
        // Le filtre d'abord : envoyer un cas ne charge pas les consultations de toute la base
        val animaux = animalRepository.getAllAnimals().filter { ids.isEmpty() || it.uuid in ids }
        if (consultationRepository == null) return animaux
        val consultations = consultationRepository.getConsultationsForAnimals(animaux.map { it.uuid })
        return animaux.map { it.copy(consultations = consultations[it.uuid].orEmpty().toMutableList()) }
    }

    /** Aliments à exporter : ceux de [ids], lus par lots, ou toute la table relue pour un export général. */
    private suspend fun lireAliments(options: ExportSelectionOptions, ids: Set<String>): List<AlimentEv> = when {
        foodRepository == null -> emptyList()
        ids.isNotEmpty() -> foodRepository.getFoodsByUuids(ids.toList()).values.sortedBy { it.uuid }
        !options.includeFoods || options.animalIds.isNotEmpty() -> emptyList()
        else -> {
            foodRepository.forceRefresh()
            foodRepository.getAllFoods()
        }
    }

    /** Éléments de [ids] lus par [lire] ; sans [ids], tous, ou aucun pour un export limité à des animaux. */
    private suspend fun <T> ExportSelectionOptions.choisir(
        inclus: Boolean,
        ids: Set<String>,
        id: (T) -> String,
        lire: suspend () -> List<T>
    ): List<T> = when {
        !inclus -> emptyList()
        ids.isNotEmpty() -> lire().filter { id(it) in ids }
        animalIds.isEmpty() -> lire()
        else -> emptyList()
    }

    /** Éléments de [ids] pour un export limité à des animaux, tous sinon. */
    private fun <T> List<T>.seulement(ids: List<String>, selectif: Boolean, id: (T) -> String): List<T> {
        if (!selectif) return this
        val demandes = ids.toSet()
        return filter { id(it) in demandes }
    }

    private fun List<AnimalEv>.referencesCitees(): Set<String> = flatMap { it.consultations }
        .flatMap { it.referencesMaladies + listOfNotNull(it.referenceGeneraleId) }
        .filterTo(mutableSetOf()) { it.isNotBlank() }

    private fun List<AnimalEv>.alimentsCites(): Set<String> = flatMap { it.consultations }
        .flatMap { it.rations }
        .flatMap { it.alimentMutableList }
        .mapNotNullTo(mutableSetOf()) { ligne ->
            ligne.aliment?.uuid ?: listOfNotNull(ligne.uuidUnif, ligne.refAlimUnif).firstOrNull { it.isNotBlank() }
        }

    private fun ReferenceEv.equationsCitees(): List<String> =
        (listOfNotNull(equationBW, equationBEE, equationDEcom, equationDEraw, equationME) + equationsNut)
            .map { it.uuid }

    // --- Import --------------------------------------------------------------------------------

    /** Importe [apiJson] ; une fiche déjà présente est remplacée par celle du fichier. */
    suspend fun importAll(apiJson: String, listener: ImportProgressListener? = null): ImportCounts =
        withContext(AppDispatchers.IO) {
            listener?.onProgress?.invoke(0.02)
            listener?.onLog?.invoke(translate("import.journal.lecture"))
            importAll(jsonEnveloppe.decodeFromString<ApiEnvelope>(apiJson), listener)
        }

    suspend fun importAll(envelope: ApiEnvelope, listener: ImportProgressListener? = null): ImportCounts =
        withContext(ImportEnCours) {
            val nombres = ImportEnveloppe(
                animalRepository, foodRepository, equationRepository, referenceRepository, biblioRepository,
                consultationRepository, recipeRepository, conseilRepository, listener
            ).importer(envelope.avecNutrimentsPersonnels())
            // Une ancienne sauvegarde peut ramener des mots-clés livrés en double
            mergeDuplicateKeywords()
            nombres
        }

    /**
     * Importe un fichier écrit par un tiers (copie d'examen, lien jsonbin, dossier de notation) sans qu'il réécrive
     * une fiche du catalogue : ses identifiants sont publics, une copie qui en reprendrait un remplacerait la fiche
     * pour tous les patients. Seules les fiches inconnues de la base sont importées ; conseils, recettes, rations
     * isolées et mots-clés, propres à la base de l'auteur, ne sont pas repris.
     */
    suspend fun importerSansReecrireLesFiches(
        apiJson: String,
        listener: ImportProgressListener? = null
    ): ImportCounts = importerSansReecrireLesFiches(jsonEnveloppe.decodeFromString<ApiEnvelope>(apiJson), listener)

    private suspend fun importerSansReecrireLesFiches(
        envelope: ApiEnvelope,
        listener: ImportProgressListener?
    ): ImportCounts = withContext(AppDispatchers.IO) {
        val connues = catalogueConnu()
        importAll(
            envelope.copy(
                foods = envelope.foods.filter { it.uuid !in connues },
                references = envelope.references.filter { it.uuid !in connues },
                equations = envelope.equations.filter { it.uuid !in connues },
                biblioRefs = envelope.biblioRefs.filter { it.uuid !in connues },
                rations = emptyList(),
                recipes = emptyList(),
                conseils = emptyList(),
                consultationKeywords = emptyList()
            ),
            listener
        )
    }

    /**
     * Importe un fichier choisi par l'utilisateur ; [sansReecrire] : voir [importerSansReecrireLesFiches].
     * Version web : un identifiant appartient à l'espace qui l'a créé. Le fichier d'un autre compte ou d'un autre
     * espace est donc repris sous de nouveaux identifiants, sauf pour les fiches déjà dans cette base.
     */
    suspend fun importerFichier(
        apiJson: String,
        sansReecrire: Boolean = false,
        listener: ImportProgressListener? = null
    ): ImportCounts = withContext(AppDispatchers.IO) {
        val envelope = jsonEnveloppe.decodeFromString<ApiEnvelope>(apiJson)
        suspend fun importer(contenu: ApiEnvelope) =
            if (sansReecrire) importerSansReecrireLesFiches(contenu, listener) else importAll(contenu, listener)

        val suivi = SuiviImport()
        val nombres = withContext(suivi) { importer(envelope) }
        val espace = suivi.espaceDuRefus ?: return@withContext nombres
        listener?.onLog?.invoke(translate("import.journal.autreCompte"))
        importer(envelope.sousNouveauxIdentifiants("import-$espace-", fichesConnues()))
    }

    /** Identifiants des aliments, référentiels, équations et publications de la base ; tous sont des UUID. */
    private suspend fun catalogueConnu(): Set<String> = buildSet {
        addAll(foodRepository?.getAllFoodIds().orEmpty())
        referenceRepository?.getAllReferenceEv()?.mapTo(this) { it.uuid }
        equationRepository?.getAllEquations()?.mapTo(this) { it.uuid }
        biblioRepository?.getAllBiblioRefs()?.first()?.mapTo(this) { it.uuid }
    }

    /** Identifiants de toutes les fiches de la base, catalogue compris. */
    private suspend fun fichesConnues(): Set<String> = buildSet {
        addAll(catalogueConnu())
        animalRepository.getAllAnimals().mapTo(this) { it.uuid }
        recipeRepository?.getAllRecipes()?.mapTo(this) { it.uuid }
        conseilRepository?.getConseils()?.getOrNull()?.mapTo(this) { it.id }
        consultationRepository?.getAllKeywords()?.mapTo(this) { it.uuid }
    }

    /** Fusionne les mots-clés de consultation en double (sans effet sur une base propre). */
    suspend fun mergeDuplicateKeywords() {
        val modifiees = lireOuNull(TAG, "Fusion des mots-clés impossible") {
            consultationRepository?.mergeDuplicateKeywords()
        } ?: return
        if (modifiees > 0) AppLog.w(TAG, "Mots-clés fusionnés dans $modifiees consultation(s)")
    }

    private companion object {
        const val TAG = "ExportImportRepository"

        /** Toute la base ; les rations sont aussi données à part de leurs consultations. */
        val TOUT = ExportSelectionOptions(includeRations = true, includeLinkedFromAnimals = false)
    }
}
