package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Cas.AncreCas
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Examens.CopieRemise
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Cas à envoyer pour avis ou correction : export JSON de l'animal ([exportJson]) **entier** (toutes
 * ses consultations, rations et pesées : le destinataire ouvre la même fiche que l'auteur),
 * anonymisé si [anonymiser] ([anonymiserAnimal], nom de l'animal gardé si [garderNom] le dit). La date
 * de l'export est neutralisée : deux préparations de la même fiche donnent le même texte (un cas
 * vivant n'est renvoyé que s'il a changé). Lève [IllegalArgumentException] sans animal unique.
 */
fun preparerCasAEnvoyer(
    exportJson: String,
    anonymiser: Boolean,
    /** Qui a créé et modifié chaque consultation (fiche de l'auteur), lu par le destinataire ([auteursDuCas]). */
    auteurs: Map<String, AuteursConsultation> = emptyMap(),
    garderNom: (AnimalApi) -> Boolean = { false }
): String {
    val envelope = jsonEchange.decodeFromString(ApiEnvelope.serializer(), exportJson)
    val animal = requireNotNull(envelope.animals.singleOrNull()) { "Le cas doit contenir un seul animal." }
        .sansRattachementExamen()
    val envoye = if (anonymiser) anonymiserAnimal(animal, garderNom(animal)) else animal
    val texte = jsonEchange.encodeToString(
        ApiEnvelope.serializer(), envelope.copy(generatedAtEpochMs = 0, animals = listOf(envoye))
    )
    // Auteurs des consultations du cas seulement, rangés (un contenu inchangé reste identique) ;
    // clé hors de l'export : l'import l'ignore, un client plus ancien aussi
    val consultations = envoye.consultations.map { it.uuid }.toSet()
    val retenus = auteurs.filterKeys { it in consultations }.entries.sortedBy { it.key }.map { (_, a) ->
        a.copy(createdBy = a.createdBy?.copy(userId = ""), updatedBy = a.updatedBy?.copy(userId = ""))
    }
    if (retenus.isEmpty()) return texte
    val objet = jsonEchange.parseToJsonElement(texte).jsonObject
    return JsonObject(objet + (CLE_AUTEURS_CAS to jsonEchange.encodeToJsonElement(listeDAuteurs, retenus))).toString()
}

/** Clé du contenu d'un cas qui porte les auteurs des consultations. */
private const val CLE_AUTEURS_CAS = "caseAuthors"

private val listeDAuteurs = ListSerializer(AuteursConsultation.serializer())

/**
 * Auteurs des consultations d'un cas (identifiants de la fiche de l'auteur, voir [identifiantDansLeCas]) :
 * le destinataire voit qui a fait chaque consultation. Vide pour un cas envoyé sans eux.
 */
fun auteursDuCas(contenu: String?): Map<String, AuteursConsultation> {
    if (contenu.isNullOrBlank()) return emptyMap()
    return try {
        val liste = jsonEchange.parseToJsonElement(contenu).jsonObject[CLE_AUTEURS_CAS] ?: return emptyMap()
        jsonEchange.decodeFromJsonElement(listeDAuteurs, liste).associateBy { it.consultationId }
    } catch (e: IllegalArgumentException) {
        AppLog.d("CasEnvoye", "Auteurs du cas illisibles : ${e.message}")
        emptyMap()
    }
}

/**
 * Numéro des identifiants d'une fiche importée d'un cas : pair pour une fiche de lecture, impair pour
 * un duplicata, et propre à chaque lecteur ([lecteur] : compte et espace). Les identifiants sont
 * uniques sur tout le serveur : deux destinataires du même cas (ou un même compte dans deux
 * espaces) qui prendraient le même numéro se verraient refuser l'import (« identifiant pas
 * disponible »). Sans lecteur connu (anciennes fiches, application sans compte) : 0 et 1.
 */
