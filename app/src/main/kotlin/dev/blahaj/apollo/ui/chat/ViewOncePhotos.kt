package dev.blahaj.apollo.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.userMessage
import kotlinx.coroutines.launch

/**
 * Opens the view-once photos of a chat. The server gives each out a single time, so the photo has to outlive the screen when the
 * phone is turned. It stays in memory only.
 */
internal class ViewOncePhotos(private val repo: ApolloRepository) : ViewModel() {
    val opened = mutableStateListOf<Long>()
    var opening by mutableStateOf<Long?>(null)
        private set
    var photo by mutableStateOf<ByteArray?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    fun open(seq: Long) {
        // A second tap while it loads must not ask again.
        if (opening != null) return
        opening = seq
        viewModelScope.launch {
            repo.openViewOncePhoto(seq)
                .onSuccess {
                    if (seq !in opened) opened.add(seq)
                    photo = it.data
                }
                .onFailure { problem = it.userMessage() }
            opening = null
        }
    }

    fun close() {
        photo = null
    }

    fun problemShown() {
        problem = null
    }
}
