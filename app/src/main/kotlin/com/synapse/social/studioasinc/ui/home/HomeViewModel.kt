package com.synapse.social.studioasinc.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synapse.social.studioasinc.data.repository.SettingsRepository
import com.synapse.social.studioasinc.shared.domain.model.User
import com.synapse.social.studioasinc.shared.domain.usecase.auth.GetCurrentUserIdUseCase
import com.synapse.social.studioasinc.shared.domain.usecase.chat.GetConversationsUseCase
import com.synapse.social.studioasinc.shared.domain.usecase.user.GetCurrentUserAvatarUseCase
import com.synapse.social.studioasinc.shared.domain.usecase.user.GetUserProfileUseCase
import com.synapse.social.studioasinc.ui.settings.NavigationPlacement
import com.synapse.social.studioasinc.ui.settings.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val getCurrentUserAvatarUseCase: GetCurrentUserAvatarUseCase,
    private val settingsRepository: SettingsRepository,
    private val getConversationsUseCase: GetConversationsUseCase,
    private val getCurrentUserIdUseCase: GetCurrentUserIdUseCase,
    private val getUserProfileUseCase: GetUserProfileUseCase
) : ViewModel() {

    val navigationPlacement: StateFlow<NavigationPlacement> = settingsRepository.navigationPlacement
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000),
            com.synapse.social.studioasinc.data.local.database.settings.SettingsConstants.DEFAULT_NAVIGATION_PLACEMENT)

    private val _userAvatarUrl = MutableStateFlow<String?>(null)
    val userAvatarUrl: StateFlow<String?> = _userAvatarUrl.asStateFlow()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _unreadMessageCount = MutableStateFlow(0)
    val unreadMessageCount: StateFlow<Int> = _unreadMessageCount.asStateFlow()

    init { loadUserAvatar(); loadProfile(); loadUnreadMessages() }

    private fun loadUserAvatar() { viewModelScope.launch {
        getCurrentUserAvatarUseCase().onSuccess { _userAvatarUrl.value = it } } }

    private fun loadProfile() { viewModelScope.launch {
        val uid = getCurrentUserIdUseCase() ?: return@launch
        getUserProfileUseCase(uid).onSuccess { user ->
            _currentUser.value = user
            if (_userAvatarUrl.value == null) _userAvatarUrl.value = user?.avatar
        } } }

    fun loadUnreadMessages() { viewModelScope.launch {
        getConversationsUseCase().onSuccess { conversations ->
            _unreadMessageCount.value = conversations.sumOf { it.unreadCount } } } }

    fun toggleTheme() { viewModelScope.launch {
        val current = settingsRepository.themeMode.first()
        val next = if (current == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        settingsRepository.setThemeMode(next)
        com.synapse.social.studioasinc.feature.shared.theme.ThemeManager.applyThemeMode(next)
    } }
}
