package fr.vetbrain.vetnutri_mp.Cas

import fr.vetbrain.vetnutri_mp.Compte.AuteurLigne
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Data.ConsultationApi
import fr.vetbrain.vetnutri_mp.Data.NOM_ANIMAL_ANONYME
import fr.vetbrain.vetnutri_mp.Data.anonymiserAnimal
import fr.vetbrain.vetnutri_mp.Data.auteursDuCas
import fr.vetbrain.vetnutri_mp.Data.elementsDuCas
import fr.vetbrain.vetnutri_mp.Data.estDuplicataDeCas
import fr.vetbrain.vetnutri_mp.Data.fichesDeLectureRestees
import fr.vetbrain.vetnutri_mp.Data.identifiantDansLeCas
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Data.nomResteDansLeCas
import fr.vetbrain.vetnutri_mp.Data.preparerCasAEnvoyer
import fr.vetbrain.vetnutri_mp.Data.preparerCasRecu
import fr.vetbrain.vetnutri_mp.Data.remiseDeLAnimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Préparation d'un cas : fiche entière, anonymisation, fiche de lecture et duplicata chez le destinataire. */
class PreparationCasTest {
    private val casId = "7c9e6679-7425-40de-944b-e07fc1f90ae7"
    private val cas = preparerCasAEnvoyer(exportDeCas(), anonymiser = true)

    /** Cas importé par un destinataire dont la base est vide. */
    private fun importer(
        contenu: String = cas,
        lecture: Boolean = false,
        titre: String? = null,
        lecteur: String? = null
    ) = preparerCasRecu(
        casId, contenu, emptySet(), emptySet(), lecture = lecture, titreDuCas = titre, lecteur = lecteur
    )

    @Test
    fun leCasPorteLAnimalEntierEtAnonymise() {
        val animal = lireFichier(cas).animals.single()
        assertEquals(listOf("c-1", "c-2"), animal.consultations.map { it.uuid }, "toutes les consultations partent")
        assertEquals(listOf("r-1", "r-2"), animal.consultations.first().rations.map { it.uuid })
        assertEquals("anonyme", animal.ownerName)
        assertEquals("anonyme", animal.externalId)
        assertFalse(animal.exam, "un cas n'est pas une copie d'examen")
        assertNull(animal.examStudentNumber)

        val nominatif = lireFichier(preparerCasAEnvoyer(exportDeCas(), anonymiser = false))
        assertEquals("Mme Durand", nominatif.animals.single().ownerName)
    }

    @Test
    fun lAnonymisationRetireAussiLeNomDeLAnimalEtLeJourDeNaissance() {
        val animal = animalDeCas(
            "Mme Jeanne Durand",
            ConsultationApi(uuid = "c-1", observation = "Puce 250268, propriétaire Jeanne.")
        ).copy(
            birthdate = LocalDate(2024, 5, 17),
            summary = "Rex vit chez Mme Durand ; REX est gourmand. Durandal n'est pas visé."
        )
        val a = anonymiserAnimal(animal)
        assertEquals(NOM_ANIMAL_ANONYME, a.name)
        assertEquals(LocalDate(2024, 5, 1), a.birthdate, "le mois reste")
        val resume = "[…] vit chez Mme […] ; […] est gourmand. Durandal n'est pas visé."
        assertEquals(resume, a.summary, "mots entiers seulement")
        assertEquals("Puce […], propriétaire […].", a.consultations.single().observation)
    }

    @Test
    fun lAnonymisationEffaceAussiLesNomsDesRations() {
        val ration = rationDeCas("r-1", "c-1", 1).copy(name = "Ration Rex – Mme Durand")
        val a = anonymiserAnimal(
            animalDeCas("Mme Durand", ConsultationApi(uuid = "c-1", rations = listOf(ration))).copy(externalId = "")
        )
        assertEquals(NOM_ANIMAL_ANONYME, a.name, "le nom posé à la racine n'est pas relu")
        assertEquals("Ration […] – […]", a.consultations.single().rations.single().name)
    }

