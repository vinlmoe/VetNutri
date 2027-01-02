package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Data.AUCUNE_RATION_COCHEE
import fr.vetbrain.vetnutri_mp.Data.rationsDeLOrdonnance
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.RoomRepositories
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.PDDocument

/** Valeurs, tableaux et graphiques qu'un document Word, PowerPoint ou LaTeX demande au logiciel. */
class DocumentsModulesTest : SocleModules("figures") {
    private val source = SourceBureau(BaseDocuments.base)

    private suspend fun dossierDe(animal: String, consultation: String = "") =
        source.dossier(source.trouver(animal).id, consultation)

    @Test
    fun animalEtConsultationSeTrouventParLeurNomOuLeurDate() = runBlocking {
        assertEquals("ex-rex", source.trouver("REX").id)
        assertEquals("ex-rex", source.trouver("ex-001").id)
        assertFailsWith<ErreurModule> { source.trouver("Médor") }
        val derniere = dossierDe("Rex")
        assertEquals(derniere.consultations.last().uuid, derniere.consultation.uuid)
        val premiere = derniere.consultations.first()
        assertEquals(premiere.uuid, dossierDe("Rex", premiere.date.toString()).consultation.uuid)
        val (annee, mois, jour) = premiere.date.toString().split('-')
        assertEquals(premiere.uuid, dossierDe("Rex", "${jour.toInt()}/${mois.toInt()}/$annee").consultation.uuid)
        assertFailsWith<ErreurModule> { dossierDe("Rex", "1999-01-01") }
        Unit
    }

    /** Un homonyme sans consultation, que la fenêtre de choix ne montre pas, ne se trouve que par son identifiant. */
    @Test
    fun unHomonymeQueLaFenetreNeMontrePasNeCreePasDeDoute() = runBlocking {
        val base = BaseDocuments.nouvelle()
        val animaux = RoomRepositories(base).animalRepository
        val rex = assertNotNull(animaux.getAnimalById("ex-rex"))
            .copy(consultations = mutableListOf(), weightHistory = mutableListOf())
        animaux.saveAnimal(rex.copy(uuid = "autre-rex"))
        animaux.saveAnimal(rex.copy(uuid = "seul", nom = "Solo"))
        val lecture = SourceBureau(base)
        assertEquals("ex-rex", lecture.trouver("Rex").id)
        assertEquals("autre-rex", lecture.trouver("autre-rex").id)
        assertEquals("seul", lecture.trouver("Solo").id)
        base.fermer()
    }

    @Test
    fun uneValeurSAppelleParSonNomEtUneFauteEstExpliquee() = runBlocking {
        val valeurs = dossierDe("Rex").valeurs()
        assertEquals("Rex", valeurs.nommee("animal")?.texte)
        assertEquals(valeurs.nommee("PROTEINE"), valeurs.nommee("proteine"))
        assertEquals(valeurs.nommee("energie")?.texte, valeurs.nommee("ration1.energie")?.texte)
        assertNull(valeurs.nommee("ration9.energie"))
        assertTrue("poids" in suggestion("pods", valeurs.map { it.cle }))
        assertEquals("", suggestion("xyzxyzxyz", valeurs.map { it.cle }))
        assertEquals(valeurs.size, valeurs.map { it.cle }.distinct().size, "Un nom ne désigne qu'une valeur")
    }

    @Test
    fun chaqueFigureSEcritEnImageEtEnPdf() = runBlocking {
        val noms = listOf(
            "poids", "couverture", "ration2.couverture", "couverture.CAL+PHOS", "energie", "origine", "contributions",
            "contributions.PROTEINE+CAL", "evolution.besoin", "evolution.PROTEINE.1000kcal", "evolution.couverture"
        )
        for (langue in listOf("fr", "en")) {
            LocalizationManager.initialize(langue)
            val lecture = SourceBureau(BaseDocuments.base)
            for (animal in listOf("ex-rex", "ex-mina")) {
                val d = lecture.dossier(animal)
                noms.forEach { nom ->
                    val figure = d.figure(nom) { lecture.historique(d) } ?: return@forEach
                    val image = File(dossier, "$langue-$animal-$nom.png")
                    val pdf = File(dossier, "$langue-$animal-$nom.pdf")
                    figure.ecrirePng(image)
                    figure.ecrirePdf(pdf)
                    val lue = ImageIO.read(image)
                    assertEquals(figure.largeur / figure.hauteur, lue.width.toDouble() / lue.height, 0.02, nom)
                    val largeurPdf = PDDocument.load(pdf).use { it.getPage(0).mediaBox.width.toDouble() }
                    assertEquals(figure.largeur * 72 / 2.54, largeurPdf, 0.5, nom)
                    assertTrue(figure.description.isNotBlank() && "documents." !in figure.description, nom)
                }
            }
        }
        val rex = dossierDe("Rex")
        assertNotNull(rex.figure("poids") { emptyList() })
        assertNull(rex.figure("ration9.couverture") { emptyList() })
        listOf("camembert", "couverture.XXX", "evolution", "poids.CAL").forEach { nom ->
            assertFailsWith<ErreurModule>(nom) { rex.figure(nom) { source.historique(rex) } }
        }
        assertFailsWith<ErreurModule> { rex.figure("evolution.besoins") { source.historique(rex) } }
        figureVide().ecrirePng(File(dossier, "vide.png"))
    }

