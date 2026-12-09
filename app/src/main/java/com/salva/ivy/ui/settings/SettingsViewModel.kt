package com.salva.ivy.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.salva.ivy.data.settings.IvySettings
import com.salva.ivy.data.settings.MediumConfidenceBehavior
import com.salva.ivy.data.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repo: SettingsRepository) : ViewModel() {

    val settings: StateFlow<IvySettings> = repo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IvySettings())

    fun setWorkAlertsEnabled(v: Boolean) = viewModelScope.launch { repo.setWorkAlertsEnabled(v) }
    fun setVoiceAlertsEnabled(v: Boolean) = viewModelScope.launch { repo.setVoiceAlertsEnabled(v) }
    fun setWorkWordRepeatCount(v: Int) = viewModelScope.launch { repo.setWorkWordRepeatCount(v) }
    fun setIncludeSenderName(v: Boolean) = viewModelScope.launch { repo.setIncludeSenderName(v) }
    fun setIncludeDate(v: Boolean) = viewModelScope.launch { repo.setIncludeDate(v) }
    fun setIncludeTime(v: Boolean) = viewModelScope.launch { repo.setIncludeTime(v) }
    fun setIncludeLocation(v: Boolean) = viewModelScope.launch { repo.setIncludeLocation(v) }
    fun setIncludeDescription(v: Boolean) = viewModelScope.launch { repo.setIncludeDescription(v) }
    fun setMediumConfidenceBehavior(v: MediumConfidenceBehavior) =
        viewModelScope.launch { repo.setMediumConfidenceBehavior(v) }
    fun setHighThreshold(v: Float) = viewModelScope.launch { repo.setHighThreshold(v) }
    fun setMediumThreshold(v: Float) = viewModelScope.launch { repo.setMediumThreshold(v) }
    fun setAlertVolumePercent(v: Int) = viewModelScope.launch { repo.setAlertVolumePercent(v) }
    fun setAlertRepeatIntervalSeconds(v: Int) = viewModelScope.launch { repo.setAlertRepeatIntervalSeconds(v) }
    fun setAlertMaxRepeats(v: Int) = viewModelScope.launch { repo.setAlertMaxRepeats(v) }
    fun setUseDndPolicyAccess(v: Boolean) = viewModelScope.launch { repo.setUseDndPolicyAccess(v) }
    fun setOnboardingComplete(v: Boolean) = viewModelScope.launch { repo.setOnboardingComplete(v) }
    fun setWatchNames(v: String) = viewModelScope.launch { repo.setWatchNames(v) }
    fun setEmailCopies(v: Boolean) = viewModelScope.launch { repo.setEmailCopies(v) }
    fun setReplyYes(v: String) = viewModelScope.launch { repo.setReplyYes(v) }
    fun setReplyNo(v: String) = viewModelScope.launch { repo.setReplyNo(v) }
    fun setPrivacyMode(v: Boolean) = viewModelScope.launch { repo.setPrivacyMode(v) }
    fun setFollowUpHours(v: Int) = viewModelScope.launch { repo.setFollowUpHours(v) }
    fun setReminderLeadMinutes(v: Int) = viewModelScope.launch { repo.setReminderLeadMinutes(v) }
    fun setDefaultRate(v: Float) = viewModelScope.launch { repo.setDefaultRate(v) }
    fun setPersistentMinutes(v: Int) = viewModelScope.launch { repo.setPersistentMinutes(v) }
    fun setOnlyWatched(v: Boolean) = viewModelScope.launch { repo.setOnlyWatched(v) }
}

class SettingsViewModelFactory(private val repo: SettingsRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(repo) as T
}
