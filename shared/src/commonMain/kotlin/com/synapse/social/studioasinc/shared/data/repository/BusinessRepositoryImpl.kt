package com.synapse.social.studioasinc.shared.data.repository
import com.synapse.social.studioasinc.shared.core.util.AppDispatchers

import com.synapse.social.studioasinc.shared.core.network.SupabaseClient
import com.synapse.social.studioasinc.shared.data.model.BusinessAccountDto
import com.synapse.social.studioasinc.shared.domain.model.business.AccountType
import com.synapse.social.studioasinc.shared.domain.model.business.AnalyticsData
import com.synapse.social.studioasinc.shared.domain.model.business.BusinessAccount
import com.synapse.social.studioasinc.shared.domain.model.business.DataPoint
import com.synapse.social.studioasinc.shared.domain.model.business.PostAnalytics
import com.synapse.social.studioasinc.shared.domain.model.business.RevenueData
import com.synapse.social.studioasinc.shared.domain.model.business.VerificationStatus
import com.synapse.social.studioasinc.shared.domain.repository.BusinessRepository
import io.github.jan.supabase.SupabaseClient as SupabaseClientType
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BusinessRepositoryImpl(
    private val client: SupabaseClientType = SupabaseClient.client
) : BusinessRepository {

    override suspend fun getBusinessAccount(userId: String): Result<BusinessAccount?> = withContext(AppDispatchers.IO) {
        runCatching {
            val dto = client.postgrest["business_accounts"].select {
                filter {
                    eq("user_id", userId)
                }
            }.decodeSingleOrNull<BusinessAccountDto>()

            dto?.let {
                BusinessAccount(
                    userId = it.user_id,
                    accountType = try {
                        AccountType.valueOf(it.account_type.uppercase())
                    } catch (e: Exception) {
                        AccountType.PERSONAL
                    },
                    monetizationEnabled = it.monetization_enabled,
                    verificationStatus = try {
                        VerificationStatus.valueOf(it.verification_status.uppercase())
                    } catch (e: Exception) {
                        VerificationStatus.NOT_APPLIED
                    }
                )
            }
        }
    }

    override suspend fun createBusinessAccount(userId: String): Result<Unit> = withContext(AppDispatchers.IO) {
        runCatching {
            val newAccount = BusinessAccountDto(
                user_id = userId,
                account_type = "BUSINESS",
                monetization_enabled = false,
                verification_status = "NOT_APPLIED"
            )
            client.postgrest["business_accounts"].upsert(newAccount)
            Unit
        }
    }

    override suspend fun updateMonetization(userId: String, enabled: Boolean): Result<Unit> = withContext(AppDispatchers.IO) {
        runCatching {
            client.postgrest["business_accounts"].update(
                {
                    set("monetization_enabled", enabled)
                }
            ) {
                filter {
                    eq("user_id", userId)
                }
            }
            Unit
        }
    }

    override suspend fun applyForVerification(userId: String): Result<Unit> = withContext(AppDispatchers.IO) {
        runCatching {
            client.postgrest["business_accounts"].update(
                {
                    set("verification_status", "PENDING")
                }
            ) {
                filter {
                    eq("user_id", userId)
                }
            }
            Unit
        }
    }

    override suspend fun getAnalytics(userId: String): Result<AnalyticsData> = withContext(AppDispatchers.IO) {
        runCatching {
            // Real analytics computed from the user's own posts on the server.
            val posts = client.postgrest["posts"].select(
                columns = Columns.raw("id, post_text, views_count, likes_count, comments_count, created_at")
            ) {
                filter {
                    eq("author_uid", userId)
                    eq("is_deleted", false)
                }
            }.decodeList<JsonObject>()

            fun JsonObject.intField(name: String): Int =
                this[name]?.jsonPrimitive?.intOrNull ?: 0

            val totalViews = posts.sumOf { it.intField("views_count") }
            val totalEngagement = posts.sumOf { it.intField("likes_count") + it.intField("comments_count") }
            val engagementRate = if (totalViews > 0) {
                totalEngagement.toFloat() * 100f / totalViews.toFloat()
            } else {
                0f
            }
            val topPosts = posts
                .sortedByDescending { it.intField("views_count") }
                .take(3)
                .map { post ->
                    PostAnalytics(
                        postId = post["id"]?.jsonPrimitive?.contentOrNull ?: "",
                        title = post["post_text"]?.jsonPrimitive?.contentOrNull?.take(60) ?: "",
                        views = post.intField("views_count")
                    )
                }
            val viewsByDate = posts
                .groupBy { it["created_at"]?.jsonPrimitive?.contentOrNull?.take(10) ?: "" }
                .filterKeys { it.isNotEmpty() }
                .entries
                .sortedBy { it.key }
                .takeLast(7)
                .map { (date, dayPosts) ->
                    DataPoint(date = date, value = dayPosts.sumOf { it.intField("views_count") }.toFloat())
                }

            AnalyticsData(
                profileViews = totalViews,
                engagementRate = engagementRate,
                followerGrowth = viewsByDate,
                topPosts = topPosts
            )
        }
    }

    override suspend fun getRevenue(userId: String): Result<RevenueData> = withContext(AppDispatchers.IO) {
        runCatching {
            // No payout/revenue table exists on the server yet, so report honest
            // zeros instead of invented earnings. Monetization state itself is
            // stored in business_accounts (see updateMonetization).
            RevenueData(
                totalEarnings = 0.0,
                pendingPayout = 0.0,
                lastPayoutDate = null
            )
        }
    }
}
