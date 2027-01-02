package fr.vetbrain.vetnutri_mp.Modules

import androidx.room.useWriterConnection
import fr.vetbrain.vetnutri_mp.Utils.attendre
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate

/** Fenêtre où choisir un graphique, une valeur, un tableau ou des groupes de rations. */
class ChoixModulesTest : SocleModules("choix", filUnique) {
    private val enregistres = Enregistres(
        CarnetFichier(File(dossier, "comparaisons.json")), CarnetFichier(File(dossier, "analyses-aliments.json"))
    )
    private val comparaisons = enregistres.comparaisons

    private fun fenetre(demande: DemandeChoix) =
        ChoixModulesViewModel(demande, { SourceBureau(BaseDocuments.base) }, enregistres, travail)

    private fun demande(
        mode: ModeChoix, animal: String? = null, consultation: String? = null,
        documents: List<DossierDocument> = emptyList()
    ) = DemandeChoix(mode, animal, consultation, documents)

    private val rexEtMina =
        listOf(DossierDocument("a1", "ex-rex", "", "Rex"), DossierDocument("a2", "ex-mina", "", "Mina"))

    private fun essai(faire: suspend CoroutineScope.() -> Unit) =
        runBlocking(filUnique) { withTimeout(90_000) { faire() } }

    @Test
    fun laFenetreSOuvreSurCeQueLeDocumentMontre() = essai {
        val d = demande(ModeChoix.WORD, "ex-rex", "ex-rex-c1")
        val f = fenetre(d)
        val etat = f.attendre { it.apercu is Apercu.Image }
        assertEquals("ex-rex", etat.animal)
        assertEquals("ex-rex-c1", etat.consultation)
        val animaux = assertNotNull(etat.animaux)
        assertTrue(animaux.all { it.consultations > 0 })
        val dates = animaux.map { it.derniere }
        assertEquals(dates.sortedByDescending { it }, dates)
        assertEquals(etat.consultations.sortedByDescending { it.date }, etat.consultations)
        f.choisirFigure(NomFigure.COUVERTURE)
        f.choisirNutriments(listOf("CAL", "PHOS"))
        f.choisirLargeur(12.5)
        f.attendre { it.choix != null && it.nomFigure == "couverture.CAL+PHOS" && it.apercu is Apercu.Image }
        f.valider()
        val attendu = Choix.Element("ex-rex", "ex-rex-c1", Genre.FIGURE, "couverture.CAL+PHOS", 12.5)
        assertEquals(attendu, d.reponse.await())
    }

    @Test
    fun depuisLaFicheLaFenetreMontreSaRationEtLaSuit() = essai {
        val seconde = SourceBureau(BaseDocuments.base).dossier("ex-rex", "ex-rex-c2").rations[1]
        val f = fenetre(
            DemandeChoix(
                ModeChoix.LIBRE, "ex-rex", "ex-rex-c2", ration = seconde.uuid, onglet = OngletChoix.TABLEAU
            )
        )
        val etat = f.attendre { it.apercu is Apercu.Tableau }
        assertEquals("ration2.aliments", etat.nomTableau)
        f.choisirTableau(NomTableau.APPORTS)
        suspend fun renommer(nom: String) = BaseDocuments.base.useWriterConnection { c ->
            c.usePrepared("UPDATE RATIONS SET name = ? WHERE uuid = ?") {
                it.bindText(1, nom)
                it.bindText(2, seconde.uuid)
                it.step()
            }
        }
        // La ration change dans la fiche, puis l'utilisateur revient à la fenêtre
        val nouveau = seconde.name + " bis"
        renommer(nouveau)
        try {
            f.relire()
            fun EtatChoix.rations() = contenu?.dossier?.rations.orEmpty()
            val relu = f.attendre { it.rations().any { r -> r.name == nouveau } && it.apercu is Apercu.Tableau }
            assertEquals(seconde.uuid, relu.rations()[relu.ration].uuid)
            assertEquals("ration2.apports", relu.nomTableau)
        } finally {
            renommer(seconde.name)
        }
    }

