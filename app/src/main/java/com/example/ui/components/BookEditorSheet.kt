package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Book
import com.example.util.DateUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookEditorSheet(
    editingBook: Book?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, pages: Long, readDate: String, notes: String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(editingBook) { mutableStateOf(editingBook?.title.orEmpty()) }
    var pagesText by remember(editingBook) {
        mutableStateOf(editingBook?.pages?.toString().orEmpty())
    }
    var readDate by remember(editingBook) {
        mutableStateOf(editingBook?.readDate?.ifBlank { DateUtils.todayIsoDate() } ?: DateUtils.todayIsoDate())
    }
    var notes by remember(editingBook) { mutableStateOf(editingBook?.notes.orEmpty()) }

    var titleError by remember { mutableStateOf<String?>(null) }
    var pagesError by remember { mutableStateOf<String?>(null) }
    var notesError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val errTitle = stringResource(R.string.validation_title_required)
    val errPages = stringResource(R.string.validation_pages_invalid)
    val errNotes = stringResource(R.string.validation_notes_too_long)

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(
                    if (editingBook == null) R.string.editor_add_title else R.string.editor_edit_title
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = title,
                onValueChange = {
                    if (it.length <= 150) {
                        title = it
                        titleError = null
                    }
                },
                label = { Text(stringResource(R.string.field_book_title)) },
                placeholder = { Text(stringResource(R.string.field_book_title_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null
                    )
                },
                isError = titleError != null,
                supportingText = titleError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("book_title_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = pagesText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(5)
                        pagesText = digits
                        pagesError = null
                    },
                    label = { Text(stringResource(R.string.field_pages)) },
                    placeholder = { Text(stringResource(R.string.field_pages_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.MenuBook,
                            contentDescription = null
                        )
                    },
                    isError = pagesError != null,
                    supportingText = pagesError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("book_pages_input")
                )

                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 8.dp)
                        .height(56.dp)
                        .testTag("book_date_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = stringResource(R.string.pick_date_cd),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = DateUtils.formatDateTr(readDate),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = {
                    if (it.length <= 300) {
                        notes = it
                        notesError = null
                    }
                },
                label = { Text(stringResource(R.string.field_notes)) },
                placeholder = { Text(stringResource(R.string.field_notes_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Notes,
                        contentDescription = null
                    )
                },
                isError = notesError != null,
                supportingText = {
                    Text(notesError ?: "${notes.length}/300")
                },
                minLines = 2,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("book_notes_input")
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("cancel_book_button")
                ) {
                    Text(stringResource(R.string.cancel_button))
                }

                Button(
                    onClick = {
                        val trimmedTitle = title.trim()
                        val parsedPages = pagesText.toLongOrNull()
                        val trimmedNotes = notes.trim()

                        var valid = true
                        if (trimmedTitle.isEmpty() || trimmedTitle.length > 150) {
                            titleError = errTitle
                            valid = false
                        }
                        if (parsedPages == null || parsedPages !in 1L..50000L) {
                            pagesError = errPages
                            valid = false
                        }
                        if (trimmedNotes.length > 300) {
                            notesError = errNotes
                            valid = false
                        }
                        if (valid && parsedPages != null) {
                            onSave(
                                trimmedTitle,
                                parsedPages,
                                readDate,
                                trimmedNotes.ifBlank { null }
                            )
                        }
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_book_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            stringResource(
                                if (editingBook == null) R.string.save_button
                                else R.string.save_changes_button
                            )
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        IsoDatePickerDialog(
            initialIsoDate = readDate,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                readDate = picked
                showDatePicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoDatePickerDialog(
    initialIsoDate: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val initialMillis = remember(initialIsoDate) {
        DateUtils.isoToUtcMillis(initialIsoDate) ?: System.currentTimeMillis()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        onConfirm(DateUtils.utcMillisToIso(millis))
                    } else {
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("date_picker_confirm_button")
            ) {
                Text(stringResource(R.string.ok_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel_button))
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}
