package com.example.pillreminder.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pillreminder.PillApp
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.receiver.ReminderNotifications
import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class PillViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PillApp
    private val repository = app.repository

    private val _today = MutableStateFlow(repository.today())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _selectedTab = MutableStateFlow(TAB_TODAY)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _pills = MutableStateFlow<List<Pill>>(emptyList())
    val pills: StateFlow<List<Pill>> = _pills.asStateFlow()

    /** False until Room delivers the first list, so the UI never flashes the empty state on a cold start. */
    private val _pillsLoaded = MutableStateFlow(false)
    val pillsLoaded: StateFlow<Boolean> = _pillsLoaded.asStateFlow()

    val todayLogs: StateFlow<List<DoseLog>> = _today
        .flatMapLatest { date -> repository.observeLogsForDate(ScheduleUtils.dateKey(date)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val historyLogs: StateFlow<List<DoseLog>> = _today
        .flatMapLatest { date ->
            repository.observeLogsSince(ScheduleUtils.dateKey(date.minusDays((HISTORY_DAYS - 1).toLong())))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            repository.observePills().collect { list ->
                _pills.value = list
                _pillsLoaded.value = true
            }
        }
        // Reminder registration happens in onResume(), which also runs right after a cold start,
        // so alarms are not scheduled twice during launch.
    }

    fun selectTab(index: Int) {
        _selectedTab.value = index
    }

    fun showToday() {
        _selectedTab.value = TAB_TODAY
    }

    /** Called when the UI returns to the foreground: roll the date over and repair alarms. */
    fun onResume() {
        refreshDate()
        viewModelScope.launch {
            runCatching { repository.rescheduleAll() }
        }
    }

    /** Re-reads the current date, e.g. after midnight while the app stays open. */
    fun refreshDate() {
        _today.value = repository.today()
    }

    fun takeDose(pill: Pill) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            val taken = repository.takeDose(pill, date)
            ReminderNotifications.cancel(app, pill.id)
            _message.value = if (taken) {
                "${pill.name} marked as taken"
            } else {
                "${pill.name} was already taken today"
            }
        }
    }

    fun skipDose(pill: Pill) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            repository.skipDose(pill, date)
            ReminderNotifications.cancel(app, pill.id)
            _message.value = "${pill.name} skipped for today"
        }
    }

    fun undoDose(pill: Pill) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            repository.undoDose(pill.id, ScheduleUtils.dateKey(date))
            _message.value = "Reverted today's entry for ${pill.name}"
        }
    }

    fun savePill(pill: Pill) {
        viewModelScope.launch {
            val isNew = pill.id == 0L
            val savedId = repository.savePill(pill)
            ReminderNotifications.cancel(app, savedId)
            _message.value = when {
                isNew && pill.asNeeded -> "${pill.name} added to your medicine cabinet"
                isNew -> "${pill.name} added — reminder set for ${ScheduleUtils.timeLabel(pill)}"
                else -> "${pill.name} updated"
            }
        }
    }

    fun deletePill(pill: Pill) {
        viewModelScope.launch {
            repository.deletePill(pill)
            ReminderNotifications.cancel(app, pill.id)
            _message.value = "${pill.name} and its history were deleted"
        }
    }

    fun refillPill(pill: Pill, amount: Int) {
        viewModelScope.launch {
            repository.refill(pill.id, amount)
            _message.value = "Added $amount to ${pill.name}"
        }
    }

    fun exportBackup(uri: Uri, password: String?) {
        viewModelScope.launch {
            runCatching {
                val json = repository.exportBackup(password?.takeIf { it.isNotEmpty() })
                withContext(Dispatchers.IO) {
                    val stream = app.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Could not open the selected file for writing")
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
            }.onSuccess {
                _message.value = if (password.isNullOrEmpty()) "Backup saved" else "Encrypted backup saved"
            }.onFailure { error ->
                _message.value = "Backup failed: ${error.message ?: "unknown error"}"
            }
        }
    }

    fun importBackup(uri: Uri, password: String?, merge: Boolean) {
        viewModelScope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("Could not read the selected file")
                }
                repository.importBackup(text, password?.takeIf { it.isNotEmpty() }, merge)
            }.onSuccess { result ->
                _message.value = if (merge) {
                    "Restored: ${result.pillsAdded} new medicines, ${result.pillsUpdated} already present, ${result.logsAdded} new history entries"
                } else {
                    "Restored ${result.pillsAdded} medicines and ${result.logsAdded} history entries"
                }
            }.onFailure { error ->
                _message.value = "Restore failed: ${error.message ?: "unknown error"}"
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    companion object {
        const val TAB_TODAY = 0
        const val TAB_MEDICINES = 1
        const val TAB_HISTORY = 2
        const val TAB_SETTINGS = 3
        const val HISTORY_DAYS = 30
    }
}
