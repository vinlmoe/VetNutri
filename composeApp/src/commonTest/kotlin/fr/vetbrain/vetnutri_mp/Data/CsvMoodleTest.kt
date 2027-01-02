package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals

/** Lecture d'un export CSV Moodle : guillemets, séparateurs et retours à la ligne dans un champ. */
class CsvMoodleTest {

    @Test
    fun guillemetsDoubles_restentDansLeNom() {
        val csv = "\uFEFFNom de famille,Prénom,Adresse de courriel,Réponse 1\r\n" +
            "\"Martin, dit \"\"JB\"\"\",\"Jean\nBaptiste\",jb@exemple.fr,\"\"\"abc123\"\"\"\r\n"
        assertEquals(
            listOf(ExamCsvRow("Martin, dit \"JB\"", "Jean\nBaptiste", "jb@exemple.fr", "abc123")),
            lireCsvMoodle(csv)
        )
    }

    @Test
    fun separateur_celuiDeLEntete() {
        val csv = "\n nom ; prenom ;reponse\n\nMartin;Ana, Lou; id-1 \n;;\nSans;copie;\nCourte\n"
        assertEquals(listOf(ExamCsvRow("Martin", "Ana, Lou", "", "id-1")), lireCsvMoodle(csv))
        assertEquals(emptyList(), lireCsvMoodle("nom;prenom\nMartin;Ana"))
        assertEquals(emptyList(), lireCsvMoodle("  \n"))
    }
}
