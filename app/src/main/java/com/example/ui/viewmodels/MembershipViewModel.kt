package com.example.ui.viewmodels

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.download.AndroidMediaStoreVideoWriter
import com.example.data.firebase.AuthManager
import com.example.data.membership.DeviceSessionInfo
import com.example.data.membership.GalleryItem
import com.example.data.membership.MembershipOpResult
import com.example.data.membership.MembershipRepository
import com.example.data.membership.RedeemStoreItem
import com.example.data.remote.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ActionBannerState {
    data object Idle : ActionBannerState
    data object Loading : ActionBannerState
    data class Success(val message: String) : ActionBannerState
    data class Error(val message: String, val code: String? = null) : ActionBannerState
    data class BackendUnavailable(val message: String) : ActionBannerState
    data class PermissionRequired(val message: String) : ActionBannerState
}

class MembershipViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = MembershipRepository.getInstance(application)
    private val authManager = AuthManager.getInstance(application)

    val authState = authManager.authState
    val entitlement = repository.entitlement
    val dynamicConfig = repository.dynamicConfig
    val membershipHistory = repository.membershipHistory
    val wallet = repository.wallet
    val transactions = repository.transactions
    val dailyClaimState = repository.dailyClaimState
    val watchEarnStatus = repository.watchEarnStatus
    val adRewardStatus = repository.adRewardStatus
    val redeemHistory = repository.redeemHistory
    val storeItems = repository.storeItems
    val storeHistory = repository.storeHistory
    val deviceState = repository.deviceState
    val galleryItems = repository.galleryItems
    val galleryDownloadHistory = repository.galleryDownloadHistory
    val goldenThemePreferred = repository.goldenThemePreferred
    val goldenThemeActive = repository.goldenThemeActive
    val backendStatusMessage = repository.backendStatusMessage

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _actionState = MutableStateFlow<ActionBannerState>(ActionBannerState.Idle)
    val actionState: StateFlow<ActionBannerState> = _actionState.asStateFlow()

    init {
        refresh()
    }

    fun clearActionState() {
        _actionState.value = ActionBannerState.Idle
    }

    fun refresh(forceConfigRefresh: Boolean = true) {
        updateConnectivityFlag()
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                repository.refreshAll(forceConfigRefresh = forceConfigRefresh)
            } finally {
                updateConnectivityFlag()
                _isRefreshing.value = false
            }
        }
    }

    fun toggleGoldenTheme(enabled: Boolean) {
        repository.setGoldenThemePreferred(enabled)
    }

    fun claimDailyReward() {
        viewModelScope.launch {
            _actionState.value = ActionBannerState.Loading
            _actionState.value = when (val res = repository.claimDailyReward()) {
                is MembershipOpResult.Success -> ActionBannerState.Success(
                    res.data.message.ifBlank {
                        buildString {
                            append("Claimed ")
                            if (res.data.pointsAwarded > 0L) append("${res.data.pointsAwarded} PV Coins")
                            if (res.data.bonusPoints > 0L) append(" (+${res.data.bonusPoints} bonus)")
                            if (res.data.premiumDaysAwarded > 0) append(" + ${res.data.premiumDaysAwarded}d Premium")
                        }
                    }
                )
                is MembershipOpResult.BackendNotConfigured -> ActionBannerState.BackendUnavailable(res.message)
                is MembershipOpResult.Unauthorized -> ActionBannerState.PermissionRequired(res.message)
                is MembershipOpResult.Offline -> ActionBannerState.Error(res.message, "OFFLINE")
                is MembershipOpResult.Error -> ActionBannerState.Error(res.message, res.code)
            }
        }
    }

    fun submitRedeemCode(code: String) {
        viewModelScope.launch {
            _actionState.value = ActionBannerState.Loading
            _actionState.value = when (val res = repository.submitRedeemCode(code)) {
                is MembershipOpResult.Success -> ActionBannerState.Success(res.data.message)
                is MembershipOpResult.BackendNotConfigured -> ActionBannerState.BackendUnavailable(res.message)
                is MembershipOpResult.Unauthorized -> ActionBannerState.PermissionRequired(res.message)
                is MembershipOpResult.Offline -> ActionBannerState.Error(res.message, "OFFLINE")
                is MembershipOpResult.Error -> ActionBannerState.Error(res.message, res.code)
            }
        }
    }

    fun redeemStoreItem(item: RedeemStoreItem) {
        viewModelScope.launch {
            _actionState.value = ActionBannerState.Loading
            _actionState.value = when (val res = repository.redeemStoreItem(item)) {
                is MembershipOpResult.Success -> ActionBannerState.Success(
                    res.data.message.ifBlank { "Redeemed ${item.name} (${res.data.pvCoinSpent} PV)" }
                )
                is MembershipOpResult.BackendNotConfigured -> ActionBannerState.BackendUnavailable(res.message)
                is MembershipOpResult.Unauthorized -> ActionBannerState.PermissionRequired(res.message)
                is MembershipOpResult.Offline -> ActionBannerState.Error(res.message, "OFFLINE")
                is MembershipOpResult.Error -> ActionBannerState.Error(res.message, res.code)
            }
        }
    }

    fun logoutDevice(session: DeviceSessionInfo) {
        viewModelScope.launch {
            _actionState.value = ActionBannerState.Loading
            _actionState.value = when (val res = repository.logoutDeviceSession(session)) {
                is MembershipOpResult.Success -> ActionBannerState.Success(res.data)
                is MembershipOpResult.BackendNotConfigured -> ActionBannerState.BackendUnavailable(res.message)
                is MembershipOpResult.Unauthorized -> ActionBannerState.PermissionRequired(res.message)
                is MembershipOpResult.Offline -> ActionBannerState.Error(res.message, "OFFLINE")
                is MembershipOpResult.Error -> ActionBannerState.Error(res.message, res.code)
            }
        }
    }

    fun downloadGalleryItem(item: GalleryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            _actionState.value = ActionBannerState.Loading
            val res = repository.downloadPermittedGalleryImage(
                item = item,
                httpClient = NetworkModule.okHttpClient,
                imageWriter = { title, mime, bytes ->
                    AndroidMediaStoreVideoWriter.saveGalleryImageToPublicPictures(
                        context = getApplication(),
                        title = title,
                        mimeType = mime,
                        bytes = bytes
                    ).getOrThrow()
                }
            )
            _actionState.value = when (res) {
                is MembershipOpResult.Success -> ActionBannerState.Success("Saved image to Pictures/ProphecyVerse/")
                is MembershipOpResult.BackendNotConfigured -> ActionBannerState.BackendUnavailable(res.message)
                is MembershipOpResult.Unauthorized -> ActionBannerState.PermissionRequired(res.message)
                is MembershipOpResult.Offline -> ActionBannerState.Error(res.message, "OFFLINE")
                is MembershipOpResult.Error -> ActionBannerState.Error(res.message, res.code)
            }
        }
    }

    private fun updateConnectivityFlag() {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        _isOffline.value = caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