fun numeroDansLeCas(lecture: Boolean, lecteur: String?): Int {
    val base = lecteur?.takeIf { it.isNotBlank() }?.let { numeroDuLecteur(it) } ?: 0
    return 2 * base + if (lecture) 0 else 1
}

/** Empreinte stable (FNV-1a, la même sur toutes les plateformes) du lecteur : 1 à 100 000 000. */
private fun numeroDuLecteur(lecteur: String): Int {
    var h = 0x811c9dc5.toInt()
    lecteur.encodeToByteArray().forEach { o ->
        h = h xor (o.toInt() and 0xff)
        h *= 0x01000193
    }
    return ((h.toLong() and 0xffffffffL) % 100_000_000L).toInt() + 1
}

/**
 * Fiches de lecture ([animalIds]) des cas [casIds] encore dans la base, importées par [lecteur] :
 * une lecture ne garde rien, elles se retirent. Jamais un duplicata, une copie d'examen (son numéro de
 * remise n'est pas un cas connu) ni la fiche de lecture d'un collègue du même espace (autre numéro).
 */
fun fichesDeLectureRestees(animalIds: Collection<String>, casIds: Set<String>, lecteur: String?): List<String> {
    val miens = setOf(numeroDansLeCas(true, lecteur), numeroDansLeCas(true, null))
    return animalIds.filter { id -> remiseDeLAnimal(id) in casIds && numeroDImport(id) in miens }
}

/** Vrai pour la fiche de lecture d'un cas reçu, retirée quand on la quitte. */
fun estFicheDeLecture(animalId: String?): Boolean = numeroDImport(animalId)?.let { it % 2 == 0 } == true

/** Vrai pour le duplicata d'un cas reçu (numéro impair), faux pour une fiche de lecture. */
fun estDuplicataDeCas(animalId: String?): Boolean = numeroDImport(animalId)?.let { it % 2 == 1 } == true

private val idImporte = Regex("^$PREFIXE_COPIE_EN_LIGNE.{$LONGUEUR_ID_REMISE}-\\d+-(.+)$")

/**
 * Identifiant d'un élément tel qu'il est dans le cas : celui de la fiche de l'auteur. Une fiche
 * importée (lecture ou duplicata) porte des identifiants préfixés ([prefixeCopieRemise]) ; les
 * commentaires s'accrochent toujours à l'identifiant d'origine, le même pour tous les lecteurs.
 */
fun identifiantDansLeCas(id: String): String = idImporte.matchEntire(id)?.groupValues?.get(1) ?: id

/**
 * Élément d'un cas auquel un commentaire peut s'accrocher, lu dans son contenu : la consultation
 * (date, objet) et, pour une ration ou une de ses lignes, la ration et l'aliment. Identifiants de
 * la fiche de l'auteur.
 */
data class ElementCas(
    val consultationId: String,
    val date: LocalDate?,
    val objet: String,
    val rationId: String? = null,
    val ration: String? = null,
    val aliment: String? = null
)

/**
 * Éléments d'un cas par accroche (type, identifiant) : nomme un commentaire dont l'élément n'est
 * pas à l'écran et dit quelle consultation et quelle ration afficher pour le voir. Vide si le
 * contenu ne se lit pas.
 */
fun elementsDuCas(contenu: String?): Map<Pair<String, String>, ElementCas> {
    val envelope = contenu?.let { lireEnveloppe(it, "CasEnvoye") } ?: return emptyMap()
    val noms = envelope.foods.associate { it.uuid to it.name.orEmpty() }
    val elements = mutableMapOf<Pair<String, String>, ElementCas>()
    envelope.animals.forEach { animal ->
        animal.consultations.forEach { c ->
            val consultation = ElementCas(c.uuid, c.date, c.objective)
            elements[AncreCas.CONSULTATION to c.uuid] = consultation
            c.rations.forEach { r ->
                val ration = consultation.copy(rationId = r.uuid, ration = r.name)
                elements[AncreCas.RATION to r.uuid] = ration
                r.items.forEach { l ->
                    elements[AncreCas.LIGNE to l.uuid] = ration.copy(aliment = noms[l.foodId].orEmpty())
                }
            }
        }
    }
    return elements
}