    @Test
    fun lesTableauxOntToutesLeursColonnes() = runBlocking {
        for (langue in listOf("fr", "en")) {
            LocalizationManager.initialize(langue)
            val lecture = SourceBureau(BaseDocuments.base)
            lecture.animaux().forEach { a ->
                val d = lecture.dossier(a.id)
                (NomTableau.entries.map { it.cle } + "ration2.aliments" + "ration9.apports").forEach { nom ->
                    val t = d.tableau(nom) ?: return@forEach
                    assertTrue(t.lignes.all { it.cellules.size == t.colonnes.size }, "$nom, ${a.nom}")
                    val textes = listOf(t.titre) + t.notes + t.colonnes.map { it.entete } +
                        t.lignes.flatMap { it.cellules + listOfNotNull(it.groupe) }
                    assertTrue(textes.none { it.startsWith("documents.") || it == "null" }, "$nom, ${a.nom}")
                }
            }
        }
        LocalizationManager.initialize("fr")
        assertFailsWith<ErreurModule> { dossierDe("Rex").tableau("minerals") }
        Unit
    }

    @Test
    fun lOrdonnanceEstCelleQueLaFicheImprime() = runBlocking {
        val rex = dossierDe("Rex", "2025-06-16")
        val valeurs = rex.valeurs()
        assertEquals("Prochaine visite dans 3 mois.", valeurs.nommee("notes")?.texte)
        assertEquals("Phosphore et protéines", valeurs.nommee("facteur_cle")?.texte)
        assertEquals(
            "Pesées\nPeser Rex à jeun.\n- chaque semaine\n- sur la même balance\n\n" +
                "Transition\nSur 7\u00a0jours.\n- 25 %\n- 50 %",
            valeurs.nommee("conseils")?.texte
        )
        // La ration cochée et l'étape de son plan, puis les conseils, les notes et les conseils choisis
        val ordonnance = assertNotNull(valeurs.nommee("ordonnance")?.texte).split("\n\n")
        assertEquals(
            listOf(
                "Ration : Ration ménagère, 32 kg (actuel)", "Ration : Ration ménagère, 33 kg", "Conseils", "Notes",
                "Pesées", "Transition"
            ),
            ordonnance.map { it.lines().first() }
        )
        assertEquals(5, ordonnance[0].lines().size - 1)
        val consultation = rex.consultation
        val html = HtmlDocumentBuilder.buildHtml(
            DocumentType.PRESCRIPTION,
            ExportData(
                animal = rex.animal, ration = null, reference = null, consultation = consultation,
                additionalText = consultation.prescriptionAdditionalText, htmlSections = rex.conseils,
                rations = consultation.rations.filter { it.uuid in consultation.rationsDeLOrdonnance() }
            )
        )
        rex.rations[0].alimentMutableList.forEach { a ->
            val nom = HtmlDocumentBuilder.formatAlimentDisplayName(assertNotNull(a.aliment))
            assertTrue(nom in html && nom in ordonnance[0], nom)
        }
        val plan = assertNotNull(rex.tableau("plan"))
        assertEquals(listOf("Ingrédient", "32 kg (actuel)", "33 kg"), plan.colonnes.map { it.entete })
        assertEquals(7, plan.lignes.size, "Cinq aliments, total et énergie")
        assertEquals(plan, rex.tableau("ration2.plan"), "Le plan se retrouve aussi par une de ses étapes")
        assertEquals(
            listOf("Ration ménagère, 32 kg (actuel)", "Ration ménagère, 33 kg"),
            rex.tableau("ordonnance")?.lignes?.map { it.groupe }?.distinct()
        )

        // Aliment compté en sachets ; ni plan, ni conseil choisi
        val mina = dossierDe("Mina", "2025-05-06")
        assertNull(mina.tableau("plan"))
        assertNull(mina.valeurs().nommee("conseils")?.texte)
        val t = assertNotNull(mina.tableau("ordonnance"))
        assertEquals(
            listOf("Marque fictive, Exemple, Pâtée chat stérilisé (exemple)", "150", "2,5 sachet(s) de 60 g"),
            t.lignes[0].cellules
        )
        assertEquals("", t.lignes[1].cellules[2])
        // Rien de coché, rien de proposé : pas d'ordonnance
        val contact = dossierDe("Mina", "2025-02-03")
        assertNull(contact.tableau("ordonnance"))
        assertNull(contact.valeurs().nommee("ordonnance")?.texte)
        // Rien de coché : les rations proposées, comme dans la fiche
        val sansChoix = dossierDe("Rex", "2025-03-10")
        val proposees = sansChoix.tableau("ordonnance")?.lignes?.mapNotNull { it.groupe }?.distinct()
        assertEquals(listOf("Ration ménagère"), proposees)
        // Toutes décochées à la main : aucune
        val decochees =
            sansChoix.consultation.copy(prescriptionSelectedRationIds = mutableListOf(AUCUNE_RATION_COCHEE))
        assertEquals(emptySet(), decochees.rationsDeLOrdonnance())
        assertTrue(sansChoix.consultation.rationsDeLOrdonnance().isNotEmpty())
    }

