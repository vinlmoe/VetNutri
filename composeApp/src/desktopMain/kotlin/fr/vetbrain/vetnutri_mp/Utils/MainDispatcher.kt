package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing

internal actual val dispatcherInterface: CoroutineDispatcher get() = Dispatchers.Swing
