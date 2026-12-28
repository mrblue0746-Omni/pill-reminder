package com.omnipill.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnipill.app.PillApp
import com.omnipill.app.R
import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import com.omnipill.app.receiver.RefillNotifications
import com.omnipill.app.receiver.ReminderNotifications
import com.omnipill.app.security.AppLockManager
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.widget.PillWidgetUpdater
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

    private fun tr(id: Int, vararg args: Any): String =
        AppLocale.wrap(app).getString(id, *args)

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
                tr(R.string.snack_dose_taken, doseLabel(pill, time))
            } else {
                tr(R.string.snack_dose_already_taken, doseLabel(pill, time))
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
            _message.value = tr(R.string.snack_dose_skipped, doseLabel(pill, time))
            refreshRefillReminders()
        }
    }

    fun undoDose(pill: Pill, time: LocalTime? = null) {
        viewModelScope.launch {
            val date = repository.today()
            _today.value = date
            repository.undoDose(pill.id, ScheduleUtils.dateKey(date), slotKeyFor(pill, time))
            _message.value = tr(R.string.snack_dose_reverted, doseLabel(pill, time))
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
                isNew && pill.asNeeded -> tr(R.string.snack_medicine_added_as_needed, pill.name)
                isNew -> tr(
                    R.string.snack_medicine_added_scheduled,
                    pill.name,
                    ScheduleUtils.timeLabels(pill)
                )
                else -> tr(R.string.snack_medicine_updated, pill.name)
            }
            refreshRefillReminders()
        }
    }

    fun deletePill(pill: Pill) {
        viewModelScope.launch {
            repository.deletePill(pill)
            ReminderNotifications.cancelAll(app, pill)
            _message.value = tr(R.string.snack_medicine_deleted, pill.name)
            refreshRefillReminders()
        }
    }

    fun refillPill(pill: Pill, amount: Int) {
        viewModelScope.launch {
            repository.refill(pill.id, amount)
            _message.value = tr(R.string.snack_refill_added, amount, pill.name)
            refreshRefillReminders()
        }
    }

    fun exportBackup(uri: Uri, password: String?) {
        viewModelScope.launch {
            runCatching {
                val json = repository.exportBackup(password?.takeIf { it.isNotEmpty() })
                withContext(Dispatchers.IO) {
                    val stream = app.contentResolver.openOutputStream(uri, "wt")
                        ?: error(tr(R.string.error_could_not_open_writing))
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
            }.onSuccess {
                _message.value = tr(
                    if (password.isNullOrEmpty()) R.string.snack_backup_saved
                    else R.string.snack_encrypted_backup_saved
                )
            }.onFailure { error ->
                _message.value = tr(
                    R.string.snack_backup_failed,
                    error.message ?: tr(R.string.error_unknown)
                )
            }
        }
    }

    fun importBackup(uri: Uri, password: String?, merge: Boolean) {
        viewModelScope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error(tr(R.string.error_could_not_read_file))
                }
                repository.importBackup(text, password?.takeIf { it.isNotEmpty() }, merge)
            }.onSuccess { result ->
                _message.value = if (merge) {
                    tr(
                        R.string.snack_restore_merged,
                        result.pillsAdded,
                        result.pillsUpdated,
                        result.logsAdded
                    )
                } else {
                    tr(R.string.snack_restore_replaced, result.pillsAdded, result.logsAdded)
                }
                refreshRefillReminders()
            }.onFailure { error ->
                _message.value = tr(
                    R.string.snack_restore_failed,
                    error.message ?: tr(R.string.error_unknown)
                )
            }
        }
    }

    fun setAppLockPin(pin: String) {
        if (AppLockManager.setPin(app, pin)) {
            _appLockEnabled.value = true
            _message.value = tr(R.string.snack_app_lock_enabled)
        }
    }

    fun changeAppLockPin(currentPin: String, newPin: String): Boolean {
        if (!AppLockManager.verifyPin(app, currentPin)) return false
        if (!AppLockManager.setPin(app, newPin)) return false
        _appLockEnabled.value = true
        _message.value = tr(R.string.snack_app_lock_changed)
        return true
    }

    fun disableAppLock(currentPin: String): Boolean {
        if (!AppLockManager.verifyPin(app, currentPin)) return false
        AppLockManager.clearPin(app)
        _appLockEnabled.value = false
        _message.value = tr(R.string.snack_app_lock_off)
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
