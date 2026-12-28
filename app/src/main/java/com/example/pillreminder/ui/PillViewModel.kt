package com.example.pillreminder.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pillreminder.PillApp
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.receiver.RefillNotifications
import com.example.pillreminder.receiver.ReminderNotifications
import com.example.pillreminder.security.AppLockManager
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.widget.PillWidgetUpdater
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
import java.time.LocalTime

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

    private val _appLockEnabled = MutableStateFlow(AppLockManager.isEnabled(app))
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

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

    fun showMedicines() {
        _selectedTab.value = TAB_MEDICINES
    }

    private suspend fun refreshRefillReminders() {
        runCatching {
            RefillNotifications.refresh(app, repository.getAllPills(), repository.today())
        }
        PillWidgetUpdater.refresh(app)
    }

    /** Called when the UI returns to the foreground: roll the date over and repair alarms. */
    fun onResume() {
        refreshDate()
        viewModelScope.launch {
            runCatching { repository.rescheduleAll() }
            refreshRefillReminders()
        }
    }

    /** Re-reads the current date, e.g. after midnight while the app stays open. */
    fun refreshDate() {
        _today.value = repository.today()
    }

    private fun slotKeyFor(pill: Pill, time: LocalTime?): String =
        if (pill.asNeeded) {
            ScheduleUtils.SLOT_AS_NEEDED
        } else {
            ScheduleUtils.slotKey(time ?: ScheduleUtils.timesFor(pill).first())
        }

    private fun doseLabel(pill: Pill, time: LocalTime?): String {
        if (pill.asNeeded) return pill.name
        val multiple = ScheduleUtils.timesFor(pill).size > 1
        return if (multiple) {
            "${pill.name} (${ScheduleUtils.timeLabel(time ?: ScheduleUtils.timesFor(pill).first())})"
        } else {
            pill.name
        }
    }

    fun takeDose(pill: Pill, time: LocalTime? = null) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            val taken = repository.takeDose(pill, date, time)
            ReminderNotifications.cancel(app, pill.id, slotKeyFor(pill, time))
            _message.value = if (taken) {
                "${doseLabel(pill, time)} marked as taken"
            } else {
                "${doseLabel(pill, time)} was already taken"
            }
            refreshRefillReminders()
        }
    }

    fun skipDose(pill: Pill, time: LocalTime? = null) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            repository.skipDose(pill, date, time)
            ReminderNotifications.cancel(app, pill.id, slotKeyFor(pill, time))
            _message.value = "${doseLabel(pill, time)} skipped"
            refreshRefillReminders()
        }
    }

    fun undoDose(pill: Pill, time: LocalTime? = null) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            repository.undoDose(pill.id, ScheduleUtils.dateKey(date), slotKeyFor(pill, time))
            _message.value = "Reverted today's entry for ${doseLabel(pill, time)}"
            refreshRefillReminders()
        }
    }

    fun savePill(pill: Pill) {
        viewModelScope.launch {
            val isNew = pill.id == 0L
            val previous = if (isNew) null else repository.getPill(pill.id)
            val savedId = repository.savePill(pill)
            // Clear any stale notification for both old and new reminder times.
            previous?.let { ReminderNotifications.cancelAll(app, it) }
            repository.getPill(savedId)?.let { ReminderNotifications.cancelAll(app, it) }
            _message.value = when {
                isNew && pill.asNeeded -> "${pill.name} added to your medicine cabinet"
                isNew -> "${pill.name} added — reminder set for ${ScheduleUtils.timeLabels(pill)}"
                else -> "${pill.name} updated"
            }
            refreshRefillReminders()
        }
    }

    fun deletePill(pill: Pill) {
        viewModelScope.launch {
            repository.deletePill(pill)
            ReminderNotifications.cancelAll(app, pill)
            _message.value = "${pill.name} and its history were deleted"
            refreshRefillReminders()
        }
    }

    fun refillPill(pill: Pill, amount: Int) {
        viewModelScope.launch {
            repository.refill(pill.id, amount)
            _message.value = "Added $amount to ${pill.name}"
            refreshRefillReminders()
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
                refreshRefillReminders()
            }.onFailure { error ->
                _message.value = "Restore failed: ${error.message ?: "unknown error"}"
            }
        }
    }

    fun setAppLockPin(pin: String) {
        if (AppLockManager.setPin(app, pin)) {
            _appLockEnabled.value = true
            _message.value = "App lock enabled"
        }
    }

    fun changeAppLockPin(currentPin: String, newPin: String): Boolean {
        if (!AppLockManager.verifyPin(app, currentPin)) return false
        if (!AppLockManager.setPin(app, newPin)) return false
        _appLockEnabled.value = true
        _message.value = "App lock PIN changed"
        return true
    }

    fun disableAppLock(currentPin: String): Boolean {
        if (!AppLockManager.verifyPin(app, currentPin)) return false
        AppLockManager.clearPin(app)
        _appLockEnabled.value = false
        _message.value = "App lock turned off"
        return true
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
