package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.localization.AppStrings
import com.example.model.AppLanguage
import com.example.model.NumeralSystem
import com.example.ui.MainTab
import com.example.ui.MizanViewModel
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.MappingScreen
import com.example.ui.screens.PasteTrialBalanceDialog
import com.example.ui.screens.ReportPreviewDialog
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.StatementsScreen
import com.example.ui.theme.MizanTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MizanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = state.settings.isDarkMode ?: systemDark
            val isRtl = state.settings.language == AppLanguage.AR

            MizanTheme(
                brandColorHex = state.settings.brandColorHex,
                isRtl = isRtl,
                darkTheme = darkTheme
            ) {
                MizanAppShell(
                    viewModel = viewModel
                )
            }
        }
    }
}

private data class NavItem(
    val tab: MainTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MizanAppShell(viewModel: MizanViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = remember(state.settings.language) { AppStrings(state.settings.language) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Return to Dashboard on Back press from secondary tabs
    BackHandler(enabled = state.activeTab != MainTab.DASHBOARD) {
        viewModel.selectTab(MainTab.DASHBOARD)
    }

    // Zero-permission file pickers
    val fileImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importFromUri(uri)
    }

    val saveTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportMappingTemplateToUri(uri)
    }

    val loadTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importMappingTemplateFromUri(uri)
    }

    val databaseBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }

    val databaseRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackupFromUri(uri)
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.persistLogoFromUri(uri)
        }
    }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            viewModel.completeSafSave(uri)
        } else {
            viewModel.clearPendingSafExport()
        }
    }

    LaunchedEffect(state.pendingSafExport) {
        val pending = state.pendingSafExport
        if (pending != null) {
            safExportLauncher.launch(pending.first.name)
        }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
            viewModel.clearMessages()
        }
    }

    val unmappedCount = state.summary?.unmappedCount ?: 0
    val navItems = listOf(
        NavItem(MainTab.DASHBOARD, strings.navDashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
        NavItem(MainTab.MAPPING, strings.navMapping, Icons.Rounded.AccountTree, Icons.Outlined.AccountTree, unmappedCount),
        NavItem(MainTab.STATEMENTS, strings.navStatements, Icons.Rounded.Assessment, Icons.Outlined.Assessment),
        NavItem(MainTab.REPORTS, strings.navReports, Icons.Rounded.Description, Icons.Outlined.Description)
    )

    val launchFilePicker = {
        fileImportLauncher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "text/tab-separated-values",
                "text/plain",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "*/*"
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_mizan_logo_1797704345444),
                                contentDescription = stringResource(id = R.string.cd_app_logo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Column {
                                Text(
                                    text = strings.appName,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    actions = {
                        // Quick Numeral Toggle (123 / ١٢٣)
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val next = if (state.settings.numeralSystem == NumeralSystem.WESTERN) {
                                        NumeralSystem.ARABIC_INDIC
                                    } else NumeralSystem.WESTERN
                                    viewModel.setNumeralSystem(next)
                                }
                                .testTag("quick_numerals_toggle"),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (state.settings.numeralSystem == NumeralSystem.WESTERN) "123" else "١٢٣",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        // Quick Language Toggle (AR / EN)
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(end = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.toggleLanguage() }
                                .testTag("quick_language_toggle"),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Language,
                                    contentDescription = strings.languageLabel,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (state.settings.language == AppLanguage.AR) "EN" else "عربي",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        navItems.forEach { item ->
                            val selected = state.activeTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (item.badgeCount > 0) {
                                                Badge { Text(item.badgeCount.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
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
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.size(12.dp))
                        navItems.forEach { item ->
                            val selected = state.activeTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (item.badgeCount > 0) {
                                                Badge { Text(item.badgeCount.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (state.isBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                        )
                    }

                    AnimatedContent(
                        targetState = state.activeTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "tabTransition",
                        modifier = Modifier.fillMaxSize()
                    ) { tab ->
                        when (tab) {
                            MainTab.DASHBOARD -> DashboardScreen(
                                state = state,
                                strings = strings,
                                onPickFile = launchFilePicker,
                                onOpenPaste = { viewModel.openPasteDialog(true) },
                                onLoadSample = { viewModel.loadSampleData() },
                                onClearData = { viewModel.clearAllData() },
                                onNavigateToMapping = {
                                    viewModel.updateMappingFilter(null, onlyUnmapped = true)
                                    viewModel.selectTab(MainTab.MAPPING)
                                }
                            )
                            MainTab.MAPPING -> MappingScreen(
                                state = state,
                                strings = strings,
                                onCategoryChange = { id, cat -> viewModel.updateRowCategory(id, cat) },
                                onToggleCash = { id -> viewModel.toggleCashAccount(id) },
                                onAutoMap = { viewModel.runAutoMapping() },
                                onSaveTemplate = {
                                    saveTemplateLauncher.launch("mizan_mapping_template.json")
                                },
                                onLoadTemplate = {
                                    loadTemplateLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onSearchChange = { viewModel.updateMappingSearch(it) },
                                onFilterChange = { cat, onlyUnmapped ->
                                    viewModel.updateMappingFilter(cat, onlyUnmapped)
                                },
                                onLoadSample = { viewModel.loadSampleData() }
                            )
                            MainTab.STATEMENTS -> StatementsScreen(
                                state = state,
                                strings = strings,
                                onSelectStatementTab = { viewModel.selectStatementTab(it) },
                                onLoadSample = { viewModel.loadSampleData() }
                            )
                            MainTab.REPORTS -> ReportsScreen(
                                state = state,
                                strings = strings,
                                onUpdateSettings = { viewModel.updateSettings(it) },
                                onApproveReport = { viewModel.approveCurrentReport() },
                                onPickLogo = {
                                    logoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onExportPdf = { viewModel.exportAndSharePdf() },
                                onSavePdfToDownloads = { viewModel.savePdfToDownloads() },
                                onPrintPdf = { viewModel.printPdf() },
                                onExportPptx = { viewModel.exportAndSharePptx() },
                                onSavePptxToDownloads = { viewModel.savePptxToDownloads() },
                                onOpenPreview = { viewModel.openPreviewDialog(true) },
                                onLoadSample = { viewModel.loadSampleData() },
                                onCreateBackup = { databaseBackupLauncher.launch("mizan_backup.json") },
                                onRestoreBackup = { databaseRestoreLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showPasteDialog) {
        PasteTrialBalanceDialog(
            strings = strings,
            onDismiss = { viewModel.openPasteDialog(false) },
            onAnalyze = { raw -> viewModel.importFromPastedText(raw) }
        )
    }

    if (state.showPreviewDialog) {
        ReportPreviewDialog(
            state = state,
            strings = strings,
            onDismiss = { viewModel.openPreviewDialog(false) },
            onExportPdf = { viewModel.exportAndSharePdf() }
        )
    }
}
