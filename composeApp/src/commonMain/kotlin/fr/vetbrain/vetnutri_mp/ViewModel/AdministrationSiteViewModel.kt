package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Administration.ChangementEnAttente
import fr.vetbrain.vetnutri_mp.Administration.ClientAdministration
import fr.vetbrain.vetnutri_mp.Administration.ComparaisonProposition
import fr.vetbrain.vetnutri_mp.Administration.CompteAdmin
import fr.vetbrain.vetnutri_mp.Administration.DetailOrganisation
import fr.vetbrain.vetnutri_mp.Administration.DomaineValide
import fr.vetbrain.vetnutri_mp.Administration.EntreeJournal
import fr.vetbrain.vetnutri_mp.Administration.EspaceCite
import fr.vetbrain.vetnutri_mp.Administration.EtatServeur
import fr.vetbrain.vetnutri_mp.Administration.ExtractionRecherche
import fr.vetbrain.vetnutri_mp.Administration.FicheCompte
import fr.vetbrain.vetnutri_mp.Administration.FichePartageeResume
import fr.vetbrain.vetnutri_mp.Administration.FichesPartagees
import fr.vetbrain.vetnutri_mp.Administration.FormulaireExtraction
import fr.vetbrain.vetnutri_mp.Administration.InvitationAdmin
import fr.vetbrain.vetnutri_mp.Administration.JeuRecherche
import fr.vetbrain.vetnutri_mp.Administration.JournalRecherche
import fr.vetbrain.vetnutri_mp.Administration.ListeDomaines
import fr.vetbrain.vetnutri_mp.Administration.MembreAdmin
import fr.vetbrain.vetnutri_mp.Administration.OrganisationAdmin
import fr.vetbrain.vetnutri_mp.Administration.PERIODES_STATISTIQUES
import fr.vetbrain.vetnutri_mp.Administration.PropositionAdmin
import fr.vetbrain.vetnutri_mp.Administration.ResultatExtraction
import fr.vetbrain.vetnutri_mp.Administration.ServiceAdministration
import fr.vetbrain.vetnutri_mp.Administration.StatistiquesSite
import fr.vetbrain.vetnutri_mp.Administration.StatutCompte
import fr.vetbrain.vetnutri_mp.Administration.StatutProposition
import fr.vetbrain.vetnutri_mp.Administration.changements
import fr.vetbrain.vetnutri_mp.Administration.dateIsoPlausible
import fr.vetbrain.vetnutri_mp.Compte.AnnonceSite
import fr.vetbrain.vetnutri_mp.Compte.DemandeOrganisation
import fr.vetbrain.vetnutri_mp.Compte.EtatMessage
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Compte.NatureAnnonce
import fr.vetbrain.vetnutri_mp.Compte.StatutDemande
import fr.vetbrain.vetnutri_mp.Data.CelluleRevue
import fr.vetbrain.vetnutri_mp.Data.ComparaisonFiche
import fr.vetbrain.vetnutri_mp.Data.DecisionCellule
import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Data.RevueProposition
import fr.vetbrain.vetnutri_mp.Examens.DatesExamens
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val JOURNAL = "Administration"

/** Fiche partagée ouverte pour être corrigée ; [revue] : ses cases, toutes modifiables. */
data class FicheOuverte(
        val resume: FichePartageeResume,
        /** Un changement attend déjà la publication : la fiche se lit seulement. */
        val enAttente: Boolean,
        val revue: RevueProposition,
        val decisions: Map<Int, DecisionCellule> = emptyMap()
) {
    val modifiee: Boolean get() = revue.retouchee(decisions)
}

