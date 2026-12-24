package com.synapse.social.studioasinc.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.synapse.social.studioasinc.R
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.coroutines.launch

@Serializable
private data class SubRow(@SerialName("is_active") val isActive: Boolean = false, val tier: String = "premium")
@Serializable
private data class PaymentInsert(
    val tier: String, val period: String, @SerialName("amount_egp") val amount: Int,
    @SerialName("sender_number") val sender: String,
    @SerialName("transaction_reference") val reference: String? = null
)
@Serializable
private data class PremiumUserRow(@SerialName("account_premium") val premium: Boolean = false, val verify: Boolean = false)

private data class Tier(val nameRes: Int, val features: List<Pair<String, Boolean>>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SynapsePlusScreen(onBackClick: () -> Unit) {
    var yearly by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(1) }
    var activeTier by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var sender by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var payError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val prices = listOf(50 to 500, 100 to 1000, 200 to 2000)
    val amount = if (yearly) prices[selected].second else prices[selected].first
    LaunchedEffect(Unit) {
        runCatching {
            val client = com.synapse.social.studioasinc.shared.core.network.SupabaseClient.client
            val uid = client.auth.currentUserOrNull()?.id
            if (uid != null) {
                val sub = client.from("synapse_plus_subscriptions").select {
                    filter { eq("user_id", uid) } }.decodeList<SubRow>().firstOrNull()
                val user = client.from("users").select {
                    filter { eq("uid", uid) } }.decodeList<PremiumUserRow>().firstOrNull()
                activeTier = when {
                    sub?.isActive == true -> sub.tier
                    user?.premium == true -> "premium"
                    else -> null
                }
            }
        }
        loaded = true
    }
    val common = listOf(
        "Verified checkmark" to true, "Edit post" to true, "Longer posts" to true,
        "Undo post" to true, "Bookmark folders" to true, "Post analytics" to true,
        "Syra AI access" to true, "Hide likes option" to true, "Pinned post" to true
    )
    val tiers = listOf(
        Tier(R.string.premium_tier_basic, common.mapIndexed { i, f -> f.first to (i < 4) }),
        Tier(R.string.premium_tier_premium, common + listOf("Priority in replies" to true, "Longer video uploads" to true, "Custom theme accent" to true)),
        Tier(R.string.premium_tier_plus, common + listOf("Priority in replies" to true, "Longer video uploads" to true, "Custom theme accent" to true, "No ads" to true, "Profile customization" to true))
    )
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.premium_title), fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item {
                Text(
                    if (!loaded) stringResource(R.string.drawer_loading)
                    else if (activeTier != null) stringResource(R.string.premium_active) + " · " + activeTier
                    else stringResource(R.string.premium_not_active),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    FilterChip(selected = !yearly, onClick = { yearly = false },
                        label = { Text(stringResource(R.string.premium_monthly)) })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = yearly, onClick = { yearly = true },
                        label = { Text(stringResource(R.string.premium_yearly)) })
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiers.forEachIndexed { index, tier ->
                        FilterChip(selected = selected == index, onClick = { selected = index },
                            label = { Text(stringResource(tier.nameRes)) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            items(tiers[selected].features.size) { i ->
                val (label, included) = tiers[selected].features[i]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (included) Icons.Filled.Check else Icons.Filled.Close, contentDescription = null,
                        tint = if (included) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp)); Text(label)
                }
            }
            item {
                Text("Vodafone Cash", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Transfer " + amount + " EGP to this Vodafone Cash number, then enter the number you sent from. Approval is manual by the admin after checking the transfer; Premium activates once approved.")
                Spacer(Modifier.height(8.dp))
                Text("01013632508", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(sender, { sender = it }, label = { Text("Your Vodafone Cash number") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(reference, { reference = it }, label = { Text("Transaction reference (optional)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(enabled = sender.isNotBlank() && !sent, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        payError = false
                        runCatching {
                            val client = com.synapse.social.studioasinc.shared.core.network.SupabaseClient.client
                            client.from("premium_payment_requests").insert(PaymentInsert(
                                tier = listOf("basic", "premium", "premium_plus")[selected],
                                period = if (yearly) "yearly" else "monthly",
                                amount = amount, sender = sender.trim(),
                                reference = reference.trim().ifBlank { null }))
                        }.onSuccess { sent = true }.onFailure { payError = true }
                    }
                }) { Text(stringResource(R.string.premium_subscribe) + " · " + amount + " EGP") }
                if (sent) Text("Request sent. It is pending manual approval.",
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                if (payError) Text(stringResource(R.string.drawer_error),
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
