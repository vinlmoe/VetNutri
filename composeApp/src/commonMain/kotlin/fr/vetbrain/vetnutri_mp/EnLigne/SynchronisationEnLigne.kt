package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApercuEnvoiInitial
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ChoixConflit
import fr.vetbrain.vetnutri_mp.Sync.CompteSync
import fr.vetbrain.vetnutri_mp.Sync.ConflitAffiche
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.DetailConflit
import fr.vetbrain.vetnutri_mp.Sync.ECART_RECEPTIONS_MS
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.EtatSynchronisation
import fr.vetbrain.vetnutri_mp.Sync.PorteeFiche
import fr.vetbrain.vetnutri_mp.Sync.ProfilApi
import fr.vetbrain.vetnutri_mp.Sync.Reception
import fr.vetbrain.vetnutri_mp.Sync.RefusAffiche
import fr.vetbrain.vetnutri_mp.Sync.ResolutionConflits
import fr.vetbrain.vetnutri_mp.Sync.ResultatActionSync
import fr.vetbrain.vetnutri_mp.Sync.ResultatConnexion
import fr.vetbrain.vetnutri_mp.Sync.ResultatPropositions
import fr.vetbrain.vetnutri_mp.Sync.RythmeReception
import fr.vetbrain.vetnutri_mp.Sync.StatutFicheSync
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import fr.vetbrain.vetnutri_mp.Sync.corpsDeProposition
import fr.vetbrain.vetnutri_mp.Sync.remplacante
import fr.vetbrain.vetnutri_mp.Sync.suivreRemplacements
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Ce que l'application attend de la synchronisation, pour la version web : chaque enregistrement
 * part aussitôt, il n'y a rien à synchroniser. Restent la portée des fiches du catalogue, leurs
 * nouvelles versions, « Dupliquer dans ma base » et les propositions. La session et l'espace sont
 * ceux de la page (`SessionWebViewModel`) ; « Synchroniser maintenant » relit l'espace.
 */
