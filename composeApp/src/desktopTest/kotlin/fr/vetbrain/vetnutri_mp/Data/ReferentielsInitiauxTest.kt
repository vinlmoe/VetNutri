package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Équations et références bibliographiques des référentiels livrés
 * (`docs/VERIFICATION_REFERENCES_BESOINS_2026-12-28.tex`). Les valeurs du NRC 2006 viennent des sources ouvertes
 * citées par ce document, pas du livre.
 */
class ReferentielsInitiauxTest {

    private companion object {
        const val NRC_2006 = "1"

        val donnees get() = DonneesInitiales.donnees

        /**
         * « stade|niveau|nutriment valeur … », pour 1000 kcal d'énergie métabolisable ; NaN : le NRC ne fixe pas de
         * valeur. Minimum de protéines de la chatte gestante : faute de mieux, l'apport conseillé, que le minimum ne
         * peut pas dépasser.
         */
        val VALEURS_NRC_2006: Map<Triple<String, String, String>, Double> = """
            chien adulte|MIN|PROTEINE 20 ARGININE 0.7 HISTIDINE 0.375 ISOLEUCINE 0.75 LEUCINE 1.35 LYSINE 0.7
                METHIONINE 0.65 PHENYLALANINE 0.9 THREONINE 0.85 TRYPTOPHANE 0.275 VALINE 0.975 CAL 0.5 MG 0.045
                NA 0.075 I 175 VITB2 1.05
            chien adulte|OPTIMIN|PROTEINE 25 ARGININE 0.875 HISTIDINE 0.475 ISOLEUCINE 0.95 LEUCINE 1.7 LYSINE 0.875
                METHIONINE 0.825 PHENYLALANINE 1.125 THREONINE 1.075 TRYPTOPHANE 0.35 VALINE 1.225 LIPIDE 13.75
                AG182 2.77 EPADHA 0.11 CAL 1 PHOS 0.75 MG 0.15 NA 0.2 K 1 CHL 0.3 FE 7.5 CU 1.5 ZN 15 MN 1.2 SE 87.5
                I 220 VITB1 0.56 VITA 1262.5 VITD 136 VITE 7.5 VITK 0.41 VITB2 1.31 VITB3 4.25 VITB5 3.75 VITB6 0.375
                VITB9 67.5 VITB12 8.75 CHOLINE 425
            chien adulte|MAX|LIPIDE 82.5 EPADHA 2.8 VITD 800 VITA 53333
            chien croissance|MIN|PROTEINE 35 ARGININE 1.325 HISTIDINE 0.5 ISOLEUCINE 1 LEUCINE 1.625 LYSINE 1.4
                METHIONINE 0.525 PHENYLALANINE 1 THREONINE 1.25 TRYPTOPHANE 0.35 VALINE 1.125 CAL 2 FE 18 ZN 10 SE 52.5
                MG 0.0455
            chien croissance|OPTIMIN|PROTEINE 43.75 ARGININE 1.65 HISTIDINE 0.625 ISOLEUCINE 1.25 LEUCINE 2.05
                LYSINE 1.75 METHIONINE 0.65 PHENYLALANINE 1.25 THREONINE 1.575 TRYPTOPHANE 0.45 VALINE 1.4 LIPIDE 21.3
                AG182 3.3 AG183 0.2 AG204 0.08 EPADHA 0.13 CAL 3 PHOS 2.5 MG 0.1 K 1.1 NA 0.55 FE 22 ZN 25 SE 87.5
                MN 1.4 VITB1 0.345 CU 2.75 VITA 1262.5 VITD 136 VITE 7.5 VITK 0.41 VITB2 1.31 VITB3 4.25 VITB5 3.75
                VITB6 0.375 VITB9 67.5 VITB12 8.75 CHOLINE 425
            chien croissance|MAX|CAL 4.5 LIPIDE 82.5 EPADHA 2.8 VITD 800 VITA 12500
            chien avant sevrage|MIN|PROTEINE 45 ARGININE 1.58 HISTIDINE 0.78 ISOLEUCINE 1.3 LEUCINE 2.58 LYSINE 1.75
                METHIONINE 0.7 PHENYLALANINE 1.3 THREONINE 1.63 TRYPTOPHANE 0.45 VALINE 1.35 CAL 2
            chien avant sevrage|OPTIMIN|PROTEINE 56.3 ARGININE 1.98 HISTIDINE 0.98 ISOLEUCINE 1.63 LEUCINE 3.22
                LYSINE 2.2 METHIONINE 0.88 PHENYLALANINE 1.63 THREONINE 2.03 TRYPTOPHANE 0.58 VALINE 1.7 LIPIDE 21.3
                AG182 3.3 AG183 0.2 AG204 0.08 EPADHA 0.13 CAL 3 PHOS 2.5 MG 0.1 K 1.1 NA 0.55 FE 22 ZN 25 SE 87.5
                VITB1 0.345 CU 2.75 VITA 1262.5 VITD 136 VITE 7.5 VITK 0.41 VITB2 1.31 VITB3 4.25 VITB5 3.75 VITB6 0.375
                VITB9 67.5 VITB12 8.75 CHOLINE 425
            chien avant sevrage|MAX|CAL 4.5 LIPIDE 82.5 EPADHA 2.8 VITD 800 VITA 12500
            chien gestation et lactation|OPTIMIN|PROTEINE 50 ARGININE 2.5 HISTIDINE 1.1 ISOLEUCINE 1.775 LEUCINE 5
                LYSINE 2.25 METHIONINE 0.775 PHENYLALANINE 2.075 THREONINE 2.6 TRYPTOPHANE 0.3 VALINE 3.25 LIPIDE 21.25
                EPADHA 0.125 CAL 2 FE 17.5 CU 3.1 ZN 24 VITB1 0.56 VITA 1262.5 VITD 136 VITE 7.5 VITK 0.41 VITB2 1.31
                VITB3 4.25 VITB5 3.75 VITB6 0.375 VITB9 67.5 VITB12 8.75 CHOLINE 425
            chien gestation et lactation|MAX|LIPIDE 82.5 EPADHA 2.8 VITD 800 VITA 12500
            chat adulte|MIN|PROTEINE 40 LYSINE 0.675 METHIONINE 0.3375 CAL 0.4 PHOS 0.35 MG 0.05 NA 0.16 I 325
                VITB5 1.15 VITB6 0.5 VITB9 150 CHOLINE 510 VITB3 8 VITB1 1.1
            chat adulte|OPTIMIN|PROTEINE 50 ARGININE 1.925 HISTIDINE 0.65 ISOLEUCINE 1.075 LEUCINE 2.55 LYSINE 0.85
                METHIONINE 0.425 PHENYLALANINE 1 THREONINE 1.3 TRYPTOPHANE 0.325 VALINE 1.275 LIPIDE 22.5 AG182 1.38
                AG204 0.015 EPADHA 0.025 CAL 0.72 PHOS 0.64 MG 0.1 NA 0.17 K 1.3 CHL 0.24 FE 20 CU 1.2 ZN 18.5 MN 1.2
                SE 75 I 350 VITA 833 VITD 70 VITE 9.5 VITB1 1.4 VITK 0.25 VITB2 1 VITB3 10 VITB5 1.43 VITB6 0.625
                VITB8 18.75 VITB9 187.5 VITB12 5.6 CHOLINE 637
            chat adulte|MAX|LIPIDE 82.5 VITD 7500 VITA 83333
            chat croissance|MIN|PROTEINE 45 ARGININE 1.925 HISTIDINE 0.65 ISOLEUCINE 1.075 LEUCINE 2.55 LYSINE 1.7
                METHIONINE 0.875 PHENYLALANINE 1 THREONINE 1.3 TRYPTOPHANE 0.325 VALINE 1.275 VITB5 1.15 VITB6 0.5
                VITB9 150 CHOLINE 510 VITB3 8 VITB1 1.1
            chat croissance|OPTIMIN|PROTEINE 56.25 ARGININE 2.4 HISTIDINE 0.825 ISOLEUCINE 1.35 LEUCINE 3.2 LYSINE 2.125
                METHIONINE 1.1 PHENYLALANINE 1.25 THREONINE 1.625 TRYPTOPHANE 0.4 VALINE 1.6 LIPIDE 22.5 AG182 1.38
                AG183 0.05 AG204 0.05 EPADHA 0.025 CAL 2 PHOS 1.8 NA 0.35 K 1 FE 20 ZN 18.75 SE 75 VITA 833 VITD 56
                VITE 9.5 VITB1 1.375 VITK 0.25 VITB2 1 VITB3 10 VITB5 1.43 VITB6 0.625 VITB8 18.75 VITB9 187.5
                VITB12 5.6 CHOLINE 637
            chat croissance|MAX|LIPIDE 82.5 EPADHA NaN VITD 7500 VITA 66667
            chat gestation|MIN|PROTEINE 53.25 VITB5 1.15 VITB6 0.5 VITB9 150 CHOLINE 510 VITB3 8 VITB1 1.1
            chat gestation|OPTIMIN|ARGININE 3.75 HISTIDINE 1.075 ISOLEUCINE 1.925 LEUCINE 4.5 LYSINE 2.75
                METHIONINE 1.25 THREONINE 2.225 TRYPTOPHANE 0.475 VALINE 2.5 PROTEINE 53.25 LIPIDE 22.5 EPADHA 0.025
                CAL 2.7 PHOS 1.9 NA 0.67 MG 0.125 CU 2.2 VITA 1667 VITD 70 VITE 7.75 VITB1 1.575 VITK 0.25 VITB2 1
                VITB3 10 VITB5 1.43 VITB6 0.625 VITB8 18.75 VITB9 187.5 VITB12 5.6 CHOLINE 637
            chat gestation|MAX|LIPIDE 82.5 VITD 7500 VITA 83333
            chat lactation|MIN|VITB5 1.15 VITB6 0.5 VITB9 150 CHOLINE 510 VITB3 8 VITB1 1.1
            chat lactation|OPTIMIN|PROTEINE 75 LIPIDE 22.5 EPADHA 0.025 CAL 2.7 PHOS 1.9 NA 0.67 MG 0.125 CU 2.2
                VITA 1667 VITD 70 VITE 7.75 VITB1 1.575 VITK 0.25 VITB2 1 VITB3 10 VITB5 1.43 VITB6 0.625 VITB8 18.75
                VITB9 187.5 VITB12 5.6 CHOLINE 637
            chat lactation|MAX|LIPIDE 82.5 VITD 7500 VITA 83333
        """.replace(Regex("\\n\\s{16,}"), " ").lines().filter { it.isNotBlank() }.flatMap { ligne ->
            val (stade, niveau, valeurs) = ligne.trim().split("|")
            valeurs.split(" ").chunked(2)
                .map { (nutriment, valeur) -> Triple(stade, niveau, nutriment) to valeur.toDouble() }
        }.toMap()

        /** Valeurs livrées qui citent le NRC 2006 sans en être : à décider, pas à étendre. */
        val ECARTS_CONNUS = setOf(
            "chien adulte OPTIMIN NA", "chien avant sevrage OPTIMIN PHOS", "chien avant sevrage OPTIMIN THREONINE",
            "chat adulte MAX VITA", "chat croissance OPTIMIN VITD", "chat croissance MAX EPADHA",
            "chat gestation MIN PROTEINE", "chat gestation OPTIMIN HISTIDINE", "chat gestation OPTIMIN ISOLEUCINE",
            "chat gestation OPTIMIN LEUCINE", "chat gestation OPTIMIN LYSINE", "chat gestation OPTIMIN METHIONINE",
            "chat gestation OPTIMIN THREONINE", "chat gestation OPTIMIN VALINE"
        )

        fun stade(r: ReferenceEvApi): String = when (Espece.valueOf(r.espece)) {
            Espece.CHIEN -> when (r.nom.trim()) {
                "Croissance", "Croissance grandes races <7 mois" -> "chien croissance"
                "Avant sevrage" -> "chien avant sevrage"
                "Gestation", "Lactation" -> "chien gestation et lactation"
                else -> "chien adulte"
            }
            else -> when (r.nom.trim()) {
                "Croissance" -> "chat croissance"
                "Gestation" -> "chat gestation"
                "Lactation" -> "chat lactation"
                else -> "chat adulte"
            }
        }
    }

