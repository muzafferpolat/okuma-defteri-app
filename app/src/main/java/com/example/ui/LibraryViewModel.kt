package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LibraryRepository
import com.example.data.UiState
import com.example.model.Book
import com.example.model.ImportedBookDraft
import com.example.model.ReportScope
import com.example.model.SortOrder
import com.example.model.UserProfile
import com.example.util.DateUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReportFilterState(
    val scope: ReportScope = ReportScope.ALL,
    val startDate: String = DateUtils.startOfMonthIsoDate(),
    val endDate: String = DateUtils.todayIsoDate(),
    val sortOrder: SortOrder = SortOrder.ASCENDING,
    val studentNameDraft: String = "",
    val hasSyncedStudentName: Boolean = false
) {
    val isInvalidRange: Boolean
        get() = scope == ReportScope.DATE_RANGE && startDate > endDate
}

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val currentUserId: String
) : ViewModel() {

    val booksState: StateFlow<UiState<List<Book>>> = repository.observeBooks(currentUserId)
        .map<List<Book>, UiState<List<Book>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing books", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Kitaplar yüklenemedi."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _reportFilter = MutableStateFlow(ReportFilterState())
    val reportFilter: StateFlow<ReportFilterState> = _reportFilter.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeUserProfile(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing profile", firestoreError ?: error)
                }
                .collect { profile: UserProfile? ->
                    if (profile != null) {
                        _reportFilter.update { state ->
                            if (!state.hasSyncedStudentName) {
                                state.copy(
                                    studentNameDraft = profile.studentName,
                                    hasSyncedStudentName = true
                                )
                            } else {
                                state
                            }
                        }
                    }
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateReportScope(scope: ReportScope) {
        _reportFilter.update { it.copy(scope = scope) }
    }

    fun updateReportStartDate(isoDate: String) {
        _reportFilter.update { it.copy(startDate = isoDate) }
    }

    fun updateReportEndDate(isoDate: String) {
        _reportFilter.update { it.copy(endDate = isoDate) }
    }

    fun updateReportSortOrder(order: SortOrder) {
        _reportFilter.update { it.copy(sortOrder = order) }
    }

    fun updateStudentNameDraft(name: String) {
        _reportFilter.update { it.copy(studentNameDraft = name.take(100)) }
    }

    fun saveStudentName(onResult: (Boolean) -> Unit) {
        val currentName = _reportFilter.value.studentNameDraft.trim()
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveStudentName(currentUserId, currentName)
            _isSaving.value = false
            onResult(result.isSuccess)
        }
    }

    fun addBook(
        title: String,
        pages: Long,
        readDate: String,
        notes: String?,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.addBook(currentUserId, title, pages, readDate, notes)
            _isSaving.value = false
            onResult(result)
        }
    }

    fun updateBook(
        bookId: String,
        title: String,
        pages: Long,
        readDate: String,
        notes: String?,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateBook(currentUserId, bookId, title, pages, readDate, notes)
            _isSaving.value = false
            onResult(result)
        }
    }

    fun deleteBook(bookId: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteBook(currentUserId, bookId)
            _isSaving.value = false
            onResult(result)
        }
    }

    fun importBooks(drafts: List<ImportedBookDraft>, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.importBooks(currentUserId, drafts)
            _isSaving.value = false
            onResult(result)
        }
    }

    fun filterForReport(books: List<Book>, filter: ReportFilterState): List<Book> {
        if (filter.isInvalidRange) return emptyList()
        val scoped = when (filter.scope) {
            ReportScope.ALL -> books
            ReportScope.DATE_RANGE -> books.filter { book ->
                book.readDate in filter.startDate..filter.endDate
            }
        }
        return when (filter.sortOrder) {
            SortOrder.ASCENDING -> scoped.sortedWith(compareBy<Book> { it.readDate }.thenBy { it.title.lowercase() })
            SortOrder.DESCENDING -> scoped.sortedWith(compareByDescending<Book> { it.readDate }.thenBy { it.title.lowercase() })
        }
    }

    private companion object {
        const val TAG = "LibraryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