/** État de l'écran « Administration du site ». */
data class EcranAdministration(
        /** null : pas encore vérifié ; faux : aucun compte connecté. */
        val disponible: Boolean? = null,
        /** Le serveur refuse l'administration à ce compte ou à cette session (403). */
        val accesRefuse: Boolean = false,
        val chargement: Boolean = false,
        val message: String? = null,
        val erreur: String? = null,
        // Comptes
        val statutComptes: String = StatutCompte.EN_ATTENTE,
        val comptes: List<CompteAdmin> = emptyList(),
        /** Une page suivante de comptes est à lire. */
        val comptesASuivre: Boolean = false,
        /** Fiche du compte ouvert. */
        val ficheCompte: FicheCompte? = null,
        /** Comptes qui demandent un changement de type. */
        val demandesType: List<CompteAdmin> = emptyList(),
        // Organisations (cliniques, enseignement)
        val statutDemandes: String = StatutDemande.EN_ATTENTE,
        val demandes: List<DemandeOrganisation> = emptyList(),
        /** Cabinets et écoles existants ; null avant la première lecture ou d'un serveur sans cette liste. */
        val organisations: List<OrganisationAdmin>? = null,
        /** Organisation ouverte, avec ses membres. */
        val organisation: DetailOrganisation? = null,
        // Serveur
        /** null avant la première lecture ou si le serveur ne le donne pas (404). */
        val serveur: EtatServeur? = null,
        val serveurIndisponible: Boolean = false,
        /** Annonces du site ; null avant la première lecture ou si le serveur ne les connaît pas (404). */
        val annonces: List<AnnonceSite>? = null,
        // Messages des utilisateurs (idées, bugs)
        val etatMessages: String = EtatMessage.NOUVEAU,
        /** null avant la première lecture ou si le serveur ne les connaît pas (404). */
        val messages: List<MessageSite>? = null,
        /** Nombre réel de messages dans cet état : le serveur n'en rend que les premiers. */
        val totalMessages: Int = 0,
        val messagesIndisponibles: Boolean = false,
        // Base partagée
        val statutPropositions: String = StatutProposition.EN_ATTENTE,
        val propositions: List<PropositionAdmin> = emptyList(),
        val totalPropositions: Int = 0,
        /** Proposition ouverte, comparée à la fiche partagée. */
        val comparaison: ComparaisonProposition? = null,
        /** Fiche proposée case par case ; null si son contenu n'a pas pu être lu (comparaison seule). */
        val revue: RevueProposition? = null,
        /** Décisions de l'administrateur par case ([CelluleRevue.index]) ; absente : retenue telle quelle. */
        val decisions: Map<Int, DecisionCellule> = emptyMap(),
        val changements: List<ChangementEnAttente> = emptyList(),
        /** Recherche dans la base partagée : table, texte, résultat (null : pas lue, ou serveur antérieur). */
        val tableFiches: String = TABLES_FICHES.first(),
        val texteFiches: String = "",
        val fichesPartagees: FichesPartagees? = null,
        val ficheOuverte: FicheOuverte? = null,
        // Journal et clés
        val journal: List<EntreeJournal> = emptyList(),
        /** Faux quand la dernière page du journal a été lue. */
        val journalASuivre: Boolean = false,
        val invitations: List<InvitationAdmin> = emptyList(),
        /** Domaines validés automatiquement ; null avant la lecture ou si le serveur n'a pas la liste (404). */
        val domainesValides: List<DomaineValide>? = null,
        /** Cabinets et écoles auxquels un domaine peut rattacher. */
        val organisationsDomaines: List<EspaceCite> = emptyList(),
        // Pilotage
        /** Relevé du serveur ; null avant la première lecture ou si le serveur ne le fournit pas. */
        val statistiques: StatistiquesSite? = null,
        /** Période de l'évolution, en mois. */
        val periodeStatistiques: Int = 12,
        /** Le serveur, d'une version antérieure, n'a pas le pilotage (404). */
        val statistiquesIndisponibles: Boolean = false,
        // Recherche
        /** Journal des extractions ; null avant la première lecture ou si le serveur ne le fournit pas. */
        val journalRecherche: JournalRecherche? = null,
        /** Le serveur, d'une version antérieure, n'a pas le journal des extractions (404). */
        val rechercheIndisponible: Boolean = false,
        /** Rapport de l'extraction que cet écran vient de lancer. */
        val derniereExtraction: ResultatExtraction? = null,
        /** Jeu téléchargé, que la vue enregistre puis oublie ([AdministrationSiteViewModel.jeuEnregistre]). */
        val jeuAEnregistrer: JeuRecherche? = null
) {
    /** Écran sans proposition ouverte. */
    internal fun sansProposition(): EcranAdministration =
            copy(comparaison = null, revue = null, decisions = emptyMap())

    /** Écran où la décision sur la case [index] est changée. */
    internal fun avecDecision(index: Int, change: DecisionCellule.() -> DecisionCellule): EcranAdministration =
            copy(decisions = decisions + (index to (decisions[index] ?: DecisionCellule()).change()))

    companion object {
        /** Natures de fiche de la base partagée, dans l'ordre du choix. */
        val TABLES_FICHES = listOf("FOOD", "REFERENCE_EV", "EQUATIONS", "BIBLIO_REFS", "CUSTOM_NUTRIENTS")
    }
}

/**
 * Administration du site : validation des inscriptions, rôles, désactivation, réinitialisation
 * de la double authentification, propositions pour la base partagée et publication, journal,
 * clés d'invitation, pilotage (files d'attente et statistiques), extraction pour la recherche.
 * Chaque action relit ce qu'elle a changé : la liste affichée est toujours celle du serveur.
 */