    private fun evaluer(script: String, variables: Map<String, Double>) =
        assertNotNull(ExpressionEvaluator.evaluer(script, variables))

    @Test
    fun besoinsPour1000Kcal_quiCitentLeNrc2006_enOntLaValeur() {
        assertEquals("NRC", donnees.biblioRefs.single { it.uuid == NRC_2006 }.firstAuthor)
        var compares = 0
        val ecarts = mutableSetOf<String>()
        val oublis = mutableListOf<String>()
        donnees.references.filter { !it.maladie && it.espece in listOf("CHIEN", "CHAT") }.forEach { r ->
            r.nutrients.filter { it.uniteReqId == 1 }.forEach { n ->
                val nrc = VALEURS_NRC_2006[Triple(stade(r), n.reflevel, n.nutrientLabel)] ?: return@forEach
                val egale = abs(n.quantity - nrc) <= 0.06 * nrc // faux si le NRC ne fixe rien (NaN)
                val cle = "${stade(r)} ${n.reflevel} ${n.nutrientLabel}"
                if (n.biblioRefId == NRC_2006) {
                    compares++
                    if (!egale) ecarts += cle
                } else if (egale) oublis += "${r.nom} $cle"
            }
        }
        assertTrue(compares > 730, "$compares besoins comparés")
        assertEquals(ECARTS_CONNUS.sorted(), ecarts.sorted())
        assertEquals(emptyList(), oublis, "valeur du NRC citée d'une autre source")
    }