    @Test
    fun rienDeVideNEstPropose() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE))
        for (animal in assertNotNull(f.attendre { it.contenu != null }.animaux)) {
            f.choisirAnimal(animal.id, "")
            val c = assertNotNull(f.attendre { it.animal == animal.id && it.contenu != null }.contenu)
            assertTrue(c.figures.isNotEmpty() || animal.troupeau, animal.nom)
            c.figures.filter { it != NomFigure.EVOLUTION }
                .forEach { assertNotNull(c.dossier.figure(it.cle) { emptyList() }, "${animal.nom} ${it.cle}") }
            c.tableaux.forEach { assertNotNull(c.dossier.tableau(it.cle), "${animal.nom} ${it.cle}") }
            assertTrue(c.valeurs.none { it.texte.isNullOrBlank() })
        }
    }

    @Test
    fun uneValeurSeCherche() = essai {
        val d = demande(ModeChoix.WORD, "ex-rex", "ex-rex-c2")
        val f = fenetre(d)
        f.attendre { it.contenu != null }
        f.choisirOnglet(OngletChoix.VALEUR)
        f.chercherValeur("proteine 1000")
        val etat = f.attendre { it.valeur == "PROTEINE.1000kcal" && it.apercu is Apercu.Texte }
        assertTrue(etat.valeursProposees.none { it.cle.startsWith("ration2.") })
        f.choisirRation(1)
        f.attendre { it.choix != null && it.valeur == "ration2.PROTEINE.1000kcal" }
        f.valider()
        val attendu = Choix.Element("ex-rex", "ex-rex-c2", Genre.VALEUR, "ration2.PROTEINE.1000kcal")
        assertEquals(attendu, d.reponse.await())
    }

    @Test
    fun remplacerUnAnimalDuDocument() = essai {
        val d = demande(ModeChoix.ANIMAL, "ex-rex", "", rexEtMina)
        val f = fenetre(d)
        assertEquals("", f.attendre { it.contenu != null }.consultation)
        f.chercher("mina")
        // Seul animal trouvé : choisi d'office ; « toujours la dernière » est gardé
        f.attendre { it.animal == "ex-mina" && it.contenu != null }
        f.choisirRemplace("a2")
        f.valider()
        assertEquals(Choix.Animal("ex-mina", "", "a2"), d.reponse.await())
    }

    @Test
    fun desRationsSeRangentEnGroupes() = essai {
        val d = demande(ModeChoix.POWERPOINT)
        val f = fenetre(d)
        f.attendre { it.contenu != null }
        assertNull(f.etat.value.rations, "Lues seulement pour les groupes")
        f.choisirOnglet(OngletChoix.GROUPES)
        f.attendre { it.rations != null }
        f.montrerRationsTrouvees(true)
        val rations = f.etat.value.rationsProposees.map { it.id }
        assertTrue(rations.size >= 3)
        f.nommerComparaison("Croquettes / ménagère")
        f.basculerRation(rations[0])
        f.basculerRation(rations[1])
        f.choisirGroupe(1)
        f.basculerRation(rations[2])
        // Déjà dans le premier groupe : elle change de groupe
        f.basculerRation(rations[1])
        val groupes = f.etat.value.comparaison.groupes
        assertEquals(listOf(listOf(rations[0]), listOf(rations[2], rations[1])), groupes.map { it.rations })
        assertFalse(f.nommerGroupe(1, groupes[0].nom), "Deux groupes de même nom")
        assertTrue(f.nommerGroupe(1, "Ménagère"))
        val etat = f.attendre {
            it.choix != null && it.comparaisons.singleOrNull()?.groupes?.lastOrNull()?.nom == "Ménagère"
        }
        assertEquals("croquettes-menagere", etat.comparaison.cle)
        val comparables = f.valeursComparables().map { it.cle }
        f.choisirValeursGroupes(listOf("energie", "CALPHOS", "PROTEINE").filter { it in comparables })
        f.attendre { it.choix != null && it.apercu is Apercu.Image }
        f.valider()
        val choix = assertIs<Choix.Libre>(d.reponse.await())
        assertEquals(Genre.FIGURE, choix.genre)
        assertTrue(choix.nom.startsWith("groupes.croquettes-menagere.energie"))
        assertTrue(choix.nom.endsWith("PROTEINE.densite"))

        // Un groupe vidé disparaît, mais la comparaison enregistrée reste : un document l'appelle peut-être
        f.retirerGroupe(1)
        f.retirerGroupe(0)
        // Laisse passer l'écriture fautive, s'il y en a une
        delay(200)
        assertEquals(1, comparaisons.lire().size)
        f.oublierComparaison()
        attendre { comparaisons.lire().isEmpty() }
    }

    @Test
    fun leCodeLatexDesigneLAnimalSansAmbiguite() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c1"))
        val date = f.attendre { it.apercu is Apercu.Image }.consultations.first { it.id == "ex-rex-c1" }.date
        assertEquals("\\vnanimal[$date]{Rex}\n\\vnfigure[width=14cm]{poids}", f.etat.value.codeLatex())
        f.choisirOnglet(OngletChoix.VALEUR)
        f.choisirConsultation("")
        f.attendre { it.contenu != null && it.choix != null }
        f.choisirValeur("besoin")
        val etat = f.attendre { it.valeur == "besoin" && it.choix != null }
        assertEquals("\\vnanimal{Rex} \\vnvaleur{besoin}", etat.codeLatex())
        val supprime = etat.copy(animaux = etat.animaux?.filter { it.id != "ex-rex" })
        assertNull(supprime.codeLatex(), "Supprimé dans l'autre fenêtre")

        fun animal(id: String, nom: String, numero: String) = AnimalResume(id, nom, numero, "", "", false, 1, null)
        val tous = listOf(
            animal("a", "Médor", "12"), animal("b", "medor", "13"), animal("c", "Tom & Co", ""), animal("d", "12", "")
        )
        assertEquals(listOf("12", "13", "c", "d"), tous.map { designerAnimal(tous, it) })
        val visites = listOf("u" to LocalDate(2026, 3, 2), "v" to LocalDate(2026, 3, 2), "w" to LocalDate(2026, 4, 2))
            .map { (id, date) -> ConsultationResume(id, date, "", 0) }
        assertEquals(listOf("u", "2026-04-02", ""), listOf("u", "w", "").map { designerConsultation(visites, it) })
    }

    @Test
    fun unTableauSeCopie() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c2"))
        f.attendre { it.contenu != null }
        f.choisirOnglet(OngletChoix.TABLEAU)
        val t = assertIs<Apercu.Tableau>(f.attendre { it.apercu is Apercu.Tableau }.apercu).tableau
        assertEquals(t.colonnes.size, t.texte().lines().first().split("\t").size)
        // Une rangée pour l'en-tête, une par groupe et une par ligne
        val groupes = t.lignes.mapNotNull { it.groupe }.distinct().size
        assertEquals(1 + groupes + t.lignes.size, t.html().split("<tr>").size - 1)
        assertFalse("<script" in t.html())
    }

    /** Entre un clic et le nouveau dessin, l'ancien ne part pas sous le nouveau nom. */
    @Test
    fun unApercuPerimeNeSeCopiePas() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c1"))
        val etat = f.attendre { it.apercu is Apercu.Image }
        fun EtatChoix.rend() =
            aJour && choix != null && codeLatex() != null && Destination.entries.any { sePrete(it) }
        fun EtatChoix.refuse() =
            !aJour && choix == null && codeLatex() == null && Destination.entries.none { sePrete(it) }
        assertTrue(etat.rend())
        assertTrue(etat.copy(largeur = 6.0).rend(), "Une largeur ne redessine rien")
        assertTrue(etat.copy(figure = NomFigure.ENERGIE).refuse())
        assertTrue(etat.copy(contenu = null).refuse())
        f.choisirOnglet(OngletChoix.TABLEAU)
        val tableau = f.attendre { it.apercu is Apercu.Tableau }
        assertTrue(tableau.rend())
        assertTrue(tableau.copy(ration = 1).refuse())
        f.choisirAnimal("ex-mina")
        fun EtatChoix.montreMina() = contenu?.dossier?.animal?.uuid == "ex-mina"
        assertFalse(f.etat.value.let { it.apercu is Apercu.Tableau && !it.montreMina() })
        assertTrue(f.attendre { it.montreMina() && it.apercu is Apercu.Tableau && it.aJour }.rend())
        f.choisirAnimal(null)
        val vide = f.etat.value
        assertEquals(listOf<Any?>(null, null, null), listOf(vide.animal, vide.contenu, vide.choix))
        assertIs<Apercu.Message>(vide.apercu)
    }

    /** Navigateur en chinois : l'image dessinée avant l'arrivée de la police montrerait des carrés. */
    @Test
    fun lImageSeRedessineQuandUnePoliceArrive() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c1"))
        val avant = f.attendre { it.aJour && it.apercu is Apercu.Image }.apercu
        (policesArrivees as MutableStateFlow<Int>).update { it + 1 }
        f.attendre { it.aJour && it.apercu is Apercu.Image && it.apercu !== avant }
    }

    @Test
    fun unFichierImpossibleAEcrireSeDit() = essai {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c1"))
        val figure = assertIs<Apercu.Image>(f.attendre { it.apercu is Apercu.Image }.apercu).figure
        for (nom in listOf("figure.png", "figure.pdf")) {
            f.ecrireFigure(figure, File(dossier, nom))
            assertNull(f.etat.value.erreur)
            assertTrue(File(dossier, nom).length() > 1000)
            f.ecrireFigure(figure, File(dossier, "absent/$nom"))
            assertNotNull(f.etat.value.erreur)
            f.oublierErreur()
        }
    }

    @Test
    fun laFenetreSeDessineDansChaqueMode() = runBlocking {
        val f = fenetre(demande(ModeChoix.LIBRE, "ex-rex", "ex-rex-c2"))
        suspend fun montrer(nom: String) = montrer("fenetre-$nom", f, largeur = 1180, hauteur = 770)
        f.attendre { it.apercu is Apercu.Image }
        f.choisirFigure(NomFigure.COUVERTURE)
        montrer("figure")
        f.choisirOnglet(OngletChoix.VALEUR)
        f.choisirValeur("ordonnance")
        montrer("valeur")
        f.choisirOnglet(OngletChoix.TABLEAU)
        f.choisirTableau(NomTableau.ORDONNANCE)
        montrer("tableau")
        f.choisirTableau(NomTableau.APPORTS)
        montrer("apports")
        f.choisirOnglet(OngletChoix.GROUPES)
        f.attendre { it.rations != null }
        montrer("groupes-vide")
        f.montrerRationsTrouvees(true)
        val rations = f.etat.value.rationsProposees.map { it.id }
        rations.take(3).forEach { f.basculerRation(it) }
        f.choisirGroupe(1)
        rations.drop(3).forEach { f.basculerRation(it) }
        montrer("groupes")
        // Des clics rapprochés n'enregistrent qu'une comparaison
        assertEquals(listOf("comparaison-de-rations"), comparaisons.lire().map { it.cle })
        montrer("fenetre-animal", fenetre(demande(ModeChoix.ANIMAL, "ex-rex", "", rexEtMina)), largeur = 460)
    }

    @Test
    fun parametresInstalleEtRelie() = runBlocking {
        val lien = LienDocuments(File(dossier, "modules")) { BaseDocuments.base }
        val installation = InstallationModules(Poste.WINDOWS, dossier, File(dossier, "reglages")) { null }
        val reglages = DocumentsViewModel(lien, installation, travail)
        suspend fun fini(geste: () -> Unit): EtatDocuments {
            geste()
            val etat = withTimeout(30_000) { reglages.etat.first { !it.occupe } }
            assertFalse(etat.erreur, etat.message)
            return etat
        }
        assertTrue(fini {}.installes.isEmpty())
        val installes = ModuleOffice.entries.map { fini { reglages.installer(it) } }.last().installes
        assertEquals(ModuleOffice.entries.toSet(), installes)
        assertTrue(File(dossier, "reglages/Microsoft/Word/STARTUP/VetNutri.dotm").isFile)
        assertEquals(setOf(ModuleOffice.WORD), fini { reglages.retirer(ModuleOffice.POWERPOINT) }.installes)
        assertNotNull(fini { reglages.enregistrerFichiers(dossier) }.message)
        assertTrue(File(dossier, "Modules VetNutri/LISEZMOI.txt").isFile)

        val tex = File(dossier, "compte-rendu.tex")
        tex.writeText(
            """
            \documentclass{article}
            \usepackage{vetnutri}
            \begin{document}
            \vnanimal{Rex}\vnvaleur{poids} \vnfigure{couvertur}
            \end{document}
            """.trimIndent()
        )
        val relie = fini { reglages.relier(tex) }
        val message = relie.message.orEmpty()
        assertTrue(relie.surLatex && "couvertur" in message, "La faute de frappe est dite : $message")
        assertTrue(File(dossier, "vetnutri.sty").isFile)
        assertEquals(listOf(tex.absolutePath), reglages.latex.value)
        dessiner("reglages", 1000, 820, { ContenuDocuments(reglages, {}, {}) }) { noeuds ->
            assertNotNull(noeuds.quiMontre(message), "Le message de la fenêtre")
            for (m in ModuleOffice.entries) assertNotNull(noeuds.quiMontre(m.nom), m.nom)
        }
        fini { reglages.oublierLatex(tex.absolutePath) }
        assertTrue(reglages.latex.value.isEmpty() && tex.isFile)
    }
}
