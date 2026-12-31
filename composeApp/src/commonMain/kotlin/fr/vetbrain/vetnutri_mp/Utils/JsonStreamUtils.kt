package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import kotlinx.serialization.json.Json
import okio.BufferedSource

/** Écrit un export dans un fichier, au fil de l'eau quand la plateforme le permet : il peut dépasser la mémoire. */
expect fun Json.encodeEnvelopeToFile(envelope: ApiEnvelope, file: PlatformFile): Result<Unit>

/** Lit un export depuis [source], sans passer par un texte complet en mémoire quand la plateforme le permet. */
internal expect fun Json.decoderEnveloppe(source: BufferedSource): ApiEnvelope
