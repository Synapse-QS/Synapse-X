package com.synapse.social.studioasinc.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synapse.social.studioasinc.R
import com.synapse.social.studioasinc.feature.shared.theme.AppColors
import com.synapse.social.studioasinc.feature.shared.theme.Spacing
import com.synapse.social.studioasinc.shared.core.network.SupabaseClient as SharedSupabaseClient
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class AdminUserDto(
    val uid: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val avatar: String? = null,
    val verify: Boolean = false,
    @SerialName("account_premium") val accountPremium: Boolean = false,
    @SerialName("is_admin") val isAdmin: Boolean = false,
    val banned: Boolean = false
)

@Serializable
data class AdminReportDto(
    val id: String,
    val kind: String,
    @SerialName("reporter_id") val reporterId: String? = null,
    @SerialName("target_id") val targetId: String? = null,
    val reason: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class AdminSyraStatsDto(val total: Long = 0, val replied: Long = 0, val failed: Long = 0)

data class AdminUiState(
    val isAdmin: Boolean? = null,
    val isLoading: Boolean = false,
    val users: List<AdminUserDto> = emptyList(),
    val reports: List<AdminReportDto> = emptyList(),
    val syraStats: AdminSyraStatsDto? = null,
    val error: String? = null
)

@HiltViewModel
class AdminViewModel @Inject constructor() : ViewModel() {
    private val client = SharedSupabaseClient.client
    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    init { refresh() }

    fun refresh(search: String = "") {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val isAdmin = client.postgrest.rpc("admin_me").decodeAs<Boolean>()
                if (!isAdmin) {
                    _uiState.update { it.copy(isAdmin = false, isLoading = false) }
                    return@launch
                }
                val users = client.postgrest.rpc("admin_list_users", buildJsonObject {
                    put("p_search", search)
                }).decodeList<AdminUserDto>()
                val reports = client.postgrest.rpc("admin_list_reports").decodeList<AdminReportDto>()
                val stats = client.postgrest.rpc("admin_syra_stats").decodeList<AdminSyraStatsDto>().firstOrNull()
                _uiState.update {
                    it.copy(isAdmin = true, isLoading = false, users = users, reports = reports, syraStats = stats)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun setFlag(user: AdminUserDto, flag: String, value: Boolean) {
        viewModelScope.launch {
            try {
                client.postgrest.rpc("admin_set_user_flag", buildJsonObject {
                    put("p_uid", user.uid); put("p_flag", flag); put("p_value", value)
                })
                _uiState.update { state ->
                    state.copy(users = state.users.map {
                        if (it.uid != user.uid) it else when (flag) {
                            "verify" -> it.copy(verify = value)
                            "account_premium" -> it.copy(accountPremium = value)
                            "is_admin" -> it.copy(isAdmin = value)
                            "banned" -> it.copy(banned = value)
                            else -> it
                        }
                    })
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun deleteReportedPost(report: AdminReportDto) {
        val postId = report.targetId ?: return
        viewModelScope.launch {
            try {
                client.postgrest.rpc("admin_delete_post", buildJsonObject { put("p_post_id", postId) })
                dismissReport(report)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun dismissReport(report: AdminReportDto) {
        viewModelScope.launch {
            try {
                client.postgrest.rpc("admin_dismiss_report", buildJsonObject {
                    put("p_kind", report.kind); put("p_id", report.id)
                })
                _uiState.update { it.copy(reports = it.reports.filterNot { r -> r.id == report.id }) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(viewModel: AdminViewModel, onBackClick: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    var search by remember { mutableStateOf("") }
    Scaffold(
        containerColor = AppColors.screenBackground,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.admin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.screenBackground)
            )
        }
    ) { padding ->
        when {
            state.isLoading && state.isAdmin == null -> Box(
                Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            state.isAdmin == false -> Box(
                Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center
            ) { Text(stringResource(R.string.admin_not_authorized)) }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = Spacing.space16),
                verticalArrangement = Arrangement.spacedBy(Spacing.space12),
                contentPadding = PaddingValues(vertical = Spacing.space12)
            ) {
                state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                state.syraStats?.let { stats ->
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(Spacing.space16)) {
                                Text(stringResource(R.string.admin_syra_title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.admin_syra_stats, stats.total, stats.replied, stats.failed))
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it; viewModel.refresh(it) },
                        label = { Text(stringResource(R.string.admin_search_users)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item { Text(stringResource(R.string.admin_users_title), style = MaterialTheme.typography.titleMedium) }
                items(state.users, key = { it.uid }) { user ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Spacing.space16), verticalArrangement = Arrangement.spacedBy(Spacing.space8)) {
                            Text(
                                user.displayName?.takeIf { it.isNotBlank() } ?: user.username ?: user.uid,
                                style = MaterialTheme.typography.titleSmall
                            )
                            user.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall) }
                            AdminFlagRow(stringResource(R.string.admin_flag_verified), user.verify) {
                                viewModel.setFlag(user, "verify", it)
                            }
                            AdminFlagRow(stringResource(R.string.admin_flag_premium), user.accountPremium) {
                                viewModel.setFlag(user, "account_premium", it)
                            }
                            AdminFlagRow(stringResource(R.string.admin_flag_admin), user.isAdmin) {
                                viewModel.setFlag(user, "is_admin", it)
                            }
                            AdminFlagRow(stringResource(R.string.admin_flag_banned), user.banned) {
                                viewModel.setFlag(user, "banned", it)
                            }
                        }
                    }
                }
                item { Text(stringResource(R.string.admin_reports_title), style = MaterialTheme.typography.titleMedium) }
                if (state.reports.isEmpty()) {
                    item { Text(stringResource(R.string.admin_no_reports)) }
                }
                items(state.reports, key = { it.kind + it.id }) { report ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(Spacing.space16), verticalArrangement = Arrangement.spacedBy(Spacing.space8)) {
                            Text("${report.kind}: ${report.reason ?: ""}", style = MaterialTheme.typography.bodyMedium)
                            report.targetId?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.space8)) {
                                if (report.kind == "post") {
                                    Button(onClick = { viewModel.deleteReportedPost(report) }) {
                                        Text(stringResource(R.string.admin_delete_post))
                                    }
                                }
                                OutlinedButton(onClick = { viewModel.dismissReport(report) }) {
                                    Text(stringResource(R.string.admin_dismiss_report))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminFlagRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
