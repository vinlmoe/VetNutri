package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import fr.vetbrain.vetnutri_mp.DataBase.LecteurLignesRoom
import fr.vetbrain.vetnutri_mp.EnLigne.ConteneurWeb
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Version web : mêmes graphiques, tableaux et valeurs que sur ordinateur, copiés sans lien pour le logiciel où on les
 * colle, dans une fenêtre qui tient sur un téléphone.
 */
class CopieEnLigneTest : SocleModules("web", filUnique) {
    private val enregistres = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())

    private fun fenetre(animal: String, consultation: String? = null, onglet: OngletChoix = OngletChoix.FIGURE) =
        ChoixModulesViewModel(
            DemandeChoix(ModeChoix.COPIE, animal, consultation, onglet = onglet), { SourceEnLigne(page) }, enregistres,
            travail
        )

    /** Ce que la fenêtre copie pour le logiciel [d], quand c'est du texte. */
    private fun EtatChoix.texteCopie(d: Destination): String = assertIs<Copie.Texte>(copie(d)).texte

    @Test
    fun lEspaceEnLigneDonneLesMemesContenusQueLaBaseDeLOrdinateur() = runBlocking(filUnique) {
        val bureau = SourceBureau(BaseDocuments.base)
        val web = SourceEnLigne(page)
        assertEquals(bureau.animaux().sortedBy { it.id }, web.animaux().sortedBy { it.id })
        suspend fun SourceModules.contenuDesRations() =
            rations().associate { r -> r.id to (r.animalId to r.aliments.split(' ').sorted()) }
        assertEquals(bureau.contenuDesRations(), web.contenuDesRations())
        for (a in bureau.animaux().filter { it.consultations > 0 }) {
            assertEquals(bureau.consultations(a.id), web.consultations(a.id), a.nom)
            for (c in bureau.consultations(a.id)) {
                val attendu = bureau.dossier(a.id, c.id)
                val lu = web.dossier(a.id, c.id)
                assertEquals(attendu.valeurs(), lu.valeurs(), "${a.nom} ${c.date}")
                NomTableau.entries.map { it.cle }
                    .forEach { assertEquals(attendu.tableau(it), lu.tableau(it), "${a.nom} ${c.date} $it") }
            }
        }
    }

    @Test
    fun chaqueLogicielRecoitCeQuIlSaitLire() = runBlocking(filUnique) {
        val f = fenetre("ex-rex", "ex-rex-c2")
        f.attendre { it.apercu is Apercu.Image }
        f.choisirFigure(NomFigure.COUVERTURE)
        val figure =
            f.attendre { (it.apercu as? Apercu.Image)?.donnees != null && it.figure == NomFigure.COUVERTURE }
        assertIs<Copie.Image>(figure.copie(Destination.OFFICE))
        val tikz = figure.texteCopie(Destination.LATEX)
        assertTrue("\\begin{tikzpicture}" in tikz && "\\resizebox{14cm}" in tikz, tikz.take(300))
        assertTrue("data.frame(" in figure.texteCopie(Destination.R))
        verifierLatex(tikz)

        f.choisirOnglet(OngletChoix.TABLEAU)
        val tableau = f.attendre { it.apercu is Apercu.Tableau }
        val office = assertIs<Copie.Texte>(tableau.copie(Destination.OFFICE))
        assertTrue("<table" in assertNotNull(office.html) && '\t' in office.texte)
        verifierLatex(tableau.texteCopie(Destination.LATEX))

        f.choisirOnglet(OngletChoix.VALEUR)
        f.choisirValeur("besoin")
        val valeur = f.attendre { (it.apercu as? Apercu.Texte)?.valeur != null && it.valeur == "besoin" }
        val besoin = assertIs<Apercu.Texte>(valeur.apercu)
        assertEquals(besoin.texte, valeur.texteCopie(Destination.OFFICE))
        assertEquals(besoin.valeur, valeur.texteCopie(Destination.R).toDouble())
        f.choisirValeur("animal")
        val animal = f.attendre { (it.apercu as? Apercu.Texte)?.texte == "Rex" }
        assertEquals("\"Rex\"", animal.texteCopie(Destination.R))
    }

    @Test
    fun unTableauDevientDesColonnesR() {
        val t = TableauModule(
            "Apports", listOf(Colonne("Nutriment"), Colonne("Apport\n(g)", true), Colonne("Note")),
            listOf(
                LigneTableau(listOf("Protéines \"brutes\"", "1\u00a0234,5", ABSENT), groupe = "Macro"),
                LigneTableau(listOf("Calcium", "≥0,8", "a\\b")), LigneTableau(listOf("Eau", ABSENT, "−"))
            ),
            listOf("Note de bas")
        )
        assertEquals(
            """
            # Apports
            # Note de bas
            vetnutri <- data.frame(
              "Groupe" = c("Macro", "Macro", "Macro"),
              "Nutriment" = c("Protéines \"brutes\"", "Calcium", "Eau"),
              "Apport (g)" = c(1234.5, 0.8, NA),
              "Apport (g) (minimum)" = c(FALSE, TRUE, FALSE),
              "Note" = c(NA, "a\\b", "−"),
              check.names = FALSE
            )

            """.trimIndent(),
            t.codeR()
        )
    }

    @Test
    fun uneComparaisonDeGroupesSeCopieAvecChaqueRation() = runBlocking(filUnique) {
        val f = fenetre("ex-rex", onglet = OngletChoix.GROUPES)
        val rations = f.attendre { it.rations != null && it.animal != null }.rationsProposees
        rations.take(2).forEach { f.basculerRation(it.id) }
        // `aJour` : l'aperçu peut encore être celui de la première ration
        val etat = f.attendre {
            it.aJour && it.apercu is Apercu.Image && it.comparaison.groupes.sumOf { g -> g.rations.size } == 2
        }
        val donnees = assertNotNull(assertIs<Apercu.Image>(etat.apercu).donnees)
        assertEquals(2 * etat.valeursGroupes.size, donnees.lignes.size)
        assertTrue("\"valeur\" = c(" in etat.texteCopie(Destination.R))
        verifierLatex(etat.texteCopie(Destination.LATEX))
        assertFalse(enregistres.comparaisons.lire().isEmpty(), "Gardée tant que la page est ouverte")
    }

    /** Toutes les figures et tous les tableaux, écrits en LaTeX et en R. */
    @Test
    fun toutSEcritEnLatexEtEnR() = runBlocking(filUnique) {
        val source = SourceEnLigne(page)
        val latex = StringBuilder()
        val r = StringBuilder()
        fun ajouterLatex(code: String) {
            verifierLatex(code)
            latex.append(code).append("\n\n")
        }
        for (a in source.animaux().filter { it.consultations > 0 }) {
            val d = source.dossier(a.id, "")
            val historique = d.consultations.map { source.dossier(a.id, it.uuid) }
            // La courbe de poids entière : cône partout, courbes de croissance pour un animal qui grandit
            val poids = ReglagePoids(croissance = d.courbesPossibles.isNotEmpty(), cone = true)
            val figures = NomFigure.entries.map { if (it == NomFigure.EVOLUTION) "evolution.energie" else it.cle }
            for (nom in figures + "poids.${poids.nom}") {
                d.figure(nom) { historique }?.let { ajouterLatex(it.tikz(14.0)) }
            }
            val tableaux = NomTableau.entries.mapNotNull { d.tableau(it.cle) }
            tableaux.forEach { ajouterLatex(it.latex(seul = true)) }
            (tableaux + listOfNotNull(d.donneesPoids(poids))).forEach { r.append(it.codeRVerifie()) }
        }
        assertTrue(latex.length > 10_000 && r.length > 1_000)
        File(dossier, "copie-web.tex").writeText(documentLatex(latex))
        File(dossier, "copie-web.R").writeText(r.toString())
    }

    @Test
    fun laFenetreSeDessineSurOrdinateurEtSurTelephone() = runBlocking(filUnique) {
        val f = fenetre("ex-rex", "ex-rex-c2")
        f.attendre { it.apercu is Apercu.Image }
        f.choisirFigure(NomFigure.COUVERTURE)
        f.attendre { it.apercu is Apercu.Image && it.figure == NomFigure.COUVERTURE }
        for ((l, h) in listOf(1240 to 780, 390 to 800)) montrer("fenetre-web-$l", f, l, h)
    }

    /** Téléphone et tablette : chaque onglet garde ses commandes lisibles et un aperçu assez grand. */
    @Test
    fun rienNEstEcraseSurUnPetitEcran() = runBlocking(filUnique) {
        val f = fenetre("ex-rex", "ex-rex-c1")
        suspend fun montrerPartout(nom: String, vararg attendus: String) {
            for ((l, h) in listOf(390 to 800, 390 to 600, 720 to 900)) montrer("petit-$nom-$l-$h", f, l, h) { noeuds ->
                val ou = "$nom, $l × $h"
                for (texte in attendus.map { translate("documents.fenetre.$it") }) {
                    val n = assertNotNull(noeuds.quiMontre(texte), "$ou : « $texte »")
                    assertTrue(n.size.width >= 5 * texte.length, "$ou : « $texte » ${n.size}")
                }
                val apercu = noeuds.single { it.config.getOrNull(SemanticsProperties.TestTag) == APERCU }
                assertTrue(apercu.size.height >= 300, "$ou : aperçu de ${apercu.size}")
            }
        }
        f.attendre { it.apercu is Apercu.Image }
        f.reglerPoids(ReglagePoids(cone = true))
        montrerPartout("cone", "poids.parSemaine", "poids.objectif")
        f.choisirOnglet(OngletChoix.TABLEAU)
        montrerPartout("tableau")
        f.choisirOnglet(OngletChoix.GROUPES)
        f.attendre { it.rations != null }
        f.etat.value.rationsProposees.map { it.id }.forEachIndexed { i, id ->
            f.choisirGroupe(i / 2)
            f.basculerRation(id)
        }
        f.attendre { it.comparaison.cle.isNotEmpty() && it.apercu is Apercu.Image }
        montrerPartout("groupes", "groupes.deLAnimal", "groupes.desTrouves", "groupes.nouveau")
    }

    /** Un tableau trop large défile : aucun nombre ne se casse en deux, avec ou sans espaces dans la langue. */
    @Test
    fun aucunTableauNEcraseSesColonnes() = runBlocking(filUnique) {
        val nombre = Regex("""[≥\u00a0]*\d+([.,\u00a0]\d+)*\u00a0?%?""")
        for (langue in listOf("fr", "zh")) {
            LocalizationManager.initialize(langue)
            val f = fenetre("ex-rex", "ex-rex-c2")
            f.choisirOnglet(OngletChoix.TABLEAU)
            for (tableau in assertNotNull(f.attendre { it.contenu != null }.contenu).tableaux) {
                f.choisirTableau(tableau)
                montrer("colonnes-$langue-${tableau.cle}", f, largeur = 390, hauteur = 800) { noeuds ->
                    val casses = noeuds.filter { it.size.height > 26 }
                        .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text }
                        .filter { nombre.matches(it) }
                    assertEquals(emptyList(), casses, "$langue ${tableau.cle}")
                }
            }
        }
    }

    private companion object {
        /** Serveur dont l'espace contient la base d'exemple ; des aliments, seulement ceux que citent les rations. */
        fun serveurExemple(): FauxServeur = runBlocking {
            val serveur = FauxServeur()
            val lecteur = LecteurLignesRoom(BaseDocuments.base)
            val utiles = lecteur.readRows("ALIMENTS").mapTo(HashSet()) { it["refAlimUnif"] }
            for (table in TablesSynchronisees.tables) {
                if (table.nom.startsWith("ALIMENT_BIBLIO") || table.nom.startsWith("ALIMENTS_RECETTES")) continue
                val aliment = if (table.nom == "FOOD") "uuid" else table.parent?.takeIf { it.table == "FOOD" }?.colonne
                lecteur.forEachRow(table.nom) { ligne ->
                    if (aliment == null || ligne[aliment] in utiles) {
                        val colonnes = ligne.filterKeys { it !in table.colonnesIgnorees }
                        serveur.ecrireDirectement(table.nom, JsonObject(colonnes.mapValues { (_, v) -> json(v) }))
                    }
                }
            }
            serveur
        }

        val page: ConteneurWeb by lazy {
            val serveur = serveurExemple()
            ConteneurWeb(serveur.client(), "http://serveur.test").also {
                runBlocking {
                    it.api.connecter("veto@test.invalid", "secret")
                    it.magasin.charger(serveur.espace)
                }
            }
        }

        fun json(v: Any?) = when (v) {
            null -> JsonNull
            is Number -> JsonPrimitive(v)
            else -> JsonPrimitive(v.toString())
        }
    }
}
