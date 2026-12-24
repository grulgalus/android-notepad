package cz.notepad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Lang { var cs by mutableStateOf(false) }

// English is the default; Czech is chosen in Settings.
fun tr(en: String, cs: String): String = if (Lang.cs) cs else en
