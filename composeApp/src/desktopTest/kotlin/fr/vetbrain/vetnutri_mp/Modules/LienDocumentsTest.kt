package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Outils.ExemplePaquetR
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Échange par fichiers entre le logiciel et un document : une macro de Word ou PowerPoint, une compilation LaTeX. */
class LienDocumentsTest : SocleModules("echange") {
    private val echange = File(dossier, "modules")
    private val lien = LienDocuments(echange) { BaseDocuments.base }
    private val macro = Macro(echange)

    private fun logicielOuvert(faire: suspend CoroutineScope.() -> Unit) = macro.logicielOuvert(lien, faire = faire)

    private suspend fun fenetreOuverte(): DemandeChoix = assertNotNull(lien.fenetre.first { it != null })

    private suspend fun fenetreFermee() = assertNull(lien.fenetre.first { it == null })

    /** Analyse des aliments d'exemple, comme l'écran l'enregistre. */
    private suspend fun enregistrerAnalyse() {
        val c = lien.nouvelleSource().dossier("ex-rex", "ex-rex-c2").consultation
        lien.enregistres.analyses.enregistrer(
            AnalyseAliments(
                "menagere", "Ménagère", ExemplePaquetR.aliments().map { it.uuid },
                reference = c.referenceGeneraleId.orEmpty(), consultation = c.uuid
            )
        )
    }

    /** Comparaison d'un seul groupe, avec toutes les rations de la base. */
    private suspend fun enregistrerComparaison(cle: String, nom: String) {
        val groupe = GroupeRations("Toutes", lien.nouvelleSource().rations().map { it.id })
        lien.enregistres.comparaisons.enregistrer(Comparaison(cle, nom, listOf(groupe)))
    }

    @Test
    fun leTexteCodeRevientIntact() {
        val texte = "Énergie « 2 » \\u0041 \\ 𝄞\t≥ 3\r\nfin\u000b"
        assertEquals(texte, ProtocoleOffice.decoder(ProtocoleOffice.coder(texte)))
    }

    @Test
    fun insererUneValeurPuisUneFigure() = logicielOuvert {
        macro.deposer("1", "module=word", "action=choisir")
        val fenetre = fenetreOuverte()
        assertEquals(ModeChoix.WORD, fenetre.mode)
        assertTrue(File(echange, "1${ProtocoleOffice.RECU}").exists())
        fenetre.reponse.complete(Choix.Element("ex-rex", "", genre = Genre.VALEUR, nom = "poids"))
        val reponse = macro.reponse("1")
        assertEquals(listOf("OK"), reponse[0])
        val code = reponse[1][1]
        assertEquals(4, code.length)
        assertEquals(listOf("dossier", code, "ex-rex", ""), reponse[2].take(4))
        assertTrue(reponse[2][4].startsWith("Rex, dernière consultation, "))
        assertEquals(listOf("valeur", code, "poids", "Poids"), reponse[3].take(4))
        assertTrue(reponse[3][4].endsWith("kg"))
        assertEquals(4, reponse.size)
        fenetreFermee()

        // Le même animal garde son code ; la fenêtre s'ouvre sur lui
        macro.deposer(
            "2", "module=powerpoint", "action=choisir", "courant=$code",
            "dossier=" + reponse[2].drop(1).joinToString("\t")
        )
        val seconde = fenetreOuverte()
        assertEquals("ex-rex" to "", seconde.animal to seconde.consultation)
        assertEquals(ModeChoix.POWERPOINT, seconde.mode)
        seconde.reponse.complete(Choix.Element("ex-rex", "", Genre.FIGURE, "couverture", largeur = 12.5))
        val figure = macro.reponse("2").last()
        assertEquals(listOf("figure", code, "couverture"), figure.take(3))
        assertEquals("12.5", figure[5])
        assertNotNull(ImageIO.read(File(echange, figure[4])))
    }

