@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.pillreminder.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.pillreminder.R
import com.example.pillreminder.data.Pill

@Composable
fun PillScreen(viewModel: PillViewModel) {
    val pills by viewModel.pills.collectAsState()
    val pillsLoaded by viewModel.pillsLoaded.collectAsState()
    val todayLogs by viewModel.todayLogs.collectAsState()
    val historyLogs by viewModel.historyLogs.collectAsState()
    val today by viewModel.today.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val message by viewModel.message.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingPill by remember { mutableStateOf<Pill?>(null) }
    var refillTarget by remember { mutableStateOf<Pill?>(null) }
    var deleteTarget by remember { mutableStateOf<Pill?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }

    // Show the battery saver / autostart reminder each time the app starts, unless hidden.
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREF_RELIABILITY, Context.MODE_PRIVATE) }
    var startupTipHidden by remember {
        mutableStateOf(prefs.getBoolean(KEY_HIDE_STARTUP_RELIABILITY, false))
    }
    var showReliabilityDialog by rememberSaveable { mutableStateOf(!startupTipHidden) }
    val showAutostart = remember { hasAutostartSettings(context) }
    val batteryOptimizationDisabled = remember(resumeTick) { isBatteryOptimizationDisabled(context) }
    val exactAlarmsAllowed = remember(resumeTick) { areExactAlarmsAllowed(context) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResume()
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            viewModel.clearMessage()
        }
    }

    val todayListState = rememberLazyListState()
    val medicinesListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PillTopBar(
                selectedTab = selectedTab,
                pillCount = pills.size,
                onShowReliability = { showReliabilityDialog = true }
            )
        },
        bottomBar = {
            PillBottomBar(selectedTab = selectedTab, onSelect = viewModel::selectTab)
        },
        floatingActionButton = {
            if (selectedTab != PillViewModel.TAB_HISTORY && selectedTab != PillViewModel.TAB_SETTINGS) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_medication))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (!pillsLoaded) {
                // Cold start: wait for Room's first emission instead of flashing "No medications yet".
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                when (selectedTab) {
                    PillViewModel.TAB_MEDICINES -> MedicinesScreen(
                        pills = pills,
                        today = today,
                        onEdit = { editingPill = it },
                        onRefill = { refillTarget = it },
                        onDelete = { deleteTarget = it },
                        listState = medicinesListState
                    )
                    PillViewModel.TAB_HISTORY -> HistoryScreen(
                        pills = pills,
                        logs = historyLogs,
                        today = today,
                        listState = historyListState
                    )
                    PillViewModel.TAB_SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        listState = settingsListState
                    )
                    else -> TodayScreen(
                        pills = pills,
                        logs = todayLogs,
                        today = today,
                        resumeTick = resumeTick,
                        onAdd = { showAddDialog = true },
                        onTake = { pill, time -> viewModel.takeDose(pill, time) },
                        onSkip = { pill, time -> viewModel.skipDose(pill, time) },
                        onUndo = { pill, time -> viewModel.undoDose(pill, time) },
                        onDayRollover = viewModel::refreshDate,
                        listState = todayListState
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        PillEditorDialog(
            pill = null,
            onDismiss = { showAddDialog = false },
            onSave = { pill ->
                viewModel.savePill(pill)
                showAddDialog = false
            }
        )
    }
    editingPill?.let { pill ->
        PillEditorDialog(
            pill = pill,
            onDismiss = { editingPill = null },
            onSave = { updated ->
                viewModel.savePill(updated)
                editingPill = null
            }
        )
    }
    refillTarget?.let { pill ->
        RefillDialog(
            pill = pill,
            onDismiss = { refillTarget = null },
            onConfirm = { amount ->
                viewModel.refillPill(pill, amount)
                refillTarget = null
            }
        )
    }
    deleteTarget?.let { pill ->
        DeletePillDialog(
            pill = pill,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                viewModel.deletePill(pill)
                deleteTarget = null
            }
        )
    }
    if (showReliabilityDialog) {
        ReliabilityDialog(
            exactAlarmsAllowed = exactAlarmsAllowed,
            batteryOptimizationDisabled = batteryOptimizationDisabled,
            showAutostart = showAutostart,
            startupTipHidden = startupTipHidden,
            onDismiss = { showReliabilityDialog = false },
            onDontShowAgain = {
                prefs.edit().putBoolean(KEY_HIDE_STARTUP_RELIABILITY, true).apply()
                startupTipHidden = true
                showReliabilityDialog = false
            },
            onEnableExactAlarms = { openExactAlarmSettings(context) },
            onOpenBatterySettings = { openBatterySettings(context) },
            onOpenAutostartSettings = { openAutostartSettings(context) }
        )
    }
}

@Composable
private fun PillTopBar(selectedTab: Int, pillCount: Int, onShowReliability: () -> Unit) {
    val titleRes = when (selectedTab) {
        PillViewModel.TAB_MEDICINES -> R.string.top_medicines
        PillViewModel.TAB_HISTORY -> R.string.top_history
        PillViewModel.TAB_SETTINGS -> R.string.top_settings
        else -> R.string.top_today
    }
    val title = stringResource(titleRes)
    Column {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.widget_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = when {
                            selectedTab == PillViewModel.TAB_MEDICINES && pillCount > 0 ->
                                if (pillCount == 1) {
                                    stringResource(R.string.top_medicines_one, pillCount)
                                } else {
                                    stringResource(R.string.top_medicines_many, pillCount)
                                }
                            else -> title
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            actions = {
                IconButton(onClick = onShowReliability) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = stringResource(R.string.cd_reliability_info),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground
            )
        )
    }
}

@Composable
private fun PillBottomBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        val items = listOf(
            Triple(PillViewModel.TAB_TODAY, stringResource(R.string.nav_today), Icons.Default.Home),
            Triple(PillViewModel.TAB_MEDICINES, stringResource(R.string.nav_medicines), Icons.Default.List),
            Triple(PillViewModel.TAB_HISTORY, stringResource(R.string.nav_history), Icons.Default.DateRange),
            Triple(PillViewModel.TAB_SETTINGS, stringResource(R.string.nav_settings), Icons.Default.Settings)
        )
        items.forEach { (index, label, icon) ->
            NavigationBarItem(
                selected = selectedTab == index,
                onClick = { onSelect(index) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label, fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
