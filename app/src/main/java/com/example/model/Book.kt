package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class Book(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val pages: Long = 0L,
    val readDate: String = "",
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studentName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class ImportedBookDraft(
    val title: String,
    val pages: Long,
    val readDate: String,
    val notes: String? = null
)

enum class ReportScope {
    ALL,
    DATE_RANGE
}

enum class SortOrder {
    ASCENDING,
    DESCENDING
}
