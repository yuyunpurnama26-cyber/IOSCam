package com.example.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.MediaEntity
import com.example.data.MediaRepository
import com.example.model.GalleryFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MediaRepository(
        application,
        AppDatabase.getInstance(application).mediaDao()
    )

    private val _selectedFilter = MutableStateFlow(GalleryFilter.ALL)
    val selectedFilter: StateFlow<GalleryFilter> = _selectedFilter.asStateFlow()

    private val _selectedMediaId = MutableStateFlow<Long?>(null)
    val selectedMediaId: StateFlow<Long?> = _selectedMediaId.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    val mediaItems: StateFlow<List<MediaEntity>> = combine(
        repository.allMedia,
        _selectedFilter
    ) { items, filter ->
        when (filter) {
            GalleryFilter.ALL -> items
            GalleryFilter.LIVE -> items.filter { it.type == com.example.model.MediaType.LIVE_PHOTO }
            GalleryFilter.PHOTO -> items.filter { !it.type.isVideoOnly }
            GalleryFilter.VIDEO -> items.filter { it.type.isVideoOnly }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allItems: StateFlow<List<MediaEntity>> = repository.allMedia.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun setFilter(filter: GalleryFilter) {
        _selectedFilter.value = filter
    }

    fun openViewer(mediaId: Long) {
        _selectedMediaId.value = mediaId
    }

    fun closeViewer() {
        _selectedMediaId.value = null
    }

    fun deleteItem(entry: MediaEntity) {
        viewModelScope.launch {
            repository.deleteEntry(entry)
            if (_selectedMediaId.value == entry.id) {
                _selectedMediaId.value = null
            }
            _feedbackMessage.value = "Media dihapus"
        }
    }

    fun exportToDeviceGallery(entry: MediaEntity) {
        viewModelScope.launch {
            val result = repository.exportToDeviceGallery(entry)
            _feedbackMessage.value = if (result.isSuccess) {
                "Disimpan ke galeri perangkat"
            } else {
                "Gagal menyimpan ke perangkat"
            }
        }
    }

    fun createShareIntent(entry: MediaEntity): Intent? {
        return repository.createShareIntent(entry)
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}
