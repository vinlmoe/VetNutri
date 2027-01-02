package fr.vetbrain.vetnutri_mp.Sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Règles de fusion à trois versions : champ par champ, ration d'un seul bloc, rien tranché par une date. */
class FusionTest {

    private var suivant = 0
    private val copie =
        Fusion.Copie(nouvelId = { "neuf-${++suivant}" }, nom = { "$it (autre version)" }, numero = { 9L })

    private fun ligne(vararg valeurs: Pair<String, Any?>) = JsonObject(valeurs.associate { (k, v) -> k to json(v) })

    private fun json(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        else -> JsonPrimitive(v.toString())
    }

    private fun lignes(vararg l: Pair<String, JsonObject>): Lignes =
        l.associate { (t, ligne) -> CleLigne(t, CleSync.deLigne(TablesSynchronisees.requise(t), ligne)) to ligne }

    private fun fusionner(base: Lignes, locale: Lignes, serveur: Lignes) =
        Fusion.fusionner(base, locale, serveur, copie)

    private fun texte(l: JsonObject?, c: String) = (l?.get(c) as? JsonPrimitive)?.contentOrNull
    private fun nombre(l: JsonObject?, c: String) = (l?.get(c) as? JsonPrimitive)?.doubleOrNull

    private fun ResultatFusion.ligne(table: String, id: String) = cible[CleLigne(table, """["$id"]""")]

    private fun ligneModifiee(depart: Map<String, Any?>, changements: Array<out Pair<String, Any?>>) =
        ligne(*(depart + changements).toList().toTypedArray())

    private val consultationDeBase = mapOf(
        "uuid" to "c", "idAnim" to "a", "observation" to "obs", "cRendu" to "cr", "weight" to 10.0, "k1Id" to null,
        "k1Value" to 1.0, "referenceGeneraleId" to "r1", "keywordsJson" to null
    )

    private fun consultation(vararg changements: Pair<String, Any?>) =
        "CONSULTATIONS" to ligneModifiee(consultationDeBase, changements)

    @Test
    fun champsDifferentsModifiesDesDeuxCotesGardesTousLesDeux() {
        val r = fusionner(
            lignes(consultation()),
            lignes(consultation("observation" to "ici")),
            lignes(consultation("weight" to 12))
        )
        assertEquals("ici", texte(r.ligne("CONSULTATIONS", "c"), "observation"))
        assertEquals(12.0, nombre(r.ligne("CONSULTATIONS", "c"), "weight"))
        assertTrue(r.conflits.isEmpty())
    }

    @Test
    fun memeChampModifieDesDeuxCotesLaisseLeChoix() {
        val r = fusionner(
            lignes(consultation()),
            lignes(consultation("observation" to "ici", "cRendu" to "nouveau")),
            lignes(consultation("observation" to "là"))
        )
        assertEquals("là", texte(r.ligne("CONSULTATIONS", "c"), "observation"), "la version du serveur reste en place")
        assertEquals("nouveau", texte(r.ligne("CONSULTATIONS", "c"), "cRendu"), "le reste de la saisie est gardé")
        val conflit = r.conflits.single()
        assertEquals(TypeConflit.MODIFICATION, conflit.type)
        assertEquals(listOf("observation"), conflit.champs)
        assertEquals("ici", texte(conflit.ecartee, "observation"))
    }

    @Test
    fun memeModificationDesDeuxCotesNEstPasUnConflit() {
        val r = fusionner(
            lignes(consultation()),
            lignes(consultation("weight" to 12.0)),
            lignes(consultation("weight" to 12))
        )
        assertTrue(r.conflits.isEmpty())
    }

    @Test
    fun coefficientsEtReferentielNeSeMelangentPas() {
        val r = fusionner(
            lignes(consultation()),
            lignes(consultation("k1Value" to 1.4)),
            lignes(consultation("referenceGeneraleId" to "r2"))
        )
        val c = r.ligne("CONSULTATIONS", "c")
        assertEquals("r2", texte(c, "referenceGeneraleId"))
        assertEquals(1.0, nombre(c, "k1Value"))
        assertEquals(setOf("k1Value", "referenceGeneraleId"), r.conflits.single().champs.toSet())
    }