    @Test
    fun unConseilHtmlDevientUnTexte() {
        val conseil = "<h2 class='x'>Titre</h2><script>alert(1)</script>" +
            "<p>A &amp; B &lt; C<br/>l&#39;&eacute;t&#xE9;</p>"
        assertEquals("Titre\nA & B < C\nl'été", htmlEnTexte(conseil))
        val tableau = "<table><tr><td>a</td><td>b</td></tr><tr><td>c</td> <td>d</td></tr></table>"
        assertEquals("a | b\nc | d", htmlEnTexte(tableau))
        assertEquals("", htmlEnTexte("<style>p { color: red }</style><!-- rien -->"))
    }

    @Test
    fun lesRationsSeComparentParGroupes() = runBlocking {
        val fichier = File(dossier, "comparaisons.json")
        val enregistres = Enregistres(CarnetFichier(fichier), CarnetEnMemoire())
        val comparaisons = enregistres.comparaisons
        val (avant, apres) = source.rations().partition { it.date.toString() < "2025-07-01" }
        val cle = comparaisons.nouvelleCle("Avant / après l'été")
        assertEquals("avant-apres-l-ete", cle)
        val groupes = listOf(
            GroupeRations("Avant l'été", avant.map { it.id }), GroupeRations("Après", apres.map { it.id } + "absente")
        )
        val c = Comparaison(cle, "Avant / après l'été", groupes)
        comparaisons.enregistrer(c)
        assertEquals("$cle-2", comparaisons.nouvelleCle("avant apres l ete"))
        val relues = Enregistres(CarnetFichier(fichier), CarnetEnMemoire()).comparaisons
        assertEquals(c, relues.trouver("AVANT-APRES-L-ETE"))
        val nom = assertNotNull(lireNomGroupes("groupes.$cle.energie+PROTEINE.densite+CAL.1000kcal+coefficient"))
        val donnees = source.donneesGroupes(nom, comparaisons)
        assertEquals(4, donnees.panneaux.size)
        assertEquals(1, donnees.notes.size, "La ration absente de la base est dite")
        assertNotNull(donnees.figure()).ecrirePng(File(dossier, "groupes.png"))
        assertNotNull(donnees.tableau()).lignes.forEach { assertEquals(5, it.cellules.size) }
        // Par kg de matière sèche : jamais moins que par kg d'aliment, et l'unité le dit
        val (parKgSec, parJour, quantite) =
            source.donneesGroupes(cle to "CAL.kg_ms+CAL+quantite", comparaisons).panneaux
        assertEquals("g" + translate("affichageUnite.kgMatiereSeche"), parKgSec.unite)
        assertTrue(parKgSec.donnees.isNotEmpty())
        parKgSec.donnees.zip(parJour.donnees).zip(quantite.donnees).forEach { (apport, q) ->
            val sec = apport.second.valeur / apport.first.valeur * 1000 / q.valeur
            assertTrue(sec in 0.15..0.98, "Part de matière sèche : $sec")
        }
        val douze = "energie+couverture+densite+quantite+besoin+coefficient+PROTEINE.densite+LIPIDE.densite+" +
            "CAL.densite+PHOS.kg+NA.kg_metabolique+K"
        assertNotNull(source.donneesGroupes(cle to douze, comparaisons).figure())
            .ecrirePng(File(dossier, "groupes12.png"))
        assertFailsWith<ErreurModule> { source.donneesGroupes(cle to "$douze+ZN", comparaisons) }
        assertFailsWith<ErreurModule> { source.donneesGroupes("autre" to "energie", comparaisons) }
        assertFailsWith<ErreurModule> { lireNomGroupes("groupes.$cle") }
        assertNull(lireNomGroupes("poids"))
        comparaisons.oublier(cle)
        assertEquals(emptyList(), comparaisons.lire())
    }
}
