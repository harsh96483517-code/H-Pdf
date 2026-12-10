// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import android.widget.Toast
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.BackupDebugHooks
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.ReadingLayout
import com.gitlab.mudlej.MjPdfReader.data.resolveReadingLayout
import com.gitlab.mudlej.MjPdfReader.data.AutoBackupScheduler
import com.gitlab.mudlej.MjPdfReader.data.BackupData
import com.gitlab.mudlej.MjPdfReader.data.BackupException
import com.gitlab.mudlej.MjPdfReader.data.BackupExportOptions
import com.gitlab.mudlej.MjPdfReader.data.BackupFolder
import com.gitlab.mudlej.MjPdfReader.data.BackupImportPipeline
import com.gitlab.mudlej.MjPdfReader.data.BackupManager
import com.gitlab.mudlej.MjPdfReader.data.HistoryCleaner
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationJournal
import com.gitlab.mudlej.MjPdfReader.data.signature.SignatureStore
import com.gitlab.mudlej.MjPdfReader.data.translation.DictionaryInstaller
import com.gitlab.mudlej.MjPdfReader.data.translation.DictionaryStore
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogProgressBinding
import com.gitlab.mudlej.MjPdfReader.core.ui.confirmDialog
import com.gitlab.mudlej.MjPdfReader.core.ui.destructiveDialogBuilder
import com.gitlab.mudlej.MjPdfReader.ui.home.CoverCache
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class SettingsFragment : PreferenceFragmentCompat() {

    interface Navigation {
        fun onSettingsPageSelected(page: SettingsPage)
    }

    private var navigation: Navigation? = null
    private lateinit var preferenceFactory: SettingsPreferenceFactory
    private lateinit var appPreferences: Preferences
    private var searchQuery = ""
    private val rowBases = mutableMapOf<String, RowBase>()
    private var appliedOverrides: Map<String, Int> = emptyMap()
    private var pendingExportToFolder = false
    private var pendingAutoBackupEnable = false
    private var exportOptions = BackupExportOptions(
        includeSettings = true,
        includeHistory = true,
        includePasswords = false,
    )
    private val backupManager by lazy {
        val appContext = requireContext().applicationContext
        BackupManager(appContext, PdfRepository(AppDatabase.getInstance(appContext)))
    }
    private val historyCleaner by lazy {
        val appContext = requireContext().applicationContext
        HistoryCleaner(
            appContext,
            PdfRepository(AppDatabase.getInstance(appContext)),
            AnnotationJournal(appContext),
            SignatureStore(appContext),
            CoverCache.getInstance(appContext),
        )
    }
    private val backupFolderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onBackupFolderPicked(uri)
        } else {
            onBackupFolderNotPicked()
        }
    }
    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runBackupImport(uri)
        }
    }

    private val page: SettingsPage?
        get() = arguments?.getString(ARG_PAGE)?.let(SettingsPage::valueOf)

    override fun onAttach(context: Context) {
        super.onAttach(context)
        navigation = context as? Navigation
    }

    override fun onDetach() {
        navigation = null
        super.onDetach()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        searchQuery = arguments?.getString(ARG_SEARCH_QUERY).orEmpty()
        if (savedInstanceState != null) {
            exportOptions = BackupExportOptions(
                includeSettings = savedInstanceState.getBoolean(STATE_EXPORT_SETTINGS, true),
                includeHistory = savedInstanceState.getBoolean(STATE_EXPORT_HISTORY, true),
                includePasswords = savedInstanceState.getBoolean(STATE_EXPORT_PASSWORDS, false),
            )
            pendingExportToFolder = savedInstanceState.getBoolean(STATE_EXPORT_PENDING, false)
            pendingAutoBackupEnable = savedInstanceState.getBoolean(STATE_AUTO_BACKUP_PENDING, false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_EXPORT_SETTINGS, exportOptions.includeSettings)
        outState.putBoolean(STATE_EXPORT_HISTORY, exportOptions.includeHistory)
        outState.putBoolean(STATE_EXPORT_PASSWORDS, exportOptions.includePasswords)
        outState.putBoolean(STATE_EXPORT_PENDING, pendingExportToFolder)
        outState.putBoolean(STATE_AUTO_BACKUP_PENDING, pendingAutoBackupEnable)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        (childFragmentManager.findFragmentByTag(AUTO_BACKUP_TIME_PICKER_TAG) as? MaterialTimePicker)
            ?.let(::bindAutoBackupTimePicker)
        if (preferenceFactory.translationAppsChanged()) {
            rebuildPreferences()
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        appPreferences = Preferences(requireNotNull(preferenceManager.sharedPreferences))
        preferenceFactory = SettingsPreferenceFactory(this, appPreferences)
        rebuildPreferences()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val key = arguments?.getString(ARG_OPEN_PREFERENCE) ?: return
        arguments?.remove(ARG_OPEN_PREFERENCE)
        if (savedInstanceState != null) {
            return
        }
        scrollToPreference(key)
        listView.post {
            if (isAdded) {
                findPreference<Preference>(key)?.let { it.onPreferenceClickListener?.onPreferenceClick(it) }
            }
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery = query
        if (isAdded && ::preferenceFactory.isInitialized && page == null) {
            rebuildPreferences(keepScrollPosition = false)
        }
    }

    fun refreshPreferences() = rebuildPreferences()

    fun refreshPreferencesAfterChange() {
        listView.post {
            if (isAdded) {
                refreshReadingLayoutOverrides()
            }
        }
    }

    private fun refreshReadingLayoutOverrides() {
        val overridden = resolveReadingLayout(appPreferences).overridden
        (appliedOverrides.keys + overridden.keys).forEach { key ->
            if (appliedOverrides[key] == overridden[key]) {
                return@forEach
            }
            val preference = findPreference<Preference>(key) ?: return@forEach
            val base = rowBases[key] ?: return@forEach
            preference.isEnabled = base.enabled
            preference.summary = base.summary
            overridden[key]?.let { reasonRes -> markOverridden(preference, reasonRes) }
        }
        appliedOverrides = overridden
    }

    private fun rebuildPreferences(keepScrollPosition: Boolean = true) {
        val list = view?.let { listView }
        val scrollState = if (keepScrollPosition) list?.layoutManager?.onSaveInstanceState() else null
        val screen = preferenceManager.createPreferenceScreen(requireContext())
        val currentPage = page
        val layout = resolveReadingLayout(appPreferences)
        rowBases.clear()
        appliedOverrides = layout.overridden
        if (currentPage == null) {
            buildRootScreen(screen, layout)
        } else {
            buildPageScreen(screen, currentPage, layout)
        }
        preferenceScreen = screen
        if (list != null && scrollState != null) {
            list.post { list.layoutManager?.onRestoreInstanceState(scrollState) }
        }
    }

    private fun buildRootScreen(screen: PreferenceScreen, layout: ReadingLayout) {
        val query = searchQuery.trim()
        if (query.isBlank()) {
            SettingsPage.entries.groupBy { it.group }.values.forEachIndexed { index, pages ->
                val target = if (index == 0) screen else untitledSection(screen)
                pages.forEach { page -> target.addPreference(preferenceFactory.navigationPreference(page, ::selectPage)) }
            }
            return
        }

        val results = preferenceFactory.entries()
            .filter { it.matches(requireContext(), query) }
            .map { entry -> entry.createPreference(preferenceFactory, getString(entry.page.titleRes)) }
            .filter { preference -> preference.isVisible }
        if (results.isEmpty()) {
            screen.addPreference(preferenceFactory.noSearchResultsPreference())
            return
        }

        results.forEach { preference ->
            applyReadingLayoutOverride(preference, layout)
            screen.addPreference(preference)
        }
    }

    private fun buildPageScreen(screen: PreferenceScreen, page: SettingsPage, layout: ReadingLayout) {
        var target: PreferenceGroup = screen
        var currentSection: Int? = null
        var emittedAny = false
        groupBySection(preferenceFactory.entriesFor(page)).forEach { (section, entries) ->
            entries.forEach entryLoop@ { entry ->
                val preference = entry.createPreference(preferenceFactory, breadcrumb = null)
                if (!preference.isVisible) {
                    return@entryLoop
                }
                if (!emittedAny || section != currentSection) {
                    emittedAny = true
                    currentSection = section
                    target = section?.let { sectionRes ->
                        PreferenceCategory(requireContext()).apply {
                            setTitle(sectionRes)
                            isIconSpaceReserved = false
                            screen.addPreference(this)
                        }
                    } ?: screen
                }
                applyReadingLayoutOverride(preference, layout)
                target.addPreference(preference)
            }
        }
    }

    private fun untitledSection(screen: PreferenceScreen): PreferenceGroup {
        return PreferenceCategory(requireContext()).apply {
            isIconSpaceReserved = false
            screen.addPreference(this)
        }
    }

    private fun applyReadingLayoutOverride(preference: Preference, layout: ReadingLayout) {
        preference.key?.let { key -> rowBases.getOrPut(key) { RowBase(preference.isEnabled, preference.summary) } }
        layout.overridden[preference.key]?.let { reasonRes -> markOverridden(preference, reasonRes) }
    }

    private fun markOverridden(preference: Preference, reasonRes: Int) {
        preference.isEnabled = false
        val reason = getString(R.string.overridden_by, getString(reasonRes))
        preference.summary = mergeOverrideSummary(preference.summary, reason)
    }

    private class RowBase(val enabled: Boolean, val summary: CharSequence?)

    private fun selectPage(page: SettingsPage) {
        navigation?.onSettingsPageSelected(page)
    }

    fun startBackupExport() {
        showBackupExportOptionsDialog(requireContext()) { options ->
            exportOptions = options
            runBackupExport()
        }
    }

    fun startPickBackupFolder(): Boolean {
        val initialUri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:Documents")
        return backupFolderPickerLauncher.launchPicker(initialUri) {
            pendingExportToFolder = false
            pendingAutoBackupEnable = false
            toast(requireContext(), R.string.toast_pick_file_error, Toast.LENGTH_LONG)
        }
    }

    private fun onBackupFolderNotPicked() {
        pendingExportToFolder = false
        if (pendingAutoBackupEnable) {
            pendingAutoBackupEnable = false
            appPreferences.setAutoBackupEnabled(false)
            rebuildPreferences()
        }
    }

    private fun onBackupFolderPicked(uri: android.net.Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { requireContext().contentResolver.takePersistableUriPermission(uri, flags) }
        appPreferences.setBackupFolderTreeUri(uri.toString())
        rebuildPreferences()
        if (pendingExportToFolder) {
            pendingExportToFolder = false
            runBackupExport()
        }
        if (pendingAutoBackupEnable) {
            pendingAutoBackupEnable = false
            enableAutoBackup()
        }
    }

    fun onAutoBackupToggled(enabled: Boolean): Boolean {
        if (!enabled) {
            pendingAutoBackupEnable = false
            AutoBackupScheduler.cancel(requireContext())
            return true
        }
        if (appPreferences.getBackupFolderTreeUri() == null) {
            pendingAutoBackupEnable = true
            return startPickBackupFolder()
        }
        enableAutoBackup()
        return true
    }

    private fun enableAutoBackup() {
        appPreferences.setAutoBackupEnabledAt(System.currentTimeMillis())
        AutoBackupScheduler.schedule(
            requireContext(),
            appPreferences.getAutoBackupHour(),
            appPreferences.getAutoBackupMinute(),
        )
        startPickAutoBackupTime()
    }

    fun startPickAutoBackupTime() {
        val is24Hour = android.text.format.DateFormat.is24HourFormat(requireContext())
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(if (is24Hour) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
            .setHour(appPreferences.getAutoBackupHour())
            .setMinute(appPreferences.getAutoBackupMinute())
            .setTitleText(R.string.auto_backup_time_title)
            .build()
        bindAutoBackupTimePicker(picker)
        picker.show(childFragmentManager, AUTO_BACKUP_TIME_PICKER_TAG)
    }

    private fun bindAutoBackupTimePicker(picker: MaterialTimePicker) {
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener {
            appPreferences.setAutoBackupTime(picker.hour, picker.minute)
            if (appPreferences.getAutoBackupEnabled()) {
                AutoBackupScheduler.schedule(requireContext(), picker.hour, picker.minute)
            }
            rebuildPreferences()
        }
    }

    fun startBackupImport() {
        importBackupLauncher.launchPicker(arrayOf("application/json", "application/octet-stream", "text/plain")) {
            toast(requireContext(), R.string.toast_pick_file_error, Toast.LENGTH_LONG)
        }
    }

    fun startClearReadingHistory() {
        confirmDeletion(R.string.clear_reading_history_title, R.string.clear_reading_history_message) {
            runClearAction { historyCleaner.clearReadingHistory() }
        }
    }

    fun startClearSavedPasswords() {
        confirmDeletion(R.string.clear_saved_passwords_title, R.string.clear_saved_passwords_message) {
            runClearAction { historyCleaner.clearSavedPasswords() }
        }
    }

    fun startClearBookmarks() {
        confirmDeletion(R.string.clear_bookmarks_title, R.string.clear_bookmarks_message) {
            runClearAction { historyCleaner.clearBookmarks() }
        }
    }

    fun startClearAnnotationJournals() {
        confirmDeletion(R.string.clear_annotation_journals_title, R.string.clear_annotation_journals_message) {
            runClearAction {
                historyCleaner.clearAnnotationJournalsAndSignature()
                null
            }
        }
    }

    fun startDictionaryInstall() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dictionary_download_title)
            .setMessage(
                getString(
                    R.string.dictionary_download_message,
                    Formatter.formatShortFileSize(requireContext(), DictionaryInstaller.downloadSizeBytes),
                    Formatter.formatShortFileSize(requireContext(), DictionaryInstaller.installedSizeBytes),
                )
            )
            .setPositiveButton(R.string.dictionary_download_action) { _, _ -> runDictionaryDownload() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun startDictionaryDelete() {
        confirmDeletion(R.string.dictionary_delete_title, R.string.dictionary_delete_message) {
            val appContext = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) { DictionaryStore.delete(appContext) }
                if (isAdded) {
                    rebuildPreferences()
                }
            }
        }
    }

    private fun confirmDeletion(titleRes: Int, messageRes: Int, onConfirm: () -> Unit) {
        confirmDialog(requireContext(), titleRes, getString(messageRes), R.string.delete, destructive = true, onConfirm = onConfirm)
    }

    private fun runDictionaryDownload() {
        val progressBinding = SettingsDialogProgressBinding.inflate(layoutInflater)
        val progressIndicator = progressBinding.settingsProgress
        var job: Job? = null
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dictionary_downloading)
            .setView(progressBinding.root)
            .setNegativeButton(R.string.cancel, null)
            .setCancelable(false)
            .create()
        dialog.setOnDismissListener { job?.cancel() }
        dialog.show()
        val appContext = requireContext().applicationContext
        job = viewLifecycleOwner.lifecycleScope.launch {
            val result = DictionaryInstaller.install(appContext) { percent ->
                progressIndicator.post {
                    progressIndicator.isIndeterminate = false
                    progressIndicator.progress = percent
                }
            }
            dialog.dismiss()
            if (!isAdded) {
                return@launch
            }
            result.fold(
                onSuccess = { rebuildPreferences() },
                onFailure = { error ->
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.dictionary_download_failed)
                        .setMessage(error.localizedMessage ?: error.toString())
                        .setPositiveButton(R.string.ok, null)
                        .show()
                },
            )
        }
    }

    private fun runClearAction(action: suspend () -> Int?) {
        viewLifecycleOwner.lifecycleScope.launch {
            val count = try {
                withContext(NonCancellable) { action() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAdded) {
                    toast(requireContext(), R.string.clear_data_failed, Toast.LENGTH_SHORT)
                }
                return@launch
            }
            if (!isAdded) {
                return@launch
            }
            val message = count?.let { resources.getQuantityString(R.plurals.cleared_entries, it, it) }
                ?: getString(R.string.cleared_done)
            toast(requireContext(), message, Toast.LENGTH_SHORT)
        }
    }

    private fun runBackupExport() {
        viewLifecycleOwner.lifecycleScope.launch {
            val options = exportOptions
            val appContext = requireContext().applicationContext
            val configuredFolderUri = appPreferences.getBackupFolderTreeUri()
            val folder = withContext(Dispatchers.IO) {
                BackupFolder.resolve(appContext, configuredFolderUri)
            }
            if (folder == null) {
                if (configuredFolderUri != null) {
                    toast(requireContext(), R.string.backup_folder_unavailable, Toast.LENGTH_SHORT)
                }
                pendingExportToFolder = true
                startPickBackupFolder()
                return@launch
            }
            val result = try {
                Result.success(withContext(Dispatchers.IO) {
                    val fileName = BackupFolder.newBackupFileName()
                    val summary = backupManager.export(folder, fileName, options)
                    BackupFolder.enforceRetention(folder)
                    summary to fileName
                })
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                Result.failure(exception)
            }
            if (!isAdded) {
                return@launch
            }
            result.fold(
                onSuccess = { (summary, fileName) ->
                    val lines = buildList {
                        add(getString(R.string.backup_export_saved_file, fileName))
                        if (options.includeSettings) {
                            add(getString(R.string.backup_export_done_settings, summary.settingsCount))
                        }
                        if (options.includeHistory) {
                            add(getString(R.string.backup_export_done_history, summary.recordsCount, summary.bookmarksCount))
                        }
                    }
                    showBackupResultDialog(R.string.backup_export_title, lines.joinToString("\n"))
                },
                onFailure = { error ->
                    showBackupResultDialog(
                        R.string.backup_export_title,
                        getString(R.string.backup_export_failed, BackupException.render(requireContext(), error)),
                    )
                },
            )
        }
    }

    private fun runBackupImport(uri: android.net.Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val data = try {
                backupManager.parse(uri)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                if (isAdded) {
                    showBackupResultDialog(
                        R.string.backup_import_title,
                        getString(R.string.backup_import_failed, BackupException.render(requireContext(), exception)),
                    )
                }
                return@launch
            }
            if (!isAdded) {
                return@launch
            }
            if (data.includesHistory) {
                showImportWipeWarning { applyImport(data) }
            } else {
                applyImport(data)
            }
        }
    }

    fun startSafetyRestore() {
        val newest = BackupFolder.listSafetySnapshots(requireContext()).firstOrNull() ?: return
        val snapshotDate = Instant.ofEpochMilli(newest.lastModified())
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
        confirmDialog(
            requireContext(),
            R.string.backup_restore_snapshot_title,
            getString(R.string.backup_restore_snapshot_message, snapshotDate),
            R.string.backup_restore_snapshot_action,
        ) {
            viewLifecycleOwner.lifecycleScope.launch {
                val data = try {
                    backupManager.parse(android.net.Uri.fromFile(newest))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (exception: Exception) {
                    if (isAdded) {
                        showBackupResultDialog(
                            R.string.backup_restore_snapshot_title,
                            getString(R.string.backup_import_failed, BackupException.render(requireContext(), exception)),
                        )
                    }
                    return@launch
                }
                if (isAdded) {
                    runImportPipeline(data, createSafety = false)
                }
            }
        }
    }

    private fun showImportWipeWarning(onConfirm: () -> Unit) {
        val dialog = destructiveDialogBuilder(requireContext())
            .setTitle(R.string.backup_import_title)
            .setMessage(R.string.backup_import_wipe_warning)
            .setPositiveButton(R.string.backup_import_wipe_action) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            val confirmButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            confirmButton.isEnabled = false
            val label = getString(R.string.backup_import_wipe_action)
            if (BuildConfig.DEBUG) {
                confirmButton.text = "$label (3)"
            }
            BackupDebugHooks.noteWipeWarningShown(
                confirmButton.text.toString(),
                initiallyDisabled = !confirmButton.isEnabled,
            )
            val countdown = object : CountDownTimer(3000, 250) {
                override fun onTick(millisUntilFinished: Long) {
                    confirmButton.text = "$label (${millisUntilFinished / 1000 + 1})"
                }

                override fun onFinish() {
                    confirmButton.text = label
                    confirmButton.isEnabled = true
                    BackupDebugHooks.noteWipeWarningArmed()
                }
            }
            countdown.start()
            dialog.setOnDismissListener { countdown.cancel() }
        }
        dialog.show()
    }

    private fun applyImport(data: BackupData) {
        runImportPipeline(data, createSafety = true)
    }

    private fun runImportPipeline(data: BackupData, createSafety: Boolean) {
        val progressBinding = SettingsDialogProgressBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.backup_import_running)
            .setView(progressBinding.root)
            .setCancelable(false)
            .create()
        val dialogLifecycle = viewLifecycleOwner.lifecycle
        val destroyObserver = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                dialog.dismiss()
            }
        }
        dialogLifecycle.addObserver(destroyObserver)
        dialog.setOnDismissListener { dialogLifecycle.removeObserver(destroyObserver) }
        dialog.show()
        val appContext = requireContext().applicationContext
        val started = BackupImportPipeline.start(appContext, data, createSafety) { message ->
            if (isAdded) {
                dialog.dismiss()
                showBackupResultDialog(R.string.backup_import_title, message)
                true
            } else {
                false
            }
        }
        if (!started) {
            dialog.dismiss()
            toast(requireContext(), R.string.backup_import_already_running, Toast.LENGTH_SHORT)
        }
    }

    private fun showBackupResultDialog(titleRes: Int, message: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleRes)
            .setMessage(message)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    companion object {
        private const val AUTO_BACKUP_TIME_PICKER_TAG = "autoBackupTimePicker"
        private const val ARG_PAGE = "settingsPage"
        private const val ARG_OPEN_PREFERENCE = "settingsOpenPreference"
        private const val ARG_SEARCH_QUERY = "settingsSearchQuery"
        private const val STATE_EXPORT_SETTINGS = "settingsExportIncludeSettings"
        private const val STATE_EXPORT_HISTORY = "settingsExportIncludeHistory"
        private const val STATE_EXPORT_PASSWORDS = "settingsExportIncludePasswords"
        private const val STATE_EXPORT_PENDING = "settingsExportPendingFolderPick"
        private const val STATE_AUTO_BACKUP_PENDING = "settingsAutoBackupPendingEnable"

        fun root(searchQuery: String = ""): SettingsFragment {
            return SettingsFragment().apply {
                arguments = Bundle().apply { putString(ARG_SEARCH_QUERY, searchQuery) }
            }
        }

        fun page(page: SettingsPage, openPreferenceKey: String? = null): SettingsFragment {
            return SettingsFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_PAGE, page.name)
                    openPreferenceKey?.let { putString(ARG_OPEN_PREFERENCE, it) }
                }
            }
        }
    }
}
