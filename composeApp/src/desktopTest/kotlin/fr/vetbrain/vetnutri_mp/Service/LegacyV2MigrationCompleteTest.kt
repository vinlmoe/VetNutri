package fr.vetbrain.vetnutri_mp.Service

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.LecteurLignesRoom
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * Une petite base VetNutri 2 complète, reprise deux fois : tout ce qui est écrit est comparé à `migration-v2.txt`,
 * et la seconde reprise ne change rien.
 */
class LegacyV2MigrationCompleteTest {
    private lateinit var db: AppDatabase
    private lateinit var dossier: File

    @BeforeTest
    fun preparer() {
        db = baseVide()
        dossier = Files.createTempDirectory("vetnutri-v2-complete").toFile()
        ecrireBasesV2(dossier)
    }

    @AfterTest
    fun nettoyer() {
        db.close()
        dossier.deleteRecursively()
    }

    @Test
    fun apercuCompteChaqueTable() = runTest {
        assertEquals(MigrationCounts(3, 8, 3, 3, 2, 2, 3, 3), previewV2Migration(dossier.path))
    }

    @Test
    fun repriseIdentiqueEtSansDoublonLaSecondeFois() = runTest {
        val premiere = runV2Migration(dossier.path, db) {}
        val contenu = db.contenu()
        val seconde = runV2Migration(dossier.path, db) {}

        val attendu = checkNotNull(javaClass.getResource("/migration-v2.txt")).readText()
        assertEquals(
            attendu.trimEnd(),
            "Repris : ${premiere.imported}\nÉcartés : ${premiere.skipped}\nErreurs :\n" +
                premiere.errors.joinToString("\n") + "\n\n$contenu\n\nSeconde reprise\nRepris : ${seconde.imported}\n" +
                "Écartés : ${seconde.skipped}"
        )
        assertEquals(contenu, db.contenu(), "La seconde reprise ne doit rien changer")
    }

