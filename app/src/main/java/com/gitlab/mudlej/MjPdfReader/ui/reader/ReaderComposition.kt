// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.widget.Toast
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.content.res.AppCompatResources
import androidx.lifecycle.lifecycleScope
import com.github.barteksc.pdfviewer.PDFView.Configurator
import com.github.barteksc.pdfviewer.listener.OnTextSelectionChangeListener
import com.github.barteksc.pdfviewer.scroll.DefaultScrollHandle
import com.github.barteksc.pdfviewer.scroll.ScrollHandle
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.DebugRootDescription
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.grantPdfReadAccess
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationEdit
import com.gitlab.mudlej.MjPdfReader.data.signature.SignatureStore
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationEngine
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationSettings
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.getDualPageStep
import com.gitlab.mudlej.MjPdfReader.data.resolveReadingLayout
import com.gitlab.mudlej.MjPdfReader.data.setDualPageStep
import com.gitlab.mudlej.MjPdfReader.ui.about.AboutActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableActionResolver
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.FullScreenButtonController
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.PageTextCopier
import com.gitlab.mudlej.MjPdfReader.ui.homescreen.HomeScreenPin
import com.gitlab.mudlej.MjPdfReader.ui.homescreen.HomeScreenPinner
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.PrintController
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.SaveCopyController
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ReaderMenu
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ScreenshotController
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.BottomBarController
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ToolbarActionController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.AnnotationController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.AnnotationSaveController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.FormFieldController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.InlineAnnotationActionController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.NoteController
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.SignatureController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.AutoScrollManager
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.AutoScrollSpeedStore
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.BrightnessController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.CropMarginsController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.DocumentFullscreenSettingsStore
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.FullScreenOptionsManager
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.FullscreenController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.FullscreenSettings
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.PdfThemeController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.ZoomSwipeLockController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.readingdirection.ReadingDirectionController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.readingdirection.ReadingDirectionResolver
import com.gitlab.mudlej.MjPdfReader.ui.reader.input.EdgeTapPager
import com.gitlab.mudlej.MjPdfReader.ui.reader.input.MousePager
import com.gitlab.mudlej.MjPdfReader.ui.reader.input.PageKeyPager
import com.gitlab.mudlej.MjPdfReader.ui.reader.input.TapDispatcher
import com.gitlab.mudlej.MjPdfReader.ui.reader.input.VolumeKeyPager
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentListener
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentLoadedEvent
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentLoader
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.OnlinePdfController
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.NavigationHistorySnackbar
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.ReaderHistoryManager
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.ReaderNavigationController
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.UserBookmarkController
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import com.gitlab.mudlej.MjPdfReader.ui.gotopage.showGoToPageDialog
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.core.ui.confirmDialog
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.core.io.navIntent
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.TemporaryCopyImporter
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentRelocator
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.CopyConsentChoice
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.rememberedMode
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.CopyConsentRequest
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.CopyConsentDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReaderComposition(
    private val activity: MainActivity,
    private val binding: ActivityMainBinding,
    private val vm: ReaderViewModel,
    private val pref: Preferences,
) {

    private val ui: ReaderUi = activity
    private val doc = vm.doc
    private val scope = activity.lifecycleScope

    private val pdfPickerLauncher: ActivityResultLauncher<Array<String>> = activity.registerForActivityResult(OpenDocument()) { selectedDocumentUri ->
        val exitOnCancel = vm.pickerOpenedByBackButton
        vm.pickerOpenedByBackButton = false
        if (selectedDocumentUri != null) {
            if (!vm.incognito) {
                PersistedGrantKeeper.takeReadGrant(activity, selectedDocumentUri)
            }
            openSelectedDocument(selectedDocumentUri)
        } else if (exitOnCancel) {
            activity.finish()
        }
    }

    private val relocatePickerLauncher: ActivityResultLauncher<Array<String>> = activity.registerForActivityResult(OpenDocument()) { pickedUri ->
        val pendingHash = vm.pendingRelocate?.hash
        vm.pendingRelocate = null
        if (pickedUri == null) {
            exitAfterFailedRecovery()
            return@registerForActivityResult
        }
        if (pendingHash == null) {
            if (!vm.incognito) {
                PersistedGrantKeeper.takeReadGrant(activity, pickedUri)
            }
            activity.displayFromUri(pickedUri, savePassword = true)
            return@registerForActivityResult
        }
        scope.launch {
            val record = pdfRepository.findRecord(pendingHash)
            if (record == null) {
                if (!vm.incognito) {
                    PersistedGrantKeeper.takeReadGrant(activity, pickedUri)
                }
                activity.displayFromUri(pickedUri, savePassword = true)
                return@launch
            }
            val relocated = documentRelocator.relocateToPicked(record, pickedUri, keepGrant = !vm.incognito)
            if (relocated != null) {
                activity.displayFromUri(relocated.uri)
            } else {
                showRelocateMismatchDialog(pickedUri)
            }
        }
    }

    private val saveToDownloadPermissionLauncher: ActivityResultLauncher<String> = activity.registerForActivityResult(RequestPermission()) { granted ->
        onlinePdfController.saveDownloadedFileAfterPermissionRequest(granted)
    }

    val readFileErrorPermissionLauncher: ActivityResultLauncher<String> = activity.registerForActivityResult(RequestPermission()) { granted ->
        activity.restartAppIfGranted(granted)
    }

    private val settingsLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) {
        val baseline = vm.alwaysHideMarginsAtSettingsOpen
        vm.alwaysHideMarginsAtSettingsOpen = null
        val alwaysHideMargins = pref.getAlwaysHideMargins()
        if (baseline != null && alwaysHideMargins != baseline) {
            if (!alwaysHideMargins) {
                cropMarginsController.abandonActiveDetection()
            }
            setCropMarginsEnabled(alwaysHideMargins)
        }
        selectionToRestore = binding.pdfView.textSelectionRange()
        activity.displayFromUri(doc.uri)
    }

    private var selectionToRestore: IntArray? = null

    private val updateAnnotationDestinationLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            annotationSaveController.handleDestinationResult(result.data)
        } else {
            annotationSaveController.clearPendingRequests()
        }
    }

    private val createAnnotationDestinationLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            annotationSaveController.handleDestinationResult(result.data)
        } else {
            annotationSaveController.clearPendingRequests()
        }
    }

    private val saveCopyLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        saveCopyController.handleDestination(result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK })
    }

    private val tableOfContentsLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleTableOfContentsResult(result.resultCode, result.data)
    }

    private val userBookmarksLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        userBookmarkController.reload()
        readerNavigationController.handleUserBookmarksResult(result.resultCode, result.data)
    }

    private val userNotesLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleUserNotesResult(result.resultCode, result.data)
    }

    private val userHighlightsLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleUserHighlightsResult(result.resultCode, result.data)
    }

    private val navigationHistoryLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleNavigationHistoryResult(result.resultCode, result.data)
    }

    private val linksLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleLinksResult(result.resultCode, result.data)
    }

    private val searchLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleSearchResult(result.resultCode, result.data)
    }

    private val goToPageGridLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleGoToPageGridResult(result.resultCode, result.data)
    }

    private val textModeLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(StartActivityForResult()) { result ->
        ui.hideProgress()
        readerNavigationController.handleTextModeResult(result.resultCode, result.data)
    }

    val pdfRepository: PdfRepository = PdfRepository(AppDatabase.getInstance(activity.applicationContext))
    val historyPolicy: HistoryPolicy = HistoryPolicy(pref) { vm.incognito }
    private val documentRelocator = DocumentRelocator(activity, pdfRepository, historyPolicy)
    val autoScrollSpeedStore = AutoScrollSpeedStore(doc, pdfRepository, historyPolicy, scope, backgroundSaveScope)
    val autoScrollManager: AutoScrollManager =
        AutoScrollManager(binding, vm, pref, autoScrollSpeedStore::onSpeedChanged)
    val fullScreenOptionsManager: FullScreenOptionsManager =
        FullScreenOptionsManager(binding, vm, pref)
    val zoomSwipeLockController = ZoomSwipeLockController(binding, vm, ::drawableOf, ::refreshActions)
    val brightnessController = BrightnessController(activity, binding, vm)
    val pdfThemeController = PdfThemeController(activity, binding, pref) { vm.isFullScreenToggled }
    val volumeKeyPager = VolumeKeyPager(binding, doc, pref)
    val mousePager = MousePager(binding, doc, pref)
    val pageKeyPager = PageKeyPager(binding, doc)
    val edgeTapPager = EdgeTapPager(binding, doc, pref)
    val printController = PrintController(activity, binding, doc, scope) { activity.shareFile(doc.uri) }
    val pageTextCopier = PageTextCopier(activity, binding, doc, scope)
    val screenshotController: ScreenshotController = ScreenshotController(
        activity,
        binding,
        doc,
        { fullScreenOptionsManager.showAllTemporarilyOrHide() },
        { uri, displayName -> activity.shareImage(uri, displayName) },
    )

    val annotationController: AnnotationController = AnnotationController(activity, binding, vm, historyPolicy)
    val saveCopyController = SaveCopyController(
        activity,
        binding,
        doc,
        vm,
        backgroundSaveScope,
        saveCopyLauncher,
        hasUnsavedChanges = { annotationController.hasUnsavedAnnotations },
        commitPendingSignature = { signatureController.commitPendingSignature() },
        clearSearchHighlight = { readerNavigationController.clearActiveSearchResultHighlight() },
    )
    val formFieldController = FormFieldController(activity, binding, ::onAnnotationEdit, ::canEditDocument)
    val signatureController: SignatureController = SignatureController(
        activity,
        binding,
        vm,
        SignatureStore(activity),
        annotationController,
        ::onAnnotationEdit,
        ::canEditDocument,
        ui::updateDirtyUi,
        { vm.incognito },
    )
    val dictionaryDefinitionController: DictionaryDefinitionController = DictionaryDefinitionController(
        activity,
        scope,
    ) { pref.getDictionaryDefineWords() }
    private val noteController = NoteController(
        activity,
        binding,
        ::onAnnotationEdit,
        ::canEditDocument,
    ) { HighlightPalette.YELLOW.colorValue }
    val inlineAnnotationActionController: InlineAnnotationActionController = InlineAnnotationActionController(
        activity,
        binding,
        { readerNavigationController.clearActiveSearchResultHighlight() },
        ::onAnnotationEdit,
        ::canEditDocument,
        { documentEditBlock(vm.incognito, annotationController.isSaving) != null },
        ui::updateDirtyUiPosition,
        { pref.getDetectExistingHighlights() },
        { pref.getHighlightColors() },
        { pref.getUnderlineStyle() },
        { pref.setUnderlineStyle(it) },
        { pref.getHighlightAuthor() },
        { doc.getTitle() },
        {
            TranslationSettings(
                pref.getTranslationMode(),
                TranslationEngine.fromId(pref.getTranslationEngine()),
                pref.getTranslationCustomUrl(),
                pref.getTranslationTargetLanguage(),
                pref.getTranslationApp(),
            )
        },
        pref::setTranslationApp,
        dictionaryDefinitionController::defineWord,
        ::openTranslationSettings,
        noteController,
    ) { fullScreenOptionsManager.showAllTemporarilyOrHide() }
    val annotationSaveController: AnnotationSaveController = AnnotationSaveController(
        activity,
        binding,
        doc,
        annotationController,
        pdfRepository,
        historyPolicy,
        vm,
        scope,
        backgroundSaveScope,
        updateAnnotationDestinationLauncher,
        createAnnotationDestinationLauncher,
        { readerNavigationController.clearActiveSearchResultHighlight() },
        ui::updateDirtyUi,
        { signatureController.commitPendingSignature() },
        activity::performPostSaveAction,
        activity::shareFile,
    ) {
        ui.updateTitle()
    }
    val cropMarginsController: CropMarginsController = CropMarginsController(
        activity,
        binding,
        pdfRepository,
        historyPolicy,
        doc,
        scope,
        { vm.cropMarginsEnabled },
        ::setCropMarginsEnabled,
        vm::isCurrent,
        { configurator, pageNumber, cropMargins, viewState ->
            documentLoader.reloadWithCropMargins(configurator, pageNumber, cropMargins, viewState)
        },
    )
    val readingDirectionResolver = ReadingDirectionResolver(activity, doc, pref, pdfRepository)
    val onlinePdfController: OnlinePdfController = OnlinePdfController(
        activity,
        binding,
        doc,
        scope,
        { vm.incognito },
        { saveToDownloadPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
        { uri, file -> activity.displayDownloadedFile(uri, file) },
        { uri -> activity.displayFromUri(uri, savePassword = true) },
        vm::pendingDownloadUrl,
    )

    val readerHistory: ReaderHistoryManager = ReaderHistoryManager({ binding.pdfView }, ::onHistoryChanged)
    private val navigationHistorySnackbar = NavigationHistorySnackbar(binding.root, readerHistory, ::showNavigationHistory)
    val userBookmarkController: UserBookmarkController = UserBookmarkController(
        binding,
        vm,
        pdfRepository,
        historyPolicy,
        scope,
        ui,
        ::refreshActions,
        { vm.incognito },
        ::toggleIncognito,
    )
    val readerNavigationController: ReaderNavigationController = ReaderNavigationController(
        activity,
        binding,
        doc,
        pref,
        { vm.incognito },
        readerHistory,
        scope,
        userBookmarkController::onPageDisplayed,
        ui::updateTitle,
        { intent -> tableOfContentsLauncher.launch(intent) },
        { intent -> userBookmarksLauncher.launch(intent) },
        { intent -> userNotesLauncher.launch(intent) },
        { intent -> userHighlightsLauncher.launch(intent) },
        { intent -> navigationHistoryLauncher.launch(intent) },
        { intent -> linksLauncher.launch(intent) },
        { intent -> searchLauncher.launch(intent) },
        { intent -> goToPageGridLauncher.launch(intent) },
        { bottomInWindow -> fullscreenController.onSearchBarTopBottomChanged(bottomInWindow) },
        inlineAnnotationActionController::showHighlightCard,
        inlineAnnotationActionController::showNoteCard,
    )

    val actionResolver: ConfigurableActionResolver = ConfigurableActionResolver(
        doc::hasFile,
        { resolveReadingLayout(pref).swipeHorizontal },
        { vm.cropMarginsEnabled },
        pref::getDualPageStep,
        { pdfThemeController.effectivePdfDarkTheme() },
        { readerHistory.canGoBack() },
        { readerHistory.canGoForward() },
        { readerHistory.hasTrail() },
        { userBookmarkController.isCurrentPageBookmarked },
        { vm.incognito },
        { vm.horizontalSwipeLocked },
        createHandlers(),
    )
    val toolbarActionController = ToolbarActionController(
        actionResolver,
        pref::getPrimaryButtonAction,
        pref::getSecondaryButtonAction,
    )
    val fullScreenButtonController: FullScreenButtonController = FullScreenButtonController(
        activity,
        binding,
        pref,
        actionResolver,
        fullScreenOptionsManager,
        autoScrollManager,
    ) { brightnessController.hideControl() }
    val bottomBarController: BottomBarController = BottomBarController(
        activity,
        binding,
        pref,
        actionResolver,
    ) { vm.isFullScreenToggled }
    val readerMenu: ReaderMenu =
        ReaderMenu(activity, actionResolver, doc::hasFile, pref, navigationHistorySnackbar, ::toggleBottomBar) { doc.uri }
    internal val fullscreenController: FullscreenController = FullscreenController(
        activity,
        binding,
        vm,
        pref,
        fullScreenOptionsManager,
        autoScrollManager,
        zoomSwipeLockController,
        brightnessController,
        updateBottomBarVisibility = { bottomBarController.updateVisibility() },
        applyPageFrame = { pdfThemeController.applyPageFrame() },
        lockOrientation = activity::lockOrientation,
        documentFullscreenSettingsStore = DocumentFullscreenSettingsStore(
            isEnabled = pref::getRememberFullscreenSettings,
            currentBaseline = { FullscreenSettings(hideMargins = pref.getAlwaysHideMargins()) },
            read = { doc.fullscreenSettings },
            write = { value ->
                doc.fullscreenSettings = value
                doc.fullscreenSettingsLoaded = true
                val hash = doc.fileHash
                if (hash != null && historyPolicy.canRecord()) {
                    val order = PdfRepository.nextFullscreenSettingsOrder()
                    backgroundSaveScope.launch { pdfRepository.setFullscreenSettings(hash, value, order) }
                }
            },
        ),
        setHideMargins = { enabled -> if (vm.cropMarginsEnabled != enabled) activity.toggleCropMargins() },
        setAsideJumpBackPopups = readerNavigationController::setAsideJumpBackPopups,
    )


    val tapDispatcher = TapDispatcher(listOf(
        { event -> inlineAnnotationActionController.handleImmediatePdfTap(event) },
        { event -> formFieldController.handlePdfTap(event) },
        { event -> binding.pdfView.performLinkTap(event.x, event.y) },
        { event -> inlineAnnotationActionController.handleNoteTap(event, editableOnly = false) },
        { event -> edgeTapPager.handleTap(event) },
        { _ ->
            inlineAnnotationActionController.handleEmptyTap()
            true
        },
    ))
    val documentLoader: DocumentLoader = DocumentLoader(
        binding,
        vm,
        pref,
        pdfRepository,
        historyPolicy,
        readingDirectionResolver,
        scope,
        ui,
        activity::downloadOrShowDownloadedFile,
        ::decorateConfigurator,
    )
    val readingDirectionController: ReadingDirectionController = ReadingDirectionController(
        activity,
        doc,
        vm,
        pref,
        pdfRepository,
        historyPolicy,
        scope,
        readingDirectionResolver,
        documentLoader,
    )
    val temporaryCopyImporter: TemporaryCopyImporter = TemporaryCopyImporter(
        activity.applicationContext,
        pdfRepository,
        historyPolicy,
        pref,
        { doc.uri to doc.name },
        backgroundSaveScope,
        { fileHash, messageRes, offerAccess ->
            binding.root.post {
                if (!activity.isFinishing && !activity.isDestroyed && doc.fileHash == fileHash) {
                    val duration = if (offerAccess) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT
                    AppSnackbar.make(binding.root, messageRes, duration).apply {
                        if (offerAccess) {
                            setTextMaxLines(4)
                            setAction(R.string.shared_copy_allow_access) { readerPermissionManager.requestFullAccess() }
                        }
                    }.show()
                }
            }
        },
        { request -> showCopyConsent(request) },
    )

    private val readerPermissionManager = PermissionManager(activity)

    private val homeScreenPinner = HomeScreenPinner(activity, readerPermissionManager, scope, binding.root)

    private fun showCopyConsent(request: CopyConsentRequest) {
        binding.root.post {
            if (activity.isFinishing || activity.isDestroyed || doc.fileHash != request.fileHash) {
                return@post
            }
            CopyConsentDialog.show(
                activity,
                request,
                onGrantAccess = { readerPermissionManager.requestFullAccess() },
                onCopy = { remember ->
                    rememberedMode(CopyConsentChoice.COPY, remember)?.let(pref::setSharedCopyMode)
                    backgroundSaveScope.launch {
                        temporaryCopyImporter.performCopy(request.fileHash, request.uri, request.name)
                    }
                },
                onJustRead = { remember ->
                    rememberedMode(CopyConsentChoice.JUST_READ, remember)?.let(pref::setSharedCopyMode)
                },
            )
        }
    }

    private var historyNavState = false to false

    init {
        inlineAnnotationActionController.configure { annotationSaveController.saveHighlights() }
        vm.onSaveComplete = { outcome ->
            if (!activity.isFinishing && !activity.isDestroyed) {
                annotationSaveController.deliverSaveOutcome(outcome)
            }
        }
        subscribeDocumentListeners()
    }

    fun onActivityDestroyed() {
        readerNavigationController.onActivityDestroyed()
        saveCopyController.onActivityDestroyed()
        if (activity.isFinishing) {
            vm.onSaveComplete = null
        }
    }

    private fun decorateConfigurator(configurator: Configurator): Configurator {
        return configurator
            .onDocumentInteraction { motionEvent -> autoScrollManager.handleUserInteraction(motionEvent) }
            .onTap { motionEvent -> tapDispatcher.dispatch(motionEvent) }
            .onTapUp { motionEvent -> inlineAnnotationActionController.handleImmediatePdfTap(motionEvent) }
            .linkHandler(readerNavigationController.createLinkHandler())
            .scrollHandle(createScrollHandle())
            .nightMode(pdfThemeController.effectivePdfDarkTheme())
            .keepImageColorsInNightMode(pref.getKeepImageColorsInDarkTheme())
            .onTextSelectionChange(object : OnTextSelectionChangeListener {
                override fun onTextSelectionChanged(viewBounds: RectF?, pageIndex: Int) {
                    inlineAnnotationActionController.showSelectionActions(viewBounds)
                }

                override fun onTextSelectionCleared() {
                    inlineAnnotationActionController.hideActions()
                }
            })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createScrollHandle(): ScrollHandle {
        val handle = DefaultScrollHandle(
            activity, false, pref.getShowScrollHandlePageCount(), pref.getScrollHandlePageSteps(),
        )
        val fullScreenTouchListener = fullScreenOptionsManager.getOnTouchListener()
        handle.setOnTouchListener { view, motionEvent ->
            autoScrollManager.handleUserInteraction(motionEvent)
            when (motionEvent.actionMasked) {
                MotionEvent.ACTION_DOWN -> fullScreenOptionsManager.onHandleDragStarted()
                MotionEvent.ACTION_MOVE -> fullScreenOptionsManager.refreshInfo()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> fullScreenOptionsManager.onHandleDragEnded()
            }
            fullScreenTouchListener.onTouch(view, motionEvent)
        }
        handle.setOnClickListener { goToPage() }
        return handle
    }

    private fun subscribeDocumentListeners() {
        documentLoader.subscribe(temporaryCopyImporter)
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentReset() {
                autoScrollSpeedStore.flushPendingSave()
                pageTextCopier.resetForNewDocument()
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentLoaded(event: DocumentLoadedEvent) {
                pdfThemeController.configureTheme()
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentLoaded(event: DocumentLoadedEvent) {
                if (event.applyDocumentLoadDefaults) {
                    fullscreenController.checkAutoFullScreen()
                    activity.applyOrientationPolicy()
                    openTextModeByDefault()
                    configureButtonsLabels()
                }
                if (doc.uri != null) {
                    bottomBarController.configure()
                }
                fullScreenButtonController.configure()
                restoreSelectionAfterReload()
                fullscreenController.reapplyStateAfterLoad()
                zoomSwipeLockController.reapply()
                autoScrollManager.setSpeed(doc.autoScrollSpeed ?: pref.getScrollSpeed())
                if (event.pageCount == 1) {
                    fullScreenOptionsManager.permanentlyHidePageHandle()
                }
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentReset() {
                readerNavigationController.resetSearchResultState()
                readerNavigationController.resetTableOfContentsState()
                readerNavigationController.resetLinkJumpState()
                readerHistory.clear()
            }

            override fun onPageChanged(pageIndex: Int) {
                readerNavigationController.onPageChanged(pageIndex)
            }

            override fun onFileHashComputed() {
                readerNavigationController.onFileHashComputed()
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentReset() {
                cropMarginsController.cancel()
            }

            override fun onDocumentLoaded(event: DocumentLoadedEvent) {
                cropMarginsController.startIfNeeded(
                    event.cachedCropMargins,
                    event.fileHash,
                    event.loadToken,
                    event.documentUri,
                    event.pageCount,
                )
            }

            override fun onRecordAvailable(fileHash: String) {
                scope.launch { cropMarginsController.onRecordAvailable(fileHash) }
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onDocumentReset() {
                inlineAnnotationActionController.hideActions()
                signatureController.cancelPlacement()
                annotationController.resetContentTags()
            }

            override fun onDocumentLoaded(event: DocumentLoadedEvent) {
                activity.maybeRestoreAnnotations(event.documentUri, event.loadToken)
                signatureController.resumeRestoredPlacementIfNeeded()
            }
        })
        documentLoader.subscribe(object : DocumentListener {
            override fun onLoadFailed(reason: Throwable) {
                activity.handleFileOpeningError(reason)
            }
        })
    }

    fun wireViews() {
        binding.pdfView.setPreviewTagSource(annotationController.previewTagSource)
        binding.pdfView.setOnStampPlacementDiscardListener { signatureController.cancelPlacement() }
        binding.pdfView.setOnNoteFrameChangeListener { note, rect ->
            inlineAnnotationActionController.onNoteFrameChanged(note, rect)
        }
        binding.exitFullScreenButton.setOnClickListener { fullscreenController.exitFullscreen() }
        autoScrollManager.setup()
        brightnessController.attachSeekbarListener()
        binding.apply {
            rotateScreenButton.setOnClickListener { activity.rotateScreen() }
            brightnessButton.setOnClickListener { brightnessController.toggleControlVisibility() }
            screenshotButton.setOnClickListener { screenshotController.takeScreenshot() }
            toggleHorizontalSwipeButton.setOnClickListener { zoomSwipeLockController.toggleHorizontalSwipeLock() }
            toggleZoomLockButton.setOnClickListener { zoomSwipeLockController.toggleZoomLock() }
            toggleLabelButton.setOnClickListener { toggleLabels() }
            pickFileButton.setOnClickListener { pickFile() }
            discardAnnotationsFab.setOnClickListener { activity.confirmDiscardAnnotations() }
        }
        fullScreenButtonController.configure()
        showPendingIncognitoNotice()
        binding.root.post { readerMenu.prewarmIcons() }
    }

    private fun showPendingIncognitoNotice() {
        if (vm.pendingIncognitoNotice == null) {
            return
        }
        binding.root.post {
            if (activity.isFinishing || activity.isDestroyed) {
                return@post
            }
            vm.pendingIncognitoNotice?.let { turnedOn ->
                vm.pendingIncognitoNotice = null
                AppSnackbar.make(
                    binding.root,
                    if (turnedOn) R.string.incognito_on_message else R.string.incognito_off_message,
                    Snackbar.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun onResume() {
        fullScreenButtonController.configure()
        if (doc.hasFile()) {
            bottomBarController.configure()
        } else {
            bottomBarController.hide()
        }
        inlineAnnotationActionController.rebuildHighlightSwatches()
        readerNavigationController.dismissJumpBackPopupsIfDisabled()
    }

    fun refreshActions() {
        ui.updateActionBar()
        fullScreenButtonController.configure()
        if (doc.hasFile()) {
            bottomBarController.configure()
        } else {
            bottomBarController.hide()
        }
    }

    fun setCropMarginsEnabled(enabled: Boolean) {
        vm.cropMarginsEnabled = enabled
        refreshActions()
    }

    fun pickFile() {
        ui.runAfterDirtyAnnotationPrompt(PostSaveAction.OPEN_PICKER)
    }

    fun openPickerWithoutPrompt() {
        vm.pickerOpenedByBackButton = false
        launchPdfPicker()
    }

    fun pickFileOnBackPressed() {
        vm.pickerOpenedByBackButton = true
        launchPdfPicker()
    }

    fun openTextModeByDefault() {
        if (pref.getDefaultTextMode()) {
            navToTextMode()
        }
    }

    fun configureButtonsLabels() {
        if (pref.getHideButtonsLabels() == fullScreenOptionsManager.isLabelsVisible()) {
            fullScreenOptionsManager.toggleLabelVisibility(::drawableOf, activity::getString)
        }
    }

    private fun createHandlers(): ConfigurableActionResolver.Handlers {
        return ConfigurableActionResolver.Handlers(
            toggleFullscreen = { fullscreenController.toggleFullscreen() },
            exitFullscreen = { fullscreenController.exitFullscreen() },
            rotate = activity::rotateScreen,
            toggleHorizontalLock = { zoomSwipeLockController.toggleHorizontalSwipeLock() },
            readingDirection = ::showReadingDirectionDialog,
            toggleZoomLock = { zoomSwipeLockController.toggleZoomLock() },
            toggleCropMargins = activity::toggleCropMargins,
            toggleDualPage = ::toggleDualPageMode,
            screenshot = { screenshotController.takeScreenshot() },
            switchTheme = ::switchPdfTheme,
            navigateBack = { readerHistory.goBack() },
            navigateForward = { readerHistory.goForward() },
            showNavigationHistory = ::showNavigationHistory,
            reload = activity::reloadPdf,
            openLocal = ::pickFile,
            openOnline = { onlinePdfController.showOpenOnlinePdfDialog() },
            search = { showSearchDialog(activity, doc) { query, ignoreAccents -> readerNavigationController.startInlineSearch(query, ignoreAccents) } },
            goToPage = ::goToPage,
            extractText = { pageTextCopier.copyPageText() },
            textMode = ::navToTextMode,
            share = { activity.shareFile(doc.uri) },
            saveCopy = ::saveCopy,
            settings = ::openSettings,
            fileMetadata = activity::showFileMetadata,
            about = { activity.startActivity(navIntent(activity, AboutActivity::class.java)) },
            tableOfContents = { readerNavigationController.showTableOfContents() },
            toggleBookmark = { userBookmarkController.toggleCurrentPageBookmark() },
            userBookmarks = ::showUserBookmarks,
            userNotes = ::showUserNotes,
            userHighlights = ::showUserHighlights,
            linksInFile = { readerNavigationController.showLinks() },
            print = ::printFile,
            addToHomeScreen = ::addToHomeScreen,
            addSignature = { signatureController.showSignatureDialog() },
            addNote = { inlineAnnotationActionController.startAddNote() },
            toggleIncognito = ::toggleIncognito,
        )
    }

    private fun toggleDualPageMode() {
        if (!doc.hasFile()) {
            return
        }
        pref.setDualPageStep(pref.getDualPageStep().next())
        vm.captureViewStateForSave(binding.pdfView.captureViewState())
        refreshActions()
        activity.displayFromUri(doc.uri)
    }

    private fun toggleIncognito() {
        vm.incognito = !vm.incognito
        vm.pendingIncognitoNotice = vm.incognito
        if (!vm.incognito) {
            doc.fullscreenSettings = null
            doc.fullscreenSettingsLoaded = false
        }
        annotationController.discardUnrecoverableDirtyState()
        activity.recreate()
    }

    private fun openSelectedDocument(selectedDocumentUri: Uri?) {
        if (selectedDocumentUri == null) {
            return
        }
        if (doc.uri == null || selectedDocumentUri == doc.uri) {
            try {
                documentLoader.initPdf(selectedDocumentUri)
                activity.displayFromUri(doc.uri, true)
            } catch (e: Throwable) {
                Log.e(TAG, "openSelectedDocument: ", e)
                AppSnackbar.make(binding.root, R.string.file_opening_error, Snackbar.LENGTH_LONG).show()
            }
        } else {
            val intent = Intent(activity, activity.javaClass)
            intent.data = selectedDocumentUri
            if (vm.incognito) {
                intent.putExtra(PDF.incognitoKey, true)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
            activity.startActivity(intent)
        }
    }

    fun startStaleDocumentRecovery(failedUri: Uri) {
        scope.launch {
            val knownHash = activity.intent.getStringExtra(HomeActivity.EXTRA_RECORD_HASH)
            val record = knownHash?.let { pdfRepository.findRecord(it) }
                ?: pdfRepository.findRecordByUri(failedUri.toString())
            if (activity.isFinishing || activity.isDestroyed) {
                return@launch
            }
            if (record == null) {
                showTemporaryFileGoneDialog()
                return@launch
            }
            if (record.uri != failedUri && isUriReadable(record.uri)) {
                activity.displayFromUri(record.uri)
                return@launch
            }
            val scannedFile = pdfRepository.findScannedPdfsByHash(record.hash)
                .map { File(it.path) }
                .let { files -> withContext(Dispatchers.IO) { files.firstOrNull { it.canRead() } } }
            if (activity.isFinishing || activity.isDestroyed) {
                return@launch
            }
            if (scannedFile != null) {
                val healed = documentRelocator.relocateToScanned(record, scannedFile)
                AppSnackbar.make(binding.root, R.string.home_relocate_found, Snackbar.LENGTH_SHORT).show()
                activity.displayFromUri(healed.uri)
                return@launch
            }
            showRelocateDialog(record)
        }
    }

    private fun showRelocateDialog(record: PdfRecord) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_relocate_title)
            .setMessage(activity.getString(R.string.home_relocate_message, record.fileName))
            .setPositiveButton(R.string.home_relocate_action) { _, _ ->
                vm.pendingRelocate = PendingRelocate(record.hash)
                launchRelocatePicker()
            }
            .setNegativeButton(R.string.cancel) { _, _ -> exitAfterFailedRecovery() }
            .setOnCancelListener { exitAfterFailedRecovery() }
            .show()
    }

    private fun showTemporaryFileGoneDialog() {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.stale_shared_title)
            .setMessage(R.string.stale_shared_message)
            .setPositiveButton(R.string.stale_shared_locate) { _, _ ->
                vm.pendingRelocate = PendingRelocate(null)
                launchRelocatePicker()
            }
            .setNegativeButton(R.string.cancel) { _, _ -> exitAfterFailedRecovery() }
            .setOnCancelListener { exitAfterFailedRecovery() }
            .show()
    }

    private fun showRelocateMismatchDialog(pickedUri: Uri) {
        if (activity.isFinishing || activity.isDestroyed) {
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_relocate_mismatch_title)
            .setMessage(R.string.home_relocate_mismatch_message)
            .setPositiveButton(R.string.home_open_anyway) { _, _ ->
                if (!vm.incognito) {
                    PersistedGrantKeeper.takeReadGrant(activity, pickedUri)
                }
                activity.displayFromUri(pickedUri, savePassword = true)
            }
            .setNegativeButton(R.string.cancel) { _, _ -> exitAfterFailedRecovery() }
            .setOnCancelListener { exitAfterFailedRecovery() }
            .show()
    }

    private fun launchRelocatePicker() {
        relocatePickerLauncher.launchPicker(arrayOf(PDF.FILE_TYPE)) {
            vm.pendingRelocate = null
            toast(activity, R.string.toast_pick_file_error, Toast.LENGTH_LONG)
            exitAfterFailedRecovery(pickerAvailable = false)
        }
    }

    private fun exitAfterFailedRecovery(pickerAvailable: Boolean = true) {
        if (activity.intent.getBooleanExtra(HomeActivity.EXTRA_FROM_HOME, false) && !pref.getHomeDisabled()) {
            activity.startActivity(Intent(activity, HomeActivity::class.java))
            activity.finish()
        } else if (activity.intent.data != null) {
            activity.finish()
        } else if (pickerAvailable) {
            pickFile()
        }
    }

    private suspend fun isUriReadable(uri: Uri): Boolean {
        return withContext(Dispatchers.IO) {
            if (uri.scheme == "file") {
                uri.path?.let { File(it).canRead() } == true
            } else {
                runCatching {
                    activity.contentResolver.openInputStream(uri)?.use { } != null
                }.getOrDefault(false)
            }
        }
    }

    private fun launchPdfPicker() {
        pdfPickerLauncher.launchPicker(arrayOf(PDF.FILE_TYPE)) {
            AppSnackbar.make(binding.root, R.string.toast_pick_file_error, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun canEditDocument(): Boolean {
        when (documentEditBlock(vm.incognito, annotationController.isSaving)) {
            null -> return true
            DocumentEditBlock.INCOGNITO -> confirmDialog(
                activity,
                R.string.bookmark_incognito_blocked_title,
                activity.getString(R.string.edit_incognito_blocked_message),
                R.string.incognito_exit,
                onConfirm = ::toggleIncognito,
            )
            DocumentEditBlock.SAVING -> AppSnackbar.make(
                binding.root,
                R.string.annotation_edit_blocked_while_saving,
                Snackbar.LENGTH_SHORT,
            ).show()
        }
        return false
    }

    private fun onAnnotationEdit(edit: AnnotationEdit) {
        annotationController.recordEdit(edit)
        ui.updateDirtyUi()
    }

    private fun onHistoryChanged() {
        publishDebugHistory()
        navigationHistorySnackbar.refresh()
        val navState = readerHistory.canGoBack() to readerHistory.canGoForward()
        if (navState != historyNavState) {
            historyNavState = navState
            refreshActions()
        }
    }

    fun publishDebugHistory() {
        if (!BuildConfig.DEBUG) {
            return
        }
        val back = readerHistory.backEntries().joinToString(",") { it.pageIndex.toString() }
        val forward = readerHistory.forwardEntries().joinToString(",") { it.pageIndex.toString() }
        DebugRootDescription.put(binding.root, "hist", "back=$back;forward=$forward")
    }

    private fun toggleBottomBar() {
        pref.setBottomBarEnabled(!pref.getBottomBarEnabled())
        bottomBarController.updateVisibility()
    }

    private fun switchPdfTheme() {
        pdfThemeController.switchPdfTheme(
            hasFile = { ui.checkHasFile() },
            onThemeChanged = ::refreshActions,
        )
    }

    private fun showReadingDirectionDialog() {
        if (!ui.checkHasFile()) {
            return
        }
        readingDirectionController.showDialog()
    }

    private fun showUserBookmarks() {
        if (!ui.checkHasFile()) {
            return
        }
        if (doc.fileHash == null) {
            AppSnackbar.make(binding.root, R.string.bookmark_hash_unavailable, Snackbar.LENGTH_SHORT).show()
            return
        }
        readerNavigationController.showUserBookmarks()
    }

    private fun showNavigationHistory() {
        if (!ui.checkHasFile()) {
            return
        }
        readerNavigationController.showNavigationHistory()
    }

    private fun showUserNotes() {
        if (!ui.checkHasFile()) {
            return
        }
        activity.runAfterAnnotationSaveGate(PostSaveAction.SHOW_USER_NOTES)
    }

    private fun showUserHighlights() {
        if (!ui.checkHasFile()) {
            return
        }
        activity.runAfterAnnotationSaveGate(PostSaveAction.SHOW_USER_HIGHLIGHTS)
    }

    private fun addToHomeScreen() {
        if (!ui.checkHasFile()) {
            return
        }
        val uri = doc.uri ?: return
        homeScreenPinner.pin(HomeScreenPin(uri, doc.fileHash, doc.getTitle()))
    }

    private fun saveCopy() {
        if (!ui.checkHasFile()) {
            return
        }
        saveCopyController.pickDestination()
    }

    private fun printFile() {
        if (!ui.checkHasFile()) {
            return
        }
        printController.printFile()
    }

    private fun navToTextMode() {
        if (!ui.checkHasFile()) {
            return
        }
        val currentPageIndex = currentPdfViewPageIndex()
        Intent(activity, TextModeActivity::class.java).also {
            it.putExtra(PDF.filePathKey, doc.uri.toString())
            it.putExtra(PDF.passwordKey, doc.password)
            it.putExtra(PDF.pageNumberKey, currentPageIndex)
            it.putExtra(PDF.incognitoKey, vm.incognito)
            doc.fileHash?.let { fileHash -> it.putExtra(PDF.fileHashKey, fileHash) }
            it.grantPdfReadAccess(doc.uri.toString())
            textModeLauncher.launch(it)
        }
    }

    private fun restoreSelectionAfterReload() {
        val range = selectionToRestore ?: return
        selectionToRestore = null
        val uri = doc.uri
        scope.launch {
            withContext(Dispatchers.IO) { binding.pdfView.prepareTextSelectionRestore(range[0]) }
            if (doc.uri != uri || !binding.pdfView.restoreTextSelection(range[0], range[1], range[2])) {
                inlineAnnotationActionController.hideActions()
            }
        }
    }

    private fun openSettings() {
        launchSettings(Intent(activity, SettingsActivity::class.java))
    }

    private fun openTranslationSettings() {
        launchSettings(
            Intent(activity, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_PAGE, SettingsPage.TRANSLATION.name)
                .putExtra(SettingsActivity.EXTRA_OPEN_PREFERENCE, Preferences.translationModeKey)
                .putExtra(SettingsActivity.EXTRA_FINISH_ON_BACK, true)
        )
    }

    private fun launchSettings(settingsIntent: Intent) {
        vm.alwaysHideMarginsAtSettingsOpen = pref.getAlwaysHideMargins()
        settingsIntent.putExtra(PDF.incognitoKey, vm.incognito)
        settingsLauncher.launch(settingsIntent)
    }

    private fun currentPdfViewPageIndex(): Int {
        val currentPage = binding.pdfView.currentPage.coerceAtLeast(0)
        val pageCount = binding.pdfView.pageCount
        return if (pageCount > 0) currentPage.coerceAtMost(pageCount - 1) else currentPage
    }

    private fun goToPage() {
        showGoToPageDialog(
            activity,
            doc.pageNumber,
            doc.length,
            doc.uri,
            doc.password,
            goToPageFunc = { pageIndex ->
                readerHistory.recordJump(ReaderHistoryManager.Origin.GO_TO, pageIndex)
                binding.pdfView.jumpTo(pageIndex)
            },
            showAllPages = { readerNavigationController.showGoToPageGrid() },
        )
    }

    private fun toggleLabels() {
        fullScreenOptionsManager.toggleLabelVisibility(::drawableOf, activity::getString)
        pref.setHideButtonsLabels(!pref.getHideButtonsLabels())
    }

    private fun drawableOf(id: Int): Drawable? {
        return AppCompatResources.getDrawable(activity, id)
    }

    companion object {
        private const val TAG = "ReaderComposition"
        private val backgroundSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

internal enum class DocumentEditBlock { INCOGNITO, SAVING }

internal fun documentEditBlock(isIncognito: Boolean, isSaving: Boolean): DocumentEditBlock? = when {
    isIncognito -> DocumentEditBlock.INCOGNITO
    isSaving -> DocumentEditBlock.SAVING
    else -> null
}
