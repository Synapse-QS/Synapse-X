package com.synapse.social.studioasinc.admin

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.synapse.social.studioasinc.feature.shared.main.MainActivity
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

private val client get() = com.synapse.social.studioasinc.shared.core.network.SupabaseClient.client

@Serializable private data class AdminUser(
    val uid: String, val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val verify: Boolean = false, @SerialName("account_premium") val premium: Boolean = false,
    val banned: Boolean = false, @SerialName("is_admin") val isAdmin: Boolean = false)
@Serializable private data class PayReq(
    val id: String, @SerialName("user_id") val userId: String, val tier: String, val period: String,
    @SerialName("amount_egp") val amount: Int, @SerialName("sender_number") val sender: String,
    @SerialName("transaction_reference") val reference: String? = null, val status: String)
@Serializable private data class ReportRow(
    val id: String, @SerialName("target_id") val targetId: String? = null,
    val kind: String? = null, val reason: String? = null)

class AdminActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    AdminScreen(onOpenMain = { startActivity(Intent(this, MainActivity::class.java)) })
                }
            }
        }
    }
}

@Composable
fun AdminScreen(onOpenMain: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var users by remember { mutableStateOf<List<AdminUser>>(emptyList()) }
    var payments by remember { mutableStateOf<List<PayReq>>(emptyList()) }
    var reports by remember { mutableStateOf<List<ReportRow>>(emptyList()) }
    var stats by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        runCatching {
            users = client.postgrest.rpc("admin_list_users").decodeList<AdminUser>()
            payments = client.postgrest.rpc("admin_list_payment_requests").decodeList<PayReq>()
            reports = runCatching { client.postgrest.rpc("admin_list_reports").decodeList<ReportRow>() }.getOrDefault(emptyList())
            stats = runCatching { client.postgrest.rpc("admin_stats").data }.getOrDefault("")
            error = null
        }.onFailure { error = "Admin access required. Sign in with the admin account in the main app screen, then return here." }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Synapse Admin", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
            Button(onClick = onOpenMain) { Text("Open sign-in") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { scope.launch { load() } }) { Text("Retry") }
        }
        TabRow(selectedTabIndex = tab) {
            listOf("Users", "Payments", "Reports", "Stats").forEachIndexed { i, label ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)) {
            when (tab) {
                0 -> items(users, key = { it.uid }) { u ->
                    Column {
                        Text((u.displayName ?: u.username ?: u.uid) + " @" + (u.username ?: ""), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(u.verify, { scope.launch { flag(u.uid, "verify", !u.verify); load() } }, label = { Text("Verified") })
                            FilterChip(u.premium, { scope.launch { flag(u.uid, "premium", !u.premium); load() } }, label = { Text("Premium") })
                            FilterChip(u.banned, { scope.launch { flag(u.uid, "banned", !u.banned); load() } }, label = { Text("Banned") })
                            FilterChip(u.isAdmin, { scope.launch { flag(u.uid, "admin", !u.isAdmin); load() } }, label = { Text("Admin") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("basic", "premium", "premium_plus").forEach { tier ->
                                OutlinedButton(onClick = { scope.launch {
                                    runCatching { client.postgrest.rpc("admin_set_premium_tier", buildJsonObject {
                                        put("p_user_id", u.uid); put("p_tier", tier); put("p_active", true) }) }; load() } }) {
                                    Text(tier) }
                            }
                        }
                        HorizontalDivider()
                    }
                }
                1 -> items(payments, key = { it.id }) { p ->
                    Column {
                        Text("${p.tier} · ${p.period} · ${p.amount} EGP · ${p.status}", fontWeight = FontWeight.Bold)
                        Text("From: ${p.sender}" + (p.reference?.let { " · Ref: $it" } ?: ""))
                        if (p.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { scope.launch { review(p.id, true); load() } }) { Text("Approve") }
                            OutlinedButton(onClick = { scope.launch { review(p.id, false); load() } }) { Text("Reject") }
                        }
                        HorizontalDivider()
                    }
                }
                2 -> items(reports, key = { it.id }) { r ->
                    Column {
                        Text("${r.kind ?: "report"} · ${r.reason ?: ""}", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (r.targetId != null) Button(onClick = { scope.launch {
                                runCatching { client.postgrest.rpc("admin_delete_post", buildJsonObject { put("p_post_id", r.targetId) }) }; load() } }) {
                                Text("Delete post") }
                            OutlinedButton(onClick = { scope.launch {
                                runCatching { client.postgrest.rpc("admin_dismiss_report", buildJsonObject { put("p_kind", r.kind ?: "report"); put("p_id", r.id) }) }; load() } }) {
                                Text("Dismiss") }
                        }
                        HorizontalDivider()
                    }
                }
                else -> item {
                    Text("Users, posts, live Spaces, calls, pending payments and reports:", fontWeight = FontWeight.Bold)
                    Text(stats)
                    Spacer(Modifier.height(8.dp))
                    Text("Syra stats are available from the server (admin_syra_stats) and Spaces can be ended with admin_end_space; live moderation rows appear here after refresh.")
                    OutlinedButton(onClick = { scope.launch { load() } }) { Text("Refresh") }
                }
            }
        }
    }
}

private suspend fun flag(uid: String, name: String, value: Boolean) {
    runCatching { client.postgrest.rpc("admin_set_user_flag", buildJsonObject {
        put("p_uid", uid); put("p_flag", name); put("p_value", value) }) }
}
private suspend fun review(id: String, approve: Boolean) {
    runCatching { client.postgrest.rpc("review_premium_payment", buildJsonObject {
        put("p_request_id", id); put("p_approve", approve) }) }
}