    companion object {
        fun baseVide(): AppDatabase =
            Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()

        private val TABLES = listOf(
            "ANIMALS", "WEIGHT", "CONSULTATIONS", "RATIONS", "ALIMENTS", "FOOD", "NUTRIENT_VALUES", "BIBLIO_REFS",
            "ALIMENT_BIBLIO_REFS", "EQUATIONS", "REFERENCE_EV", "REFERENCE_EV_EQUATIONS", "REFERENCE_EV_COEFFICIENTS",
            "REFERENCE_EV_NUTRIENTS"
        )

        /** Lignes des tables remplies, sans les valeurs nulles, vides ou à zéro. */
        suspend fun AppDatabase.contenu(): String {
            val lecteur = LecteurLignesRoom(this)
            return buildList {
                TABLES.forEach { table ->
                    add(table)
                    lecteur.forEachRow(table) { ligne ->
                        add(ligne.filterValues { it != null && it != "" && it != 0L && it != 0.0 }.toString())
                    }
                }
            }.joinToString("\n")
        }

        fun ecrireBasesV2(dossier: File) {
            Class.forName("org.sqlite.JDBC")
            mapOf("Data-Anim.db" to ANIMAUX, "Data-Food.db" to ALIMENTS, "ref.db" to REFERENTIELS)
                .forEach { (nom, sql) ->
                    DriverManager.getConnection("jdbc:sqlite:${File(dossier, nom).path}").use { connexion ->
                        connexion.createStatement().use { instruction ->
                            sql.split(";\n").filter { it.isNotBlank() }.forEach { instruction.execute(it) }
                        }
                    }
                }
        }

        private const val ADULTE_MOYEN = "a96c263d-9571-4748-b7b7-a9d3b85620fa"
        private const val MALADIE = "aaaaaaaa-0000-4000-8000-000000000001"
        private const val BIBLIO = "bbbbbbbb-0000-4000-8000-000000000001"

        /** Consultations : référentiel dans une colonne, par lien, par méthode, par coefficient, inconnu, absent. */
        private val ANIMAUX = """
            CREATE TABLE breedName (refBreed TEXT, value TEXT);
            INSERT INTO breedName VALUES ('A900', 'Beauceron');
            CREATE TABLE ANIMALS (UUID TEXT, name TEXT, dead INTEGER, id TEXT, sex INTEGER, specie, ownerName TEXT,
                birthdate TEXT, race TEXT, summary TEXT);
            INSERT INTO ANIMALS VALUES ('a1', 'Rex', 0, '12', 1, 0, 'Dupont', '2015-01-02', 'A900', 'Résumé');
            INSERT INTO ANIMALS VALUES ('a2', 'Mina', 1, NULL, 3, 1, NULL, NULL, 'A1', NULL);
            INSERT INTO ANIMALS VALUES (NULL, 'Sans UUID', 0, NULL, 0, 'DOG', NULL, NULL, NULL, NULL);
            CREATE TABLE Weight (UUID TEXT, refAnimal TEXT, date TEXT, value REAL);
            INSERT INTO Weight VALUES ('p1', 'a1', '2020-01-01', 31.5);
            INSERT INTO Weight VALUES ('p2', NULL, '2020-01-01', 12);
            INSERT INTO Weight VALUES ('p3', 'absent', '2020-01-01', 12);
            CREATE TABLE ReferenceDisease (idCons TEXT, refRef TEXT);
            INSERT INTO ReferenceDisease VALUES ('c2', '$MALADIE');
            INSERT INTO ReferenceDisease VALUES ('c2', 'cccccccc-0000-4000-8000-000000000001');
            CREATE TABLE CONSULTATIONS (UUID TEXT, idAnim TEXT, date TEXT, objet TEXT, observation TEXT, cRendu TEXT,
                weight REAL, idealWeight REAL, BCS INTEGER, k1Id TEXT, k1Value REAL, methodAnalysis TEXT,
                referenceId TEXT, diseaseRef TEXT, ky REAL);
            INSERT INTO CONSULTATIONS VALUES ('c1', 'a1', '2020-01-01', 'Bilan', 'Obs', 'CR', 31.5, 28, 7, 'k', 1.2,
                NULL, '{${ADULTE_MOYEN.uppercase()}}', '["$MALADIE", "inconnue"]', 0.9);
            INSERT INTO CONSULTATIONS (UUID, idAnim) VALUES ('c2', 'a1');
            INSERT INTO CONSULTATIONS (UUID, idAnim, methodAnalysis) VALUES ('c3', 'a2', 'METHODE-1');
            INSERT INTO CONSULTATIONS (UUID, idAnim, k1Id) VALUES ('c4', 'a2', '{COEF-1}');
            INSERT INTO CONSULTATIONS (UUID, idAnim, referenceId) VALUES ('c5', 'a2', 'inconnu');
            INSERT INTO CONSULTATIONS (UUID, idAnim, referenceId) VALUES ('c6', 'a2',
                'CCCCCCCC-0000-4000-8000-000000000001');
            INSERT INTO CONSULTATIONS (UUID, idAnim) VALUES ('c7', 'absent');
            INSERT INTO CONSULTATIONS (UUID, idAnim, observation) VALUES ('c8', 'a2',
                'cccccccc-0000-4000-8000-000000000001');
            CREATE TABLE RATION (UUID TEXT, idConsult TEXT, name TEXT, coef REAL, actual INTEGER, number INTEGER,
                espece, description TEXT);
            INSERT INTO RATION VALUES ('r1', 'c1', 'Ménagère', 1.1, 1, 2, 0, 'Notes');
            INSERT INTO RATION VALUES ('r2', 'absente', 'Orpheline', 1, 0, 1, 0, NULL);
            INSERT INTO RATION VALUES ('r''3', 'c2', 'Croquettes', 0, 0, 1, 'CAT', NULL);
            CREATE TABLE FOOD (UUID TEXT, RefRation TEXT, RefAlimUnif TEXT, quantity REAL, refTarget INTEGER,
                nameDef TEXT, brand TEXT, typeAlim INTEGER);
            INSERT INTO FOOD VALUES ('l1', 'r1', 'f-perdu', 120, 2, 'Aliment perdu', 'Marque', 2);
            INSERT INTO FOOD VALUES ('l2', 'r''3', NULL, 35.5, NULL, 'Copie', NULL, NULL);
            INSERT INTO FOOD VALUES ('l3', 'r1', 'F1', 50, NULL, 'Copie du riz', NULL, NULL);
            CREATE TABLE VALUEBASE (reffood TEXT, kind INTEGER, value REAL);
            INSERT INTO VALUEBASE VALUES ('l1', 0, 70), ('l1', 1, 12.5), ('l1', 2, 0), ('l1', 99, 5), ('l1', NULL, 5);
        """.trimIndent()

        private val ALIMENTS = """
            CREATE TABLE FOOD (UUID TEXT, RefRation TEXT, groupAlim INTEGER, typeAlim INTEGER, ingredients TEXT,
                price REAL, presentation TEXT, version INTEGER, date TEXT, nameDef TEXT, consistent INTEGER, DataB TEXT,
                dateMaj TEXT, biblioRef TEXT);
            INSERT INTO FOOD VALUES ('f1', NULL, 1, 2, 'Riz', 3.5, 'BAG', 3, '2019-01-01', 'Rice', 0, 'VF', '2020',
                '$BIBLIO; perdue');
            INSERT INTO FOOD (UUID, RefRation, nameDef) VALUES ('f2', '', 'Second');
            INSERT INTO FOOD (UUID, RefRation, nameDef) VALUES ('copie', 'r1', 'Copie');
            CREATE TABLE ESPECE (reffood TEXT, value);
            INSERT INTO ESPECE VALUES ('f1', 0), ('f1', '1'), ('f2', 99);
            CREATE TABLE INDICATION (refFood TEXT, indication INTEGER);
            INSERT INTO INDICATION VALUES ('f1', 1), ('f1', 2);
            CREATE TABLE NAME (reffood TEXT, lang TEXT, value TEXT);
            INSERT INTO NAME VALUES ('f1', 'EN', 'Rice'), ('f1', 'FR', 'Riz blanc'), ('f1', 'FR', 'Autre nom');
            CREATE TABLE NAMEFOOD (reffood TEXT, lang TEXT, value TEXT);
            INSERT INTO NAMEFOOD VALUES ('f1', 'FR', 'Moins sûr'), ('f2', 'FR', 'Deuxième');
            CREATE TABLE VALUEBASE (reffood TEXT, kind INTEGER, value REAL);
            INSERT INTO VALUEBASE VALUES ('f1', 0, 12), ('f1', 1, 7.4), ('f2', 1, 20);
            CREATE TABLE VALUEMIN (reffood TEXT, kind INTEGER, value REAL);
            INSERT INTO VALUEMIN VALUES ('f1', 2, 1.1);
        """.trimIndent()

        private val REFERENTIELS = """
            CREATE TABLE Biblio (UUID TEXT, fAuthor TEXT, year INTEGER, fullRef TEXT);
            INSERT INTO Biblio VALUES ('$BIBLIO', 'Auteur', 2001, 'Titre'), (NULL, 'Sans UUID', 2002, NULL);
            CREATE TABLE equation (UUID TEXT, name TEXT, description TEXT, script TEXT, speciesRef TEXT, kind INTEGER,
                consistent INTEGER, refBiblio TEXT, nutrient INTEGER);
            INSERT INTO equation VALUES ('e1', 'BEE', 'Besoin', 'Math.pow(BW, 0.75) * 130', '0', 0, 1, '$BIBLIO', 0);
            INSERT INTO equation VALUES ('e2', 'Zinc', NULL, 'value = 2; value = value + BW', 'CAT', 4, 0, '12', 5);
            INSERT INTO equation VALUES ('e3', NULL, NULL, NULL, 'ALL', 42, NULL, NULL, NULL);
            CREATE TABLE dataRef (UUID TEXT, name TEXT, description TEXT, disease INTEGER, SERname TEXT, specie TEXT,
                stadePhysio INTEGER, k1Name TEXT, BWeqRef TEXT, SERRef TEXT, DEcomRef TEXT);
            INSERT INTO dataRef VALUES ('$ADULTE_MOYEN', 'Adulte 9-25kg', 'D', 0, 'BEE', '0', 0, 'Activité', NULL, 'e1',
                'perdue');
            INSERT INTO dataRef VALUES ('$MALADIE', 'Rein', NULL, 1, NULL, 'CAT', NULL, NULL, NULL, NULL, NULL);
            INSERT INTO dataRef VALUES ('cccccccc-0000-4000-8000-000000000001', 'Croissance', NULL, 0, NULL, NULL, 1,
                NULL, 'e3', '', NULL);
            CREATE TABLE method (UUID TEXT, name TEXT);
            INSERT INTO method VALUES ('METHODE-1', 'Méthode');
            CREATE TABLE targetMethod (methodRef TEXT, refRef TEXT, unit INTEGER);
            INSERT INTO targetMethod VALUES ('METHODE-1', 'cccccccc-0000-4000-8000-000000000001', 1);
            CREATE TABLE speReqEq (refRef TEXT, refEq TEXT);
            INSERT INTO speReqEq VALUES ('$MALADIE', 'e2'), ('$MALADIE', 'e3'), ('autre', 'e2');
            CREATE TABLE coef (UUID TEXT, refRef TEXT, groupUUID INTEGER, coefName TEXT, value REAL);
            INSERT INTO coef VALUES ('coef-1', '$MALADIE', 0, 'Actif', 1.2), (NULL, '$MALADIE', 1, 'Très actif', 1.4),
                ('coef-3', 'autre', 0, 'Perdu', 2);
            CREATE TABLE VALUEBASE (refRef TEXT, kind INTEGER, kindrelative INTEGER, value REAL, unitKind INTEGER,
                refBiblio TEXT);
            INSERT INTO VALUEBASE VALUES ('$MALADIE', 1, 2, 40, 0, '$BIBLIO'), ('$MALADIE', 1, 1, 60, 3, '1'),
                ('$ADULTE_MOYEN', 2, NULL, 12, 42, NULL), ('autre', 1, 0, 1, 0, NULL), ('$MALADIE', 50, 0, 1, 0, NULL),
                ('$MALADIE', 3, 0, NULL, 0, NULL);
        """.trimIndent()
    }
}