    @Test
    fun chaqueReferenceCitee_existeEtDitOuLaTrouver() {
        val fiches = donnees.biblioRefs.associateBy { it.uuid }
        val citees = donnees.references.flatMap { r -> r.nutrients.map { it.biblioRefId } } +
            donnees.equations.mapNotNull { it.biblioRefId }
        citees.distinct().forEach { id ->
            assertTrue(fiches[id]?.completeRef.orEmpty().length > 20, "référence $id : ${fiches[id]?.completeRef}")
        }
        // Une équation sans publication se tait : la fiche « sans source » n'en est pas une
        assertTrue(donnees.equations.none { it.biblioRefId == BIBLIO_PAR_DEFAUT })
        // Aucun besoin du cheval ne cite deux fiches pour le même livre
        val cheval = donnees.references.filter { it.espece == "CHEVAL" }
        assertEquals(5, cheval.size)
        assertEquals(
            setOf<String?>("f8e6a7ae-490b-4b62-b8e3-abc32aa933aa"),
            cheval.flatMap { r -> r.nutrients.map { it.biblioRefId } }.toSet()
        )
    }

    @Test
    fun energieDesAlimentsDuCheval_neDependPasDeLEau() {
        val script = DonneesInitiales.equation("c6763edf").script
        // Composition en % de la matière sèche ; Zeyner et Kienzle 2002, en MJ/kg de matière sèche
        for ((mat, mg, cb, ena) in listOf(
            listOf(9.0, 2.0, 32.0, 49.0), listOf(12.0, 5.5, 11.5, 68.0), listOf(20.0, 4.0, 20.0, 46.0)
        )) {
            val publiee = -3.60 + 0.211 * mat + 0.421 * mg + 0.015 * cb + 0.189 * ena
            for (eau in listOf(0.0, 12.0, 80.0)) {
                val ms = (100 - eau) / 100
                val v = mapOf("PROTEINE" to mat, "LIPIDE" to mg, "CELLULOSE" to cb, "ENA" to ena)
                    .mapValues { it.value * ms } + ("HUMIDITE" to eau)
                assertEquals(publiee * 239 / 10 * ms, evaluer(script, v), 0.01, "$eau % d'eau")
            }
        }
    }