    @Test
    fun lAnonymisationEffaceLesNomsDeTousLesTextesDeLaFiche() {
        // Anamnèse, examen clinique, texte additionnel, nom de ration : tout champ texte est parcouru
        val animal = animalDeCas(
            "M. Paul Durand",
            ConsultationApi(
                uuid = "c-Durand-1",
                prescriptionAnamnese = "Rex vit chez M. Durand depuis 2022.",
                prescriptionExamenClinique = "Paul signale une polyurie.",
                prescriptionAdditionalText = "Rappeler Durand.",
                methodAnalysis = "pesée"
            )
        ).copy(uuid = "a-Durand", externalId = "")
        val c = anonymiserAnimal(animal).consultations.single()
        assertEquals("[…] vit chez M. […] depuis 2022.", c.prescriptionAnamnese)
        assertEquals("[…] signale une polyurie.", c.prescriptionExamenClinique)
        assertEquals("Rappeler […].", c.prescriptionAdditionalText)
        assertEquals("pesée", c.methodAnalysis)
        // Les identifiants ne sont pas touchés (les accroches des commentaires en dépendent)
        assertEquals("c-Durand-1", c.uuid)
        assertEquals("a-Durand", anonymiserAnimal(animal).uuid)
    }

    @Test
    fun leNomDeLAnimalResteSiLAuteurLeGarde() {
        val animal = animalDeCas(
            "Mme Jeanne Durand", ConsultationApi(uuid = "c-1", observation = "Rex, puce 250268, chez Jeanne.")
        ).copy(birthdate = LocalDate(2024, 5, 17), summary = "Rex vit chez Mme Durand.")
        val a = anonymiserAnimal(animal, garderNom = true)
        assertEquals("Rex", a.name)
        assertEquals("Rex vit chez Mme […].", a.summary)
        assertEquals("Rex, puce […], chez […].", a.consultations.single().observation)
        assertEquals(listOf<String?>("anonyme", "anonyme"), listOf(a.ownerName, a.externalId))
        assertEquals(LocalDate(2024, 5, 1), a.birthdate)

        // Le nom du propriétaire part aussi du nom de l'animal, qui redevient neutre s'il n'en reste rien
        assertEquals("Rex […]", anonymiserAnimal(animal.copy(name = "Rex DURAND"), garderNom = true).name)
        assertEquals(NOM_ANIMAL_ANONYME, anonymiserAnimal(animal.copy(name = "Durand"), garderNom = true).name)
    }

    @Test
    fun unCasRenvoyeGardeLeNomSeulementSIlYEtaitDeja() {
        val rex = animalDeCas("Mme Durand")
        val avecNom = preparerCasAEnvoyer(exportDeCas(), anonymiser = true) { true }
        assertTrue(nomResteDansLeCas(rex, "Chien · Surpoids", avecNom), "le dernier contenu envoyé le garde")
        assertFalse(nomResteDansLeCas(rex, "Rex · Chien", cas), "le dernier contenu envoyé l'a retiré")
        assertTrue(nomResteDansLeCas(rex, "Rex · Chien", contenu = null), "le titre le donne déjà")
        assertFalse(nomResteDansLeCas(rex, "Cas pour avis · Trexler", contenu = null))
        assertFalse(nomResteDansLeCas(rex.copy(name = ""), "Cas pour avis", contenu = null))
    }

    @Test
    fun leDuplicataDUnCasAnonymiseEstNommeDApresLeTitre() {
        val duplicata = importer(titre = "Chien · Surpoids")
        assertEquals("Chien · Surpoids", lireFichier(duplicata.json).animals.single().name)
        // La fiche de lecture garde le nom neutre
        val lecture = importer(lecture = true, titre = "Chien · Surpoids")
        assertEquals(NOM_ANIMAL_ANONYME, lireFichier(lecture.json).animals.single().name)
        // Duplicatas reconnus dans la base ; une fiche de lecture n'en est pas un
        val ids = listOf(duplicata, lecture).map { assertNotNull(it.animalId) } + "autre"
        assertEquals(mapOf(casId to ids.first()), duplicatasDesCas(ids))
    }

