package com.example.data

import com.example.model.Book
import com.example.model.ImportedBookDraft
import com.example.model.UserProfile
import com.example.util.DateUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LibraryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireMatchingUser(expectedUserId: String): String {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Devam etmek için Google ile giriş yapmalısınız.")
        check(currentUid == expectedUserId) { "Oturum değişti; işlem iptal edildi." }
        return currentUid
    }

    fun observeBooks(userId: String): Flow<List<Book>> = flow {
        val path = "users/$userId/books"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("books")
                .orderBy("readDate", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Book::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users")
                .document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addBook(
        userId: String,
        title: String,
        pages: Long,
        readDate: String,
        notes: String?
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanNotes = notes?.trim().orEmpty()
        var docPath = "users/$userId/books"
        return try {
            val uid = requireMatchingUser(userId)
            require(cleanTitle.length in 1..150) { "Kitap adı 1 ile 150 karakter arasında olmalıdır." }
            require(pages in 1L..50000L) { "Sayfa sayısı 1 ile 50.000 arasında olmalıdır." }
            require(DateUtils.isValidIsoDate(readDate)) { "Geçerli bir tarih seçilmelidir." }
            require(cleanNotes.length <= 300) { "Not en fazla 300 karakter olabilir." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("books")
                .document()
            docPath = docRef.path

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "title" to cleanTitle,
                "pages" to pages,
                "readDate" to readDate,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanNotes.isNotEmpty()) {
                payload["notes"] = cleanNotes
            }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBook(
        userId: String,
        bookId: String,
        title: String,
        pages: Long,
        readDate: String,
        notes: String?
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanNotes = notes?.trim().orEmpty()
        var docPath = "users/$userId/books/$bookId"
        return try {
            val uid = requireMatchingUser(userId)
            require(bookId.isNotBlank()) { "Güncellenecek kitap kimliği bulunamadı." }
            require(cleanTitle.length in 1..150) { "Kitap adı 1 ile 150 karakter arasında olmalıdır." }
            require(pages in 1L..50000L) { "Sayfa sayısı 1 ile 50.000 arasında olmalıdır." }
            require(DateUtils.isValidIsoDate(readDate)) { "Geçerli bir tarih seçilmelidir." }
            require(cleanNotes.length <= 300) { "Not en fazla 300 karakter olabilir." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("books")
                .document(bookId)
            docPath = docRef.path

            val updates = mapOf<String, Any>(
                "title" to cleanTitle,
                "pages" to pages,
                "readDate" to readDate,
                "notes" to cleanNotes,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBook(userId: String, bookId: String): Result<Unit> {
        var docPath = "users/$userId/books/$bookId"
        return try {
            val uid = requireMatchingUser(userId)
            require(bookId.isNotBlank()) { "Silinecek kitap kimliği bulunamadı." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("books")
                .document(bookId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveStudentName(userId: String, studentName: String): Result<Unit> {
        val cleanName = studentName.trim()
        val docPath = "users/$userId"
        return try {
            val uid = requireMatchingUser(userId)
            require(cleanName.length <= 100) { "Öğrenci adı en fazla 100 karakter olabilir." }
            val docRef = db.collection("users").document(uid)
            try {
                docRef.update(
                    mapOf(
                        "studentName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    docRef.set(
                        mapOf(
                            "userId" to uid,
                            "studentName" to cleanName,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun importBooks(userId: String, drafts: List<ImportedBookDraft>): Result<Int> {
        val path = "users/$userId/books"
        return try {
            val uid = requireMatchingUser(userId)
            val collectionRef = db.collection("users").document(uid).collection("books")
            var importedCount = 0
            drafts.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { draft ->
                    val docRef = collectionRef.document()
                    val payload = mutableMapOf<String, Any>(
                        "userId" to uid,
                        "title" to draft.title.trim().take(150),
                        "pages" to draft.pages.coerceIn(1L, 50000L),
                        "readDate" to draft.readDate,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val cleanNote = draft.notes?.trim().orEmpty().take(300)
                    if (cleanNote.isNotEmpty()) {
                        payload["notes"] = cleanNote
                    }
                    batch.set(docRef, payload)
                    importedCount++
                }
                batch.commit().await()
            }
            Result.success(importedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