    @Test
    fun chienneGestante_augmenteDesLaCinquiemeSemaine_etRienSansLaSemaine() {
        val reference = ReferenceEv().apply { equationBEE = DonneesInitiales.equation("e6f3ec9b").toDomain() }
        fun besoin(vararg semaine: SupplementalvariableP) =
            CalculMetabolique.besoinEnergetiqueStandard(20.0, reference, semaine.toList())
        val entretien = 130 * 20.0.pow(0.75)
        for ((semaine, attendu) in listOf(4.0 to entretien, 5.0 to entretien + 26 * 20, 9.0 to entretien + 26 * 20)) {
            val calcule = besoin(SupplementalvariableP(VariableKind.WeekGestation, semaine))
            assertEquals(attendu, assertNotNull(calcule), 1e-6, "semaine $semaine")
        }
        assertNull(besoin())
    }

    /** NRC 2006 : 100 kcal par kg de poids^0,67, plus 18, 60 ou 70 par kg selon la portée, corrigés par la semaine. */
    @Test
    fun chatteAllaitante_selonLaPorteeEtLaSemaine() {
        val script = DonneesInitiales.equation("66c834b7").script
        val facteurs = listOf(0.9, 0.9, 1.2, 1.2, 1.1, 1.0, 0.8)
        for ((chatons, parKg) in listOf(1.0 to 18, 3.0 to 60, 4.0 to 60, 6.0 to 70)) {
            facteurs.forEachIndexed { i, facteur ->
                val calcule = evaluer(script, mapOf("BW" to 4.0, "L" to chatons, "wL" to i + 1.0))
                val attendu = 100 * 4.0.pow(0.67) + parKg * 4 * facteur
                assertEquals(attendu, calcule, 1e-6, "$chatons chatons, semaine ${i + 1}")
            }
        }
    }

    /** Une équation que l'application ne sait pas lire ne donne aucun résultat, sans le dire. */
    @Test
    fun chaqueEquationLivree_seCalcule() {
        assertTrue(donnees.equations.size >= 80)
        val illisibles = donnees.equations.filter { e ->
            val valeurs = ExpressionEvaluator.extraireVariables(e.script)
                .associateWith { if (it == "AW") 20.0 else 10.0 }
            ExpressionEvaluator.evaluer(e.script, valeurs)?.isFinite() != true
        }
        assertEquals(emptyList(), illisibles.map { "${it.uuid} ${it.name} : ${it.script}" })
    }
}
