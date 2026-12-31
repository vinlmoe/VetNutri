package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Compte.ApercuEspace
import fr.vetbrain.vetnutri_mp.Compte.CleInvitation
import fr.vetbrain.vetnutri_mp.Compte.EntreeJournalEspace
import fr.vetbrain.vetnutri_mp.Compte.EtatInvitation
import fr.vetbrain.vetnutri_mp.Compte.Identite
import fr.vetbrain.vetnutri_mp.Compte.ListeCourriels
import fr.vetbrain.vetnutri_mp.Compte.MembreEspace
import fr.vetbrain.vetnutri_mp.Compte.ResultatInvitation
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Compte.ServiceMembres
import fr.vetbrain.vetnutri_mp.Compte.TypeOrganisation
import fr.vetbrain.vetnutri_mp.Examens.EtudiantInscrit
import fr.vetbrain.vetnutri_mp.Examens.GroupeEtudiants
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update

/** Parties de la gestion d'un espace ; libellé `membres.section.<cle>`. */
enum class SectionEspace(val cle: String) {
    APERCU("apercu"),
    MEMBRES("membres"),
    INVITATIONS("invitations"),
    ETUDIANTS("etudiants"),
    IDENTITE("identite"),
    SECURITE("securite"),
    JOURNAL("journal")
}

/** Invitation d'une promotion (école) : liste saisie, avancement, bilan du dernier envoi. */
data class EcranPromotion(
        /** Texte collé ou lu dans un fichier ; après un envoi, seulement les adresses à reprendre. */
        val texte: String = "",
        /** Adresses traitées et à traiter pendant un envoi ; null : aucun envoi en cours. */
        val avancement: Pair<Int, Int>? = null,
        /** Nombre d'adresses par état (voir [EtatInvitation]) du dernier envoi. */
        val bilan: Map<String, Int> = emptyMap()
) {
    val liste: ListeCourriels by lazy { ListeCourriels.lire(texte) }
}

/** Action grave d'un responsable, qui redemande son mot de passe ; libellé `membres.securite.<cle>`. */
enum class ActionProtegee(val cle: String) {
    EXPORTER("exporter"),
    FERMER("fermer"),
    LEVER_TOTP("totp.lever"),
    TRANSMETTRE("transmettre")
}

/** Transmission en attente du mot de passe : [membre] devient responsable, le compte prend [monRole]. */
data class Transmission(val membre: MembreEspace, val monRole: String)

