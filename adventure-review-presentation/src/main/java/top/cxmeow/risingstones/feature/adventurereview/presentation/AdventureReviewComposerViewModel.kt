package top.cxmeow.risingstones.feature.adventurereview.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicSharing
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicVisibility
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService

class AdventureReviewComposerViewModel(
    private val service: AdventureReviewService,
    val itemId: Int,
    itemTitle: String,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        AdventureReviewComposerUiState(
            itemId = itemId,
            itemTitle = itemTitle,
        ),
    )
    val state: StateFlow<AdventureReviewComposerUiState> = mutableState.asStateFlow()

    fun setScore(score: AdventureReviewScore?) {
        mutableState.update {
            it.copy(
                score = score,
                validationError = if (it.validationError == AdventureReviewComposerValidationError.MissingScore && score != null) {
                    null
                } else {
                    it.validationError
                },
            )
        }
    }

    fun setScoreFromStars(stars: Double) {
        setScore(AdventureReviewScore.fromStars(stars))
    }

    fun updateContentText(text: String) {
        mutableState.update {
            it.copy(
                contentText = text,
                validationError = if (it.validationError == AdventureReviewComposerValidationError.EmptyContent && text.isNotBlank()) {
                    null
                } else {
                    it.validationError
                },
            )
        }
    }

    fun setImageUrl(url: String?) {
        val normalized = url?.trim()?.takeIf(String::isNotEmpty)
        mutableState.update {
            it.copy(
                imageUrl = normalized,
                validationError = if (it.validationError == AdventureReviewComposerValidationError.EmptyContent && normalized != null) {
                    null
                } else {
                    it.validationError
                },
            )
        }
    }

    fun setDynamicSharingEnabled(enabled: Boolean) {
        mutableState.update {
            it.copy(sharing = it.sharing.copy(isEnabled = enabled))
        }
    }

    fun setDynamicVisibility(visibility: AdventureReviewDynamicVisibility) {
        mutableState.update {
            it.copy(sharing = it.sharing.copy(visibility = visibility))
        }
    }

    fun setMentions(mentions: List<AdventureReviewMention>) {
        mutableState.update { it.copy(mentions = mentions) }
    }

    fun validate(): AdventureReviewComposerValidationError? {
        val current = state.value
        return when {
            current.score == null -> AdventureReviewComposerValidationError.MissingScore
            current.contentText.isBlank() && current.imageUrl.isNullOrBlank() ->
                AdventureReviewComposerValidationError.EmptyContent
            else -> null
        }
    }

    fun submit() {
        if (state.value.isSubmitting) return
        val error = validate()
        if (error != null) {
            mutableState.update { it.copy(validationError = error) }
            return
        }
        val current = state.value
        val score = current.score ?: return
        val draft = AdventureReviewPublishDraft(
            itemId = itemId,
            score = score,
            contentHtml = encodePlainTextToHtml(current.contentText.trim()),
            imageUrl = current.imageUrl,
            sharing = current.sharing,
            mentions = current.mentions,
        )
        mutableState.update {
            it.copy(
                validationError = null,
                isSubmitting = true,
                submitError = null,
            )
        }
        viewModelScope.launch {
            try {
                val id = service.publishReview(draft)
                mutableState.update {
                    it.copy(
                        isSubmitting = false,
                        publishedResult = AdventureReviewPublishedResult(id = id, draft = draft),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Throwable) {
                mutableState.update {
                    it.copy(
                        isSubmitting = false,
                        submitError = failure.toAdventureReviewUiError(),
                    )
                }
            }
        }
    }

    fun clearValidationError() {
        mutableState.update { it.copy(validationError = null) }
    }

    fun clearSubmitError() {
        mutableState.update { it.copy(submitError = null) }
    }

    fun consumePublishedResult() {
        mutableState.update { it.copy(publishedResult = null) }
    }

    fun reset() {
        mutableState.update {
            AdventureReviewComposerUiState(
                itemId = itemId,
                itemTitle = it.itemTitle,
                sharing = AdventureReviewDynamicSharing.NotShared,
            )
        }
    }
}

fun encodePlainTextToHtml(text: String): String {
    if (text.isEmpty()) return ""
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val escaped = buildString(normalized.length) {
        for (ch in normalized) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                '\n' -> append("<br/>")
                else -> append(ch)
            }
        }
    }
    return "<p>$escaped</p>"
}

class AdventureReviewComposerViewModelFactory(
    private val service: AdventureReviewService,
    private val itemId: Int,
    private val itemTitle: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AdventureReviewComposerViewModel::class.java))
        return AdventureReviewComposerViewModel(
            service = service,
            itemId = itemId,
            itemTitle = itemTitle,
        ) as T
    }
}
