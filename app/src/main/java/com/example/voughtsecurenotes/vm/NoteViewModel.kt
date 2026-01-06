package com.example.voughtsecurenotes.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.voughtsecurenotes.repo.NoteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NoteViewModel(
    private val repo: NoteRepository
) : ViewModel() {

    private val _notes = MutableStateFlow<List<String>>(emptyList())
    val notes: StateFlow<List<String>> = _notes
    
    private val _notesWithEncryption = MutableStateFlow<List<NoteRepository.NoteData>>(emptyList())
    val notesWithEncryption: StateFlow<List<NoteRepository.NoteData>> = _notesWithEncryption

    fun load() {
        viewModelScope.launch {
            _notes.value = repo.getNotes()
            _notesWithEncryption.value = repo.getNotesWithEncryption()
        }
    }

    fun add(text: String) {
        viewModelScope.launch {
            repo.addNote(text)
            load()
        }
    }
    
    fun delete(id: Long) {
        viewModelScope.launch {
            repo.deleteNote(id)
            load()
        }
    }
}
