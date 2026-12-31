package fr.vetbrain.vetnutri_mp.Data

/**
 * Mode examen ouvert depuis l'accueil : identifiant de l'examen ([studentNumber], stocké dans
 * `examStudentNumber`) et de l'étudiant ([studentId]) ; un champ vide ne filtre pas la liste des animaux.
 */
data class ExamSession(
    val studentNumber: String,
    val studentId: String
)