    @Test
    fun valeursEquivalentes() {
        assertTrue(Fusion.memeValeur("CONSULTATIONS", "observation", JsonPrimitive(""), JsonNull))
        assertTrue(Fusion.memeValeur("CONSULTATIONS", "keywordsJson", JsonPrimitive("[]"), null))
        assertTrue(Fusion.memeValeur("RATIONS", "actual", JsonPrimitive(true), JsonPrimitive(1)))
        val groupes = JsonPrimitive("""[{"a":1,"b":2}]""")
        val memesGroupes = JsonPrimitive("""[{"b":2,"a":1}]""")
        assertTrue(Fusion.memeValeur("CONSULTATIONS", "herdParamsJson", groupes, memesGroupes))
        assertFalse(
            Fusion.memeValeur("ANIMALS", "herdTypesJson", JsonPrimitive("[]"), JsonNull),
            "un troupeau sans type n'est pas un individu"
        )
        assertFalse(Fusion.memeValeur("CONSULTATIONS", "weight", JsonPrimitive(0.0), JsonNull))
    }

    private val rationDeBase = mapOf(
        "uuid" to "r", "idConsult" to "c", "name" to "Ration", "coef" to 1.0, "actual" to true, "number" to 1,
        "description" to null, "refRationParente" to null, "nomLibre" to null
    )

    private fun ration(vararg changements: Pair<String, Any?>) = "RATIONS" to ligneModifiee(rationDeBase, changements)

    private fun aliment(id: String, ref: String, quantite: Number, ration: String = "r") = "ALIMENTS" to ligne(
        "uuid" to id, "refAlimUnif" to ref, "refRation" to ration, "quantity" to quantite, "refTarget" to null
    )

    private val depart = lignes(ration(), aliment("l1", "croquettes", 100), aliment("l2", "huile", 5))

    /** Grammes de chaque aliment d'une ration. */
    private fun composition(lignes: Lignes, ration: String): Map<String?, Double?> = lignes
        .filter { it.key.table == "ALIMENTS" && texte(it.value, "refRation") == ration }
        .values.associate { texte(it, "refAlimUnif") to nombre(it, "quantity") }

    private fun composition(r: ResultatFusion, ration: String) = composition(r.cible, ration)

    private fun grammes(vararg aliments: Pair<String, Double>): Map<String?, Double?> = mapOf(*aliments)

    @Test
    fun rationComposeeDesDeuxCotesGardeeEnDouble() {
        val r = fusionner(
            depart,
            lignes(ration(), aliment("l1", "croquettes", 100), aliment("l2", "huile", 10)),
            lignes(ration(), aliment("l1", "croquettes", 80), aliment("l2", "huile", 5))
        )
        assertEquals(grammes("croquettes" to 80.0, "huile" to 5.0), composition(r, "r"))
        val conflit = r.conflits.single()
        assertEquals(TypeConflit.RATION_DOUBLE, conflit.type)
        val id = CleSync.valeurs(conflit.copie!!).single().toString()
        assertEquals(grammes("croquettes" to 100.0, "huile" to 10.0), composition(r, id))
        val double = r.ligne("RATIONS", id)!!
        assertEquals("Ration (autre version)", texte(double, "name"))
        assertEquals("false", texte(double, "actual"), "la ration en cours reste celle du serveur")
        assertEquals("9", texte(double, "number"))
        assertEquals(6, r.cible.size)
    }

    @Test
    fun alimentsAjoutesDesDeuxCotesNeSeMelangentPas() {
        val ici = depart + lignes(aliment("l3", "riz", 50))
        val la = depart + lignes(aliment("l4", "poulet", 60))
        val r = fusionner(depart, ici, la)
        assertEquals(setOf<String?>("croquettes", "huile", "poulet"), composition(r, "r").keys)
        assertEquals(TypeConflit.RATION_DOUBLE, r.conflits.single().type)
    }