    @Test
    fun chaqueLecteurImporteLeCasSousSesPropresIdentifiants() {
        fun animal(lecteur: String?, lecture: Boolean = true) =
            assertNotNull(importer(lecture = lecture, lecteur = lecteur).animalId)
        val ids = listOf("u-martin/e-martin", "u-bernard/e-ecole", "u-bernard/e-perso").map { animal(it) }
        // Deux destinataires (ou un compte dans deux espaces) n'ont jamais les mêmes identifiants
        assertEquals(3, ids.toSet().size)
        assertEquals(ids[0], animal("u-martin/e-martin"), "stable pour un même lecteur")
        // Même cas, même élément d'origine pour tous
        assertTrue(ids.all { remiseDeLAnimal(it) == casId })
        assertTrue(ids.all { identifiantDansLeCas(it) == "a-1" }, ids.toString())
        // Lecture : numéro pair ; duplicata : impair, reconnu comme tel
        val duplicata = animal("u-martin/e-martin", lecture = false)
        assertTrue(ids.none { estDuplicataDeCas(it) })
        assertTrue(estDuplicataDeCas(duplicata))
        assertEquals(mapOf(casId to duplicata), duplicatasDesCas(ids + duplicata))
        // Fiches restées : seulement les fiches de lecture de ce lecteur (ni duplicata, ni celle d'un collègue,
        // ni un autre cas)
        val ancienne = animal(null)
        val base = ids + duplicata + ancienne + "copie-11111111-2222-3333-4444-555555555555-0-a-1"
        assertEquals(listOf(ids[0], ancienne), fichesDeLectureRestees(base, setOf(casId), "u-martin/e-martin"))
        // Anciennes fiches (sans lecteur) : 0 en lecture, 1 pour le duplicata
        assertTrue(ancienne.startsWith("copie-$casId-0-"))
        assertTrue(estDuplicataDeCas(animal(null, lecture = false)))
    }

    @Test
    fun lesAuteursDesConsultationsVoyagentAvecLeCas() {
        val a = AuteursConsultation(
            consultationId = "c-1",
            createdBy = AuteurLigne("u-petit", "Dr Petit"), createdAt = "2026-12-01T10:00:00Z",
            updatedBy = AuteurLigne("u-durand", "Dr Durand"), updatedAt = "2026-12-02T10:00:00Z"
        )
        // Une consultation hors du cas n'est pas jointe ; les identifiants de compte ne partent pas
        val horsDuCas = "c-autre" to a.copy(consultationId = "c-autre")
        val contenu = preparerCasAEnvoyer(exportDeCas(), true, mapOf("c-1" to a, horsDuCas))
        val lus = auteursDuCas(contenu)
        assertEquals(setOf("c-1"), lus.keys)
        assertEquals("Dr Petit", lus["c-1"]?.createdBy?.displayName)
        assertEquals("", lus["c-1"]?.createdBy?.userId)
        assertFalse(contenu.contains("u-petit"))
        // Le contenu reste un export lisible ; l'import l'ignore ; le texte reste stable
        assertEquals(1, lireFichier(contenu).animals.size)
        assertNotNull(importer(contenu, lecture = true).json)
        assertEquals(contenu, preparerCasAEnvoyer(exportDeCas(), true, mapOf("c-1" to a)))
        // Cas sans auteurs (ancien envoi, application sans compte)
        assertEquals(emptyMap(), auteursDuCas(cas))
    }

    @Test
    fun deuxPreparationsDeLaMemeFicheDonnentLeMemeTexte() {
        // La date de l'export ne compte pas : un cas vivant ne repart que si la fiche a changé
        val plusTard = exportDeCas().replace(""""generatedAtEpochMs":0""", """"generatedAtEpochMs":123456""")
        assertNotEquals(exportDeCas(), plusTard)
        assertEquals(cas, preparerCasAEnvoyer(plusTard, true))
    }

