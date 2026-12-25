package com.castlite.phone.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castlite.phone.media.LibraryAccess
import com.castlite.phone.media.LibraryFilter
import com.castlite.phone.media.LibraryItem
import com.castlite.phone.media.MediaKind
import com.castlite.phone.media.PhoneLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryUiState(
    val kind: MediaKind = MediaKind.VIDEO,
    val access: LibraryAccess = LibraryAccess.ALL,
    val loading: Boolean = true,
    val items: List<LibraryItem> = emptyList(),
    val folder: String? = null,
    val query: String = "",
    /** In the order they were tapped, which is the order they're added to the queue. */
    val selected: List<LibraryItem> = emptyList(),
) {
    val folders: List<LibraryFilter.Folder> = LibraryFilter.folders(items)
    val shown: List<LibraryItem> = LibraryFilter.apply(items, folder, query)
}

/** The "Your phone" screen: videos, photos and music with folders, search and multi-select. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val library = PhoneLibrary(app)
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()
    private var loading: Job? = null

    /** Call when the screen opens and after the permission dialog. */
    fun refresh() = load(_state.value.kind)

    fun showKind(kind: MediaKind) {
        if (kind == _state.value.kind) return
        _state.update { it.copy(kind = kind, items = emptyList(), folder = null, loading = true) }
        load(kind)
    }

    private fun load(kind: MediaKind) {
        loading?.cancel()
        loading = viewModelScope.launch {
            val access = library.access(kind)
            val items = withContext(Dispatchers.IO) { library.list(kind) }
            _state.update {
                it.copy(access = access, items = items, loading = false, folder = it.folder?.takeIf { f -> items.any { i -> i.folder == f } })
            }
        }
    }

    fun showFolder(folder: String?) = _state.update { it.copy(folder = folder) }
    fun search(query: String) = _state.update { it.copy(query = query) }

    fun toggle(item: LibraryItem) = _state.update { s ->
        s.copy(selected = if (s.selected.any { it.key == item.key }) s.selected.filterNot { it.key == item.key } else s.selected + item)
    }

    fun clearSelection() = _state.update { it.copy(selected = emptyList()) }
}
