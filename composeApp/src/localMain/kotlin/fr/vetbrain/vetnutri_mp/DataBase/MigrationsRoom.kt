package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException

/** Équation complémentaire des données initiales : cellulose approchée par la fibre totale. */
const val EQUATION_CELLULOSE_APPROCHEE = "fa47fac5-0423-483e-9e1a-87416ed2f942"

/** Migration vers [version] depuis la précédente ; une exception l'annule et la base est mise de côté. */
private fun migrationVers(version: Int, etapes: SQLiteConnection.() -> Unit): Migration =
        object : Migration(version - 1, version) {
            override fun migrate(connection: SQLiteConnection) = connection.etapes()
        }

private fun SQLiteConnection.executer(sql: String) {
    prepare(sql).use { it.step() }
}

/** Exécute un ajout ; sans effet si la colonne, la table ou l'index existe déjà. */
private fun SQLiteConnection.ajouter(sql: String) {
    try {
        executer(sql)
    } catch (e: SQLiteException) {
        val message = e.message?.lowercase().orEmpty()
        if ("already exists" !in message && "duplicate column" !in message) throw e
    }
}

/**
 * Migrations du schéma, de la version 17 à [DATABASE_SCHEMA_VERSION]. Une migration publiée ne change
 * plus : des bases installées sont déjà passées par elle. Le schéma obtenu doit être celui que Room
 * attend (`composeApp/schemas`).
 */