    @Test
    fun lesElementsDuCasNommentChaqueAccroche() {
        val elements = elementsDuCas(cas)
        assertEquals("Surpoids", elements[AncreCas.CONSULTATION to "c-1"]?.objet)
        assertNull(elements[AncreCas.CONSULTATION to "c-1"]?.rationId)
        val ration = assertNotNull(elements[AncreCas.RATION to "r-2"])
        assertEquals("c-1" to "Ration 2", ration.consultationId to ration.ration)
        val ligne = assertNotNull(elements[AncreCas.LIGNE to "l-r-1"])
        assertEquals("c-1" to "r-1", ligne.consultationId to ligne.rationId)
        assertEquals("Croquettes test", ligne.aliment)
        assertNull(elements[AncreCas.LIGNE to "inconnue"])
        assertTrue(elementsDuCas("pas du json").isEmpty())
        assertTrue(elementsDuCas(null).isEmpty())
    }

    @Test
    fun leDuplicataADesIdentifiantsPropresEtNEstPasUnExamen() {
        val prete = preparerCasRecu("cas-9", cas, alimentsConnus = setOf("f-1"), referencesConnues = emptySet())
        assertNull(prete.erreur)
        val importe = lireFichier(prete.json)
        val animal = importe.animals.single()
        assertEquals(prete.animalId, animal.uuid)
        assertTrue(animal.uuid != "a-1" && animal.uuid.contains("cas-9"), "identifiant propre au cas : ${animal.uuid}")
        assertFalse(animal.exam)
        assertNull(animal.examStudentId)
        assertEquals(2, animal.consultations.size, "la fiche importée est entière")
        assertTrue(importe.foods.isEmpty(), "un aliment connu du destinataire est cité, pas réécrit")
        assertEquals("f-1", animal.consultations.first().rations.first().items.single().foodId)
    }

    @Test
    fun laFicheDeLectureGardeLesAccrochesDeLAuteurSansToucherAuDuplicata() {
        val lecture = importer(lecture = true)
        assertNotEquals(importer().animalId, lecture.animalId, "la fiche de lecture ne remplace jamais le duplicata")
        val animal = lireFichier(lecture.json).animals.single()
        // Les identifiants importés ramènent à ceux de la fiche de l'auteur : mêmes accroches pour tous
        assertEquals("a-1", identifiantDansLeCas(animal.uuid))
        assertEquals(listOf("c-1", "c-2"), animal.consultations.map { identifiantDansLeCas(it.uuid) })
        val ration = animal.consultations.first().rations.first()
        assertEquals("r-1", identifiantDansLeCas(ration.uuid))
        assertEquals("l-r-1", identifiantDansLeCas(ration.items.single().uuid))
        assertEquals("r-1", identifiantDansLeCas("r-1"), "un identifiant de l'auteur reste tel quel")
    }

    @Test
    fun unDuplicataSeDeplaceSousLeNumeroDuNouvelEspace() {
        fun importe(contenu: String, lecteur: String, lecture: Boolean = false): Pair<String, String> {
            val prete = importer(contenu, lecture, lecteur = lecteur)
            return assertNotNull(prete.animalId) to assertNotNull(prete.json)
        }
        // Duplicata importé dans l'espace de départ
        val (animalDepart, depart) = importe(exportDeCas(), "u-1/w-perso")
        assertTrue(estDuplicataDeCas(animalDepart))
        // Préfixe retiré partout : la fiche redevient celle du cas, et se réimporte sous un autre numéro
        val contenu = assertNotNull(contenuADeplacer(depart, animalDepart))
        assertFalse(contenu.contains(animalDepart.removeSuffix("a-1")))
        val (animalArrivee, arrivee) = importe(contenu, "u-1/w-clinique")
        assertNotEquals(animalDepart, animalArrivee)
        assertTrue(estDuplicataDeCas(animalArrivee))
        assertEquals("a-1", identifiantDansLeCas(animalArrivee), "les commentaires suivent")
        assertEquals(animalArrivee, lireFichier(arrivee).animals.single().uuid)
        // Une fiche ordinaire ou une fiche de lecture ne se déplace pas
        assertNull(contenuADeplacer(exportDeCas(), "a-1"))
        val (lecture, _) = importe(exportDeCas(), "u-1/w-perso", lecture = true)
        assertNull(contenuADeplacer(exportDeCas(), lecture))
    }
}