    @Test
    fun actualiserDitCeQuiManque() = logicielOuvert {
        val r = macro.actualiser(
            "3", "dossier=aaaa\tex-rex\t\tRex", "dossier=bbbb\tdisparu\t\tMédor, 01/02/2024",
            "element=aaaa\tvaleur\tENERGIE.absente", "element=aaaa\tvaleur\tbesoin", "element=aaaa\tfigure\tpoids",
            "element=aaaa\tfigure\tration9.couverture", "element=bbbb\tvaleur\tpoids", "element=cccc\tvaleur\tpoids",
            "element=groupes\tfigure\tgroupes.inconnue.energie"
        )
        val sortes = "OK dossier valeur absent valeur figure figure absent perdu inconnu perdu"
        assertEquals(sortes.split(" "), r.map { it[0] })
        assertEquals(ABSENT, r[2][4])
        assertTrue(r[4][4].endsWith("kcal"))
        assertEquals("", r[5][5], "Largeur vide : celle du document est gardée")
        assertEquals(listOf("perdu", "bbbb", "Médor, 01/02/2024"), r[8])
        assertEquals(listOf("inconnu", "cccc", "poids"), r[9])
        assertEquals("comparaison « inconnue »", r[10][2])
    }

    @Test
    fun unTableauVoyageEnUneLigne() = logicielOuvert {
        enregistrerAnalyse()
        enregistrerComparaison("tous", "Tous")
        val r = macro.actualiser(
            "10", "dossier=aaaa\tex-mina\tex-mina-c2\tMina", "element=aaaa\ttableau\tordonnance",
            "element=aaaa\ttableau\taliments", "element=aaaa\ttableau\tplan",
            "element=groupes\ttableau\tgroupes.tous.energie", "element=aaaa\timage\tpoids",
            "element=analyse\ttableau\tanalyse.menagere.composition",
            "element=analyse\tfigure\tanalyse.menagere.barres"
        ).drop(2)
        assertEquals(listOf("tableau", "tableau", "tableau", "absent", "tableau", "tableau", "figure"), r.map { it[0] })
        assertTrue(r.filter { it[0] == "tableau" }.all { it.size == 6 })
        // Sorte de chaque rangée (en-tête, groupe, ligne, note, total) et ses cellules
        fun rangees(tableau: List<String>) =
            tableau[5].split('\u001e').map { it.first() to it.drop(1).split('\u001f') }
        fun sortes(tableau: List<String>) = rangees(tableau).map { it.first }.joinToString("")
        assertEquals("gdg", r[0][4])
        assertEquals("EGLL", sortes(r[0]))
        assertEquals("2,5 sachet(s) de 60 g", rangees(r[0])[2].second[2])
        assertEquals("ELLT", sortes(r[1]))
        rangees(r[1]).forEach { (sorte, cellules) -> assertEquals(r[1][4].length, cellules.size, "$sorte") }
        assertEquals("g" to "L", r[2][4] to sortes(r[2]), "Rien à montrer : une rangée qui le dit")
        assertEquals("Tous", r[4][3])
        assertEquals("Ménagère", r[5][3])

        // Chaque tableau du logiciel : autant de cellules que de colonnes, une seule dans un intertitre ou une note
        val tous = macro.actualiser(
            "11", "dossier=aaaa\tex-rex\tex-rex-c2\tRex",
            *NomTableau.entries.map { "element=aaaa\ttableau\t${it.cle}" }.toTypedArray()
        ).filter { it[0] == "tableau" }
        assertEquals(NomTableau.entries.map { it.cle }, tous.map { it[2] })
        for (l in tous) for ((sorte, cellules) in rangees(l)) {
            assertEquals(if (sorte in "GN") 1 else l[4].length, cellules.size, "${l[2]} : $sorte $cellules")
        }
    }

