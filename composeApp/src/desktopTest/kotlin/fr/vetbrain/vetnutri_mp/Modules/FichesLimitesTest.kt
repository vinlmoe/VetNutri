package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Outils.ExemplePaquetR
import fr.vetbrain.vetnutri_mp.RoomRepositories
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Fiches incomplètes, absurdes ou piégées : tout ce qu'un document demande répond, ou refuse en le disant. */
class FichesLimitesTest : SocleModules("limites", filUnique) {
    private val figures = listOf(
        "poids", "poids.cone", "poids.cone,sansobjectif", "poids.cone,0-0", "poids.cone,100-250",
        "poids.cone,5-50,1kg", "poids.cone,1900-01-01,1-2,900kg", "poids.croissance", "poids.croissance+cone,3-4",
        "couverture", "ration2.couverture", "couverture.CAL+PHOS", "energie", "origine", "contributions",
        "contributions.PROTEINE+CAL", "evolution.besoin", "evolution.poids", "evolution.energie",
        "evolution.PROTEINE.1000kcal"
    )
    private val tableaux =
        NomTableau.entries.map { it.cle } + listOf("ration2.aliments", "ration2.apports", "ration3.ecarts")

    /** Pannes trouvées, toutes données à la fin plutôt que la première seule. */
    private val pannes = mutableListOf<String>()

    /** Résultat de [lire] ; null après un refus, qui doit être expliqué. Toute autre erreur est une panne. */
    private suspend fun <T : Any> demander(ou: String, lire: suspend () -> T?): T? = try {
        lire()
    } catch (e: ErreurModule) {
        if (!sain(e.message)) pannes += "$ou : ${e.message}"
        null
    } catch (e: Exception) {
        pannes += "$ou : $e ${e.stackTrace.firstOrNull { "Modules" in it.className }}"
        null
    }

    private fun verifierTextes(ou: String, textes: List<String?>) {
        textes.filterNot(::sain).take(2).forEach { pannes += "$ou : $it" }
    }

    private fun aucunePanne() =
        assertEquals(emptyList(), pannes, "${pannes.size} pannes\n" + pannes.take(60).joinToString("\n"))

    /** Ce que toutes les fiches donnent dans une langue, à compiler ou à relire. */
    private class Ecrits {
        val latex = StringBuilder()
        val r = StringBuilder()
        val office = mutableListOf<String>()

        fun ajouterLatex(code: String) {
            verifierLatex(code)
            latex.append(code).append("\n\n")
        }
    }

    @Test
    fun toutRepondSurToutesLesFiches() = runBlocking {
        for (langue in listOf("fr", "en", "zh")) {
            LocalizationManager.initialize(langue)
            val source = SourceBureau(base)
            val ecrits = Ecrits()
            for (a in source.animaux()) for (c in source.consultations(a.id)) {
                val ou = "$langue ${a.id} ${c.id}"
                val d = demander("$ou dossier") { source.dossier(a.id, c.id) } ?: continue
                for (nom in figures) demander("$ou $nom") {
                    d.figure(nom) { source.historique(d) }?.also { verifierFigure("$ou $nom", it, ecrits) }?.also { f ->
                        val pdf = File(dossier, "$langue-$nom.pdf")
                        if (garde && !pdf.exists()) f.ecrirePdf(pdf)
                    }
                }
                for (nom in tableaux) demander("$ou $nom") {
                    val t = d.tableau(nom)
                    verifierLigneOffice("$ou $nom", ProtocoleOffice.ligneTableau("aaaa", nom, ou, t), ecrits)
                    t?.also { verifierTableau("$ou $nom", it, ecrits) }
                }
                demander("$ou valeurs") { d.valeurs().also { verifierValeurs(ou, it) } }
                val poids = ReglagePoids(croissance = d.courbesPossibles.isNotEmpty(), cone = true)
                demander("$ou donnees") { d.donneesPoids(poids)?.also { ecrits.r.append(it.codeRVerifie()) } }
            }
            assertTrue(ecrits.latex.length > 50_000, langue)
            val uniteInternationale = Regex("""\bUI\b""").containsMatchIn(ecrits.latex)
            assertEquals(langue == "fr", uniteInternationale, "$langue : unité internationale")
            // La console de R coupe une ligne de plus de 4095 octets
            assertTrue(ecrits.r.lines().all { it.toByteArray().size < 4000 }, "$langue : ligne de R trop longue")
            ecrireLatex(langue, ecrits.latex)
            File(dossier, "$langue.R").writeText(ecrits.r.toString())
            File(dossier, "$langue-office.txt").writeText(ProtocoleOffice.coder(ecrits.office.joinToString("\n")))
        }
        aucunePanne()
    }