internal val MIGRATIONS: Array<Migration> = arrayOf(
        // Schéma inchangé : la lecture échoue si une table principale manque.
        migrationVers(18) {
            executer("SELECT COUNT(*) FROM ANIMALS")
            executer("SELECT COUNT(*) FROM FOOD")
        },
        migrationVers(19) {
            executer("SELECT COUNT(*) FROM ANIMALS")
            executer("SELECT COUNT(*) FROM FOOD")
            executer("SELECT COUNT(*) FROM CONSULTATIONS")
            executer("SELECT COUNT(*) FROM RATIONS")
        },
        // Nutriment visé par une équation de besoin ou de nutriment complémentaire.
        migrationVers(20) { executer("ALTER TABLE EQUATIONS ADD COLUMN nutrient TEXT") },
        migrationVers(21) { executer("ALTER TABLE EQUATIONS ADD COLUMN ratio INTEGER NOT NULL DEFAULT 0") },
        // Recettes.
        migrationVers(22) {
            executer(
                    "CREATE TABLE IF NOT EXISTS RECETTES (uuid TEXT NOT NULL PRIMARY KEY, name TEXT, " +
                            "number INTEGER NOT NULL DEFAULT 0, espece TEXT, description TEXT)"
            )
            executer(
                    "CREATE TABLE IF NOT EXISTS ALIMENTS_RECETTES (uuid TEXT NOT NULL PRIMARY KEY, " +
                            "refAlimUnif TEXT NOT NULL, refRecipe TEXT NOT NULL, " +
                            "quantity REAL NOT NULL DEFAULT 0, refTarget INTEGER NOT NULL DEFAULT 0, " +
                            "FOREIGN KEY(refRecipe) REFERENCES RECETTES(uuid) ON DELETE CASCADE, " +
                            "FOREIGN KEY(refAlimUnif) REFERENCES FOOD(uuid) ON DELETE SET NULL)"
            )
            executer("CREATE INDEX IF NOT EXISTS index_ALIMENTS_RECETTES_refRecipe ON ALIMENTS_RECETTES(refRecipe)")
            executer("CREATE INDEX IF NOT EXISTS index_ALIMENTS_RECETTES_refAlimUnif ON ALIMENTS_RECETTES(refAlimUnif)")
            executer(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_ALIMENTS_RECETTES_refAlimUnif_refRecipe " +
                            "ON ALIMENTS_RECETTES(refAlimUnif, refRecipe)"
            )
        },
        // Index de recherche et de filtre des aliments.
        migrationVers(23) {
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_groupAlim ON FOOD(groupAlim)")
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_typeAlim ON FOOD(typeAlim)")
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_brand ON FOOD(brand)")
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_name ON FOOD(name)")
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_especesJson ON FOOD(especesJson)")
            executer("CREATE INDEX IF NOT EXISTS index_FOOD_deprecated ON FOOD(deprecated)")
        },
        // Conseils (sections HTML) et leurs bibliothèques, recréés s'ils existent déjà.
        migrationVers(24) {
            executer("DROP TABLE IF EXISTS HTML_SECTIONS")
            executer("DROP TABLE IF EXISTS HTML_SECTION_LIBRARIES")
            executer("DROP INDEX IF EXISTS index_HTML_SECTIONS_category")
            executer("DROP INDEX IF EXISTS index_HTML_SECTIONS_isTemplate")
            executer("DROP INDEX IF EXISTS index_HTML_SECTIONS_title")
            executer(
                    """
                    CREATE TABLE HTML_SECTIONS (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        contentJson TEXT NOT NULL,
                        category TEXT NOT NULL,
                        tagsJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        isTemplate INTEGER NOT NULL,
                        priority INTEGER NOT NULL,
                        isActive INTEGER NOT NULL,
                        targetSpeciesJson TEXT NOT NULL,
                        targetAgeGroupsJson TEXT NOT NULL,
                        usageCount INTEGER NOT NULL,
                        lastUsed INTEGER
                    )
                    """
            )
            executer(
                    """
                    CREATE TABLE HTML_SECTION_LIBRARIES (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        sectionIdsJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """
            )
            executer("CREATE INDEX index_HTML_SECTIONS_category ON HTML_SECTIONS(category)")
            executer("CREATE INDEX index_HTML_SECTIONS_isTemplate ON HTML_SECTIONS(isTemplate)")
            executer("CREATE INDEX index_HTML_SECTIONS_title ON HTML_SECTIONS(title)")
        },
        // Fiche partagée d'un animal (jsonbin.io).
        migrationVers(25) { executer("ALTER TABLE ANIMALS ADD COLUMN jsonbinId TEXT") },
        // Mots-clés des consultations.
        migrationVers(26) {
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN keywordsJson TEXT")
            ajouter(
                    """
                        CREATE TABLE CONSULTATION_KEYWORDS (
                            uuid TEXT NOT NULL PRIMARY KEY,
                            label TEXT NOT NULL
                        )
                        """
            )
            ajouter("CREATE UNIQUE INDEX index_CONSULTATION_KEYWORDS_label ON CONSULTATION_KEYWORDS(label)")
        },
        // Aliment : date de mise à jour et image du produit.
        migrationVers(27) {
            ajouter("ALTER TABLE FOOD ADD COLUMN lastUpdateDate TEXT")
            ajouter("ALTER TABLE FOOD ADD COLUMN imageRef TEXT")
        },
        // Ordonnance de la consultation.
        migrationVers(28) {
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionAdditionalText TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionSelectedConseilIdsJson TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionLocalHtmlSectionsJson TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionSelectedRationIdsJson TEXT")
        },
        // Animal d'examen : étudiant, puis exercice.
        migrationVers(29) {
            ajouter("ALTER TABLE ANIMALS ADD COLUMN exam INTEGER NOT NULL DEFAULT 0")
            ajouter("ALTER TABLE ANIMALS ADD COLUMN examStudentId TEXT")
            ajouter("ALTER TABLE ANIMALS ADD COLUMN examStudentNumber TEXT")
        },
        migrationVers(30) { ajouter("ALTER TABLE ANIMALS ADD COLUMN examExerciseId TEXT") },
        // Notation des examens.
        migrationVers(31) {
            ajouter(
                    "CREATE TABLE IF NOT EXISTS EXAM_GRADING_RULES (examId TEXT NOT NULL, exerciseId TEXT NOT NULL, " +
                            "rulesJson TEXT NOT NULL, updatedAtEpochMs INTEGER NOT NULL, " +
                            "PRIMARY KEY(examId, exerciseId))"
            )
            ajouter(
                    "CREATE TABLE IF NOT EXISTS EXAM_GRADES (examId TEXT NOT NULL, exerciseId TEXT NOT NULL, " +
                            "studentId TEXT NOT NULL, animalId TEXT, animalName TEXT NOT NULL, consultationId TEXT, " +
                            "autoScore REAL NOT NULL, manualScore REAL, finalScore REAL NOT NULL, " +
                            "detailsJson TEXT NOT NULL, updatedAtEpochMs INTEGER NOT NULL, " +
                            "PRIMARY KEY(examId, exerciseId, studentId))"
            )
        },
        // Compte rendu de l'ordonnance.
        migrationVers(32) {
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionAnamnese TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionExamenClinique TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN prescriptionFacteurNutritionnelClef TEXT")
        },
        // NUTRIENT_VALUES recréée : les valeurs partent avec leur aliment (ON DELETE CASCADE).
        migrationVers(33) {
            executer("ALTER TABLE NUTRIENT_VALUES RENAME TO NUTRIENT_VALUES_OLD")
            executer(
                    """
                    CREATE TABLE NUTRIENT_VALUES (
                        refAliment TEXT NOT NULL,
                        nutrientLabel TEXT NOT NULL,
                        value REAL NOT NULL,
                        PRIMARY KEY(refAliment, nutrientLabel),
                        FOREIGN KEY(refAliment) REFERENCES FOOD(uuid) ON DELETE CASCADE
                    )
                    """.trimIndent()
            )
            executer("INSERT INTO NUTRIENT_VALUES SELECT * FROM NUTRIENT_VALUES_OLD")
            executer("DROP TABLE NUTRIENT_VALUES_OLD")
            executer("CREATE INDEX IF NOT EXISTS index_NUTRIENT_VALUES_refAliment ON NUTRIENT_VALUES(refAliment)")
        },
        // Références bibliographiques des aliments.
        migrationVers(34) {
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS ALIMENT_BIBLIO_REFS (
                        alimentUuid TEXT NOT NULL,
                        biblioRefUuid TEXT NOT NULL,
                        PRIMARY KEY(alimentUuid, biblioRefUuid),
                        FOREIGN KEY(alimentUuid) REFERENCES FOOD(uuid) ON DELETE CASCADE,
                        FOREIGN KEY(biblioRefUuid) REFERENCES BIBLIO_REFS(uuid) ON DELETE CASCADE
                    )
                    """.trimIndent()
            )
            executer(
                    "CREATE INDEX IF NOT EXISTS index_ALIMENT_BIBLIO_REFS_alimentUuid " +
                            "ON ALIMENT_BIBLIO_REFS(alimentUuid)"
            )
            executer(
                    "CREATE INDEX IF NOT EXISTS index_ALIMENT_BIBLIO_REFS_biblioRefUuid " +
                            "ON ALIMENT_BIBLIO_REFS(biblioRefUuid)"
            )
        },
        // Nutriments personnalisés.
        migrationVers(35) {
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS CUSTOM_NUTRIENTS (
                        label TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        unite TEXT NOT NULL,
                        ueCode TEXT NOT NULL,
                        categoryCode TEXT NOT NULL
                    )
                    """.trimIndent()
            )
        },
        // Énergie par espèce, remplie par l'énergie générique pour chaque espèce déclarée de l'aliment.
        migrationVers(36) {
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS ENERGY_PER_SPECIES (
                        refAliment TEXT NOT NULL,
                        espece TEXT NOT NULL,
                        value REAL NOT NULL,
                        PRIMARY KEY(refAliment, espece),
                        FOREIGN KEY(refAliment) REFERENCES FOOD(uuid) ON DELETE CASCADE
                    )
                    """.trimIndent()
            )
            executer("CREATE INDEX IF NOT EXISTS index_ENERGY_PER_SPECIES_refAliment ON ENERGY_PER_SPECIES(refAliment)")
            executer(
                    """
                    INSERT OR IGNORE INTO ENERGY_PER_SPECIES (refAliment, espece, value)
                    SELECT ea.refAliment, ea.espece, nv.value
                    FROM ESPECES_ALIMENTS ea
                    INNER JOIN NUTRIENT_VALUES nv ON nv.refAliment = ea.refAliment
                    WHERE nv.nutrientLabel = 'Énergie'
                      AND nv.value > 0
                    """.trimIndent()
            )
        },
        // Consultation évolutive : type et profil, étapes (poids propre, NULL = poids réel) et leurs variables.
        migrationVers(37) {
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN typeConsultation TEXT NOT NULL DEFAULT 'STANDARD'")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN profilEvolutif TEXT")
            ajouter("ALTER TABLE RATIONS ADD COLUMN etapeEvolutive INTEGER NOT NULL DEFAULT 0")
            ajouter("ALTER TABLE RATIONS ADD COLUMN poids REAL")
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS RATION_SUPPLEMENTAL_VARIABLES (
                        idRation TEXT NOT NULL,
                        variableKind INTEGER NOT NULL,
                        value REAL NOT NULL,
                        PRIMARY KEY(idRation, variableKind),
                        FOREIGN KEY(idRation) REFERENCES RATIONS(uuid) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
            )
            executer(
                    "CREATE INDEX IF NOT EXISTS index_RATION_SUPPLEMENTAL_VARIABLES_idRation " +
                            "ON RATION_SUPPLEMENTAL_VARIABLES(idRation)"
            )
        },
        // Étapes d'un plan évolutif : ration parente, puis nom libre.
        migrationVers(38) { ajouter("ALTER TABLE RATIONS ADD COLUMN refRationParente TEXT") },
        migrationVers(39) { ajouter("ALTER TABLE RATIONS ADD COLUMN nomLibre TEXT") },
        // Explorations multi-rations enregistrées.
        migrationVers(40) {
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS `MULTI_RATION_EXPLORATIONS` (
                        `uuid` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `espece` TEXT NOT NULL,
                        `configurationJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`uuid`)
                    )
                    """.trimIndent()
            )
        },
        // Troupeau : types d'animaux (NULL = individu), paramètres de chaque type par consultation.
        migrationVers(41) {
            ajouter("ALTER TABLE ANIMALS ADD COLUMN herdTypesJson TEXT")
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN herdParamsJson TEXT")
        },
        // L'équation d'origine se citait elle-même et valait 0 ; celle que l'utilisateur a modifiée est gardée.
        migrationVers(42) {
            executer(
                    "UPDATE EQUATIONS SET equationScript = 'FIBRETOT' " +
                            "WHERE uuid = '$EQUATION_CELLULOSE_APPROCHEE' AND equationScript = 'CELLULOSE'"
            )
        },
        // Prévision du poids : rations retenues par consultation, journal local des calculs.
        migrationVers(43) {
            ajouter("ALTER TABLE CONSULTATIONS ADD COLUMN weightForecastJson TEXT")
            executer(
                    """
                    CREATE TABLE IF NOT EXISTS `WEIGHT_FORECAST_LOGS` (
                        `uuid` TEXT NOT NULL,
                        `animalUuid` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `modelVersion` TEXT NOT NULL,
                        `moduleState` TEXT NOT NULL,
                        `inputsJson` TEXT NOT NULL,
                        `resultsJson` TEXT NOT NULL,
                        PRIMARY KEY(`uuid`)
                    )
                    """.trimIndent()
            )
        },
        // Synchronisation : tables locales et triggers de suivi ; les tables échangées restent en version 43.
        migrationVers(44) {
            SuiviSynchronisation.creerTablesLocales44(this)
            SuiviSynchronisation.creerTriggers(this)
        },
        // Conflits à trancher par l'utilisateur, lignes envoyées dont la réponse est attendue (SYNC_SENT).
        migrationVers(45) { SuiviSynchronisation.migrer44Vers45(this) }
)