class SynchronisationEnLigne(
        private val base: BaseEnLigne,
        private val profil: ProfilApi,
        private val espace: EspaceApi,
        private val scope: CoroutineScope,
        private val api: ClientApiEnLigne,
        /** Temps minimal entre deux réceptions régulières ([recevoirModifications]). */
        private val ecartReceptionsMs: Long = ECART_RECEPTIONS_MS
) : SynchronisationService {

    private val _etat = MutableStateFlow(
            EtatSynchronisation(
                    compte = CompteSync(profil.user.id, profil.user.email, profil.user.displayName),
                    sessionOuverte = true,
                    espace = espace,
                    espacesDisponibles = profil.workspaces,
                    envoiInitialFait = true
            )
    )
    override val etat: StateFlow<EtatSynchronisation> = _etat.asStateFlow()

    private val _receptions = MutableStateFlow(Reception())
    override val receptions: StateFlow<Reception> = _receptions.asStateFlow()

    /** La page vient de lire tout l'espace : première demande dans une minute. */
    private val rythme = RythmeReception().apply { passage(recu = true, autrePosteActif = null) }
    override val prochaineReception: StateFlow<Long> get() = rythme.prochaine

    private var suivi: Job? = null
    private var derniereReception = maintenantMs()

    override suspend fun demarrer() {
        if (suivi != null) return
        val initiale = base.magasin.version.value
        suivi = scope.launch {
            launch {
                base.magasin.version.collect { if (it != initiale) _receptions.value = Reception(it, catalogue = true) }
            }
            launch { base.conflits.collect { _etat.update { it.avecConflits(conflits()) } } }
        }
    }

    override fun arreter() {
        suivi?.cancel()
        suivi = null
    }

    override suspend fun recevoirModifications() {
        if (maintenantMs() - derniereReception in 0 until ecartReceptionsMs) return
        derniereReception = maintenantMs()
        // Dans la portée de la page : quitter l'écran n'interrompt pas une réception à moitié appliquée.
        scope.launch {
            try {
                val recu = base.magasin.recevoirNouveautes()
                rythme.passage(recu, base.magasin.autrePosteActif)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                // Réseau coupé : la réception suivante, ou l'enregistrement, le dira. Session perdue :
                // la page revient d'elle-même à la connexion (ClientApiEnLigne).
                rythme.echec()
                AppLog.d(TAG, "Réception reportée : ${e.message}")
            }
        }.join()
    }

    /** Conflits de l'espace ouvert (en mémoire, comme les données de la page). */
    private fun conflits(): List<ConflitSync> = base.conflits.value[espace.id].orEmpty()

    override suspend fun conflitsAffiches(): List<ConflitAffiche> =
            conflits().sortedByDescending { it.id }.map {
                ConflitAffiche(it, ResolutionConflits.titre(it, base.lignesLisibles))
            }

    override suspend fun marquerConflitsVus() = base.marquerConflits { !it.aDecider }

    override suspend fun detailConflit(conflit: ConflitSync): DetailConflit =
            ResolutionConflits.detail(conflit, base.lignesLisibles)

    override suspend fun trancherConflit(conflit: ConflitSync, choix: ChoixConflit, colonnes: Set<String>): String? =
            try {
        base.modifierLignes { ResolutionConflits.trancher(conflit, choix, colonnes, this) }
        base.marquerConflits { it.id == conflit.id }
        null
    } catch (e: SyncException) {
        AppLog.w(TAG, "Choix non enregistré : ${e.message}")
        e.message ?: translate("sync.erreur.actionRefusee")
    }

    /** La base partagée vient toujours du serveur : ni import ni effacement du catalogue. */
    override suspend fun catalogueGereParLeServeur(): Boolean = true

    private fun indisponible(): String = translate("enLigne.sessionDansLaPage")

    override suspend fun definirServeur(adresse: String): String? = indisponible()
    override suspend fun connecter(email: String, motDePasse: String, codeTotp: String?): ResultatConnexion =
            ResultatConnexion.Erreur(indisponible())

    override suspend fun rechargerEspaces(): List<EspaceApi> = try {
        api.espaces().also { liste -> _etat.update { it.copy(espacesDisponibles = liste) } }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "Espaces non relus : ${e.message}")
        _etat.value.espacesDisponibles
    }

    override suspend fun apercuEnvoiInitial(): ApercuEnvoiInitial = ApercuEnvoiInitial(emptyMap())
    override suspend fun choisirEspace(espaceId: String): String? = indisponible()
    override suspend fun changerEspace(espaceId: String): String? = indisponible()

    private fun termine(): Job = CompletableDeferred(Unit)

    override fun envoyerDonneesLocales(): Job = termine()

    override fun synchroniserMaintenant(): Job = scope.launch {
        _etat.update { it.copy(enCours = true, derniereErreur = null) }
        try {
            base.magasin.rafraichir()
            _etat.update { it.copy(enCours = false) }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Espace non relu : ${e.message}")
            _etat.update { it.copy(enCours = false, derniereErreur = e.message) }
        }
    }

    override fun annuler() {}
    override suspend fun deconnecter() {}
    override suspend fun dissocier() {}
    override suspend fun supprimerDonneesAnciensEspaces(): Int = 0
    override suspend fun refusAffiches(): List<RefusAffiche> = emptyList()
    override suspend fun reessayerRefus(): Job = termine()

    override suspend fun statutFiche(table: String, id: String): StatutFicheSync? {
        if (id.isBlank()) return null
        val (portee, infos) = base.infosServeur(table, id) ?: return StatutFicheSync(PorteeFiche.LOCALE)
        val p = when (portee) {
            TablesSynchronisees.PORTEE_PARTAGEE -> PorteeFiche.PARTAGEE
            TablesSynchronisees.PORTEE_GROUPE -> PorteeFiche.GROUPE
            else -> PorteeFiche.PERSONNELLE
        }
        return StatutFicheSync(
                p, infos?.version, infos?.deprecated == true, infos?.remplacePar?.takeIf { it.isNotBlank() }
        )
    }

    override suspend fun remplacements(table: String, ids: Collection<String>): Map<String, String> =
            suivreRemplacements(
                    ids,
                    successeur = { id ->
                        base.infosServeur(table, id)?.second?.let { remplacante(it.deprecated, it.remplacePar) }
                    },
                    presente = { id -> base.infosServeur(table, id) != null }
            )

    override suspend fun dupliquer(table: String, id: String): ResultatActionSync = action {
        val copie = api.dupliquer(espace.id, table, id)
        base.magasin.rafraichir()
        ResultatActionSync(true, translate("sync.copieCreee"), copie.id)
    }

    override suspend fun lireFiche(table: String, id: String): LignesFiche? {
        if (TablesSynchronisees.table(table)?.versionnee != true) return null
        return base.fiche(table, id).takeIf { it[table]?.size == 1 }
    }

    override suspend fun proposer(
            table: String,
            id: String,
            revision: Boolean,
            justification: String,
            source: String?,
            lignes: LignesFiche?
    ): ResultatActionSync {
        if (justification.isBlank()) return ResultatActionSync(false, translate("sync.justificationObligatoire"))
        return action {
            val contenu = if (revision) lignes ?: base.fiche(table, id) else null
            val proposition = api.proposer(corpsDeProposition(table, id, contenu, espace.id, justification, source))
            ResultatActionSync(true, translate("sync.propositionEnvoyee"), proposition.id)
        }
    }

    override suspend fun mesPropositions(): ResultatPropositions = try {
        ResultatPropositions(api.mesPropositions())
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "Propositions non lues : ${e.message}")
        ResultatPropositions(erreur = e.message ?: translate("sync.erreur.injoignable"))
    }

    private suspend fun action(bloc: suspend () -> ResultatActionSync): ResultatActionSync = try {
        bloc()
    } catch (e: SyncException) {
        AppLog.w(TAG, "Action refusée : ${e.message}")
        val expiree = e is ApiException && e.authentificationRequise
        ResultatActionSync(false, e.message.takeUnless { expiree }
                ?: translate(if (expiree) "sync.erreur.sessionExpiree" else "sync.erreur.actionRefusee"))
    }

    override suspend fun apiDuCompte(): AppelApi = api

    override suspend fun espaceCourant(): String = espace.id

    private companion object {
        const val TAG = "SynchronisationEnLigne"
    }
}