    private fun verifierFigure(ou: String, f: FigureModule, ecrits: Ecrits) {
        val code = f.tikz(14.0)
        ecrits.ajouterLatex(code)
        verifierTextes(ou, code.lines() + f.description)
        f.image(72)
    }

    /** Ce que lit la macro : autant de cellules que de colonnes, une seule dans un intertitre ou une note. */
    private fun verifierLigneOffice(ou: String, texte: String, ecrits: Ecrits) {
        ecrits.office += texte
        val ligne = texte.split('\t')
        fun cellules(rangee: String) = rangee.drop(1).split('\u001f').size
        fun attendues(rangee: String) = if (rangee.first() in "GN") 1 else ligne[4].length
        if (ligne.size != 6 || ligne[5].split('\u001e').any { cellules(it) != attendues(it) }) {
            pannes += "$ou : ligne pour Office"
        }
    }

    private fun verifierTableau(ou: String, t: TableauModule, ecrits: Ecrits) {
        if (t.lignes.any { it.cellules.size != t.colonnes.size }) pannes += "$ou : colonnes"
        val textes = listOf(t.titre) + t.notes + t.colonnes.map { it.entete } +
            t.lignes.flatMap { it.cellules + listOfNotNull(it.groupe) }
        verifierTextes(ou, textes)
        ecrits.ajouterLatex(t.latex(seul = true))
        ecrits.r.append(t.codeRVerifie())
        t.html()
        t.texte()
    }

    private fun verifierValeurs(ou: String, valeurs: List<ValeurModule>) {
        for (v in valeurs) {
            verifierTextes("$ou ${v.cle}", listOfNotNull(v.texte) + v.description)
            if (v.valeur?.isFinite() == false) pannes += "$ou ${v.cle} : ${v.valeur}"
        }
        if (valeurs.distinctBy { it.cle }.size != valeurs.size) pannes += "$ou : clés en double"
    }

    @Test
    fun lesFichesLimitesDisentCeQuElleOnt() = runBlocking {
        val source = SourceBureau(base)
        assertNull(source.dossier("vide").figure("poids") { emptyList() })
        // Une seule pesée : un point, et un cône qui en part
        assertNotNull(source.dossier("une-pesee").figure("poids.cone") { emptyList() })
        // Des pesées avant la naissance (année fausse) ne sont pas un âge
        assertTrue(source.dossier("ne-apres").courbesPossibles.isEmpty())
        // Sans aucune date, la dernière saisie ; un nouveau-né a zéro jour
        assertEquals("Sans date", source.dossier("sans-date").valeurs().nommee("objet")?.texte)
        assertEquals("0\u00a0jour", source.dossier("jour-meme").valeurs().nommee("age")?.texte)
        // Une ration sans nom garde son numéro partout
        val piege = source.dossier("piege", "piege-textes")
        assertEquals("Ration 2", piege.tableau("energie")?.lignes?.last()?.cellules?.first())
        assertTrue("Ration 2" in piege.tableau("ration2.apports")?.titre.orEmpty())
        // Sans référentiel général, rien à comparer : pas de tableau réduit à son en-tête
        val absurde = source.dossier("absurde", "absurde-r")
        listOf("comparaison", "apports", "ration2.ecarts").forEach { assertNull(absurde.tableau(it), it) }
        // Un texte piégé reste un texte
        assertEquals(PIEGE, source.dossier("piege").valeurs().nommee("animal")?.texte)
        assertEquals("piege", source.trouver(PIEGE).id)
    }