/** État de la gestion des espaces partagés du compte. */
data class EcranMembresEspace(
        /** Espaces partagés du compte ; null avant la première lecture. */
        val espaces: List<EspaceApi>? = null,
        /** Espace dont les membres sont affichés. */
        val espace: EspaceApi? = null,
        val membres: List<MembreEspace> = emptyList(),
        /** Clés d'invitation (responsable seulement). */
        val cles: List<CleInvitation> = emptyList(),
        /** Clé qui vient d'être créée : sa valeur n'est montrée qu'une fois. */
        val cleCreee: CleInvitation? = null,
        /** Section affichée (responsable ; un autre membre ne voit que les membres). */
        val section: SectionEspace = SectionEspace.MEMBRES,
        /** Nombres de l'espace ; null avant la lecture ou si le serveur ne les donne pas (404). */
        val apercu: ApercuEspace? = null,
        /** Étudiants inscrits (école) ; null avant la première lecture. */
        val etudiants: List<EtudiantInscrit>? = null,
        /** Groupes d'étudiants (école dont le serveur les connaît). */
        val groupes: List<GroupeEtudiants> = emptyList(),
        /** Action en attente du mot de passe ; [totpDemande] : le serveur veut aussi le code. */
        val actionProtegee: ActionProtegee? = null,
        val totpDemande: Boolean = false,
        val transmission: Transmission? = null,
        /** Journal de l'espace ; null avant la première lecture. */
        val journal: List<EntreeJournalEspace>? = null,
        val journalASuivre: Boolean = false,
        val promotion: EcranPromotion = EcranPromotion(),
        val chargement: Boolean = false,
        val erreur: String? = null,
        val message: String? = null
) {
    /** Le compte gère-t-il l'espace ouvert (rôles, retraits, clés) ? */
    val gestion: Boolean get() = espace?.role == RoleEspace.RESPONSABLE

    private val ecoleGeree: Boolean get() = gestion && espace?.type == TypeOrganisation.ENSEIGNEMENT

    /** Une école dont le serveur sait inviter une promotion. */
    val promotionPossible: Boolean get() = ecoleGeree && (apercu?.classInviteSize ?: 0) > 0

    /** Une école dont le serveur connaît les groupes d'étudiants. */
    val groupesPossibles: Boolean get() = ecoleGeree && apercu?.studentGroups != null

    /** Sections du responsable ; vue d'ensemble et journal seulement si le serveur les donne. */
    val sections: List<SectionEspace> get() = SectionEspace.entries.filter {
        when (it) {
            SectionEspace.MEMBRES -> true
            SectionEspace.APERCU, SectionEspace.JOURNAL -> gestion && apercu != null
            SectionEspace.SECURITE -> gestion && (apercu?.closureDelayDays ?: 0) > 0
            SectionEspace.ETUDIANTS -> ecoleGeree
            else -> gestion
        }
    }

    /** Écran sans espace ouvert, la liste des espaces gardée. */
    internal fun sansEspace(): EcranMembresEspace = EcranMembresEspace(espaces = espaces, chargement = chargement)

    /** [change] si l'espace [espaceId] est encore ouvert : une réponse tardive ne touche pas un autre espace. */
    internal fun siOuvert(espaceId: String, change: EcranMembresEspace.() -> EcranMembresEspace): EcranMembresEspace =
            if (espace?.id == espaceId) change() else this

    /** Écran où l'[espace] relu remplace sa version précédente, ouverte et dans la liste. */
    internal fun avecEspace(espace: EspaceApi): EcranMembresEspace = copy(
            espace = if (this.espace?.id == espace.id) espace else this.espace,
            espaces = espaces?.map { if (it.id == espace.id) espace else it }
    )

    /** Écran après le départ du compte de l'espace [espaceId]. */
    internal fun apresDepart(espaceId: String): EcranMembresEspace =
            sansEspace().copy(espaces = espaces?.filterNot { it.id == espaceId })
}

/**
 * Espace partagé (« Mon compte », section Organisation) : liste des membres pour tous ; pour le
 * responsable, vue d'ensemble, rôles, retraits, clés d'invitation (aussi envoyées par courriel),
 * étudiants inscrits d'une école et journal ([SectionEspace]). Un compte peut aussi [rejoindre] un
 * espace avec une clé. Le serveur garde le dernier mot (un espace ne reste jamais sans
 * responsable) : son refus est affiché tel quel.
 */
