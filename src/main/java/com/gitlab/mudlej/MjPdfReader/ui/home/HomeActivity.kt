// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewpager2.widget.ViewPager2
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.destructiveDialogBuilder
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityHomeBinding
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.BackupNotices
import com.gitlab.mudlej.MjPdfReader.data.HistoryCleaner
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationJournal
import com.gitlab.mudlej.MjPdfReader.data.signature.SignatureStore
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.ui.homescreen.HomeScreenPin
import com.gitlab.mudlej.MjPdfReader.ui.homescreen.HomeScreenPinner
import com.gitlab.mudlej.MjPdfReader.core.debug.DebugRootDescription
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassMotion
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassStyle
import com.gitlab.mudlej.MjPdfReader.core.ui.ImmersiveBars
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.ui.about.WhatsNewActivity
import com.gitlab.mudlej.MjPdfReader.ui.about.WhatsNewRelease
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentRelocator
import com.gitlab.mudlej.MjPdfReader.ui.intro.MainIntroActivity
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentRemover
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanRefreshReason
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayoutMediator
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : AppCompatActivity(), HomeItemFunctions {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var pref: Preferences
    private lateinit var pdfRepository: PdfRepository
    private lateinit var historyPolicy: HistoryPolicy
    private lateinit var historyCleaner: HistoryCleaner
    private lateinit var permissionManager: PermissionManager
    private lateinit var homeScreenPinner: HomeScreenPinner
    private lateinit var coverCache: CoverCache
    private lateinit var libraryController: HomeLibraryController
    private lateinit var libraryScanner: LibraryScanner
    private lateinit var selectionController: HomeSelectionController
    private lateinit var relocateController: RelocateController
    private lateinit var copyCleanupController: CopyCleanupController
    private lateinit var menuDialog: HomeMenuDialog
    private lateinit var scanSetupDialog: ScanSetupDialog
    private lateinit var recordOptionsDialog: RecordOptionsDialog
    private lateinit var searchResultsAdapter: LibraryAdapter
    private lateinit var searchPopup: GlassSearchPopup
    private val glassBarState = GlassBarState()
    private var lastReaderLaunchAt = 0L
    private lateinit var recentTab: RecentTabController
    private lateinit var libraryTab: LibraryTabController
    private lateinit var foldersTab: FoldersTabController
    private lateinit var rendering: HomeRendering
    private val refreshJobs = mutableSetOf<Job>()

    private val homeViewModel: HomeViewModel by viewModels()

    internal val renderingForTest: HomeRendering
        get() = rendering

    internal val recentTabForTest: RecentTabController
        get() = recentTab

    private val homeBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                glassBarState.menuOpen -> glassBarState.menuOpen = false
                selectionController.wantsBackButton -> selectionController.finish()
                foldersCanGoBack() -> foldersTab.goBack()
            }
        }
    }

    private val scanLocationsPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val data = result.data ?: return@registerForActivityResult
                val mode = data.getStringExtra(ScanLocationsActivity.EXTRA_PREVIOUS_MODE)
                    ?.let(ScanMode::valueOf) ?: return@registerForActivityResult
                val locations = data.getStringArrayListExtra(ScanLocationsActivity.EXTRA_PREVIOUS_LOCATIONS)
                    ?.toSet() ?: return@registerForActivityResult
                libraryScanner.onScopeChanged(ScanScope.displayRoots(mode, locations))
                rendering.invalidateAvailability()
            }
        }

    private val introLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            homeViewModel.introInProgress = false
            showWhatsNewOnFirstRun()
        }

    private val tools = HomeToolsController(this)

    private val imagesPicker =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(200)) { uris ->
            if (uris.isNotEmpty()) askImagesPdfName(uris)
        }

    private fun launchImagesPicker() {
        imagesPicker.launch(
            androidx.activity.result.PickVisualMediaRequest(
                ActivityResultContracts.PickVisualMedia.ImageOnly
            )
        )
    }

    private val pdfPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        openPickedDocument(uri, incognito = false)
    }

    private val pdfPickerIncognito = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        openPickedDocument(uri, incognito = true)
    }

    private fun openPickedDocument(uri: Uri?, incognito: Boolean) {
        if (uri == null) {
            return
        }
        if (!incognito) {
            PersistedGrantKeeper.takeReadGrant(this, uri)
        }
        openInReader(uri, incognito = incognito)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pref = Preferences(PreferenceManager.getDefaultSharedPreferences(this))
        val launchIntro = launchIntroOnFirstInstall()
        if (redirectToReaderIfHomeDisabled()) {
            return
        }
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        DebugRootDescription.attachLayoutDirection(binding.root)
        setupWindowChrome()
        applyGlassStyle()
        val initialAccess = createCoreServices()
        createControllers()
        setupPager()
        setupSearch()
        rendering = HomeRendering(
            activity = this,
            binding = binding,
            libraryController = libraryController,
            libraryScanner = libraryScanner,
            permissionManager = permissionManager,
            historyPolicy = historyPolicy,
            copyCleanupController = copyCleanupController,
            recentTab = recentTab,
            libraryTab = libraryTab,
            foldersTab = foldersTab,
            searchResultsAdapter = searchResultsAdapter,
            searchPopup = searchPopup,
            initialAccess = initialAccess,
        )
        setupMenuAndNavigation()
        setupOpenFab()
        rendering.observeLibraryIndex()
        maybeShowWhatsNew(launchIntro)
        handleRelocateIntent(intent)
    }

    private fun launchIntroOnFirstInstall(): Boolean {
        val plan = LaunchPlan.decide(
            firstInstall = pref.getFirstInstall(),
            homeDisabled = false,
            showFeaturesDialog = false,
            lastSeenVersionCode = BuildConfig.VERSION_CODE,
            currentVersionCode = BuildConfig.VERSION_CODE,
        )
        if (plan.launchIntro) {
            homeViewModel.introInProgress = true
            applyLaunchWrites(plan.writes)
            introLauncher.launch(Intent(this, MainIntroActivity::class.java))
        }
        return homeViewModel.introInProgress
    }

    private fun redirectToReaderIfHomeDisabled(): Boolean {
        if (pref.getHomeDisabled()) {
            val release = consumeWhatsNewDue()
            startActivity(Intent(this, MainActivity::class.java))
            if (release != null) {
                startActivity(WhatsNewActivity.createIntent(this, release))
            }
            overridePendingTransition(0, 0)
            finish()
            return true
        }
        return false
    }

    private fun consumeWhatsNewDue(): WhatsNewRelease? {
        val plan = LaunchPlan.decide(
            firstInstall = false,
            homeDisabled = true,
            showFeaturesDialog = false,
            lastSeenVersionCode = pref.getLastSeenVersionCode(),
            currentVersionCode = BuildConfig.VERSION_CODE,
        )
        applyLaunchWrites(plan.writes)
        return plan.release
    }

    private fun applyLaunchWrites(writes: List<LaunchPlan.PreferenceWrite>) {
        writes.forEach { write ->
            when (write) {
                is LaunchPlan.PreferenceWrite.FirstInstall -> pref.setFirstInstall(write.value)
                is LaunchPlan.PreferenceWrite.ShowFeaturesDialog -> pref.setShowFeaturesDialog(write.value)
                is LaunchPlan.PreferenceWrite.LastSeenVersionCode -> pref.setLastSeenVersionCode(write.value)
            }
        }
    }

    private fun setupWindowChrome() {
        WindowChrome.matchSystemBarIcons(this, window)
        ImmersiveBars.apply(this, window)
        val menuButtonMargin = (12 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
            // With the status bar hidden only the camera cut-out is left at the top, so keep both in account.
            val topInset = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            binding.appBarLayout.updatePadding(top = topInset)
            binding.homeStatusBarScrim.updateLayoutParams { height = topInset }
            binding.homeMenuButton.updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> {
                topMargin = topInset + menuButtonMargin
            }
            insets
        }
    }

    /** Re-applies the Liquid Glass look to the parts of Home that are plain Views. */
    private fun applyGlassStyle() {
        GlassStyle.apply(binding.homeAppName, 100f)
        binding.homeMenuButton.background = GlassStyle.circle(this)
        GlassMotion.attachPress(binding.homeMenuButton, 0.9f)
    }

    private fun createCoreServices(): Boolean {
        pdfRepository = PdfRepository(AppDatabase.getInstance(applicationContext))
        coverCache = CoverCache.getInstance(applicationContext)
        historyPolicy = HistoryPolicy(pref)
        historyCleaner = HistoryCleaner(
            context = applicationContext,
            pdfRepository = pdfRepository,
            annotationJournal = AnnotationJournal(applicationContext),
            signatureStore = SignatureStore(applicationContext),
            coverCache = coverCache,
        )
        permissionManager = PermissionManager(this) { rendering.onStorageAccessChanged(it) }
        homeScreenPinner = HomeScreenPinner(this, permissionManager, lifecycleScope, binding.root)
        val initialAccess = permissionManager.hasFullAccess()
        libraryController = HomeLibraryController(pdfRepository, pref, historyPolicy)
        libraryScanner = LibraryScanner.getInstance(applicationContext)
        scanSetupDialog = ScanSetupDialog(
            activity = this,
            pref = pref,
            onWholeDeviceChosen = {
                val previousMode = pref.getScanMode()
                val locations = pref.getScanLocations()
                if (previousMode != ScanMode.WHOLE_DEVICE) {
                    val previousRoots = ScanScope.displayRoots(previousMode, locations)
                    pref.setScanScope(ScanMode.WHOLE_DEVICE, ScanScope.normalize(locations).toSet())
                    libraryScanner.onScopeChanged(previousRoots)
                    rendering.invalidateAvailability()
                }
            },
            onPickLocationsChosen = {
                scanLocationsPicker.launch(
                    Intent(this, ScanLocationsActivity::class.java)
                        .putExtra(ScanLocationsActivity.EXTRA_PREVIOUS_MODE, pref.getScanMode().name)
                        .putStringArrayListExtra(
                            ScanLocationsActivity.EXTRA_PREVIOUS_LOCATIONS,
                            ArrayList(ScanScope.normalize(pref.getScanLocations())),
                        )
                )
            },
            onFullRescan = {
                rendering.invalidateAvailability()
                libraryScanner.refresh(ScanRefreshReason.FULL_RESCAN)
            },
        )
        return initialAccess
    }

    private fun createControllers() {
        copyCleanupController = CopyCleanupController(
            activity = this,
            pdfRepository = pdfRepository,
            libraryScanner = libraryScanner,
            memory = CopyCleanupMemory(PreferenceManager.getDefaultSharedPreferences(this)),
            scope = lifecycleScope,
            onChanged = { rendering.invalidateAvailability() },
        )
        recordOptionsDialog = RecordOptionsDialog(
            activity = this,
            pdfRepository = pdfRepository,
            coverCache = coverCache,
            libraryScanner = libraryScanner,
            historyPolicy = historyPolicy,
            historyCleaner = historyCleaner,
            permissionManager = permissionManager,
            scope = lifecycleScope,
            onOpenIncognito = { item ->
                openInReader(
                    uri = item.uri,
                    hash = item.hash.takeUnless { item.isScanOnly },
                    incognito = true,
                )
            },
            onAddToHomeScreen = { item -> homeScreenPinner.pin(HomeScreenPin(item.uri, item.coverKey, item.title)) },
            onChanged = { rendering.refresh() },
        )
        recentTab = RecentTabController(
            coverCache = coverCache,
            scope = lifecycleScope,
            functions = this,
            pref = pref,
            libraryController = libraryController,
            onGrantAccessClicked = { permissionManager.requestFullAccess() },
            selection = { selectionController.selectedKeys },
        )
        libraryTab = LibraryTabController(
            context = this,
            pref = pref,
            coverCache = coverCache,
            scope = lifecycleScope,
            functions = this,
            selection = { selectionController.selectedKeys },
            libraryController = libraryController,
            hasFullAccess = { permissionManager.hasFullAccess() },
            onGrantAccessClicked = { permissionManager.requestFullAccess() },
            onFilterChanged = { rendering.refresh() },
            onActiveFilterClicked = { menuDialog.show() },
            onPresentationInvalidated = { rendering.refresh() },
        )
        selectionController = HomeSelectionController(
            activity = this,
            binding = binding,
            currentItems = ::selectableItems,
            currentContext = ::selectionContext,
            onSelectionChanged = ::notifySelectionChanged,
            onStatusBatch = ::statusBatch,
            onRemoveRecentBatch = ::removeRecentBatch,
            onHideBatch = ::hideBatch,
            onDeleteBatch = ::deleteBatch,
        )

        foldersTab = FoldersTabController(
            context = this,
            pref = pref,
            coverCache = coverCache,
            scope = lifecycleScope,
            functions = this,
            onGrantAccessClicked = { permissionManager.requestFullAccess() },
            hasFullAccess = { permissionManager.hasFullAccess() },
            libraryController = libraryController,
            onNavigationChanged = {
                updateBackState()
                rendering.republishDebugState()
            },
            selection = { selectionController.selectedKeys },
        )
        relocateController = RelocateController(
            activity = this,
            pdfRepository = pdfRepository,
            libraryScanner = libraryScanner,
            relocator = DocumentRelocator(this, pdfRepository, historyPolicy),
            vm = homeViewModel,
            scope = lifecycleScope,
            onOpen = ::openInReader,
            onHealed = { rendering.refresh() },
        )
    }

    private fun setupMenuAndNavigation() {
        menuDialog = HomeMenuDialog(
            activity = this,
            pref = pref,
            currentTab = { currentTab() },
            onViewModeChanged = { libraryTab.applyViewMode() },
            onGridSizeChanged = { libraryTab.applyGridSize() },
            onSortChanged = { rendering.refresh() },
            onLibraryFilterChanged = { rendering.refresh() },
            onFolderModeChanged = { foldersTab.onModeChanged() },
            onShowStats = { rendering.showStats() },
            hasFullAccess = { permissionManager.hasFullAccess() },
            onScanLocations = { scanSetupDialog.show() },
            onImagesToPdf = { launchImagesPicker() },
            onPdfTools = { tools.showTools() },
            onBackup = { tools.showBackup() },
            onReadingTime = { tools.showReadingTime() },
        )
        onBackPressedDispatcher.addCallback(this, homeBackCallback)
        binding.homeMenuButton.setOnClickListener { menuDialog.show() }
    }

    private fun askImagesPdfName(images: List<Uri>) {
        val input = android.widget.EditText(this).apply {
            setSingleLine()
            hint = getString(R.string.images_to_pdf_name_hint)
            setText(
                "Images_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
            )
            selectAll()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val holder = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.images_to_pdf_title, images.size))
            .setView(holder)
            .setPositiveButton(R.string.images_to_pdf_create) { _, _ ->
                createPdfFromImages(images, input.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun createPdfFromImages(images: List<Uri>, name: String) {
        val progress = androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(getString(R.string.images_to_pdf_progress, 0, images.size))
            .setCancelable(false)
            .show()
        lifecycleScope.launch {
            val result = ImagesToPdf.create(this@HomeActivity, images, name) { done, total ->
                runOnUiThread {
                    progress.setMessage(getString(R.string.images_to_pdf_progress, done, total))
                }
            }
            progress.dismiss()
            if (result == null) {
                toast(this@HomeActivity, R.string.images_to_pdf_failed, Toast.LENGTH_LONG)
                return@launch
            }
            AppSnackbar.make(
                binding.root,
                getString(R.string.images_to_pdf_done, result.displayName),
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.images_to_pdf_open) { openInReader(result.uri) }.show()
            rendering.refresh()
        }
    }

    private fun setupOpenFab() {
        binding.homeGlassBar.setContent {
            HomeGlassBar(
                state = glassBarState,
                pager = binding.homePager,
                titles = listOf(
                    getString(R.string.home_tab_recent),
                    getString(R.string.home_tab_library),
                    getString(R.string.home_tab_folders),
                ),
                icons = listOf(R.drawable.ic_history, R.drawable.ic_book_bookmark, R.drawable.ic_folder),
                fabDescription = getString(R.string.home_open_pdf),
                actions = listOf(
                    GlassAction(getString(R.string.home_open_pdf), R.drawable.ic_open_pdf) { binding.openPdfFab.performClick() },
                    GlassAction(getString(R.string.home_open_pdf_incognito), R.drawable.ic_incognito) { binding.openPdfFab.performLongClick() },
                    GlassAction(getString(R.string.images_to_pdf), R.drawable.ic_images_to_pdf) { launchImagesPicker() },
                    GlassAction("Extract pages", R.drawable.ic_tool_extract) { tools.extractPages() },
                    GlassAction("Delete pages", R.drawable.ic_tool_delete) { tools.deletePages() },
                    GlassAction("Reverse page order", R.drawable.ic_tool_reverse) { tools.reverseOrder() },
                    GlassAction("Merge PDFs", R.drawable.ic_tool_merge) { tools.mergePdfs() },
                    GlassAction("Protect with password", R.drawable.ic_tool_lock) { tools.protectPdf() },
                    GlassAction("Export pages as PNG", R.drawable.ic_images_to_pdf) { tools.exportPng() },
                    GlassAction("Export pages as JPEG", R.drawable.ic_images_to_pdf) { tools.exportJpeg() },
                ),
                onOpenPdfIncognito = { binding.openPdfFab.performLongClick() },
                onSearch = { showSearch() },
                onMenuToggle = { open ->
                    updateBackState()
                    val params = binding.homeGlassBar.layoutParams
                    params.height = if (open) android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    else resources.getDimensionPixelSize(R.dimen.home_glass_bar_height)
                    binding.homeGlassBar.layoutParams = params
                },
            )
        }
        binding.openPdfFab.setOnClickListener { launchPdfPicker(pdfPicker) }
        binding.openPdfFab.setOnLongClickListener {
            if (launchPdfPicker(pdfPickerIncognito)) {
                toast(this, R.string.open_in_incognito_hint, Toast.LENGTH_SHORT)
            }
            true
        }
    }

    private fun launchPdfPicker(picker: ActivityResultLauncher<Array<String>>): Boolean {
        return picker.launchPicker(arrayOf(PDF.FILE_TYPE)) {
            AppSnackbar.make(binding.root, R.string.toast_pick_file_error, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun maybeShowWhatsNew(launchIntro: Boolean) {
        if (!launchIntro) {
            showWhatsNewOnFirstRun(consumeWhatsNewDue())
        }
    }

    private fun setupPager() {
        binding.homePager.adapter = HomeTabsAdapter { tab, page ->
            when (tab) {
                HomeTab.RECENT -> recentTab.attach(page.recyclerView)
                HomeTab.LIBRARY -> libraryTab.attach(page.recyclerView)
                HomeTab.FOLDERS -> foldersTab.attach(page.recyclerView)
            }
            setupPullToRefresh(page.swipeRefresh)
        }
        binding.homePager.offscreenPageLimit = HomeTab.entries.size - 1

        TabLayoutMediator(binding.homeTabs, binding.homePager) { tab, position ->
            tab.setIcon(
                when (HomeTab.entries[position]) {
                    HomeTab.RECENT -> R.drawable.ic_history
                    HomeTab.LIBRARY -> R.drawable.ic_book_bookmark
                    HomeTab.FOLDERS -> R.drawable.ic_folder
                }
            )
            tab.setText(
                when (HomeTab.entries[position]) {
                    HomeTab.RECENT -> R.string.home_tab_recent
                    HomeTab.LIBRARY -> R.string.home_tab_library
                    HomeTab.FOLDERS -> R.string.home_tab_folders
                }
            )
        }.attach()
        binding.homeTabs.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                binding.homeHeadline.text = tab.text
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
        })
        binding.homeHeadline.text = binding.homeTabs.getTabAt(binding.homeTabs.selectedTabPosition)?.text

        binding.homePager.setCurrentItem(pref.getHomeTab().ordinal, false)
        binding.homePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                pref.setHomeTab(HomeTab.entries[position])
                selectionController.finish()
                updateBackState()
                rendering.republishDebugState()
            }
        })
    }

    private fun updateBackState() {
        homeBackCallback.isEnabled = glassBarState.menuOpen || selectionController.wantsBackButton || foldersCanGoBack()
    }

    private fun foldersCanGoBack(): Boolean {
        return currentTab() == HomeTab.FOLDERS && foldersTab.canGoBack()
    }

    private fun currentTab(): HomeTab = HomeTab.entries[binding.homePager.currentItem]

    private fun showWhatsNewOnFirstRun(release: WhatsNewRelease? = null) {
        val plan = LaunchPlan.decide(
            firstInstall = false,
            homeDisabled = false,
            showFeaturesDialog = release != null || pref.getShowFeaturesDialog(),
            lastSeenVersionCode = BuildConfig.VERSION_CODE,
            currentVersionCode = BuildConfig.VERSION_CODE,
        )
        val requestedRelease = release ?: plan.release ?: return
        applyLaunchWrites(plan.writes)
        lifecycleScope.launch {
            delay(500)
            if (!isFinishing) {
                startActivity(WhatsNewActivity.createIntent(this@HomeActivity, requestedRelease))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        libraryScanner.startObserving(this)
        libraryTab.onHostStarted()
    }

    override fun onStop() {
        refreshJobs.toList().forEach { it.cancel() }
        rendering.onStop()
        libraryTab.onHostStopped()
        libraryScanner.stopObserving(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRelocateIntent(intent)
    }

    private fun handleRelocateIntent(intent: Intent) {
        val relocateHash = intent.getStringExtra(EXTRA_RELOCATE_HASH) ?: return
        intent.removeExtra(EXTRA_RELOCATE_HASH)
        relocateController.handleMissingFile(relocateHash)
    }

    override fun onResume() {
        super.onResume()
        applyGlassStyle()
        rendering.onResume()
        showBackupNoticesIfNeeded()
    }

    private fun showBackupNoticesIfNeeded() {
        pref.getImportResultPending()?.let { message ->
            pref.setImportResultPending(null)
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.backup_import_title)
                .setMessage(message)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
        val failure = BackupNotices.shouldShowFailureNotice(pref)
        if (!failure && !BackupNotices.shouldShowStaleNotice(pref)) {
            return
        }
        val messageRes = if (failure) R.string.auto_backup_failure_notice else R.string.auto_backup_stale_notice
        val snackbar = AppSnackbar.make(binding.root, messageRes, Snackbar.LENGTH_INDEFINITE)
        snackbar.setAction(R.string.auto_backup_notice_action) {
            BackupNotices.acknowledge(pref)
            startActivity(
                Intent(this, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_PAGE, SettingsPage.BACKUP.name)
            )
        }
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (event == DISMISS_EVENT_SWIPE) {
                    BackupNotices.acknowledge(pref)
                }
            }
        })
        snackbar.show()
    }

    private fun setupSearch() {
        searchPopup = GlassSearchPopup(this) {
            selectionController.finish()
            rendering.republishDebugState()
        }

        searchResultsAdapter = LibraryAdapter(
            coverCache = coverCache,
            scope = lifecycleScope,
            functions = this,
            pref = pref,
            selection = { selectionController.selectedKeys },
        )
        searchResultsAdapter.viewMode = HomeViewMode.LIST
        searchPopup.results.layoutManager = LinearLayoutManager(this)
        searchPopup.results.adapter = searchResultsAdapter

        searchPopup.editText.doOnTextChanged { _, _, _, _ ->
            rendering.submitSearchResults()
        }
    }

    private fun showSearch() {
        glassBarState.menuOpen = false
        searchPopup.show()
        rendering.submitSearchResults()
        rendering.republishDebugState()
    }

    private fun setupPullToRefresh(swipeRefresh: SwipeRefreshLayout) {
        swipeRefresh.setColorSchemeColors(
            MaterialColors.getColor(swipeRefresh, androidx.appcompat.R.attr.colorPrimary, 0)
        )
        swipeRefresh.setProgressBackgroundColorSchemeColor(
            MaterialColors.getColor(swipeRefresh, com.google.android.material.R.attr.colorSurface, 0)
        )
        swipeRefresh.setOnRefreshListener {
            val baseline = libraryScanner.index.value
            rendering.invalidateAvailability()
            libraryScanner.refresh(ScanRefreshReason.MANUAL)
            val job = lifecycleScope.launch {
                try {
                    libraryScanner.index.first { index ->
                        !index.active && (
                            index.generation > baseline.generation ||
                                !permissionManager.hasFullAccess() ||
                                index.revision > baseline.revision && (
                                    index.phase == ScanPhase.PAUSED || index.phase == ScanPhase.INCOMPLETE
                                    )
                            )
                    }
                } finally {
                    swipeRefresh.isRefreshing = false
                }
            }
            refreshJobs.add(job)
            job.invokeOnCompletion { refreshJobs.remove(job) }
        }
    }

    private fun openInReader(uri: Uri, hash: String? = null, incognito: Boolean = false) {
        // A quick double tap must not stack two readers on top of each other.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastReaderLaunchAt < READER_LAUNCH_GUARD_MS) return
        lastReaderLaunchAt = now
        Intent(this, MainActivity::class.java).also { intent ->
            intent.data = uri
            intent.putExtra(EXTRA_FROM_HOME, true)
            hash?.let { intent.putExtra(EXTRA_RECORD_HASH, it) }
            if (incognito) {
                intent.putExtra(PDF.incognitoKey, true)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
            startActivity(intent)
        }
    }

    override fun onItemClicked(item: HomeItem) {
        if (selectionController.active) {
            selectionController.toggle(item)
            return
        }
        if (searchPopup.isShowing) {
            searchPopup.hide()
        }
        when (item.availability) {
            Availability.AVAILABLE -> {
                val unreadableRecordFile = !item.isScanOnly &&
                    item.uri.scheme == "file" &&
                    item.uri.path?.let { File(it).canRead() } != true
                if (unreadableRecordFile) {
                    relocateController.handleMissingFile(item.hash)
                } else {
                    openInReader(item.uri, item.hash.takeUnless { item.isScanOnly })
                }
            }
            Availability.ACCESS_UNKNOWN ->
                permissionManager.requestFullAccess()
            Availability.MISSING ->
                relocateController.handleMissingFile(item.hash)
        }
    }

    override fun onItemLongClicked(item: HomeItem): Boolean {
        if (searchPopup.isShowing) {
            // The selection toolbar would sit behind the popup, so show the item's options instead.
            recordOptionsDialog.show(item)
            return true
        }
        return selectionController.begin(item)
    }

    private fun selectableItems(): List<HomeItem> {
        if (searchPopup.isShowing) {
            return searchResultsAdapter.currentList
        }
        return when (currentTab()) {
            HomeTab.RECENT -> recentTab.currentItems()
            HomeTab.LIBRARY -> libraryTab.currentGridItems()
            HomeTab.FOLDERS -> foldersTab.currentItems()
        }
    }

    private fun selectionContext(): SelectionContext {
        if (searchPopup.isShowing) {
            return SelectionContext.SEARCH
        }
        return when (currentTab()) {
            HomeTab.RECENT -> SelectionContext.RECENT
            HomeTab.LIBRARY -> SelectionContext.LIBRARY
            HomeTab.FOLDERS -> SelectionContext.FOLDERS
        }
    }

    private fun notifySelectionChanged() {
        updateBackState()
        recentTab.notifySelectionChanged()
        libraryTab.notifySelectionChanged()
        foldersTab.notifySelectionChanged()
        searchResultsAdapter.notifySelectionChanged()
    }

    override fun onItemOptionsClicked(item: HomeItem) {
        recordOptionsDialog.show(item)
    }

    private fun statusBatch(items: List<HomeItem>) {
        val labels = ReadingStatus.entries
            .map { getString(it.labelRes) }
            .toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.home_set_status)
            .setItems(labels) { _, index ->
                lifecycleScope.launch {
                    val hashes = items.mapNotNull { recordOptionsDialog.ensureRecordHash(it) }
                    if (hashes.size < items.size && !historyPolicy.canRecord()) {
                        toast(this@HomeActivity, R.string.history_action_blocked, Toast.LENGTH_SHORT)
                    }
                    pdfRepository.setReadingBatch(hashes, ReadingStatus.entries[index])
                    selectionController.finish()
                    rendering.refresh()
                }
            }
            .show()
    }

    private fun removeRecentBatch(items: List<HomeItem>) {
        lifecycleScope.launch {
            val unset = LocalDateTime.parse(PdfRecord.UNSET_DATE)
            items.filter { !it.isScanOnly && it.hasBeenOpened }.forEach {
                pdfRepository.setLastOpened(it.hash, unset)
            }
            selectionController.finish()
            rendering.refresh()
        }
    }

    private fun hideBatch(items: List<HomeItem>) {
        lifecycleScope.launch {
            val hashes = items.mapNotNull { recordOptionsDialog.ensureRecordHash(it) }
            if (hashes.size < items.size && !historyPolicy.canRecord()) {
                toast(this@HomeActivity, R.string.history_action_blocked, Toast.LENGTH_SHORT)
            }
            hashes.forEach { pdfRepository.setHidden(it, true) }
            selectionController.finish()
            rendering.refresh()
        }
    }

    private fun deleteBatch(items: List<HomeItem>) {
        destructiveDialogBuilder(this)
            .setTitle(R.string.delete_dialog_title)
            .setMessage(
                resources.getQuantityString(
                    R.plurals.home_delete_batch_confirm_message, items.size, items.size
                )
            )
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch {
                    val removals = withContext(Dispatchers.IO) {
                        items.map { item -> item to DocumentRemover.remove(this@HomeActivity, item.uri) }
                    }
                    val deleted = removals.filter { it.second.deleted }
                    deleted.forEach { (item, removal) ->
                        historyCleaner.deleteDocument(item.hash)
                        coverCache.invalidate(item.coverKey)
                        removal.path?.let { libraryScanner.onFileRemoved(it) }
                    }
                    if (deleted.size < items.size) {
                        toast(this@HomeActivity, R.string.home_delete_failed, Toast.LENGTH_SHORT)
                    }
                    selectionController.finish()
                    rendering.refresh()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_FROM_HOME = "fromHome"
        private const val READER_LAUNCH_GUARD_MS = 900L
        const val EXTRA_RECORD_HASH = "recordHash"
        const val EXTRA_RELOCATE_HASH = "relocateHash"
        const val EXTRA_OPEN_ONLINE_DIALOG = "openOnlineDialog"
    }
}