    @Test
    fun changerDAnimalActualiseSesValeurs() = logicielOuvert {
        assertEquals(ProtocoleOffice.ERREUR, macro.demander("4", "module=word", "action=animal").first()[0])
        macro.deposer(
            "5", "module=word", "action=animal", "courant=bbbb", "dossier=aaaa\tex-rex\t\tRex",
            "dossier=bbbb\tex-rex\tex-rex-c1\tRex, 03/03/2025", "element=bbbb\tvaleur\tanimal"
        )
        val fenetre = fenetreOuverte()
        assertEquals(listOf("bbbb", "aaaa"), fenetre.documents.map { it.code })
        fenetre.reponse.complete(Choix.Animal("ex-mina", "ex-mina-c2", "bbbb"))
        val r = macro.reponse("5")
        assertEquals(listOf("courant", "bbbb"), r[1])
        assertEquals(listOf("dossier", "bbbb", "ex-mina", "ex-mina-c2"), r[2].take(4))
        assertEquals("Mina", r[3][4])
    }

    @Test
    fun renoncerEtAbandonnerFermentLaFenetre() = logicielOuvert {
        macro.deposer("6", "module=word", "action=choisir")
        fenetreOuverte().reponse.complete(null)
        assertEquals(listOf(listOf(ProtocoleOffice.ANNULE)), macro.reponse("6"))
        fenetreFermee()
        macro.deposer("7", "module=word", "action=choisir")
        fenetreOuverte()
        File(echange, "7${ProtocoleOffice.ABANDON}").writeText("oui")
        assertEquals(ProtocoleOffice.ANNULE, macro.reponse("7")[0][0])
        fenetreFermee()
        assertEquals(ProtocoleOffice.ERREUR, macro.demander("8", "action=effacer")[0][0])
    }

    @Test
    fun leLogicielFermeNeLaissePasAttendre() {
        runBlocking(Dispatchers.Default) {
            val surveillance = launch { lien.surveiller() }
            macro.attendreOuvert()
            macro.deposer("9", "module=word", "action=choisir")
            fenetreOuverte()
            surveillance.cancelAndJoin()
            assertEquals(ProtocoleOffice.ANNULE, withTimeout(5_000) { macro.reponse("9") }[0][0])
            assertFalse(File(echange, ProtocoleOffice.OUVERT).exists())
            assertNull(lien.fenetre.value)
        }
    }

    @Test
    fun lesDemandesDUnDocumentLatexSontLues() {
        val texte = """
            % \vnanimal{Commentaire}
            \vnanimal{Rex} \vnfigure[width=5cm]{poids} 15 \% de \vnfigure{evolution.besoin}
            \newcommand{\essai}[1]{\vnfigure{#1}}
            \vnanimal[2025-06-16]{Rex}\vntableau{energie}\vntableau{groupes.a.energie}\vnfigure{groupes.a.energie}
            \vndossier{export}\vnfigure{couverture}
        """.trimIndent()
        assertEquals(
            listOf(
                DemandeLatex("Rex"), DemandeLatex("Rex", figure = "poids"),
                DemandeLatex("Rex", figure = "evolution.besoin"), DemandeLatex("Rex", "2025-06-16"),
                DemandeLatex(tableau = "groupes.a.energie"), DemandeLatex(figure = "groupes.a.energie")
            ),
            EcritureLatex.demandes(texte)
        )
    }