class MembresEspaceViewModel(
        fournisseur: suspend () -> ServiceMembres?,
        /** Appelé après un renommage ou un départ : les autres écrans relisent la liste des espaces. */
        private val apresChangement: suspend () -> Unit = {},
        dispatcher: CoroutineDispatcher = AppDispatchers.Main,
        private val maintenant: () -> Instant = { Clock.System.now() },
        /** Écrit le fichier d'export (boîte « Enregistrer sous » ou téléchargement). */
        private val enregistrer: suspend (contenu: String, nomFichier: String) -> Boolean = { _, _ -> false }
) : ServeurViewModel<ServiceMembres, EcranMembresEspace>(
        EcranMembresEspace(), "MembresEspace", fournisseur, dispatcher
) {
    override fun EcranMembresEspace.enCours() = copy(chargement = true, erreur = null, message = null)
    override fun EcranMembresEspace.echec(e: Exception) = copy(erreur = e.message ?: translate("membres.erreur"))
    override fun EcranMembresEspace.termine() = copy(chargement = false)

    /** [action] sur l'espace ouvert ; rien si aucun ne l'est. */
    private fun actionEspace(bloc: suspend (ServiceMembres, EspaceApi) -> Unit): Job = action { s ->
        _ecran.value.espace?.let { bloc(s, it) }
    }

    private fun annoncer(message: String) = _ecran.update { it.copy(message = message) }

    private fun refuser(cleErreur: String) = _ecran.update { it.copy(erreur = translate(cleErreur)) }

    /** Espaces partagés du compte (rien n'est affiché sans session ni espace partagé). */
    fun charger(): Job = action { s -> _ecran.update { it.copy(espaces = s.espacesPartages()) } }

    /** Ouvre la gestion d'un espace, sans rien garder du précédent. */
    fun ouvrir(espace: EspaceApi): Job {
        _ecran.update { it.sansEspace().copy(espace = espace) }
        return action { lire(it) }
    }

    fun fermer() {
        _ecran.update { it.sansEspace() }
    }

    /** Relit l'espace ouvert : membres pour tous, clés, nombres et groupes pour son responsable. */
    private suspend fun lire(s: ServiceMembres) {
        val espace = _ecran.value.espace ?: return
        val membres = s.membres(espace.id)
        val gestion = _ecran.value.gestion
        val cles = if (gestion) s.cles(espace.id) else emptyList()
        // Absent d'un serveur antérieur, avec le journal et les groupes
        val apercu = if (gestion) siPresente { s.apercu(espace.id) } else null
        val ecole = gestion && espace.type == TypeOrganisation.ENSEIGNEMENT
        val groupes = if (ecole && apercu?.studentGroups != null) s.groupes(espace.id) else emptyList()
        _ecran.update { ecran ->
            ecran.siOuvert(espace.id) {
                // À l'ouverture, la vue d'ensemble d'abord ; ensuite la section choisie reste
                val ouverture = this.apercu == null && apercu != null && section == SectionEspace.MEMBRES
                copy(
                        membres = membres, cles = cles, apercu = apercu, groupes = groupes,
                        section = if (ouverture) SectionEspace.APERCU else section,
                        // Ce que cette lecture ne reprend pas sera relu à l'affichage de sa section
                        journal = null, journalASuivre = false
                )
            }
        }
        if (_ecran.value.section == SectionEspace.JOURNAL) lireJournal(s)
    }

    /** Affiche une section ; les étudiants et le journal se lisent à la première ouverture. */
    fun choisirSection(section: SectionEspace): Job {
        _ecran.update { it.copy(section = section, erreur = null, message = null) }
        val ecran = _ecran.value
        return when {
            section == SectionEspace.ETUDIANTS && ecran.etudiants == null -> action { lireEtudiants(it) }
            section == SectionEspace.JOURNAL && ecran.journal == null -> action { lireJournal(it) }
            else -> rienAFaire()
        }
    }

    private suspend fun lireEtudiants(s: ServiceMembres) {
        val espace = _ecran.value.espace ?: return
        val etudiants = s.etudiants(espace.id)
        _ecran.update { it.siOuvert(espace.id) { copy(etudiants = etudiants) } }
    }

    private suspend fun lireJournal(s: ServiceMembres) {
        val espace = _ecran.value.espace ?: return
        poserJournal(espace.id, emptyList(), s.journal(espace.id))
    }

    private fun poserJournal(espaceId: String, dejaLues: List<EntreeJournalEspace>, page: List<EntreeJournalEspace>) =
            _ecran.update {
                it.siOuvert(espaceId) { copy(journal = dejaLues + page, journalASuivre = page.size >= PAGE_JOURNAL) }
            }

    /** Ajoute la page suivante du journal, plus ancienne. */
    fun journalSuivant(): Job = actionEspace { s, espace ->
        val lues = _ecran.value.journal.orEmpty()
        val dernier = lues.lastOrNull()?.id ?: return@actionEspace
        poserJournal(espace.id, lues, s.journal(espace.id, dernier))
    }

    /** Désinscrit un étudiant de l'école ouverte (ses copies rendues restent au serveur). */
    fun retirerEtudiant(etudiant: EtudiantInscrit): Job = actionEspace { s, espace ->
        s.retirerEtudiant(espace.id, etudiant.userId)
        relireEcole(s, translate("membres.etudiant.retire", etudiant.displayName))
    }

    /** Relit étudiants, groupes et nombres après un changement. */
    private suspend fun relireEcole(s: ServiceMembres, message: String) {
        lire(s)
        lireEtudiants(s)
        annoncer(message)
    }

    /** Crée un groupe d'étudiants dans l'école ouverte. */
    fun creerGroupe(nom: String): Job = actionEspace { s, espace ->
        if (nom.isBlank()) return@actionEspace
        val groupe = s.creerGroupe(espace.id, nom.trim())
        relireEcole(s, translate("membres.groupe.cree", groupe.name))
    }

    /** Renomme un groupe ; nom vide ou inchangé : rien ne part. */
    fun renommerGroupe(groupe: GroupeEtudiants, nom: String): Job = actionEspace { s, espace ->
        if (nom.isBlank() || nom.trim() == groupe.name) return@actionEspace
        val renomme = s.renommerGroupe(espace.id, groupe.id, nom.trim())
        relireEcole(s, translate("membres.groupe.renomme", renomme.name))
    }

    /** Supprime le groupe, pas ses étudiants (refusé par le serveur si un examen en cours lui est réservé). */
    fun supprimerGroupe(groupe: GroupeEtudiants): Job = actionEspace { s, espace ->
        s.supprimerGroupe(espace.id, groupe.id)
        relireEcole(s, translate("membres.groupe.supprime", groupe.name))
    }

    /** Ajoute des étudiants au groupe, par lots de la taille admise par le serveur. */
    fun ajouterAuGroupe(groupe: GroupeEtudiants, comptes: Collection<String>): Job = actionEspace { s, espace ->
        comptes.chunked(LOT_ETUDIANTS).forEach { s.changerGroupe(espace.id, groupe.id, ajouts = it) }
        relireEcole(s, translate("membres.groupe.ajoutes", comptes.size.toString(), groupe.name))
    }

    /** Retire des étudiants du groupe ; ils restent inscrits à l'école. */
    fun retirerDuGroupe(groupe: GroupeEtudiants, comptes: Collection<String>): Job = actionEspace { s, espace ->
        comptes.chunked(LOT_ETUDIANTS).forEach { s.changerGroupe(espace.id, groupe.id, retraits = it) }
        relireEcole(s, translate("membres.groupe.retires", comptes.size.toString(), groupe.name))
    }

    /** Désinscrit une sélection (promotion en fin d'année) ; les copies rendues restent à l'école. */
    fun retirerEtudiants(comptes: Collection<String>): Job = actionEspace { s, espace ->
        val retires = comptes.chunked(LOT_ETUDIANTS).sumOf { s.retirerEtudiants(espace.id, it) }
        relireEcole(s, translate("membres.etudiants.retires", retires.toString()))
    }

    private suspend fun poserEspace(espace: EspaceApi) {
        _ecran.update { it.avecEspace(espace) }
        apresChangement()
    }

    /** Exige la double authentification des membres, après un délai ; la lever demande une identité. */
    fun exigerDoubleAuthentification(): Job = actionEspace { s, espace ->
        poserEspace(s.exigerDoubleAuthentification(espace.id, true))
        lire(s)
        annoncer(translate("membres.securite.totp.demandee"))
    }

    /** Annule l'effacement programmé de l'espace. */
    fun annulerFermeture(): Job = actionEspace { s, espace ->
        poserEspace(s.annulerFermeture(espace.id))
        annoncer(translate("membres.securite.fermer.annulee", espace.name))
    }

    /** Ouvre le dialogue du mot de passe avant une [action] grave. */
    fun demanderIdentite(action: ActionProtegee) = _ecran.update {
        it.copy(actionProtegee = action, totpDemande = false, erreur = null, message = null)
    }

    /** Ferme le dialogue du mot de passe sans rien faire. */
    fun abandonnerAction() = _ecran.update {
        it.copy(actionProtegee = null, transmission = null, totpDemande = false, erreur = null)
    }

    /**
     * Demande le mot de passe pour transmettre l'espace. Partir de l'espace [espaceUtiliseId]
     * (ouvert ou associé à l'appareil) est refusé sur le poste, comme dans [quitter].
     */
    fun demanderTransmission(membre: MembreEspace, monRole: String, espaceUtiliseId: String?) {
        if (monRole == RoleEspace.DEPART && _ecran.value.espace?.id == espaceUtiliseId) {
            _ecran.update { it.copy(erreur = translate("membres.quitter.espaceOuvert"), message = null) }
            return
        }
        _ecran.update { it.copy(transmission = Transmission(membre, monRole)) }
        demanderIdentite(ActionProtegee.TRANSMETTRE)
    }

    /** L'espace est transmis : le compte n'en est plus responsable, ou n'en est plus membre. */
    private suspend fun transmettre(
            s: ServiceMembres,
            espace: EspaceApi,
            transmission: Transmission,
            identite: Identite
    ) {
        val reste = s.transmettre(espace.id, transmission.membre.userId, transmission.monRole, identite)
        if (reste == null) {
            _ecran.update { it.apresDepart(espace.id) }
            apresChangement()
        } else {
            poserEspace(reste)
            _ecran.update { it.copy(section = SectionEspace.MEMBRES, etudiants = null) }
            lire(s)
        }
    }

    /** Exécute l'action en attente ; le mot de passe et le code ne sont jamais gardés dans l'écran. */
    fun confirmerIdentite(motDePasse: String, code: String): Job = actionEspace { s, espace ->
        val protegee = _ecran.value.actionProtegee ?: return@actionEspace
        if (motDePasse.isEmpty()) return@actionEspace
        val identite = Identite(motDePasse, code.takeIf { _ecran.value.totpDemande })
        val message = try {
            when (protegee) {
                ActionProtegee.EXPORTER -> {
                    val contenu = s.exporter(espace.id, identite)
                    val ecrit = enregistrer(contenu, "vetnutri-organisation-${maintenant().toString().take(10)}.json")
                    translate(if (ecrit) "membres.securite.exporter.fait" else "commun.exportNonEnregistre")
                }
                ActionProtegee.FERMER -> {
                    val ferme = s.fermer(espace.id, identite)
                    poserEspace(ferme)
                    translate("membres.securite.fermer.fait", espace.name, dateHeureIsoLisible(ferme.closingAt))
                }
                ActionProtegee.TRANSMETTRE -> {
                    val transmission = _ecran.value.transmission ?: return@actionEspace
                    transmettre(s, espace, transmission, identite)
                    translate("membres.securite.transmettre.fait", espace.name, transmission.membre.displayName)
                }
                ActionProtegee.LEVER_TOTP -> {
                    poserEspace(s.exigerDoubleAuthentification(espace.id, false, identite))
                    translate("membres.securite.totp.levee")
                }
            }
        } catch (e: ApiException) {
            if (e.code == "totp_required") _ecran.update { it.copy(totpDemande = true) }
            throw e
        }
        _ecran.update {
            it.copy(
                    actionProtegee = null, transmission = null, totpDemande = false,
                    journal = null, message = message
            )
        }
    }

    /**
     * Le compte entre dans une clinique ou une école avec une clé reçue. Une clé d'étudiant
     * inscrit aux examens, sans faire entrer dans l'espace : le message le dit.
     */
    fun rejoindre(cle: String): Job = action { s ->
        if (cle.isBlank()) return@action
        val espace = s.rejoindre(cle)
        _ecran.update { it.copy(espaces = s.espacesPartages()) }
        apresChangement()
        val inscrit = espace.role == RoleEspace.ETUDIANT
        annoncer(translate(if (inscrit) "membres.rejoindre.etudiant" else "membres.rejoindre.fait", espace.name))
    }

    /** Change le rôle d'un membre ; même rôle : rien ne part. */
    fun changerRole(membre: MembreEspace, role: String): Job = actionEspace { s, espace ->
        if (membre.role == role) return@actionEspace
        s.changerRole(espace.id, membre.userId, role)
        lire(s)
        val libelle = translate(RoleEspace.cleLibelle(role, espace.type))
        annoncer(translate("membres.roleChange", membre.displayName, libelle))
    }

    /** Retire un membre de l'espace ouvert. */
    fun retirer(membre: MembreEspace): Job = actionEspace { s, espace ->
        s.retirer(espace.id, membre.userId)
        lire(s)
        annoncer(translate("membres.retire", membre.displayName))
    }

    /** Nouveau nom de l'espace ouvert (responsable) : 1 à 200 caractères. */
    fun renommer(nom: String): Job = actionEspace { s, espace ->
        val saisi = nom.trim()
        if (saisi.length !in 1..200) return@actionEspace refuser("membres.renommer.saisie")
        if (saisi == espace.name) return@actionEspace
        val renomme = espace.copy(name = s.renommer(espace.id, saisi))
        _ecran.update { it.avecEspace(renomme).copy(message = translate("membres.renomme", renomme.name)) }
        apresChangement()
    }

    /**
     * Le compte [monId] quitte l'espace ouvert. Refusé sur le poste pour l'espace [espaceUtiliseId]
     * (ouvert dans la page, ou associé à l'appareil) : ses données sont à l'écran ou en cours de
     * synchronisation. Le serveur refuse le départ du dernier responsable.
     */
    fun quitter(monId: String?, espaceUtiliseId: String?): Job = actionEspace { s, espace ->
        if (monId == null) return@actionEspace
        if (espace.id == espaceUtiliseId) return@actionEspace refuser("membres.quitter.espaceOuvert")
        s.retirer(espace.id, monId)
        _ecran.update { it.apresDepart(espace.id) }
        apresChangement()
    }

    /**
     * Nouvelle clé : [jours] de validité (1 à 365), [utilisations] possibles (au moins 1). Avec un
     * [courriel], le serveur l'envoie à cette adresse et elle ne sert qu'une fois.
     */
    fun creerCle(
            role: String,
            jours: Int,
            utilisations: Int,
            courriel: String = "",
            groupeId: String? = null
    ): Job = actionEspace { s, espace ->
        val adresse = courriel.ouNullSiVide()
        if (adresse != null && !adresse.contains('@')) return@actionEspace refuser("membres.cle.courrielInvalide")
        if (jours !in DUREE_CLE || utilisations !in 1..10000) return@actionEspace refuser("membres.cle.saisie")
        val cle = s.creerCle(
                espace.id, role, expirationDans(jours), if (adresse != null) 1 else utilisations, adresse,
                groupeId.takeIf { role == RoleEspace.ETUDIANT }
        )
        // Montrée avant toute relecture : une clé qui ne s'affiche pas est perdue.
        val envoyee = cle.emailed == true
        _ecran.update {
            it.copy(
                    cleCreee = cle,
                    message = adresse?.takeIf { envoyee }?.let { a -> translate("membres.cle.envoyee", a) },
                    erreur = if (adresse != null && !envoyee) translate("membres.cle.nonEnvoyee") else null
            )
        }
        lire(s)
    }

    /** Date d'expiration d'une clé valable [jours] jours. */
    private fun expirationDans(jours: Int): String = (maintenant() + jours.days).toString()

    /** Efface de l'écran la clé brute, que le serveur ne redonnera pas. */
    fun oublierCleCreee() {
        _ecran.update { it.copy(cleCreee = null) }
    }

    /** Révoque une clé ; les membres déjà entrés restent. */
    fun revoquerCle(cle: CleInvitation): Job = actionEspace { s, espace ->
        s.revoquerCle(espace.id, cle.id)
        lire(s)
        annoncer(translate("membres.cle.revoquee"))
    }

    /** Liste d'adresses saisie ou collée ; le bilan de l'envoi précédent disparaît. */
    fun saisirPromotion(texte: String) {
        _ecran.update { it.copy(promotion = EcranPromotion(texte.take(MAX_TEXTE))) }
    }

    /** Ajoute à la liste le contenu d'un fichier choisi ([ouvrir] : null si rien n'est choisi). */
    fun lirePromotion(ouvrir: suspend () -> String?): Job = action {
        val contenu = ouvrir() ?: return@action
        if (ListeCourriels.lire(contenu).valides.isEmpty()) return@action refuser("membres.promotion.fichierVide")
        saisirPromotion(listOfNotNull(_ecran.value.promotion.texte.ouNullSiVide(), contenu.trim()).joinToString("\n"))
    }

    /**
     * Invite la promotion saisie, clés valables [jours] jours, par parties : une panne en cours de
     * route garde le bilan de ce qui est parti et laisse dans la liste ce qui reste à envoyer.
     */
    fun inviterPromotion(jours: Int, groupeId: String? = null): Job = actionEspace { s, espace ->
        val taille = _ecran.value.apercu?.classInviteSize?.takeIf { it > 0 } ?: return@actionEspace
        val adresses = _ecran.value.promotion.liste.valides
        val refus = when {
            adresses.isEmpty() -> translate("membres.promotion.vide")
            adresses.size > ListeCourriels.MAX ->
                translate("membres.promotion.tropLongue", ListeCourriels.MAX.toString())
            jours !in DUREE_CLE -> translate("membres.promotion.jours")
            else -> null
        }
        if (refus != null) {
            _ecran.update { it.copy(erreur = refus) }
            return@actionEspace
        }
        fun noter(change: EcranPromotion.() -> EcranPromotion) =
                _ecran.update { it.siOuvert(espace.id) { copy(promotion = promotion.change()) } }

        val expiration = expirationDans(jours)
        val aCorriger = _ecran.value.promotion.liste.invalides
        val resultats = mutableListOf<ResultatInvitation>()
        var lot: String? = null
        var traitees = 0
        noter { copy(avancement = 0 to adresses.size, bilan = emptyMap()) }
        try {
            for (partie in adresses.chunked(taille)) {
                val envoi = s.inviterPromotion(espace.id, partie, expiration, lot, groupeId)
                lot = envoi.batchId ?: lot
                resultats += envoi.results
                traitees += partie.size
                noter { copy(avancement = traitees to adresses.size) }
            }
        } finally {
            val aReprendre = resultats.filter { it.status in EtatInvitation.A_REPRENDRE }.map { it.email } +
                    adresses.drop(traitees) + aCorriger
            val bilan = resultats.groupingBy { it.status }.eachCount()
            // Inscriptions et groupes ont pu changer : la liste des étudiants sera relue
            _ecran.update { it.siOuvert(espace.id) { copy(etudiants = null) } }
            noter { EcranPromotion(aReprendre.joinToString("\n"), bilan = bilan) }
        }
        lire(s)
    }

    private companion object {
        /** Durées de validité d'une clé admises par le serveur, en jours. */
        val DUREE_CLE = 1..365

        /** Un fichier plus long n'est pas la liste d'une promotion. */
        const val MAX_TEXTE = 200_000

        /** Taille d'une page du journal (serveur : `/workspaces/{id}/log`). */
        const val PAGE_JOURNAL = 50

        /** Comptes par envoi (serveur : `StudentGroups::LOT_MAX`, 2 000). */
        const val LOT_ETUDIANTS = 1000
    }
}
