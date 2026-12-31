package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Caméra qui lit un code QR ; [onClose] si elle ne peut pas servir (toujours, dans la version web). Sur ordinateur, un
 * message la remplace.
 */
@Composable
expect fun QRCodeScannerView(
    onCodeScanned: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
)