/**
 * Cas reçu prêt à être importé dans la base du destinataire : mêmes garanties qu'une copie
 * d'examen ([preparerCopieRemise] : identifiants propres au cas, aucune fiche du destinataire
 * réécrite), sans rattachement à un examen. [lecture] faux : duplicata, fiche ordinaire et
 * modifiable. [lecture] vrai : fiche de lecture, ouverte en lecture seule dans la fiche animal
 * puis retirée ; ses identifiants diffèrent de ceux du duplicata, qu'elle ne remplace jamais.
 */
fun preparerCasRecu(
    casId: String,
    contenu: String,
    alimentsConnus: Set<String>,
    referencesConnues: Set<String>,
    lecture: Boolean = false,
    /** Titre du cas : nom du duplicata d'un animal anonymisé (sinon tous s'appelleraient « Animal anonyme »). */
    titreDuCas: String? = null,
    /** Compte et espace qui importent la fiche ([numeroDansLeCas]). */
    lecteur: String? = null
): CopieRemisePreparee {
    val prete = preparerCopieRemise(
        CopieRemise(id = casId, studentUserId = "", attempt = numeroDansLeCas(lecture, lecteur), copy = contenu),
        "", "", alimentsConnus, referencesConnues
    )
    val texte = prete.json ?: return prete
    val envelope = jsonEchange.decodeFromString(ApiEnvelope.serializer(), texte)
    val titre = titreDuCas.ouNullSiVide().takeIf { !lecture }
    val animaux = envelope.animals.map { animal ->
        val nom = titre.takeIf { animal.name == NOM_ANIMAL_ANONYME } ?: animal.name
        animal.sansRattachementExamen().copy(name = nom)
    }
    return prete.copy(json = jsonEchange.encodeToString(ApiEnvelope.serializer(), envelope.copy(animals = animaux)))
}

/**
 * Vrai si le nom de [animal] reste dans un cas anonymisé que l'on renvoie, comme à l'envoi : d'après le
 * [contenu] déjà envoyé, sinon d'après le [titre] du cas (relire le cas sur le serveur marquerait ses
 * commentaires comme vus).
 */
fun nomResteDansLeCas(animal: AnimalApi, titre: String, contenu: String?): Boolean {
    val envoye = contenu?.let { lireEnveloppe(it, "CasEnvoye") }?.animals?.singleOrNull()
    if (envoye != null) return envoye.name != NOM_ANIMAL_ANONYME
    val nom = animal.name.ouNullSiVide() ?: return false
    return motsEntiers(listOf(nom)).containsMatchIn(titre)
}

/** Nom donné à l'animal d'un cas anonymisé, sauf si l'auteur garde le sien. */
const val NOM_ANIMAL_ANONYME = "Animal anonyme"

/**
 * Animal d'un cas anonymisé : nom de l'animal (sauf [garderNom] : ce n'est pas une donnée personnelle),
 * propriétaire et identifiant externe retirés, jour de naissance ramené au premier du mois (l'âge au
 * mois près reste juste, utile en croissance), et ces noms effacés de **tous** les textes de la fiche
 * (résumé, consultations, anamnèse, prescription, rations, pesées…), parcourus dans le JSON : un champ
 * texte ajouté plus tard est couvert sans y penser. Seuls les identifiants, dates et codes
 * ([cleNonTexte]) ne sont pas lus. Le reste des textes part tel qu'il est écrit : le dialogue d'envoi
 * le dit.
 */
