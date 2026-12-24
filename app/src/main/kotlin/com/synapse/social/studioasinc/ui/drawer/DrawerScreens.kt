package com.synapse.social.studioasinc.ui.drawer

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.synapse.social.studioasinc.R
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private val client get() = com.synapse.social.studioasinc.shared.core.network.SupabaseClient.client

@Serializable private data class ListRow(val id: String, @SerialName("owner_id") val ownerId: String, val name: String, val description: String? = null)
@Serializable private data class ListInsert(val name: String, val description: String? = null)
@Serializable private data class CommunityRow(val id: String, @SerialName("owner_id") val ownerId: String, val name: String, val description: String? = null)
@Serializable private data class CommunityInsert(val name: String, val description: String? = null)
@Serializable private data class MemberRow(@SerialName("community_id") val communityId: String, @SerialName("member_id") val memberId: String)
@Serializable private data class MemberInsert(@SerialName("community_id") val communityId: String)
@Serializable private data class FavoriteRow(@SerialName("post_id") val postId: String)
@Serializable private data class PostRow(val id: String, @SerialName("post_text") val text: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerScaffold(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } })
    }) { content(it) }
}

@Composable
private fun CreateBox(onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.drawer_name_hint)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(desc, { desc = it }, label = { Text(stringResource(R.string.drawer_description_hint)) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (name.isNotBlank()) { onCreate(name.trim(), desc.trim()); name = ""; desc = "" } },
            modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.drawer_create)) }
    }
}

@Composable
fun ListsScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<ListRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    suspend fun load() {
        runCatching { client.from("user_lists").select().decodeList<ListRow>() }
            .onSuccess { rows = it; error = false }.onFailure { error = true }
        loading = false
    }
    LaunchedEffect(Unit) { load() }
    DrawerScaffold(stringResource(R.string.drawer_lists), onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item { CreateBox { n, d -> scope.launch {
                runCatching { client.from("user_lists").insert(ListInsert(n, d.ifBlank { null })) }; load() } } }
            if (loading) item { Text(stringResource(R.string.drawer_loading), Modifier.padding(16.dp)) }
            if (error) item { Text(stringResource(R.string.drawer_error), Modifier.padding(16.dp)) }
            if (!loading && rows.isEmpty()) item { Text(stringResource(R.string.drawer_empty_lists), Modifier.padding(16.dp)) }
            items(rows, key = { it.id }) { row ->
                ListItem(headlineContent = { Text(row.name, fontWeight = FontWeight.Bold) },
                    supportingContent = { row.description?.let { Text(it) } },
                    trailingContent = {
                        if (row.ownerId == client.auth.currentUserOrNull()?.id) {
                            TextButton(onClick = { scope.launch {
                                runCatching { client.from("user_lists").delete { filter { eq("id", row.id) } } }; load() } }) {
                                Text(stringResource(R.string.drawer_delete)) }
                        }
                    })
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun CommunitiesScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<CommunityRow>>(emptyList()) }
    var mine by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    suspend fun load() {
        val uid = client.auth.currentUserOrNull()?.id
        runCatching {
            rows = client.from("communities").select().decodeList<CommunityRow>()
            mine = if (uid == null) emptySet() else client.from("community_members").select {
                filter { eq("member_id", uid) } }.decodeList<MemberRow>().map { it.communityId }.toSet()
            error = false
        }.onFailure { error = true }
        loading = false
    }
    LaunchedEffect(Unit) { load() }
    DrawerScaffold(stringResource(R.string.drawer_communities), onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item { CreateBox { n, d -> scope.launch {
                runCatching { client.from("communities").insert(CommunityInsert(n, d.ifBlank { null })) }; load() } } }
            if (loading) item { Text(stringResource(R.string.drawer_loading), Modifier.padding(16.dp)) }
            if (error) item { Text(stringResource(R.string.drawer_error), Modifier.padding(16.dp)) }
            if (!loading && rows.isEmpty()) item { Text(stringResource(R.string.drawer_empty_communities), Modifier.padding(16.dp)) }
            items(rows, key = { it.id }) { row ->
                val joined = row.id in mine
                ListItem(headlineContent = { Text(row.name, fontWeight = FontWeight.Bold) },
                    supportingContent = { row.description?.let { Text(it) } },
                    trailingContent = {
                        Button(onClick = { scope.launch {
                            runCatching {
                                if (joined) client.from("community_members").delete {
                                    filter { eq("community_id", row.id); eq("member_id", client.auth.currentUserOrNull()?.id ?: "") } }
                                else client.from("community_members").insert(MemberInsert(row.id))
                            }; load() } }) {
                            Text(stringResource(if (joined) R.string.drawer_leave else R.string.drawer_join)) }
                    })
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenPost: (String) -> Unit) {
    var rows by remember { mutableStateOf<List<PostRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        runCatching {
            val uid = client.auth.currentUserOrNull()?.id ?: return@runCatching
            val favs = client.from("favorites").select { filter { eq("user_id", uid) } }.decodeList<FavoriteRow>()
            if (favs.isNotEmpty()) rows = client.from("posts").select {
                filter { isIn("id", favs.map { it.postId }) } }.decodeList<PostRow>()
        }
        loading = false
    }
    DrawerScaffold(stringResource(R.string.drawer_history), onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (loading) item { Text(stringResource(R.string.drawer_loading), Modifier.padding(16.dp)) }
            if (!loading && rows.isEmpty()) item { Text(stringResource(R.string.drawer_empty_history), Modifier.padding(16.dp)) }
            items(rows, key = { it.id }) { row ->
                ListItem(headlineContent = { Text(row.text?.take(140).orEmpty()) },
                    modifier = Modifier.clickable { onOpenPost(row.id) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    DrawerScaffold(stringResource(R.string.drawer_help), onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Text(stringResource(R.string.drawer_help_body), Modifier.padding(16.dp))
            ListItem(headlineContent = { Text(stringResource(R.string.drawer_terms)) },
                modifier = Modifier.clickable { open("https://synapse.deltadev.me/terms") })
            HorizontalDivider()
            ListItem(headlineContent = { Text(stringResource(R.string.drawer_privacy)) },
                modifier = Modifier.clickable { open("https://synapse.deltadev.me/privacy") })
            HorizontalDivider()
            ListItem(headlineContent = { Text(stringResource(R.string.drawer_support)) },
                modifier = Modifier.clickable { open("mailto:flash@deltadev.me") })
        }
    }
}
