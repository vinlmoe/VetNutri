package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.ConseilRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Repository.PrevisionPoidsRepository
import fr.vetbrain.vetnutri_mp.Repository.RecipeRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Sync.ChangementEnvoye
import fr.vetbrain.vetnutri_mp.Sync.ChangementRecu
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.ReponseEnvoi
import fr.vetbrain.vetnutri_mp.Sync.ReponseNouvelleVersion
import fr.vetbrain.vetnutri_mp.Sync.ReponseReception
import fr.vetbrain.vetnutri_mp.Sync.ReponseVisible
import fr.vetbrain.vetnutri_mp.Sync.ResultatEnvoi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.serialization.json.JsonObject

/**
 * « Serveur » d'une fiche lue sans compte : la mémoire de la page. Il ne connaît ni client HTTP, ni
 * adresse, ni session : ce qui s'écrit ici ne peut pas sortir de la page, et disparaît avec elle.
 */
class TransportMemoire : TransportEspace {
    private val lignes = LinkedHashMap<CleLigne, ChangementRecu>()

    /** Augmente à chaque écriture. */
    var revision = 0L
        private set

    override suspend fun recevoir(espace: String, depuis: Long, limite: Int): ReponseReception = ReponseReception(
            revision = revision, changes = lignes.values.filter { (it.revision ?: 0L) > depuis }, nextSince = revision
    )

    override suspend fun envoyer(
            espace: String,
            changements: List<ChangementEnvoye>,
            revisionDeBase: Long?
    ): ReponseEnvoi {
        revision++
        return ReponseEnvoi(revision, changements.mapIndexed { i, c ->
            lignes[CleLigne(c.table, CleSync.deLigne(c.table, c.row))] = ChangementRecu(
                    c.table, c.row, c.deleted, revision, revision
            )
            ResultatEnvoi(i, MagasinEnLigne.STATUT_APPLIQUE, revision, deleted = c.deleted)
        })
    }

    override suspend fun fichesVisibles(espace: String, empreinte: String?) =
            ReponseVisible(unchanged = true, fingerprint = "")

    override suspend fun nouvelleVersion(
            espace: String,
            table: String,
            rowId: String,
            contenu: JsonObject
    ): ReponseNouvelleVersion =
            throw SyncException(translate("enLigne.refus"))
}

/**
 * Données d'une fiche ouverte par un accès public (sans compte) : une base en mémoire, faite pour
 * elle seule et remplie de son contenu. Ni espace, ni synchronisation : l'écran d'un visiteur n'a aucun
 * chemin vers les données d'un compte, même connecté dans le même navigateur. La base partagée n'y est
 * que pour un étudiant en épreuve, qui choisit ses aliments et ses référentiels.
 */
class DonneesVisiteur private constructor(
        val animalId: String,
        private val depots: DepotsWeb,
        private val transport: TransportMemoire,
        /** Aliments donnés avec la fiche, absents de la base partagée. */
        private val alimentsDonnes: List<FoodApi>
) {
    /** Change dès que la fiche est modifiée (copie d'un étudiant en épreuve). */
    val revision: Long get() = transport.revision

    val animaux: AnimalRepository get() = depots.animaux
    val consultations: ConsultationRepository get() = depots.consultations
    val aliments: FoodRepository get() = depots.aliments
    val recettes: RecipeRepository get() = depots.recettes
    val bibliographie: BiblioRefRepository get() = depots.bibliographie
    val equations: EquationRepository get() = depots.equations
    val conseils: ConseilRepository get() = depots.conseils
    val referentiels: ReferenceEvRepositoryInterface get() = depots.referentiels
    val previsionPoids: PrevisionPoidsRepository get() = depots.previsionPoids
    val preferences = PreferencesRepository(createPreferencesStorage())

    /**
     * [copie] avec tous les aliments donnés au départ : un export ne garde que ceux des rations, et un étudiant qui
     * rouvre sa copie ne retrouverait pas ceux qu'il n'a pas encore utilisés.
     */
    fun avecAlimentsDonnes(copie: String): String {
        if (alimentsDonnes.isEmpty()) return copie
        val export = jsonEchange.decodeFromString(ApiEnvelope.serializer(), copie)
        val presents = export.foods.mapTo(HashSet()) { it.uuid }
        val absents = alimentsDonnes.filter { it.uuid !in presents }
        if (absents.isEmpty()) return copie
        return jsonEchange.encodeToString(ApiEnvelope.serializer(), export.copy(foods = export.foods + absents))
    }

    companion object {
        private const val ESPACE = "acces-public"

        /**
         * Ouvre le [contenu] d'une fiche (`preparerFichePublique`) ; [SyncException] s'il ne se lit pas.
         * Avec un [catalogue], les fiches qu'il a déjà ne sont pas reprises du contenu.
         */
        suspend fun ouvrir(contenu: String, catalogue: CatalogueEnLigne? = null): DonneesVisiteur {
            val export = try {
                jsonEchange.decodeFromString(ApiEnvelope.serializer(), contenu)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                throw SyncException(translate("tp.erreur.illisible"), e)
            }
            val animal = export.animals.singleOrNull() ?: throw SyncException(translate("tp.erreur.illisible"))
            val transport = TransportMemoire()
            val magasin = MagasinEnLigne(transport)
            magasin.charger(ESPACE)
            val base = BaseEnLigne(magasin, catalogue ?: CatalogueEnLigne { InstantaneTexte("") })
            val depots = DepotsWeb(base, DaosEnLigne(base))
            val partages = if (catalogue == null) emptySet() else depots.aliments.getAllFoodIds()
            depots.exportImport.groupe.grouper {
                if (catalogue == null) depots.exportImport.importAll(export)
                else depots.exportImport.importerSansReecrireLesFiches(contenu)
            }
            if (depots.animaux.getAnimalById(animal.uuid) == null) throw SyncException(translate("tp.erreur.illisible"))
            // La liste proposée à l'ajout s'est relue avant la fin du groupe, sans les aliments de la fiche
            depots.aliments.forceRefresh()
            val donnes = if (catalogue == null) emptyList() else export.foods.filter { it.uuid !in partages }
            return DonneesVisiteur(animal.uuid, depots, transport, donnes)
        }
    }
}