fun anonymiserAnimal(animal: AnimalApi, garderNom: Boolean = false): AnimalApi {
    val personnels = listOf(animal.ownerName, animal.externalId.orEmpty())
    val base = animal.copy(
        name = (if (garderNom) nomSansProprietaire(animal.name, personnels) else null) ?: NOM_ANIMAL_ANONYME,
        ownerName = "anonyme",
        externalId = "anonyme",
        birthdate = animal.birthdate?.let { LocalDate(it.year, it.month, 1) }
    )
    val motif = motifDesNoms(if (garderNom) personnels else personnels + animal.name) ?: return base
    val arbre = jsonEchange.encodeToJsonElement(AnimalApi.serializer(), base)
    return jsonEchange.decodeFromJsonElement(AnimalApi.serializer(), effacerNomsJson(arbre, motif))
}

/** [nom] d'un animal sans ce qu'il contient des noms [personnels] (« Rex Durand ») ; null s'il n'en reste rien. */
fun nomSansProprietaire(nom: String, personnels: List<String>): String? =
    effacerNoms(nom, personnels).takeIf { reste -> reste.any { it.isLetterOrDigit() } }

/**
 * Clé d'un champ qui n'est pas un texte libre : identifiant, date, code. Le nom, le propriétaire et
 * l'identifiant externe ne sont écartés qu'à la racine de l'animal ([racine] : ils viennent d'y
 * être remplacés) : ailleurs, « name » est le nom d'une ration ou d'un groupe, où le nom du
 * propriétaire se retrouve souvent (« Ration Rex – Mme Dupont »).
 */
private fun cleNonTexte(cle: String, racine: Boolean): Boolean =
    cle == "uuid" || (racine && (cle == "name" || cle == "ownerName" || cle == "externalId")) ||
        cle.endsWith("Id") || cle.endsWith("Ids") || cle.endsWith("At") || cle.endsWith("date", ignoreCase = true)

/** Textes de [e] sans les noms trouvés par [motif] ; [cle] : champ qui porte [e], [racine] : champ de l'animal. */
private fun effacerNomsJson(e: JsonElement, motif: Regex, cle: String = "", racine: Boolean = true): JsonElement =
    when (e) {
        is JsonObject ->
            JsonObject(e.mapValues { (k, v) -> effacerNomsJson(v, motif, k, racine && v is JsonPrimitive) })
        is JsonArray -> JsonArray(e.map { effacerNomsJson(it, motif, cle, racine) })
        is JsonPrimitive ->
            if (e.isString && !cleNonTexte(cle, racine)) JsonPrimitive(motif.replace(e.content, NOM_EFFACE)) else e
    }

/** Civilités et formes de société laissées dans les textes (pas des noms). */
private val CIVILITES = setOf(
    "mme", "mlle", "mr", "mrs", "dr", "madame", "monsieur", "mademoiselle", "docteur", "earl", "gaec", "scea"
)

private const val NOM_EFFACE = "[…]"
private val separateursDeNoms = Regex("[\\s,;/'’-]+")

/** Mots entiers des [noms] (et les noms complets), de trois lettres ou plus, casse ignorée ; null s'il n'y en a pas. */
private fun motifDesNoms(noms: List<String>): Regex? {
    val mots = noms.flatMap { listOf(it) + it.split(separateursDeNoms) }
        .map { it.trim() }
        .filter { it.length >= 3 && it.lowercase().trimEnd('.') !in CIVILITES }
        .distinct()
        .sortedByDescending { it.length }
    return if (mots.isEmpty()) null else motsEntiers(mots)
}

/** Un des [mots], entier, casse ignorée. */
private fun motsEntiers(mots: List<String>): Regex {
    val alternatives = mots.joinToString("|") { Regex.escape(it) }
    return Regex("(?<![\\p{L}\\p{N}])($alternatives)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
}

/**
 * [texte] sans les [noms] donnés ni leurs mots de trois lettres ou plus (« Dupont » pour « Jean
 * Dupont »), en mots entiers, sans tenir compte de la casse : remplacés par « […] ».
 */
fun effacerNoms(texte: String, noms: List<String>): String =
    motifDesNoms(noms)?.replace(texte, NOM_EFFACE) ?: texte