    /** Comparaisons et analyses vides, trop pleines, ou faites de rations et d'aliments absents ou sans valeur. */
    @Test
    fun lesComparaisonsEtLesAnalysesLimites() = runBlocking {
        val rations = SourceBureau(base).rations().map { it.id }
        val aliments = RoomRepositories(base).foodRepository.getAllFoodIds().sorted()
        assertTrue(rations.size > 25 && aliments.size > 60)
        fun nom(cle: String) = if (cle == "tout") PIEGE else cle
        fun comparer(cle: String, groupes: List<GroupeRations>) = Comparaison(cle, nom(cle), groupes)
        val comparaisons = listOf(
            comparer("vide", emptyList()),
            comparer("absentes", listOf(GroupeRations("A", listOf("absente")), GroupeRations("B", emptyList()))),
            comparer("une", listOf(GroupeRations("", rations.take(1)))),
            comparer("tout", List(GROUPES_MAX) { g ->
                GroupeRations(if (g % 2 == 0) PIEGE else "", rations.filterIndexed { i, _ -> i % GROUPES_MAX == g })
            }),
            comparer("trop", List(GROUPES_MAX + 5) { GroupeRations("Groupe $it", rations.drop(it)) }),
            comparer("doubles", listOf(GroupeRations("A", rations + rations), GroupeRations("A", rations)))
        )
        fun analyser(cle: String, choisis: List<String>) = AnalyseAliments(cle, nom(cle), choisis)
        val analyses = listOf(
            analyser("vide", emptyList()), analyser("absents", listOf("absent", "absent2")),
            analyser("sansvaleur", listOf("sans-valeur")), analyser("un", listOf("eau")),
            analyser("tout", aliments).copy(
                groupeB = aliments.takeLast(3), nomA = PIEGE, nomB = PIEGE,
                reference = ExemplePaquetR.REF_CHIEN_GRAND, consultation = "piege-textes"
            ),
            analyser("casse", aliments.take(5)).copy(
                groupeB = listOf("absent"), reference = "absente", consultation = "absente", coefficient = 0.0
            ),
            analyser("absurde", aliments.take(9)).copy(
                reference = ExemplePaquetR.REF_CHIEN_GRAND, consultation = "absurde-r", coefficient = 1e9,
                auMinimum = true
            )
        )
        val toutesLesValeurs = ValeurBilan.entries.joinToString("+") { it.cle } + "+PROTEINE+LIPIDE+CAL+PHOS+NA+K"
        val valeurs = listOf(
            "energie", "couverture+densite+quantite+besoin+coefficient", "PROTEINE.densite+CAL+PHOS+CAP",
            toutesLesValeurs, "rien", ""
        )
        val mesures =
            listOf("", ".ms", ".PROTEINE", ".PROTEINE+CAL.ms", ".PROTEINE+LIPIDE+ENA+CAL+PHOS+NA+K+MG", ".rien")
        fun noms(genre: Genre) = comparaisons.flatMap { c -> valeurs.map { "groupes.${c.cle}.$it" } } +
            analyses.flatMap { a ->
                ElementAliments.entries.filter { it.genre == genre }
                    .flatMap { e -> mesures.map { "analyse.${a.cle}.${e.cle}$it" } }
            }
        val enregistres = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())
        comparaisons.forEach { enregistres.comparaisons.enregistrer(it) }
        analyses.forEach { enregistres.analyses.enregistrer(it) }
        var faits = 0
        for (langue in listOf("fr", "en", "zh")) {
            LocalizationManager.initialize(langue)
            val source = SourceBureau(base)
            val ecrits = Ecrits()
            for (genre in listOf(Genre.FIGURE, Genre.TABLEAU)) for (nom in noms(genre)) demander("$langue $nom") {
                val x = source.contenuLibre(nom, genre, enregistres)
                val figure = if (genre == Genre.FIGURE) x?.figure() else null
                val tableau = if (genre == Genre.TABLEAU) x?.tableau() else null
                figure?.image(60)
                (figure?.tikz(16.0) ?: tableau?.latex(seul = true))?.also { code ->
                    faits++
                    ecrits.ajouterLatex(code)
                    val copies = tableau?.let { listOf(it.codeR(), it.texte(), it.html()) }.orEmpty()
                    verifierTextes("$langue $nom", (copies + code).flatMap { it.lines() })
                }
            }
            ecrireLatex("groupes-$langue", ecrits.latex)
        }
        aucunePanne()
        assertTrue(faits > 150, "$faits")
    }

    /** Des clics rapides, dans n'importe quel ordre : une fois arrêtés, la fenêtre montre et insère le bon contenu. */
    @Test
    fun desClicsAuHasardMontrentCeQuiEstChoisi() = runBlocking(filUnique) {
        val temoin = SourceBureau(base)
        val aliments = RoomRepositories(base).foodRepository.getAllFoodIds().sorted()
        repeat(8) { graine ->
            val hasard = Random(graine)
            val travail = CoroutineScope(coroutineContext + SupervisorJob())
            val enregistres = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())
            enregistres.analyses.enregistrer(AnalyseAliments("une", "Une", aliments.take(8)))
            enregistres.analyses.enregistrer(
                AnalyseAliments(
                    "deux", "Deux", aliments.takeLast(5), aliments.take(4),
                    reference = ExemplePaquetR.REF_CHIEN_GRAND
                )
            )
            val mode = if (graine % 2 == 0) ModeChoix.WORD else ModeChoix.POWERPOINT
            val demande = DemandeChoix(mode, null, null, emptyList())
            val f = ChoixModulesViewModel(demande, { SourceBureau(base) }, enregistres, travail)
            val gestes = StringBuilder()
            repeat(150) {
                gestes.append(gesteAuHasard(f, hasard)).append(' ')
                if (hasard.nextInt(3) == 0) delay(hasard.nextLong(40))
            }
            for (onglet in listOf(null) + OngletChoix.entries) {
                onglet?.let { f.choisirOnglet(it) }
                val arrive = withTimeoutOrNull(20_000) {
                    while (!montreCeQuiEstChoisi(f, temoin, enregistres)) delay(50)
                    true
                }
                val e = f.etat.value
                val ou = "Graine $graine, ${e.onglet}, ${e.animal}, « ${e.consultation} », ${e.nomFigure}, " +
                    e.nomTableau
                if (arrive == null) {
                    val attendu = attendu(e, temoin, enregistres)?.take(300)
                    fail("$ou : ${e.apercu}\nattendu $attendu\nmontré ${montre(e)?.take(300)}\n$gestes")
                }
                assertNull(e.erreur, "$ou : $gestes")
                assertEquals(e.apercu !is Apercu.Message, e.choix != null, "$ou : ${e.apercu}, ${e.choix}")
            }
            travail.cancel()
        }
    }

    /** Un clic ou une frappe parmi tout ce que permet la fenêtre ; rend son numéro. */
    private fun gesteAuHasard(f: ChoixModulesViewModel, hasard: Random): Int {
        fun <T> Collection<T>.une(): T? = randomOrNull(hasard)
        val e = f.etat.value
        val n = hasard.nextInt(26)
        when (n) {
            0, 1 -> e.animaux.orEmpty().une()?.let { f.choisirAnimal(it.id) }
            2 -> f.choisirConsultation(e.consultations.une()?.id.orEmpty())
            3 -> f.chercher(listOf("", "rex", "zzz", "'", "   ", PIEGE).random(hasard))
            4, 5, 6 -> f.choisirOnglet(OngletChoix.entries.random(hasard))
            7 -> e.contenu?.figures?.une()?.let { f.choisirFigure(it) }
            8 -> f.reglerPoids(
                listOf(
                    ReglagePoids(), ReglagePoids(cone = true), ReglagePoids(croissance = true),
                    ReglagePoids(cone = true, sansObjectif = true, croissance = true)
                ).random(hasard)
            )
            9 -> f.choisirRation(hasard.nextInt(maxOf(1, e.contenu?.dossier?.rations?.size ?: 0)))
            10 -> e.contenu?.suivies?.une()?.let { f.choisirSuivie(it.cle) }
            11 -> f.choisirNutriments(
                e.contenu?.nutriments.orEmpty().shuffled(hasard).take(hasard.nextInt(4)).map { it.cle }
            )
            12 -> e.contenu?.tableaux?.une()?.let { f.choisirTableau(it) }
            13 -> f.chercherValeur(listOf("", "poids", "zzz").random(hasard))
            14 -> e.valeursProposees.une()?.let { f.choisirValeur(it.cle) }
            15, 16, 17 -> (e.rationsProposees.une() ?: e.rations?.une())?.let { f.basculerRation(it.id) }
            18 -> f.choisirGroupe(hasard.nextInt(e.comparaison.groupes.size + 1))
            19 -> e.comparaison.groupes.indices.toList().une()
                ?.let { f.nommerGroupe(it, "Nom ${hasard.nextInt(3)}") }
            20 -> if (hasard.nextInt(4) == 0) f.oublierComparaison()
            else f.choisirComparaison(e.comparaisons.une()?.cle.orEmpty())
            21 -> f.choisirValeursGroupes(
                listOf("energie", "couverture", "PROTEINE", "CAL", "CAP").shuffled(hasard).take(hasard.nextInt(4))
            )
            22 -> f.montrerEnTableau(hasard.nextBoolean())
            23 -> e.analyses?.une()?.let { f.choisirAnalyse(it.cle) }
            24 -> f.choisirElement(ElementAliments.entries.random(hasard))
            else -> if (hasard.nextBoolean()) f.relire() else f.choisirBase(hasard.nextBoolean())
        }
        return n
    }

    /** Ni l'attente ni l'aperçu d'avant, même s'il dit la même chose : celui de ce qui est choisi. */
    private suspend fun montreCeQuiEstChoisi(
        f: ChoixModulesViewModel, temoin: SourceModules, enregistres: Enregistres
    ): Boolean {
        val e = f.etat.value
        val pret = e.aJour && e.apercu !is Apercu.Attente && e.animal != null &&
            (e.contenu != null || e.onglet >= OngletChoix.GROUPES)
        return pret && attendu(e, temoin, enregistres) == montre(e) && f.etat.value === e
    }

    /** Ce que la base donne pour les noms choisis, lu par le [temoin] ; null : rien à montrer. */
    private suspend fun attendu(e: EtatChoix, temoin: SourceModules, enregistres: Enregistres): String? {
        suspend fun libre(nom: String, genre: Genre): String? = temoin.contenuLibre(nom, genre, enregistres)
            ?.let { if (genre == Genre.TABLEAU) it.tableau()?.texte() else it.figure()?.tikz(16.0) }
        return when (e.onglet) {
            OngletChoix.GROUPES -> when {
                e.comparaison.groupes.isEmpty() || e.valeursGroupes.isEmpty() -> null
                e.comparaison.cle.isEmpty() -> "pas encore enregistrée"
                else -> libre(
                    "groupes.${e.comparaison.cle}.${e.valeursComparees()}",
                    if (e.groupesEnTableau) Genre.TABLEAU else Genre.FIGURE
                )
            }
            OngletChoix.ALIMENTS -> e.nomAliments?.let { libre("$it", it.element.genre) }
            else -> {
                val d = temoin.dossier(assertNotNull(e.animal), e.consultation)
                when (e.onglet) {
                    OngletChoix.FIGURE -> if (e.contenu?.figures?.contains(e.figure) != true) null
                    else d.figure(e.nomFigure) { temoin.historique(d) }?.tikz(16.0)
                    OngletChoix.TABLEAU -> d.tableau(e.nomTableau)?.texte()
                    else -> e.valeur?.let { d.valeurs().nommee(it)?.texte }
                }
            }
        }
    }

    private fun montre(e: EtatChoix): String? = when (val a = e.apercu) {
        is Apercu.Attente -> "en attente"
        is Apercu.Message -> null
        is Apercu.Image -> a.figure.tikz(16.0)
        is Apercu.Tableau -> a.tableau.texte()
        is Apercu.Texte -> a.texte
    }

    /** Un document à compiler avec LuaLaTeX, et le même pour pdfLaTeX. */
    private fun ecrireLatex(nom: String, corps: CharSequence) {
        val lua = "\\usepackage{fontspec}\n\\setmainfont{lmroman10-regular.otf}\n\\setsansfont{lmsans10-regular.otf}"
        File(dossier, "$nom.tex").writeText(documentLatex(corps, marge = "1cm", polices = lua))
        File(dossier, "$nom-pdf.tex").writeText(documentLatex(corps, marge = "1cm"))
    }

    /** Des centaines d'écritures au hasard (toujours les mêmes) : ce qui est écrit se relit. */
    @Test
    fun lesNomsSeRelisent() {
        val hasard = Random(20261226)
        val nomDeFichier = Regex("""[a-z0-9.,+-]*""")
        repeat(2000) {
            val r = reglageAuHasard(hasard)
            assertEquals(r, ReglagePoids.lire(r.nom), r.nom)
            assertTrue(nomDeFichier.matches(r.nom), "Nom de fichier : ${r.nom}")
        }
        // N'importe quel texte : un nom, rien, ou un refus expliqué, jamais une panne
        val signes = "poids.cone,croissance+ration2.CAL-0123456789kg \\{}%$#&_^~<>\"'/:;!?|éœ中😀\n\t\u0000".toList()
        repeat(5000) {
            val texte = String(CharArray(hasard.nextInt(0, 30)) { signes.random(hasard) })
            NomElement.lire(texte)
            for (demande in listOf(texte, "cone,$texte", "croissance,$texte")) try {
                ReglagePoids.lire(demande)
            } catch (e: ErreurModule) {
                // Le refus cite la demande, qui peut contenir n'importe quoi
                assertTrue(sain(e.message?.replace(demande, "")), "$demande : ${e.message}")
            }
            for (seul in listOf(true, false)) {
                val code = echapperLatex(texte, seul)
                assertTrue(code.none { it.isISOControl() }, texte)
                assertTrue(accoladesFermees(code), texte)
            }
        }
    }

    private fun reglageAuHasard(hasard: Random): ReglagePoids {
        val croissance = ReglagePoids(croissance = hasard.nextBoolean())
            .let { if (it.croissance && hasard.nextBoolean()) it.copy(courbe = "male-15-30") else it }
        if (hasard.nextBoolean()) return croissance
        val (min, max) = List(2) { hasard.nextInt(1, 50) / 10.0 }.sorted()
        val cone = croissance.copy(
            cone = true, min = min, max = max,
            depart = LocalDate(2000, 1, 1).plus(hasard.nextInt(12000), DateTimeUnit.DAY)
                .takeIf { hasard.nextBoolean() }
        )
        return if (hasard.nextBoolean()) cone.copy(sansObjectif = true)
        else cone.copy(objectif = hasard.nextInt(1, 90000) / 100.0)
    }

    private companion object {
        val INSAIN = Regex("""NaN|Infinity|∞|\bnull\b|documents\.[a-z]|graph\.[a-z]|%\d[$]s""")

        /** Ni nombre impossible, ni clé de traduction, ni texte à trous. */
        fun sain(texte: String?): Boolean = texte != null && !INSAIN.containsMatchIn(texte)

        /** Ce qui peut casser du LaTeX, du R, du HTML, un nom de fichier ou une ligne de la macro. */
        const val PIEGE = "[L'\"Ém\\ile\" & Cº_100% #1 {x} ^~ \$2 <b>é</b> \\input{/etc/passwd} 😀 中文 | ; " +
            "\u200f\u00a0«a»…]\u001e\u001f\u0007"

        val JOUR = LocalDate(2025, 1, 15)
        val LENDEMAIN = LocalDate(2025, 1, 16)
        val PLUS_TARD = LocalDate(2025, 2, 1)

        fun animal(
            id: String, nom: String, naissance: LocalDate? = null, sexe: Sex = Sex.MALE_ENTIER,
            espece: Espece = Espece.CHIEN, pesees: List<Pair<LocalDate, Double>> = emptyList()
        ) = AnimalEv(
            uuid = id, nom = nom, id = "L-$id", sexId = sexe.id, specieId = espece.label, birthdate = naissance,
            weightHistory = pesees.mapIndexedTo(mutableListOf()) { i, (date, poids) ->
                WeightDate("$id-$i", id, date, poids)
            }
        )

        fun consultation(id: String, animal: String, date: LocalDate? = JOUR) =
            ConsultationEv(uuid = id, idAnim = animal, date = date)

        fun ration(id: String, nom: String, aliments: List<Pair<String, Double>> = emptyList()) = Ration(
            uuid = id, name = nom, actual = id.endsWith("1"),
            alimentMutableList = aliments.mapIndexedTo(mutableListOf()) { i, (aliment, grammes) ->
                AlimentRation(
                    uuid = "$id-$i", uuidUnif = aliment, refAlimUnif = aliment, quantite = grammes, refRation = id
                )
            }
        )

        fun aliment(id: String, nom: String, marque: String? = null, teneurs: Map<Nutrient, Double> = emptyMap()) =
            AlimentEv(uuid = id, nom = nom, brand = marque)
                .apply { teneurs.forEach { (nutriment, valeur) -> setNutrient(nutriment, valeur) } }

        fun animaux() = listOf(
            animal("vide", ""),
            animal("une-pesee", "Une pesée", LocalDate(2024, 12, 1), pesees = listOf(JOUR to 2.0)),
            animal("jour-meme", "Pesé à la naissance", JOUR, Sex.FEMELLE_ENTIERE, pesees = listOf(JOUR to 0.35)),
            animal("piege", PIEGE, LocalDate(2020, 2, 29), pesees = listOf(JOUR to 12.0))
                .copy(race = PIEGE, ownerName = PIEGE, summary = "$PIEGE\n\t$PIEGE\r\n\n\n$PIEGE"),
            animal(
                "ne-apres", "Né après", LocalDate(2030, 1, 1),
                pesees = listOf(JOUR to 10.0, LocalDate(2025, 6, 1) to 11.0)
            ),
            animal(
                "absurde", "Absurde", LocalDate(1950, 1, 1),
                pesees = listOf(LocalDate(1950, 2, 1) to 0.001, JOUR to 1500.0, PLUS_TARD to 1500.0)
            ),
            animal(
                "constant", "Constant", LocalDate(2024, 6, 1),
                pesees = listOf(LocalDate(2024, 9, 1), LocalDate(2024, 10, 1), JOUR).map { it to 20.0 }
            ),
            animal(
                "beaucoup", "Très pesé", LocalDate(2015, 1, 1),
                pesees = List(500) { LocalDate(2015, 1, 2).plus(it * 7, DateTimeUnit.DAY) to 5.0 + it % 30 }
            ),
            animal(
                "chaton", "Chaton", LocalDate(2024, 10, 1), Sex.FEMELLE_ENTIERE, Espece.CHAT,
                listOf(LocalDate(2024, 11, 15) to 0.8, LocalDate(2024, 12, 15) to 1.4, JOUR to 1.9)
            ),
            animal(
                "cheval", "Cheval", LocalDate(2024, 5, 1), espece = Espece.CHEVAL,
                pesees = listOf(LocalDate(2024, 6, 1) to 80.0, JOUR to 250.0)
            ),
            animal("sans-date", "Sans date"),
            animal("troupeau-vide", "Troupeau vide").copy(typesTroupeau = mutableListOf()),
            animal("troupeau-nul", "Troupeau nul")
                .copy(typesTroupeau = mutableListOf(TypeAnimalTroupeau("t", "", 0, 0.0, Espece.CHIEN.name)))
        )

        fun consultations(animaux: List<AnimalEv>): List<ConsultationEv> {
            val catalogue = ExemplePaquetR.ALIMENTS_DU_CATALOGUE.toList()
            val enorme = catalogue.flatMapIndexed { i, a -> List(12) { n -> a to (i * 12 + n) * 3.7 } }
            return animaux.filter { it.uuid != "sans-date" }.map { consultation("${it.uuid}-c", it.uuid) } + listOf(
                consultation("sans-date-1", "sans-date", null).copy(objectConsult = "Sans date"),
                consultation("vide-sans-date", "vide", null),
                consultation("vide-nuls", "vide", LENDEMAIN).copy(
                    weight = 0.0, idealWeight = 0.0, BCS = 0, MCS = 0, bodyFat = 0.0, coefficientAjustement = 0.0
                ),
                consultation("piege-textes", "piege", PLUS_TARD).copy(
                    objectConsult = PIEGE, observation = "$PIEGE\n- $PIEGE\n\n1. a\tb", cRendu = PIEGE.repeat(40),
                    weight = 12.0, idealWeight = 12.0, BCS = 99,
                    referenceGeneraleId = ExemplePaquetR.REF_CHIEN_GRAND, prescriptionAdditionalText = PIEGE,
                    prescriptionAnamnese = PIEGE,
                    rations = mutableListOf(
                        ration("piege-r1", PIEGE, listOf(catalogue[0] to 100.0, catalogue[1] to 0.0)),
                        ration("piege-r2", "", listOf("sans-valeur" to 50.0))
                    )
                ),
                consultation("absurde-r", "absurde", PLUS_TARD).copy(
                    weight = 1500.0, idealWeight = 0.0001, referenceGeneraleId = "referentiel-absent",
                    referencesMaladies = mutableListOf("absent", ExemplePaquetR.REF_CKD_CHIEN),
                    keywordIds = mutableListOf("absent"), prescriptionSelectedConseilIds = mutableListOf("absent"),
                    prescriptionSelectedRationIds = mutableListOf("absente"),
                    rations = mutableListOf(
                        ration("absurde-r1", "Vide"), ration("absurde-r2", "Énorme", enorme),
                        ration("absurde-r3", "Infime", listOf(catalogue[0] to 1e-9)),
                        ration("absurde-r4", "Immense", listOf(catalogue[0] to 1e12))
                    )
                ),
                consultation("constant-r", "constant", LENDEMAIN).copy(
                    weight = 20.0, idealWeight = 20.0, referenceGeneraleId = ExemplePaquetR.REF_CHIEN_CROISSANCE,
                    pAdult = 30.0,
                    rations = MutableList(12) {
                        ration("constant-r${it + 1}", "Ration ${it + 1}", listOf(catalogue[it % 5] to 100.0 + it))
                    }
                ),
                consultation("constant-jumelle", "constant", LENDEMAIN).copy(weight = 21.0),
                consultation("chaton-r", "chaton", LENDEMAIN).copy(
                    weight = 1.9, idealWeight = 4.0, referenceGeneraleId = ExemplePaquetR.REF_CHAT,
                    rations = mutableListOf(ration("chaton-r1", "Pâtée", listOf("ex-patee-chat" to 80.0)))
                )
            )
        }

        fun aliments(): List<AlimentEv> {
            val valeurs = listOf(0.0, 1e-9, 0.5, 12.0, 45.0, 99.9, 1e6)
            // Ni nutriment ni énergie, et un nom piégé
            return listOf(
                aliment("sans-valeur", PIEGE, PIEGE),
                aliment("eau", "Eau pure", teneurs = mapOf(NutrientMain.HUMIDITE to 100.0))
            ) + List(60) { n ->
                val teneurs = mapOf<Nutrient, Double>(
                    NutrientMain.HUMIDITE to valeurs[n % 7], NutrientMain.PROTEINE to valeurs[(n + 1) % 7],
                    NutrientMain.LIPIDE to valeurs[n * 3 % 7], NutrientMain.ENERGIE to valeurs[n * 5 % 7]
                )
                aliment("limite-$n", "Aliment $n", "Marque ${n % 4}", teneurs)
            }
        }

        /** La base d'exemple, à laquelle s'ajoutent les fiches limites. */
        val base: AppDatabase by lazy {
            runBlocking {
                BaseDocuments.nouvelle().also {
                    val depots = RoomRepositories(it)
                    val animaux = animaux()
                    aliments().forEach { a -> depots.foodRepository.insertFood(a) }
                    animaux.forEach { a -> depots.animalRepository.saveAnimal(a) }
                    consultations(animaux).forEach { c -> depots.consultationRepository.saveConsultation(c) }
                }
            }
        }
    }
}