    @Test
    fun leTexteEstEchappePourLatex() {
        assertEquals(
            "15~\\% \\& C18\\string:2 $\\geq$ 3 \\vncaractere{1F600}\\newline é",
            echapperLatex("15\u00a0% & C18:2 ≥ 3 😀\né")
        )
        assertEquals("Total : 3", echapperLatex("Total : 3"))
        // Collé dans un document sans vetnutri.sty : une seule alternative pour plusieurs caractères de suite
        assertEquals(
            "Rex \\ifdefined\\Umathchar 😀中文\\else ???\\fi{} \\ifdefined\\Umathchar ŧ\\else ?\\fi{}o",
            echapperLatex("Rex 😀\uFE0F中文 ŧo", seul = true)
        )
        // Signes invisibles et commandes, retour à la ligne de Word, tirets qui se souderaient
        assertEquals("ab\\newline c1-{}-2", echapperLatex("a\u200F\u0007\u200Bb\u000Bc1--2\uD83D"))
        assertEquals("Ca\\textsuperscript{2}\\textsuperscript{+} $\\delta$", echapperLatex("Ca²⁺ δ"))
        // Un crochet ou une étoile en début de ligne serait une option de « \\ »
        val tableau = TableauModule(
            "", listOf(Colonne("A"), Colonne("B")), listOf("[a]", "*b", "c").map { LigneTableau(listOf(it, "")) }
        )
        val lignes = tableau.latex().lines()
        assertTrue(lignes.containsAll(listOf("{}[a] &  \\\\", "{}*b &  \\\\", "c &  \\\\")), lignes.joinToString("\n"))
    }

    private val document = """
        \documentclass{article}
        \usepackage[T1]{fontenc}
        \usepackage[french]{babel}
        \usepackage{vetnutri}
        \begin{document}
        \vnanimal{Rex}
        Rex pèse \vnvaleur{poids}, besoin \vnvaleur{besoin}. \vnfigure[width=8cm]{poids}
        \vntableau{energie} \vntableau{ration1.apports} \vntableau{aliments} \vntableau{comparaison} \vntableau{animal}
        \vnanimal[2025-06-16]{Rex}
        \vntableau{ordonnance} \vntableau{plan}

        \vnvaleur{ordonnance}

        \vnanimal[2025-05-06]{Mina}
        \vnvaleur{animal} : \vnvaleur{referentiels_maladie} \vntableau{ecarts} \vntableau{ordonnance}
        \vnfigure{couverture.CAL+PHOS} \vnfigure[width=9cm]{poids.cone,2024-11-20,0.5-1,4.1kg}
        \vntableau{groupes.essai.energie+PROTEINE.densite} \vnfigure{groupes.essai.energie+PROTEINE.densite}
        \vntableau{analyse.menagere.composition.ms} \vnfigure{analyse.menagere.nuage.LIPIDE+PROTEINE}
        \vntableau{analyse.menagere.besoins}
        \end{document}
    """.trimIndent()

    @Test
    fun relierUnDocumentLatexPrepareSonDossier() = logicielOuvert {
        val tex = documentTex("rapport", document)
        val sty = ressourceModule("vetnutri.sty")
        assertFalse("{{" in sty.replace("{{\\", ""), "Tous les textes sont traduits")
        val erreurs = lien.latex.relier(tex, sty)
        assertEquals(2, erreurs.size, "Ni la comparaison « essai » ni l'analyse « menagere » n'existent : $erreurs")
        enregistrerAnalyse()
        enregistrerComparaison("essai", "Essai")
        assertEquals(emptyList(), lien.latex.relier(tex, sty))
        val vetnutri = File(tex.parentFile, "vetnutri")
        assertFalse(File(vetnutri, "erreur.tex").exists())
        assertTrue("\\vnassocier{Mina}{2025-05-06}{mina-2025-05-06}" in File(vetnutri, "index.tex").readText())
        for (fichier in listOf(
            "mina-2025-05-06/figures/couverture.CAL+PHOS.pdf",
            "mina-2025-05-06/figures/poids.cone,2024-11-20,0.5-1,4.1kg.pdf",
            "tableaux/groupes.essai.energie+PROTEINE.densite.tex", "tableaux/analyse.menagere.composition.ms.tex",
            "figures/analyse.menagere.nuage.LIPIDE+PROTEINE.pdf"
        )) assertTrue(File(vetnutri, fichier).isFile, fichier)
        assertEquals(listOf(tex.absolutePath), lien.latex.documents.liste.value)
        assertEquals(
            lien.latex.documents.liste.value, DocumentsLatex(File(echange, "documents-latex.json")).liste.value
        )

        // Ce que fait vetnutri.sty pendant une compilation
        assertEquals("0", File(vetnutri, "reponse.txt").readText().trim())
        demanderLatex(tex, 1, "Personne")
        assertTrue("Personne" in File(vetnutri, "erreur.tex").readText())
        demanderLatex(tex, 0, "", sortie = File(tex.parentFile, "build").apply { mkdirs() })
    }