    @Test
    fun rationModifieeDUnSeulCote() {
        val modifiee = lignes(ration(), aliment("l1", "croquettes", 80))
        assertEquals(grammes("croquettes" to 80.0), composition(fusionner(depart, modifiee, depart), "r"))
        assertEquals(grammes("croquettes" to 80.0), composition(fusionner(depart, depart, modifiee), "r"))
        assertTrue(fusionner(depart, modifiee, depart).conflits.isEmpty())
    }

    @Test
    fun memeModificationPlusUneAutreNEstPasUnConflit() {
        val ici = lignes(ration(), aliment("l1", "croquettes", 80), aliment("l2", "huile", 5))
        val la = lignes(ration(), aliment("l1", "croquettes", 80), aliment("l2", "huile", 7))
        for ((locale, serveur) in listOf(ici to la, la to ici)) {
            val r = fusionner(depart, locale, serveur)
            assertTrue(r.conflits.isEmpty())
            assertEquals(grammes("croquettes" to 80.0, "huile" to 7.0), composition(r, "r"))
        }
    }

    @Test
    fun nomModifieDUnCoteEtAlimentsDeLAutre() {
        val r = fusionner(
            depart,
            lignes(ration("name" to "Ration d'été"), aliment("l1", "croquettes", 100), aliment("l2", "huile", 5)),
            lignes(ration(), aliment("l1", "croquettes", 80), aliment("l2", "huile", 5))
        )
        assertTrue(r.conflits.isEmpty())
        assertEquals("Ration d'été", texte(r.ligne("RATIONS", "r"), "name"))
        assertEquals(80.0, composition(r, "r")["croquettes"])
    }

    @Test
    fun memeAlimentSousUnAutreIdentifiantPrendCeluiDuServeur() {
        val ici = depart + lignes(aliment("ici", "riz", 50))
        val la = depart + lignes(aliment("la", "riz", 50))
        val r = fusionner(depart, ici, la)
        assertTrue(r.conflits.isEmpty())
        val aliments = r.cible.filter { it.key.table == "ALIMENTS" }.values
        assertEquals(setOf<String?>("l1", "l2", "la"), aliments.map { texte(it, "uuid") }.toSet())
    }

    @Test
    fun rationSupprimeeDUnCoteEtModifieeDeLAutreEstGardee() {
        val consultationSeule = lignes(consultation())
        val modifiee = lignes(ration(), aliment("l1", "croquettes", 80))
        val base = consultationSeule + depart
        val ici = fusionner(base, consultationSeule, consultationSeule + modifiee)
        assertEquals(grammes("croquettes" to 80.0), composition(ici, "r"))
        assertEquals("server", ici.conflits.single().gardee)
        val la = fusionner(base, consultationSeule + modifiee, consultationSeule)
        assertEquals(grammes("croquettes" to 80.0), composition(la, "r"))
        assertEquals("local", la.conflits.single().gardee)
        val sansRation = fusionner(base, base, consultationSeule)
        assertTrue(sansRation.cible.keys.all { it.table == "CONSULTATIONS" }, "suppression simple")
    }

    @Test
    fun rationModifieeDansUneConsultationSupprimeeRemetLaConsultation() {
        val autre = lignes("RATIONS" to ligne("uuid" to "r2", "idConsult" to "c", "name" to "Autre"))
        val base = lignes(consultation()) + depart + autre
        val locale =
            lignes(consultation(), ration(), aliment("l1", "croquettes", 80), aliment("l2", "huile", 5)) + autre
        val r = fusionner(base, locale, emptyMap())
        assertEquals(locale.keys, r.cible.keys, "la consultation revient entière")
        assertEquals("CONSULTATIONS", r.conflits.single().ligne.table)
    }

    @Test
    fun consultationModifieeDUnCoteEtSupprimeeDeLAutreRevientEntiere() {
        val base = lignes(consultation()) + depart
        val modifiee = lignes(consultation("observation" to "revu")) + depart
        for ((ici, la, gardee) in listOf(Triple(modifiee, lignes(), "local"), Triple(lignes(), modifiee, "server"))) {
            val r = fusionner(base, ici, la)
            assertEquals(modifiee, r.cible)
            assertEquals("CONSULTATIONS", r.conflits.single().ligne.table)
            assertEquals(gardee, r.conflits.single().gardee)
        }
    }

