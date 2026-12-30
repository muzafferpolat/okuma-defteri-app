package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.AppUpdateRepository
import com.example.data.LibraryRepository
import com.example.data.UiState
import com.example.model.Book
import com.example.model.ImportedBookDraft
import com.example.ui.LibraryViewModel
import com.example.ui.UpdateViewModel
import com.example.ui.components.BookEditorSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.screens.UpdateScreen
import com.example.ui.theme.OkumaDefteriTheme
import com.example.util.ApkInstaller
import com.example.util.DateUtils
import com.example.util.InstallLaunchResult
import com.example.util.JsonBackupCodec
import com.example.util.ReportPrinter
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppTab {
    LIBRARY,
    REPORT,
    UPDATE
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OkumaDefteriTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedLibraryShell(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AuthenticatedLibraryShell(currentUserId: String) {
    val viewModel: LibraryViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = FirebaseFirestore.getInstance(
                    app.getString(R.string.firestore_database_id)
                )
                LibraryViewModel(LibraryRepository(db), currentUserId)
            }
        }
    )

    val updateViewModel: UpdateViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                UpdateViewModel(
                    repository = AppUpdateRepository(app),
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val reportPrinter = remember { ReportPrinter() }

    DisposableEffect(Unit) {
        onDispose { reportPrinter.cleanup() }
    }

    val booksState by viewModel.booksState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val reportFilter by viewModel.reportFilter.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val updateUiState by updateViewModel.uiState.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(AppTab.LIBRARY) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var editingBook by remember { mutableStateOf<Book?>(null) }
    var bookToDelete by remember { mutableStateOf<Book?>(null) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var pendingImportDrafts by remember { mutableStateOf<List<ImportedBookDraft>?>(null) }

    val allBooks = (booksState as? UiState.Success)?.data.orEmpty()
    val reportBooks = remember(allBooks, reportFilter) {
        viewModel.filterForReport(allBooks, reportFilter)
    }

    // Zero-permission SAF Export JSON backup
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        val json = JsonBackupCodec.encodeBooks(allBooks)
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(json.toByteArray(Charsets.UTF_8))
                        } != null
                    } catch (_: Exception) {
                        false
                    }
                }
                snackbarHostState.showSnackbar(
                    context.getString(
                        if (ok) R.string.backup_export_success else R.string.backup_export_error
                    )
                )
            }
        }
    }

    // Zero-permission SAF Import JSON backup
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    try {
                        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        } ?: return@withContext null
                        JsonBackupCodec.decodeBooks(raw)
                    } catch (_: Exception) {
                        null
                    }
                }
                when {
                    decoded == null -> snackbarHostState.showSnackbar(
                        context.getString(R.string.backup_import_error)
                    )
                    decoded.isEmpty() -> snackbarHostState.showSnackbar(
                        context.getString(R.string.backup_import_empty)
                    )
                    else -> pendingImportDrafts = decoded
                }
            }
        }
    }

    var pendingInstallApk by remember { mutableStateOf<java.io.File?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val apkFile = pendingInstallApk ?: updateUiState.downloadedApk
        if (apkFile != null && ApkInstaller.canInstallPackages(context)) {
            pendingInstallApk = null
            val result = ApkInstaller.launchInstaller(context, apkFile)
            if (result is InstallLaunchResult.Failed) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.update_install_failed)
                    )
                }
            }
        }
    }

    val startApkInstall: (java.io.File) -> Unit = { apkFile ->
        when (ApkInstaller.launchInstaller(context, apkFile)) {
            InstallLaunchResult.Launched -> {
                pendingInstallApk = null
            }
            InstallLaunchResult.NeedsUnknownSourcesPermission -> {
                pendingInstallApk = apkFile
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.update_permission_needed)
                    )
                }
                try {
                    unknownSourcesLauncher.launch(
                        ApkInstaller.createUnknownSourcesSettingsIntent(context)
                    )
                } catch (_: Exception) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.update_install_failed)
                        )
                    }
                }
            }
            InstallLaunchResult.Failed -> {
                pendingInstallApk = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.update_install_failed)
                    )
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NavigationBarItem(
                            selected = activeTab == AppTab.LIBRARY,
                            onClick = { activeTab = AppTab.LIBRARY },
                            icon = {
                                Icon(
                                    imageVector = if (activeTab == AppTab.LIBRARY) {
                                        Icons.Rounded.AutoStories
                                    } else {
                                        Icons.Outlined.AutoStories
                                    },
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_library)) },
                            modifier = Modifier.testTag("nav_library_tab")
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.REPORT,
                            onClick = { activeTab = AppTab.REPORT },
                            icon = {
                                Icon(
                                    imageVector = if (activeTab == AppTab.REPORT) {
                                        Icons.Rounded.Description
                                    } else {
                                        Icons.Outlined.Description
                                    },
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_report)) },
                            modifier = Modifier.testTag("nav_report_tab")
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.UPDATE,
                            onClick = { activeTab = AppTab.UPDATE },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (updateUiState.hasUpdate) {
                                            Badge()
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (activeTab == AppTab.UPDATE) {
                                            Icons.Rounded.SystemUpdate
                                        } else {
                                            Icons.Outlined.SystemUpdate
                                        },
                                        contentDescription = null
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_update)) },
                            modifier = Modifier.testTag("nav_update_tab")
                        )
                    }
                }
            },
            floatingActionButton = {
                if (activeTab == AppTab.LIBRARY) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingBook = null
                            showEditorSheet = true
                        },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.add_book_fab)) },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.testTag("add_book_fab")
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NavigationRailItem(
                            selected = activeTab == AppTab.LIBRARY,
                            onClick = { activeTab = AppTab.LIBRARY },
                            icon = {
                                Icon(
                                    imageVector = if (activeTab == AppTab.LIBRARY) {
                                        Icons.Rounded.AutoStories
                                    } else {
                                        Icons.Outlined.AutoStories
                                    },
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_library)) },
                            modifier = Modifier.testTag("rail_library_tab")
                        )
                        NavigationRailItem(
                            selected = activeTab == AppTab.REPORT,
                            onClick = { activeTab = AppTab.REPORT },
                            icon = {
                                Icon(
                                    imageVector = if (activeTab == AppTab.REPORT) {
                                        Icons.Rounded.Description
                                    } else {
                                        Icons.Outlined.Description
                                    },
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_report)) },
                            modifier = Modifier.testTag("rail_report_tab")
                        )
                        NavigationRailItem(
                            selected = activeTab == AppTab.UPDATE,
                            onClick = { activeTab = AppTab.UPDATE },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (updateUiState.hasUpdate) {
                                            Badge()
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (activeTab == AppTab.UPDATE) {
                                            Icons.Rounded.SystemUpdate
                                        } else {
                                            Icons.Outlined.SystemUpdate
                                        },
                                        contentDescription = null
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_update)) },
                            modifier = Modifier.testTag("rail_update_tab")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (activeTab) {
                        AppTab.LIBRARY -> {
                            LibraryScreen(
                                booksState = booksState,
                                searchQuery = searchQuery,
                                studentName = reportFilter.studentNameDraft,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onEditBook = { book ->
                                    editingBook = book
                                    showEditorSheet = true
                                },
                                onDeleteBook = { book ->
                                    bookToDelete = book
                                },
                                onExportBackup = {
                                    exportLauncher.launch("okuma-defteri-yedek-${DateUtils.todayIsoDate()}.json")
                                },
                                onImportBackup = {
                                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onSignOutClick = { showSignOutDialog = true }
                            )
                        }

                        AppTab.REPORT -> {
                            ReportScreen(
                                filteredBooks = reportBooks,
                                filterState = reportFilter,
                                onScopeChange = viewModel::updateReportScope,
                                onStartDateChange = viewModel::updateReportStartDate,
                                onEndDateChange = viewModel::updateReportEndDate,
                                onSortOrderChange = viewModel::updateReportSortOrder,
                                onStudentNameChange = viewModel::updateStudentNameDraft,
                                onSaveStudentName = {
                                    viewModel.saveStudentName { ok ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(
                                                    if (ok) R.string.report_student_saved
                                                    else R.string.error_generic
                                                )
                                            )
                                        }
                                    }
                                },
                                onPrintReport = { periodText ->
                                    if (reportBooks.isEmpty()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.report_no_books_toast)
                                            )
                                        }
                                    } else {
                                        reportPrinter.printReport(
                                            context = context,
                                            jobName = context.getString(R.string.report_print_job_name),
                                            studentName = reportFilter.studentNameDraft.trim(),
                                            periodText = periodText,
                                            reportDateText = DateUtils.formatDateTr(DateUtils.todayIsoDate()),
                                            books = reportBooks,
                                            onError = {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        context.getString(R.string.report_print_error)
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            )
                        }

                        AppTab.UPDATE -> {
                            UpdateScreen(
                                uiState = updateUiState,
                                onCheckForUpdates = updateViewModel::checkForUpdates,
                                onUpdateClick = { rawUrl, targetVersionCode ->
                                    val url = rawUrl.trim()
                                    if (!url.startsWith("https://")) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.update_url_missing)
                                            )
                                        }
                                    } else {
                                        updateViewModel.downloadAndPrepareInstall(
                                            apkUrl = url,
                                            targetVersionCode = targetVersionCode,
                                            onReadyToInstall = startApkInstall,
                                            onDownloadError = {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        context.getString(R.string.update_download_failed)
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditorSheet) {
        BookEditorSheet(
            editingBook = editingBook,
            isSaving = isSaving,
            onDismiss = {
                showEditorSheet = false
                editingBook = null
            },
            onSave = { title, pages, readDate, notes ->
                val target = editingBook
                if (target == null) {
                    viewModel.addBook(title, pages, readDate, notes) { result ->
                        scope.launch {
                            if (result.isSuccess) {
                                showEditorSheet = false
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.book_added_msg)
                                )
                            } else {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.error_save_book)
                                )
                            }
                        }
                    }
                } else {
                    viewModel.updateBook(target.id, title, pages, readDate, notes) { result ->
                        scope.launch {
                            if (result.isSuccess) {
                                showEditorSheet = false
                                editingBook = null
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.book_updated_msg)
                                )
                            } else {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.error_update_book)
                                )
                            }
                        }
                    }
                }
            }
        )
    }

    bookToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.delete_confirm_message, target.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        bookToDelete = null
                        viewModel.deleteBook(target.id) { result ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(
                                        if (result.isSuccess) R.string.book_deleted_msg
                                        else R.string.error_delete_book
                                    )
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_delete_book_button")
                ) {
                    Text(
                        text = stringResource(R.string.delete_button),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { bookToDelete = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    pendingImportDrafts?.let { drafts ->
        AlertDialog(
            onDismissRequest = { pendingImportDrafts = null },
            title = { Text(stringResource(R.string.backup_import_confirm_title)) },
            text = {
                Text(stringResource(R.string.backup_import_confirm_msg, drafts.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportDrafts = null
                        viewModel.importBooks(drafts) { result ->
                            scope.launch {
                                val count = result.getOrNull()
                                snackbarHostState.showSnackbar(
                                    if (count != null) {
                                        context.getString(R.string.backup_import_success, count)
                                    } else {
                                        context.getString(R.string.error_generic)
                                    }
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_import_backup_button")
                ) {
                    Text(stringResource(R.string.backup_import_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportDrafts = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            text = { Text(stringResource(R.string.sign_out_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        signOut(credentialManager = credentialManager, scope = scope)
                    },
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text(
                        text = stringResource(R.string.sign_out),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}
