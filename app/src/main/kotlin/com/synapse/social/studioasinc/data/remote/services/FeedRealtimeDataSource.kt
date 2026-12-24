package com.synapse.social.studioasinc.data.remote.services

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Realtime invalidation stream for the home feed surfaces.
 *
 * Subscribes (RLS-filtered by Supabase Realtime) to every table whose change
 * should be visible in the feed without reopening the app: posts and their
 * comments, reactions, reshares, bookmarks/favorites, poll votes, stories,
 * reels, follows and profile/badge changes on users. Emits Unit on any
 * change; the ViewModel debounces and refreshes paging. No row payload is
 * exposed to the UI, so nothing leaks beyond what RLS already allows.
 */
@Singleton
class FeedRealtimeDataSource @Inject constructor(
    private val client: SupabaseClient
) {
    fun observeFeedChanges(): Flow<Unit> = callbackFlow {
        // Unique topic per collector: realtime.channel(id) returns the still-registered
        // channel for a reused topic, and postgresChangeFlow throws
        // IllegalStateException once that channel has joined. A second FeedViewModel
        // (back-stack copy, re-entry before the old channel is removed) therefore
        // crashed in init. Postgres-change routing ignores the topic.
        val channel = client.realtime.channel("feed-realtime-${UUID.randomUUID()}")
        val tables = listOf(
            "posts", "reactions", "post_likes", "reshares", "favorites",
            "bookmarks", "poll_votes", "stories", "story_reactions",
            "reels", "reel_interactions", "follows", "users",
            "business_accounts", "synapse_plus_subscriptions"
        )
        val collectors = tables.map { table ->
            val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                this.table = table
            }
            launch {
                changes.collect { trySend(Unit) }
            }
        }
        val subscription = launch {
            try {
                channel.subscribe(blockUntilSubscribed = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                close(e)
            }
        }
        awaitClose {
            collectors.forEach { it.cancel() }
            subscription.cancel()
            // Detached scope: this producer scope is already cancelled here, so a
            // launch in it would never run and the joined channel would leak.
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { channel.unsubscribe() }
                runCatching { client.realtime.removeChannel(channel) }
            }
        }
    }

    /**
     * Emits when this specific post row changes (e.g. author turns commenting
     * off) so an already-open post detail can hide/show the reply box live
     * instead of keeping a stale composer until the screen is reopened.
     */
    fun observePostChanges(postId: String): Flow<Unit> = callbackFlow {
        val channel = client.realtime.channel("post-detail-$postId-${UUID.randomUUID()}")
        val changes = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "posts"
            filter("id", FilterOperator.EQ, postId)
        }
        val collector = launch { changes.collect { trySend(Unit) } }
        val subscription = launch {
            try {
                channel.subscribe(blockUntilSubscribed = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                close(e)
            }
        }
        awaitClose {
            collector.cancel()
            subscription.cancel()
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { channel.unsubscribe() }
                runCatching { client.realtime.removeChannel(channel) }
            }
        }
    }
}