    @Test
    fun etapeDePlanGardeeEnDoubleGardeSonLibelle() {
        val etape = arrayOf<Pair<String, Any?>>("refRationParente" to "p", "nomLibre" to "Croissance")
        val r = fusionner(
            lignes(ration(*etape), aliment("l1", "croquettes", 100)),
            lignes(ration(*etape), aliment("l1", "croquettes", 90)),
            lignes(ration(*etape), aliment("l1", "croquettes", 80))
        )
        val double = r.cible[CleLigne("RATIONS", r.conflits.single().copie!!)]
        assertEquals("Croissance (autre version)", texte(double, "nomLibre"))
        assertEquals("p", texte(double, "refRationParente"))
    }

    @Test
    fun sansEtatDeDepartLaVersionDuServeurResteEtLAutreEstRendue() {
        val r = fusionner(emptyMap(), lignes(consultation("observation" to "ici")), lignes(consultation()))
        assertEquals("obs", texte(r.ligne("CONSULTATIONS", "c"), "observation"))
        assertEquals(listOf("observation"), r.conflits.single().champs)
        assertTrue(fusionner(emptyMap(), depart, depart).conflits.isEmpty())
        val autre = fusionner(emptyMap(), depart, lignes(ration(), aliment("l1", "croquettes", 100)))
        assertEquals(TypeConflit.RATION_DOUBLE, autre.conflits.single().type)
    }

    @Test
    fun champsQuiSeChoisissentEnsemble() {
        val c = consultation().second
        assertEquals(setOf("observation"), Fusion.colonnesLiees("CONSULTATIONS", "observation", c))
        val coefficients = Fusion.colonnesLiees("CONSULTATIONS", "k1Value", c)
        assertTrue(coefficients.containsAll(listOf("k1Id", "referenceGeneraleId")), "$coefficients")
        assertFalse("observation" in coefficients)
        // Un aliment ou une équation n'a de sens que d'un seul tenant : tout, sauf sa clé.
        val aliment = ligne("uuid" to "f", "name" to "Riz", "brand" to "B")
        assertEquals(setOf("name", "brand"), Fusion.colonnesLiees("FOOD", "brand", aliment))
    }

    @Test
    fun reprendreLaCompositionDeLaSecondeRation() {
        val lignes = lignes(
            ration("name" to "Ration A", "description" to "x"),
            aliment("l1", "croquettes", 100.0), aliment("l2", "riz", 40.0),
            ration(
                "uuid" to "r2", "name" to "Ration A (autre version)", "number" to 2, "actual" to false, "coef" to 0.5,
                "description" to "y"
            ),
            aliment("m1", "croquettes", 80.0, "r2"), aliment("m2", "huile", 5.0, "r2")
        )
        val racine = CleLigne("RATIONS", """["r"]""")
        fun reprendre(source: String) =
            Fusion.reprendreComposition(racine, CleLigne("RATIONS", """["$source"]"""), lignes) { "neuf-${++suivant}" }
        val resultat = assertNotNull(reprendre("r2"))
        val attendus =
            mapOf("name" to "Ration A", "number" to "1", "actual" to "true", "coef" to "0.5", "description" to "y")
        for ((colonne, valeur) in attendus) assertEquals(valeur, texte(resultat.getValue(racine), colonne), colonne)
        val aliments = resultat.filterKeys { it.table == "ALIMENTS" }
        assertTrue(aliments.values.all { texte(it, "refRation") == "r" })
        assertEquals(grammes("croquettes" to 80.0, "huile" to 5.0), composition(resultat, "r"))
        val croquettes = aliments[CleLigne("ALIMENTS", """["l1"]""")]
        assertEquals("croquettes", texte(croquettes, "refAlimUnif"), "un aliment déjà présent garde sa ligne")
        assertNull(reprendre("absente"))
    }
}
