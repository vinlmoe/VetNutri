package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.textes
import fr.vetbrain.vetnutri_mp.View.criteresLisibles
import fr.vetbrain.vetnutri_mp.View.libellePilotage
import fr.vetbrain.vetnutri_mp.View.moisCourt
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** Administration : tableau de pilotage du site et extractions pour la recherche. */
class AdministrationPilotageTest {

    private val api = FauxServeurAdministration()

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @Test
    fun lExtractionDeRechercheDemandeUnCodeFraisAChaqueAction() = runBlocking {
        val vm = api.ecranAdministration()
        vm.chargerRecherche().join()
        val journal = assertNotNull(vm.ecran.value.journalRecherche)
        assertTrue(journal.webExport)
        assertEquals(listOf("e-1"), journal.exports.map { it.id })
        val ancienne = journal.exports.single()
        assertEquals(listOf("CAT", "DOG"), ancienne.criteria.species)
        assertTrue(ancienne.exclusions().isEmpty(), "ancienne extraction sans rapport : liste vide tolérée")
        assertTrue("2024" in criteresLisibles(ancienne), criteresLisibles(ancienne))

        // Saisie en erreur : rien ne part, aucun code n'est consommé.
        val formulaire = FormulaireExtraction(
            finalite = FINALITE, especes = setOf("DOG", "CAT"), anneeDebut = "2024", consultationsMin = "2"
        )
        val avant = api.appels.size
        val fautifs = listOf(
            formulaire.copy(finalite = "trop court"), formulaire.copy(especes = emptySet()),
            formulaire.copy(anneeDebut = "2026", anneeFin = "2024"), formulaire.copy(k = "4")
        )
        for (fautif in fautifs) {
            vm.lancerExtraction(fautif, "111111").join()
            assertEquals(translate(fautif.erreur()!!), vm.ecran.value.erreur)
        }
        vm.lancerExtraction(formulaire, "  ").join()
        assertEquals(avant, api.appels.size)
        assertNotNull(vm.ecran.value.erreur)

        // Code faux : refus montré, l'écran reste ouvert.
        vm.lancerExtraction(formulaire, "000000").join()
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.accesRefuse)
        assertNull(vm.ecran.value.derniereExtraction)

        vm.lancerExtraction(formulaire, " 111111 ").join()
        assertNull(vm.ecran.value.erreur)
        val corps = api.envoi("/admin/research/exports")
        assertEquals("111111", corps.texte("code"))
        assertEquals(listOf("DOG", "CAT"), corps.textes("species"))
        val criteres = listOf("yearFrom", "minConsultations", "k").map { corps[it]?.jsonPrimitive?.int }
        assertEquals(listOf(2024, 2, 5), criteres)
        val resultat = assertNotNull(vm.ecran.value.derniereExtraction)
        assertEquals(42, resultat.report.animals)
        assertEquals(listOf("espace_ecole" to 4, "opposition" to 0, "k_anonymat" to 5), resultat.report.exclusions())
        val relu = assertNotNull(vm.ecran.value.journalRecherche)
        assertEquals(listOf("e-2", "e-1"), relu.exports.map { it.id }, "journal relu après l'extraction")