    private fun documentTex(sousDossier: String, texte: String) =
        File(dossier, "$sousDossier/rapport.tex").apply { parentFile.mkdirs(); writeText(texte) }

    /** Une nouvelle version du logiciel remplace le vetnutri.sty des documents reliés, et de ceux-là seulement. */
    @Test
    fun leStyleDesDocumentsReliesSuitLaVersion() = runBlocking {
        val (relie, disparu, etranger) =
            listOf("relie", "disparu", "etranger").map { documentTex(it, "\\usepackage{vetnutri}") }
        lien.latex.relier(relie, "ancien")
        lien.latex.relier(disparu, "ancien")
        disparu.parentFile.deleteRecursively()
        fun style(tex: File) = File(tex.parentFile, "vetnutri.sty")
        style(etranger).writeText("ancien")
        lien.latex.mettreAJourStyles("nouveau")
        assertEquals("nouveau", style(relie).readText())
        assertEquals("ancien", style(etranger).readText())
        assertFalse(disparu.parentFile.exists())
        // Rien à changer : le fichier garde sa date, latexmk ne recompile pas
        style(relie).setLastModified(1_000_000_000_000)
        lien.latex.mettreAJourStyles("nouveau")
        assertEquals(1_000_000_000_000, style(relie).lastModified())
    }

    /** Vraie compilation, là où LaTeX est installé ; ailleurs, rien n'est vérifié. */
    @Test
    fun unDocumentLatexSeCompileLogicielOuvertPuisFerme() {
        val chemins = System.getenv("PATH").split(File.pathSeparator)
        val programmes = listOf("pdflatex", "lualatex").filter { nom -> chemins.any { File(it, nom).canExecute() } }
        if (programmes.isEmpty()) return
        runBlocking {
            enregistrerAnalyse()
            enregistrerComparaison("essai", "Essai")
        }
        programmes.forEach { programme ->
            // Un commentaire sur la ligne d'avant ne cache pas l'appel
            val tex = documentTex(programme, document.replace("\\vnfigure{couverture", "% \n\\vnfigure{couverture"))
            logicielOuvert {
                lien.latex.relier(tex, ressourceModule("vetnutri.sty"))
                // Ajouté après coup : préparé pendant la compilation
                val fin = "\\end{document}"
                tex.writeText(tex.readText().replace(fin, "\\vnfigure{contributions.PROTEINE}\n$fin"))
                val avis = compiler(programme, tex).lines().filter { "vetnutri Warning" in it }
                assertEquals(emptyList(), avis)
                val vetnutri = File(tex.parentFile, "vetnutri")
                assertTrue(File(vetnutri, "mina-2025-05-06/figures/contributions.PROTEINE.pdf").isFile)
                assertEquals("0", File(vetnutri, "reponse.txt").readText().trim())
            }
            val journal = runBlocking { compiler(programme, tex) }.replace("\n", "")
            assertTrue("ne répond pas" in journal, "Logiciel fermé : le document se compile quand même")
        }
    }

    /** Compile [tex], qui doit réussir, et rend le journal. */
    private suspend fun compiler(programme: String, tex: File): String = withContext(Dispatchers.IO) {
        val p = ProcessBuilder(programme, "-interaction=nonstopmode", "-halt-on-error", tex.name)
            .directory(tex.parentFile).redirectErrorStream(true)
            .redirectOutput(File(tex.parentFile, "sortie.txt")).start()
        assertTrue(p.waitFor(50, TimeUnit.SECONDS), programme)
        val journal = File(tex.parentFile, "rapport.log").readText()
        assertEquals(0, p.exitValue(), journal.takeLast(3000))
        journal
    }
}
