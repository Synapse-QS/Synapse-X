package com.synapse.social.studioasinc.shared.domain.repository

interface PostActionsRepository {
    suspend fun deletePost(postId: String): Result<Unit>
    // Explicit desired state (idempotent): a repeated/double call must never flip
    // comments back on. Returns the server-confirmed disabled state.
    suspend fun setCommentsDisabled(postId: String, disabled: Boolean): Result<Boolean>
    suspend fun updateLocalPost(post: Any): Result<Unit> { return Result.success(Unit) } // Default for now
}