        // Le code qui vient de servir ne télécharge rien ; le suivant, si.
        val extraction = relu.exports.last()
        vm.telechargerJeu(extraction, "111111").join()
        assertNotNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.jeuAEnregistrer)
        vm.telechargerJeu(extraction, "222222").join()
        val jeu = assertNotNull(vm.ecran.value.jeuAEnregistrer)
        assertEquals("research-e-1.json", jeu.nom)
        assertTrue("vetnutri-research-dataset" in jeu.contenu)
        vm.jeuEnregistre(true, jeu.nom)
        assertNull(vm.ecran.value.jeuAEnregistrer, "le jeu n'est pas gardé en mémoire")
        assertNotNull(vm.ecran.value.message)

        // Transmission : saisie contrôlée avant l'envoi, puis notée et relue.
        val appels = api.appels.size
        val chercheur = "Dr Chercheur, INRAE"
        vm.noterTransmission(extraction, "Dr", "ENG-1", "2026-12-10", "333333").join()
        vm.noterTransmission(extraction, chercheur, " ", "2026-12-10", "333333").join()
        vm.noterTransmission(extraction, chercheur, "ENG-1", "10/12/2026", "333333").join()
        assertEquals(appels, api.appels.size)
        vm.noterTransmission(extraction, chercheur, "ENG-2026-001", "2026-12-10", "333333").join()
        assertNull(vm.ecran.value.erreur)
        val transmission = vm.ecran.value.journalRecherche!!.exports.last().transmissions.single()
        assertEquals("ENG-2026-001", transmission.commitmentRef)
        assertFalse("333333" in vm.ecran.value.toString(), "aucun code gardé dans l'état de l'écran")
    }

    @Test
    fun laRechercheResteLisibleQuandLeServeurNAcceptePasLaVoieWeb() = runBlocking {
        api.voieWebRecherche = false
        val vm = api.ecranAdministration()
        vm.chargerRecherche().join()
        val journal = assertNotNull(vm.ecran.value.journalRecherche)
        assertFalse(journal.webExport)
        assertEquals(1, journal.exports.size)

        // Serveur d'une version antérieure : l'onglet l'explique, le reste de l'administration marche.
        api.voieWebRecherche = null
        vm.chargerRecherche().join()
        assertNull(vm.ecran.value.journalRecherche)
        assertTrue(vm.ecran.value.rechercheIndisponible)
        assertNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.accesRefuse)
    }

    @Test
    fun laSaisieDUneExtractionEstControleeAvantLeCode() {
        val bon = FormulaireExtraction(finalite = FINALITE, especes = setOf("CAT"))
        assertNull(bon.erreur())
        assertEquals("admin.extraction.erreur.finalite", bon.copy(finalite = "x".repeat(2001)).erreur())
        assertEquals("admin.extraction.erreur.especes", bon.copy(especes = setOf("DRAGON")).erreur())
        assertEquals("admin.extraction.erreur.annees", bon.copy(anneeFin = "1500").erreur())
        assertEquals("admin.extraction.erreur.consultations", bon.copy(consultationsMin = "0").erreur())
        assertEquals("admin.extraction.erreur.k", bon.copy(k = "").erreur())
        assertNull(bon.demande(""))
        val complet = bon.copy(especes = setOf("CAT", "DOG", "DRAGON"), anneeFin = "2026")
        val demande = assertNotNull(complet.demande("123456"))
        assertEquals(listOf("DOG", "CAT"), demande.species, "espèces connues seulement, dans l'ordre proposé")
        assertNull(demande.yearFrom)
        assertEquals(2026, demande.yearTo)
        assertTrue(dateIsoPlausible("2026-12-10"))
        assertFalse(dateIsoPlausible("2026-13-10"))
        assertFalse(dateIsoPlausible("10/12/2026"))
    }

    @Test
    fun lePilotageListeCeQuiAttendUneDecisionLePlusAncienDAbord() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        val releve = assertNotNull(vm.ecran.value.statistiques)
        assertFalse(vm.ecran.value.statistiquesIndisponibles)
        assertEquals(12, releve.series.size)
        assertEquals(5, releve.accounts.actifs)
        assertEquals(6, releve.teaching.examens)

        // Les files vides n'apparaissent pas ; celles qui demandent une décision d'abord, la plus
        // ancienne en tête ; les compléments attendus des auteurs viennent après, même plus anciens.
        val files = releve.aTraiter()
        val attendues = listOf(
            FilePilotage.INSCRIPTIONS, FilePilotage.PROPOSITIONS, FilePilotage.ORGANISATIONS, FilePilotage.COMPLEMENTS
        )
        assertEquals(attendues, files.map { it.file })
        assertEquals(listOf(14, 13, 11, 75), files.map { it.jours }, "ancienneté comptée jusqu'à la date du relevé")
        val decisions = files.filter { it.file.decision }.sumOf { it.nombre }
        assertEquals(2 + 1 + 1, decisions, "les compléments attendus ne sont pas des décisions")

        // Une décision prise dans un autre onglet se retrouve au prochain relevé
        vm.valider(vm.ecran.value.comptes.first()).join()
        vm.chargerStatistiques().join()
        assertEquals(1, vm.ecran.value.statistiques!!.pending.accounts.count)

        // Période de l'évolution : seules les périodes proposées partent au serveur
        vm.choisirPeriodeStatistiques(24).join()
        assertEquals("/admin/stats?months=24", api.appels.last().chemin)
        assertEquals(24, vm.ecran.value.statistiques!!.series.size)
        val avant = api.appels.size
        vm.choisirPeriodeStatistiques(500).join()
        assertEquals(avant, api.appels.size)
        assertEquals(24, vm.ecran.value.periodeStatistiques)
    }

    @Test
    fun unServeurSansPilotageNeBloquePasLAdministration() = runBlocking {
        api.pilotageDisponible = false
        val vm = api.ecranAdministrationCharge()
        assertNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.statistiques)
        assertTrue(vm.ecran.value.statistiquesIndisponibles)
        assertEquals(listOf("u-1", "u-2"), vm.ecran.value.comptes.map { it.id })

        // Un refus d'accès, lui, ferme l'écran comme pour les autres onglets
        api.interdit = true
        vm.chargerStatistiques().join()
        assertTrue(vm.ecran.value.accesRefuse)
    }

    @Test
    fun leReleveSExporteEnCsvSansFormule() {
        val releve = runBlocking { ClientAdministration(api).statistiques(6) }
        val csv = releve.csv { cle -> if (cle == "comptes.admins") "=Administrateurs" else libellePilotage(cle) }
        val lignes = csv.lines()
        assertEquals("Rubrique;Indicateur;Valeur", lignes.first())
        assertTrue("En attente;Inscriptions à valider;2" in lignes, csv)
        assertTrue("Comptes;Actifs;5" in lignes, "répartition par état, libellés des autres onglets")
        assertTrue("Comptes;Vétérinaire;3" in lignes)
        assertTrue("Comptes;'=Administrateurs;1" in lignes, "un libellé qui commence par « = » est neutralisé")
        assertTrue("Comptes;Délai moyen de validation d'une inscription (90 jours);5.5" in lignes)
        assertTrue("Espaces et activité;Clinique;1" in lignes)
        assertTrue("Enseignement et cas envoyés;Clos;3" in lignes)
        // Évolution : une colonne par série, une ligne par mois
        val entete = lignes.indexOf("Mois;Inscriptions;Animaux;Consultations;Propositions;Cas envoyés;Copies d'examen")
        assertTrue(entete > 0, csv)
        assertEquals("2026-01;0;2;3;0;1;0", lignes[entete + 1])
        assertEquals(6, lignes.size - entete - 1)
        assertEquals("12/26", moisCourt("2026-12"))
        assertEquals("?", moisCourt("?"))
    }

    @Test
    fun lAncienneteDUneFileSeCompteEnJoursEntiers() {
        val maintenant = "2026-12-15T10:00:00Z"
        assertEquals(0, joursEntre("2026-12-15T09:00:00Z", maintenant))
        assertEquals(1, joursEntre("2026-12-14T09:00:00Z", maintenant))
        assertEquals(0, joursEntre("2026-12-16T09:00:00Z", maintenant), "horloges décalées : jamais négatif")
        assertNull(joursEntre(null, maintenant))
        assertNull(joursEntre("hier", maintenant))
    }

    private companion object {
        const val FINALITE = "Rationnement des chiens adultes en surpoids"
    }
}