class AdministrationSiteViewModel(
        fournisseur: suspend () -> ServiceAdministration?,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main,
        /** Après une publication : la page (ou l'application) relit la base partagée. */
        private val apresPublication: () -> Unit = {}
) : ServeurViewModel<ServiceAdministration, EcranAdministration>(
        EcranAdministration(), JOURNAL, fournisseur, dispatcher
) {
    override fun EcranAdministration.indisponible() = copy(disponible = false, chargement = false)
    override fun EcranAdministration.enCours() =
            copy(disponible = true, chargement = true, erreur = null, message = null)
    override fun EcranAdministration.termine() = copy(chargement = false)

    /**
     * Seuls [REFUS_D_ACCES] ferment l'écran ; un autre 403 (double authentification obligatoire pour
     * un administrateur…) est une action refusée, montrée comme telle.
     */
    override fun EcranAdministration.echec(e: Exception) =
            if (e is ApiException && e.code in REFUS_D_ACCES) copy(accesRefuse = true)
            else copy(erreur = translate("commun.actionImpossible", e.messageLisible()))

    fun effacerMessage() = _ecran.update { it.copy(message = null, erreur = null) }

    private fun annoncer(message: String) = _ecran.update { it.copy(message = message) }

    private fun saisieRefusee(cle: String): Job {
        _ecran.update { it.copy(erreur = translate(cle), message = null) }
        return rienAFaire()
    }

    /** Relit tout ce que montre la page d'accueil : demandes à traiter, changements en attente, compteurs, état. */
    fun charger(): Job = action { s ->
        _ecran.update { it.copy(accesRefuse = false) }
        lireComptes(s)
        lireDemandes(s)
        lirePropositions(s)
        lireChangements(s)
        lireStatistiques(s)
        lireServeur(s)
    }

    private suspend fun lireServeur(s: ServiceAdministration) {
        val etat = siPresente { s.etatServeur() }
        _ecran.update { it.copy(serveur = etat, serveurIndisponible = etat == null) }
    }

    /** Relit l'état technique, les alertes et les annonces (onglet Serveur). */
    fun chargerServeur(): Job = action {
        lireServeur(it)
        lireAnnonces(it)
    }

    private suspend fun lireAnnonces(s: ServiceAdministration) {
        val annonces = siPresente { s.annonces() }
        _ecran.update { it.copy(annonces = annonces) }
    }

    /**
     * Publie une annonce ; dates « AAAA-MM-JJ HH:MM » en heure locale. [debut] vide : tout de suite ; [fin] vide :
     * un an, pour une actualité seulement.
     */
    fun publierAnnonce(nature: String, fr: String, en: String, zh: String, debut: String, fin: String): Job {
        val debutIso = DatesExamens.versIso(debut)
        val finIso = DatesExamens.versIso(fin)
        if (fr.isBlank()) return saisieRefusee("admin.annonce.erreur.texte")
        val finFacultative = nature == NatureAnnonce.ACTUALITE && fin.isBlank()
        if ((finIso == null && !finFacultative) || (debut.isNotBlank() && debutIso == null)) {
            return saisieRefusee("admin.annonce.erreur.dates")
        }
        return action { s ->
            s.publierAnnonce(nature, fr.trim(), en.trim(), zh.trim(), debutIso, finIso)
            lireAnnonces(s)
            annoncer(translate("admin.annonce.publiee"))
        }
    }

    /** Retire une annonce du site : son bandeau disparaît à la prochaine lecture des applications. */
    fun retirerAnnonce(annonce: AnnonceSite): Job = action { s ->
        s.retirerAnnonce(annonce.id)
        lireAnnonces(s)
        annoncer(translate("admin.annonce.retiree"))
    }

    private suspend fun lireMessages(s: ServiceAdministration) {
        val etat = _ecran.value.etatMessages
        val reponse = siPresente { s.messages(etat) }
        _ecran.update {
            // L'état affiché a changé pendant la lecture : sa propre lecture suit
            if (it.etatMessages != etat) it
            else it.copy(
                    messages = reponse?.messages, totalMessages = reponse?.total ?: 0,
                    messagesIndisponibles = reponse == null
            )
        }
    }

    /** Relit les messages des utilisateurs dans l'état affiché. */
    fun chargerMessages(): Job = action { lireMessages(it) }

    /** Affiche les messages d'un autre [etat] ([EtatMessage]). */
    fun choisirEtatMessages(etat: String): Job {
        _ecran.update { it.copy(etatMessages = etat, messages = emptyList(), totalMessages = 0) }
        return chargerMessages()
    }

    /** Marque [message] comme traité, ou le rouvre s'il l'est déjà. */
    fun basculerMessage(message: MessageSite): Job = action { s ->
        val traite = message.status == EtatMessage.TRAITE
        s.changerEtatMessage(message.id, if (traite) EtatMessage.NOUVEAU else EtatMessage.TRAITE)
        lireMessages(s)
        annoncer(translate(if (traite) "admin.messages.rouvert" else "admin.messages.marque"))
    }

    /** Efface un message d'utilisateur, aussi chez son auteur. */
    fun effacerMessageUtilisateur(message: MessageSite): Job = action { s ->
        s.effacerMessage(message.id)
        lireMessages(s)
        annoncer(translate("admin.messages.efface"))
    }

    /** Lance la purge que fait d'ordinaire la tâche planifiée du serveur. */
    fun purger(): Job = action { s ->
        val effacees = s.purger().values.sum()
        lireServeur(s)
        annoncer(translate("admin.serveur.purge.faite", effacees.toString()))
    }

    /** Demande au serveur un courriel d'essai ; un envoi refusé par le transport est une erreur. */
    fun essayerCourriel(): Job = action { s ->
        if (s.essayerCourriel()) annoncer(translate("admin.serveur.courriel.envoye"))
        else _ecran.update { it.copy(erreur = translate("admin.serveur.courriel.echec")) }
    }

    /** Note qu'une sauvegarde vient d'être restaurée avec succès, hors de l'application. */
    fun noterEssaiRestauration(): Job = action { s ->
        s.noterEssaiRestauration()
        // Relu en entier : l'alerte disparaît avec l'essai noté
        lireServeur(s)
        annoncer(translate("admin.serveur.restauration.notee"))
    }

    /** Active ou coupe le résumé envoyé par courriel aux administrateurs. */
    fun reglerResume(actif: Boolean): Job = action { s ->
        val resume = s.reglerResume(actif)
        _ecran.update { it.copy(serveur = it.serveur?.copy(digest = resume)) }
    }

    /** Applique les migrations en attente avec un [code] de double authentification frais. */
    fun appliquerMigrations(code: String): Job {
        if (code.isBlank()) return saisieRefusee("admin.extraction.erreur.code")
        return action { s ->
            val appliquees = try {
                s.appliquerMigrations(code)
            } catch (e: ApiException) {
                // Une partie a pu passer avant l'échec : l'état affiché est relu.
                if (e.code == "migration_failed") lireServeur(s)
                throw e
            }
            lireServeur(s)
            annoncer(translate("admin.serveur.migrations.faites", appliquees.size.toString()))
        }
    }

    private suspend fun lireStatistiques(s: ServiceAdministration) {
        val releve = siPresente { s.statistiques(_ecran.value.periodeStatistiques) }
        _ecran.update { it.copy(statistiques = releve, statistiquesIndisponibles = releve == null) }
    }

    /** Relit le relevé (les décisions prises dans les autres onglets changent les files d'attente). */
    fun chargerStatistiques(): Job = action { lireStatistiques(it) }

    /** Change la période de l'évolution par mois ([PERIODES_STATISTIQUES]) et relit le relevé. */
    fun choisirPeriodeStatistiques(mois: Int): Job {
        if (mois !in PERIODES_STATISTIQUES) return rienAFaire()
        _ecran.update { it.copy(periodeStatistiques = mois) }
        return action { lireStatistiques(it) }
    }

    private suspend fun lireRecherche(s: ServiceAdministration) {
        val journal = siPresente { s.extractionsRecherche() }
        _ecran.update { it.copy(journalRecherche = journal, rechercheIndisponible = journal == null) }
    }

    /** Relit le journal des extractions de données anonymisées. */
    fun chargerRecherche(): Job = action { lireRecherche(it) }

    /**
     * Lance l'extraction saisie avec un [code] de double authentification frais. Une saisie en
     * erreur ne part pas : le code n'est pas consommé pour rien.
     */
    fun lancerExtraction(formulaire: FormulaireExtraction, code: String): Job {
        formulaire.erreur()?.let { return saisieRefusee(it) }
        val demande = formulaire.demande(code) ?: return saisieRefusee("admin.extraction.erreur.code")
        return action { s ->
            val resultat = s.lancerExtraction(demande)
            val rapport = resultat.report
            _ecran.update { it.copy(derniereExtraction = resultat) }
            annoncer(translate("admin.extraction.extraite", "${rapport.animals}", "${rapport.consultations}"))
            lireRecherche(s)
        }
    }

    /** Note la transmission d'un jeu à un chercheur qui a signé l'engagement ([signeLe] : AAAA-MM-JJ). */
    fun noterTransmission(
            extraction: ExtractionRecherche,
            destinataire: String,
            engagement: String,
            signeLe: String,
            code: String
    ): Job {
        when {
            destinataire.trim().length !in 3..500 -> return saisieRefusee("admin.extraction.erreur.destinataire")
            engagement.trim().length !in 1..255 -> return saisieRefusee("admin.extraction.erreur.engagement")
            !dateIsoPlausible(signeLe) -> return saisieRefusee("admin.extraction.erreur.date")
            code.isBlank() -> return saisieRefusee("admin.extraction.erreur.code")
        }
        return action { s ->
            s.noterTransmission(extraction.id, code, destinataire, engagement, signeLe)
            annoncer(translate("admin.extraction.transmise"))
            lireRecherche(s)
        }
    }

    /** Télécharge le jeu de données : la vue l'enregistre puis appelle [jeuEnregistre]. */
    fun telechargerJeu(extraction: ExtractionRecherche, code: String): Job {
        if (code.isBlank()) return saisieRefusee("admin.extraction.erreur.code")
        return action { s ->
            val contenu = s.telechargerExtraction(extraction.id, code)
            val jeu = JeuRecherche(extraction.file ?: "research-${extraction.id}.json", contenu)
            _ecran.update { it.copy(jeuAEnregistrer = jeu) }
        }
    }

    /** Le jeu téléchargé a été proposé à l'enregistrement : il n'est plus gardé en mémoire. */
    fun jeuEnregistre(enregistre: Boolean, nom: String) = _ecran.update {
        it.copy(
                jeuAEnregistrer = null,
                message = if (enregistre) translate("admin.extraction.telecharge", nom) else null,
                erreur = if (enregistre) null else translate("admin.extraction.nonEnregistre")
        )
    }

    private suspend fun lireDemandes(s: ServiceAdministration) {
        val demandes = siPresente { s.demandesOrganisation(_ecran.value.statutDemandes) }.orEmpty()
        _ecran.update { it.copy(demandes = demandes) }
    }

    private suspend fun lireComptes(s: ServiceAdministration) {
        val statut = _ecran.value.statutComptes
        val comptes = s.comptes(statut)
        val demandesType = siPresente { s.demandesTypeCompte() }.orEmpty()
        _ecran.update { it.copy(demandesType = demandesType) }
        poserComptes(statut, emptyList(), comptes)
    }

    /**
     * Montre les comptes lus. Statut changé pendant la lecture : la liste de l'autre statut arrive,
     * celle-ci est dépassée.
     */
    private fun poserComptes(statut: String, dejaLus: List<CompteAdmin>, page: List<CompteAdmin>) = _ecran.update {
        if (it.statutComptes != statut) it
        else it.copy(
                comptes = (dejaLus + page).distinctBy { c -> c.id },
                comptesASuivre = page.size >= ClientAdministration.PAGE_COMPTES
        )
    }

    /** Page suivante de la liste des comptes. */
    fun comptesSuivants(): Job = action { s ->
        val ecran = _ecran.value
        val page = s.comptes(ecran.statutComptes, ecran.comptes.size)
        poserComptes(ecran.statutComptes, ecran.comptes, page)
    }

    /** Ouvre la fiche d'un compte : organisations, sessions, historique. */
    fun ouvrirCompte(compteId: String): Job = action { s ->
        val fiche = s.ficheCompte(compteId)
        _ecran.update { it.copy(ficheCompte = fiche) }
    }

    fun fermerFicheCompte() = _ecran.update { it.copy(ficheCompte = null) }

    /** Ferme les sessions ouvertes du compte : il devra se reconnecter partout. */
    fun fermerSessions(compte: CompteAdmin): Job = action { s ->
        val fermees = s.fermerSessions(compte.id)
        val fiche = s.ficheCompte(compte.id)
        _ecran.update {
            it.copy(
                    ficheCompte = if (it.ficheCompte?.account?.id == compte.id) fiche else it.ficheCompte,
                    message = translate("admin.fiche.sessionsFermees", fermees.toString(), compte.nomAffiche)
            )
        }
    }

    /** Accepte ou refuse le changement de type demandé par le titulaire du compte. */
    fun deciderTypeCompte(compte: CompteAdmin, accepter: Boolean): Job = action { s ->
        s.deciderTypeCompte(compte.id, accepter)
        lireComptes(s)
        val decision = if (accepter) "admin.type.accepte" else "admin.type.refuse"
        annoncer(translate(decision, compte.nomAffiche))
    }

    private suspend fun lirePropositions(s: ServiceAdministration) {
        val liste = s.propositions(_ecran.value.statutPropositions)
        _ecran.update { it.copy(propositions = liste.proposals, totalPropositions = liste.total) }
    }

    private suspend fun lireChangements(s: ServiceAdministration) {
        val changements = s.changementsEnAttente()
        _ecran.update { it.copy(changements = changements) }
    }

    /** Change le statut des comptes affichés et relit la première page. */
    fun choisirStatutComptes(statut: String): Job {
        _ecran.update { it.copy(statutComptes = statut, comptes = emptyList(), comptesASuivre = false) }
        return action { lireComptes(it) }
    }

    /** [sansCourriel] : valide aussi une adresse non confirmée, à la demande expresse de l'administrateur. */
    fun valider(compte: CompteAdmin, sansCourriel: Boolean = false): Job = action { s ->
        s.valider(compte.id, sansCourriel)
        lireComptes(s)
        annoncer(translate("admin.comptes.valide", compte.nomAffiche))
    }

    /** Refuse une inscription ; sans [motif] (envoyé au demandeur), rien ne part. */
    fun refuser(compte: CompteAdmin, motif: String): Job = action { s ->
        if (motif.isBlank()) return@action
        s.refuser(compte.id, motif)
        lireComptes(s)
        annoncer(translate("admin.comptes.refuse", compte.nomAffiche))
    }

    /** Nomme le compte administrateur du site, ou lui retire ce rôle. */
    fun changerRole(compte: CompteAdmin, administrateur: Boolean): Job = action { s ->
        s.changerRole(compte.id, if (administrateur) "admin" else "user")
        lireComptes(s)
        annoncer(translate(if (administrateur) "admin.comptes.nomme" else "admin.comptes.retire", compte.nomAffiche))
    }

    /** Désactive le compte ; [valider] le réactive. */
    fun desactiver(compte: CompteAdmin): Job = action { s ->
        s.desactiver(compte.id)
        lireComptes(s)
        annoncer(translate("admin.comptes.desactive", compte.nomAffiche))
    }

    /** Retire la double authentification d'un compte qui a perdu son application. */
    fun reinitialiserTotp(compte: CompteAdmin): Job = action { s ->
        s.reinitialiserTotp(compte.id)
        lireComptes(s)
        annoncer(translate("admin.comptes.totpReinitialise", compte.nomAffiche))
    }

    /** Change le statut des demandes d'organisation affichées et les relit. */
    fun choisirStatutDemandes(statut: String): Job {
        _ecran.update { it.copy(statutDemandes = statut, demandes = emptyList()) }
        return action { lireDemandes(it) }
    }

    /** Crée la clinique ou l'école demandée ; le demandeur en devient responsable. */
    fun accepterOrganisation(demande: DemandeOrganisation): Job = action { s ->
        s.accepterOrganisation(demande.id)
        lireDemandes(s)
        if (_ecran.value.organisations != null) lireOrganisations(s)
        annoncer(translate("admin.organisations.acceptee", demande.name))
    }

    /** Refuse la demande ; sans [motif] (envoyé au demandeur), rien ne part. */
    fun refuserOrganisation(demande: DemandeOrganisation, motif: String): Job = action { s ->
        if (motif.isBlank()) return@action
        s.refuserOrganisation(demande.id, motif)
        lireDemandes(s)
        annoncer(translate("admin.organisations.refusee", demande.name))
    }

    private suspend fun lireOrganisations(s: ServiceAdministration) {
        val organisations = siPresente { s.organisations() }
        _ecran.update { it.copy(organisations = organisations) }
    }

    /** Relit les organisations existantes ; null à l'écran pour un serveur antérieur. */
    fun chargerOrganisations(): Job = action { lireOrganisations(it) }

    /** Ouvre une organisation avec ses membres. */
    fun ouvrirOrganisation(organisation: OrganisationAdmin): Job = action { s ->
        val detail = s.organisation(organisation.id)
        _ecran.update { it.copy(organisation = detail) }
    }

    fun fermerOrganisation() = _ecran.update { it.copy(organisation = null) }

    /** Intervention sur les membres de l'organisation ouverte : le serveur rend l'organisation relue. */
    private fun intervenir(
            message: String,
            bloc: suspend ServiceAdministration.(organisationId: String) -> DetailOrganisation
    ): Job = action { s ->
        val ouverte = _ecran.value.organisation?.workspace ?: return@action
        val detail = s.bloc(ouverte.id)
        _ecran.update { if (it.organisation?.workspace?.id == ouverte.id) it.copy(organisation = detail) else it }
        lireOrganisations(s)
        lireServeur(s)
        annoncer(message)
    }

    /** Fait entrer dans l'organisation ouverte le compte actif d'adresse [courriel]. */
    fun ajouterMembre(courriel: String, role: String): Job {
        if (!courriel.contains('@')) return saisieRefusee("admin.organisations.membre.courrielInvalide")
        return intervenir(translate("admin.organisations.membre.ajoute", courriel.trim())) {
            ajouterMembre(it, courriel, role)
        }
    }

    /** Change le rôle d'un membre de l'organisation ouverte ; même rôle : rien ne part. */
    fun changerRoleMembre(membre: MembreAdmin, role: String): Job {
        if (role == membre.role) return rienAFaire()
        return intervenir(translate("admin.organisations.membre.roleChange", membre.displayName)) {
            changerRoleMembre(it, membre.userId, role)
        }
    }

    /** Retire un membre de l'organisation ouverte. */
    fun retirerMembre(membre: MembreAdmin): Job =
            intervenir(translate("admin.organisations.membre.retire", membre.displayName)) {
                retirerMembre(it, membre.userId)
            }

    /** Change le statut des propositions affichées et les relit. */
    fun choisirStatutPropositions(statut: String): Job {
        _ecran.update { it.copy(statutPropositions = statut, propositions = emptyList(), totalPropositions = 0) }
        return action { lirePropositions(it) }
    }

    /** Ouvre la revue d'une proposition, écart par écart. */
    fun ouvrirProposition(proposition: PropositionAdmin): Job = action { s -> lireProposition(s, proposition.id) }

    /** Comparaison et fiche proposée entière : la revue repart sans décision. */
    private suspend fun lireProposition(s: ServiceAdministration, id: String) {
        val comparaison = s.comparaison(id)
        // Sans le contenu, la proposition reste décidable d'un bloc sur la comparaison
        val revue = lireOuNull(JOURNAL, "Contenu de la proposition illisible") {
            s.contenuProposition(id)?.let { revueDe(comparaison, it) }
        }
        _ecran.update { it.copy(comparaison = comparaison, revue = revue, decisions = emptyMap()) }
    }

    private fun revueDe(comparaison: ComparaisonProposition, contenu: JsonObject): RevueProposition? {
        val table = (contenu["table"] as? JsonPrimitive)?.content ?: return null
        val rowId = (contenu["rowId"] as? JsonPrimitive)?.content ?: return null
        val lignes = lignesDe(contenu) ?: return null
        return RevueProposition.construire(table, rowId, lignes, comparaison.changements(table, lignes))
    }

    private fun lignesDe(contenu: JsonObject): LignesFiche? =
            (contenu["rows"] as? JsonObject)?.mapValues { (_, lignes) ->
                (lignes as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            }

    fun fermerProposition() = _ecran.update { it.sansProposition() }

    /** Retient ou écarte un écart de la proposition ouverte. */
    fun retenir(cellule: CelluleRevue, retenue: Boolean) = _ecran.update {
        it.avecDecision(cellule.index) { copy(retenue = retenue) }
    }

    /** Retient ou écarte tous les écarts. */
    fun retenirTout(retenue: Boolean) = _ecran.update { e ->
        val revue = e.revue ?: return@update e
        e.copy(decisions = revue.changees.associate { c ->
            c.index to (e.decisions[c.index] ?: DecisionCellule()).copy(retenue = retenue)
        })
    }

    /** Remplace la valeur proposée d'une case ([valeur] null : retour à la proposition). */
    fun retoucher(cellule: CelluleRevue, valeur: JsonElement?) = _ecran.update {
        it.avecDecision(cellule.index) { copy(retouche = valeur) }
    }

    /** Décision sur la proposition ouverte, avec la version relue dans la comparaison. */
    private fun decider(
            message: String,
            bloc: suspend (ServiceAdministration, PropositionAdmin) -> Unit
    ): Job = action { s ->
        val proposition = _ecran.value.comparaison?.proposal ?: return@action
        try {
            bloc(s, proposition)
        } catch (e: ApiException) {
            if (e.code == "row_version_mismatch") {
                // L'auteur a modifié sa proposition depuis la lecture : elle est relue, rien n'est décidé.
                lireProposition(s, proposition.id)
                throw ApiException(e.status, e.code, translate("admin.propositions.modifiee"))
            }
            throw e
        }
        _ecran.update { it.sansProposition() }
        lirePropositions(s)
        lireChangements(s)
        annoncer(message)
    }

    /**
     * Accepte la proposition ouverte. Des écarts écartés ou des valeurs retouchées dans la revue :
     * la fiche décidée part avec l'acceptation ; sinon la proposition est acceptée telle quelle.
     */
    fun accepter(reponse: String): Job = decider(translate("admin.propositions.acceptee")) { s, p ->
        val decisions = _ecran.value.decisions
        val revue = _ecran.value.revue
        if (revue?.rienRetenu(decisions) == true) throw SyncException(translate("admin.revue.rienRetenu"))
        s.accepter(p.id, p.rowVersion, reponse, revue?.takeIf { it.retouchee(decisions) }?.contenu(decisions))
    }

    /** Refuse la proposition ouverte ; la [reponse], obligatoire, est montrée à son auteur. */
    fun refuserProposition(reponse: String): Job {
        if (reponse.isBlank()) return rienAFaire()
        return decider(translate("admin.propositions.refusee")) { s, p ->
            s.refuserProposition(p.id, p.rowVersion, reponse)
        }
    }

    /** Demande une précision à l'auteur ; la proposition reste ouverte. */
    fun demanderComplement(reponse: String): Job {
        if (reponse.isBlank()) return rienAFaire()
        return decider(translate("admin.propositions.complementDemande")) { s, p ->
            s.demanderComplement(p.id, p.rowVersion, reponse)
        }
    }

    private suspend fun lireFiches(s: ServiceAdministration) {
        val e = _ecran.value
        val fiches = siPresente { s.fichesPartagees(e.tableFiches, e.texteFiches) }
        _ecran.update {
            // Recherche changée pendant la lecture : le résultat est dépassé
            if (it.tableFiches != e.tableFiches || it.texteFiches != e.texteFiches) it
            else it.copy(fichesPartagees = fiches)
        }
    }

    /** Cherche les fiches de la base partagée d'une [table] dont le nom contient [texte]. */
    fun chercherFiches(table: String, texte: String): Job {
        _ecran.update {
            // La liste d'une autre table ne reste pas affichée sous le nouveau choix
            val fiches = if (table == it.tableFiches) it.fichesPartagees else FichesPartagees()
            it.copy(tableFiches = table, texteFiches = texte, fichesPartagees = fiches)
        }
        return action { lireFiches(it) }
    }

    /** Ouvre une fiche partagée entière, pour la corriger ou la retirer. */
    fun ouvrirFiche(fiche: FichePartageeResume): Job = action { s ->
        val lue = s.fichePartagee(fiche.table, fiche.rowId)
        val lignes = lignesDe(lue.content) ?: throw SyncException(translate("admin.fiches.illisible"))
        val revue = RevueProposition.edition(fiche.table, fiche.rowId, lignes)
        _ecran.update { it.copy(ficheOuverte = FicheOuverte(fiche, lue.pending, revue)) }
    }

    fun fermerFiche() = _ecran.update { it.copy(ficheOuverte = null) }

    /** Corrige une case de la fiche ouverte ; la valeur d'origine annule la correction. */
    fun corrigerFiche(cellule: CelluleRevue, valeur: JsonElement?) = _ecran.update { e ->
        val fiche = e.ficheOuverte?.takeIf { !it.enAttente } ?: return@update e
        val inchangee = valeur == null || ComparaisonFiche.memeValeur(valeur, cellule.apres)
        val decisions = if (inchangee) fiche.decisions - cellule.index
        else fiche.decisions + (cellule.index to DecisionCellule(retouche = valeur))
        e.copy(ficheOuverte = fiche.copy(decisions = decisions))
    }

    /** Action sur la fiche ouverte et modifiable ; elle se ferme, et ce qui a changé est relu. */
    private fun changerFiche(
            message: String,
            bloc: suspend (ServiceAdministration, FicheOuverte) -> Unit
    ): Job = action { s ->
        val fiche = _ecran.value.ficheOuverte?.takeIf { !it.enAttente } ?: return@action
        bloc(s, fiche)
        _ecran.update { it.copy(ficheOuverte = null) }
        lireChangements(s)
        lireFiches(s)
        annoncer(message)
    }

    /** Les corrections deviennent une nouvelle version, en attente de publication. */
    fun enregistrerFiche(): Job = changerFiche(translate("admin.fiches.enregistree")) { s, f ->
        if (!f.modifiee) throw SyncException(translate("admin.fiches.rienChange"))
        s.nouvelleVersionFiche(f.resume.table, f.resume.rowId, f.revue.contenu(f.decisions))
    }

    /** Retire la fiche ouverte de la base partagée, à la prochaine publication ; [motif] facultatif. */
    fun retirerFiche(motif: String): Job = changerFiche(translate("admin.fiches.retiree")) { s, f ->
        s.retirerFiche(f.resume.table, f.resume.rowId, motif)
    }

    /** Relit la base partagée après une publication ou l'annulation d'un changement. */
    private suspend fun relireBasePartagee(s: ServiceAdministration) {
        lireChangements(s)
        lirePropositions(s)
        if (_ecran.value.fichesPartagees != null) lireFiches(s)
    }

    /** Annule un changement non publié ; sa proposition repasse en attente. */
    fun annulerChangement(changement: ChangementEnAttente): Job = action { s ->
        s.annulerChangement(changement.id)
        relireBasePartagee(s)
        annoncer(translate("admin.publication.annule"))
    }

    /** Publie les changements en attente en une version de la base partagée ; [notes] obligatoires. */
    fun publier(notes: String): Job = action { s ->
        if (notes.isBlank()) return@action
        val publication = s.publier(notes)
        apresPublication()
        relireBasePartagee(s)
        annoncer(translate("admin.publication.faite", "${publication.version}", "${publication.changes}"))
    }

    private fun poserJournal(dejaLues: List<EntreeJournal>, page: List<EntreeJournal>) =
            _ecran.update { it.copy(journal = dejaLues + page, journalASuivre = page.size >= PAGE_JOURNAL) }

    /** Relit les entrées les plus récentes du journal. */
    fun chargerJournal(): Job = action { s -> poserJournal(emptyList(), s.journal()) }

    /** Ajoute la page suivante du journal, plus ancienne. */
    fun journalSuivant(): Job = action { s ->
        val lues = _ecran.value.journal
        val derniere = lues.lastOrNull() ?: return@action
        poserJournal(lues, s.journal(derniere.id))
    }

    private fun poserDomaines(liste: ListeDomaines?) = _ecran.update {
        it.copy(domainesValides = liste?.domains, organisationsDomaines = liste?.organisations.orEmpty())
    }

    /** Relit les domaines d'adresse validés ; null à l'écran pour un serveur antérieur. */
    fun chargerDomainesValides(): Job = action { s -> poserDomaines(siPresente { s.domainesValides() }) }

    /** Voir [ServiceAdministration.ajouterDomaineValide]. */
    fun ajouterDomaineValide(
            domaine: String,
            note: String?,
            espaceId: String? = null,
            role: String? = null
    ): Job = action { s -> poserDomaines(s.ajouterDomaineValide(domaine, note, espaceId, role)) }

    /** Retire un domaine ; les comptes déjà entrés par lui restent. */
    fun retirerDomaineValide(domaine: String): Job = action { s -> poserDomaines(s.retirerDomaineValide(domaine)) }

    /** Relit les clés d'invitation de toutes les organisations. */
    fun chargerInvitations(): Job = action { s ->
        val cles = s.invitations()
        _ecran.update { it.copy(invitations = cles) }
    }

    /** Révoque une clé ; les membres déjà entrés restent. */
    fun revoquerInvitation(cle: InvitationAdmin): Job = action { s ->
        s.revoquerInvitation(cle.id)
        val cles = s.invitations()
        _ecran.update { it.copy(invitations = cles, message = translate("admin.cles.revoquee.faite")) }
    }

    private companion object {
        /** Compte non administrateur, ou session ouverte sans double authentification (`Http/Kernel.php`). */
        val REFUS_D_ACCES = setOf("admin_required", "admin_totp_required")

        /** Taille d'une page du journal demandée au serveur. */
        const val PAGE_JOURNAL = 100
    }
}
