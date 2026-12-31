package fr.vetbrain.vetnutri_mp.Theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.vector.ImageVector

/** Icônes de l'application, par leur rôle à l'écran. */
object AppIcons {
    // Navigation et actions générales
    val Add: ImageVector = Icons.Default.Add
    val ArrowBack: ImageVector = Icons.AutoMirrored.Filled.ArrowBack
    val Check: ImageVector = Icons.Default.Check
    val Close: ImageVector = Icons.Default.Close
    val ContentCopy: ImageVector = Icons.Default.ContentCopy
    val DateRange: ImageVector = Icons.Default.DateRange
    val Delete: ImageVector = Icons.Default.Delete
    val Edit: ImageVector = Icons.Default.Edit
    val Info: ImageVector = Icons.Default.Info
    val Search: ImageVector = Icons.Default.Search
    val Settings: ImageVector = Icons.Default.Settings
    val ViewList: ImageVector = Icons.AutoMirrored.Default.List
    val Warning: ImageVector = Icons.Default.Warning
    val Analytics: ImageVector = Icons.Default.Analytics
    val GridOn: ImageVector = Icons.Default.GridOn
    val Fabrication: ImageVector = Icons.Default.Factory

    // Icônes spécifiques à l'application
    val Ration: ImageVector = Icons.AutoMirrored.Default.List
    val Weight: ImageVector = Icons.Default.Star
    val Library: ImageVector = Icons.Default.Info
    val Analysis: ImageVector = Icons.AutoMirrored.Default.List
}
