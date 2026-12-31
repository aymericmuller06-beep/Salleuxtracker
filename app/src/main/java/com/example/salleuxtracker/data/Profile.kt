package com.example.salleuxtracker.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Le prénom de l'utilisateur, partagé entre les écrans et la sauvegarde. */
class Profile(context: Context) {
    private val prefs = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
    private val _name = MutableStateFlow(prefs.getString("name", null))

    /** Affiché à l'accueil : null = jamais demandé, vide = refusé. */
    val name = _name.asStateFlow()

    fun setName(name: String) {
        _name.value = name.trim()
        prefs.edit { putString("name", name.trim()) }
    }

    /** Reprend le prénom d'une sauvegarde, sans remplacer celui déjà saisi sur ce téléphone. */
    fun restoreName(saved: String) {
        if (saved.isNotBlank() && _name.value.isNullOrBlank()) setName(saved)
    }
}
