package com.synapse.social.studioasinc.shared.domain.usecase.post

import com.synapse.social.studioasinc.shared.domain.repository.PostActionsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class TogglePostCommentsUseCase(
    private val repository: PostActionsRepository
) {
    operator fun invoke(postId: String, disabled: Boolean): Flow<Result<Boolean>> = flow {
        emit(repository.setCommentsDisabled(postId, disabled))
    }
}
