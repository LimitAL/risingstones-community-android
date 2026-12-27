package top.cxmeow.risingstones.feature.forum.domain

import top.cxmeow.risingstones.core.community.RisingStonesCommunityLevel
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * Editable post poll draft (`has_vote = 1`), matching iOS `OfficialForumPostVoteDraft`.
 */
class OfficialForumPostVoteDraft(
    var question: String = "",
    contentKind: ContentKind = ContentKind.Text,
    options: List<Option>? = null,
    var selectionMode: SelectionMode = SelectionMode.Single,
    minimumChoices: Int = 1,
    maximumChoices: Int = 2,
    var deadline: Deadline = Deadline.Unlimited,
    var participation: Participation = Participation.Anyone,
) {
    enum class ContentKind(val wireValue: Int) {
        Text(1),
        Picture(2);

        companion object {
            fun fromWireValue(value: Int): ContentKind? = entries.firstOrNull { it.wireValue == value }
        }
    }

    enum class SelectionMode(val wireValue: Int) {
        Single(1),
        Multiple(2);

        companion object {
            fun fromWireValue(value: Int): SelectionMode? = entries.firstOrNull { it.wireValue == value }
        }
    }

    sealed interface Deadline {
        data object Unlimited : Deadline
        data class DaysLater(val days: Int) : Deadline
        data class At(val instant: Instant) : Deadline
    }

    sealed interface Participation {
        data object Anyone : Participation
        data class MinimumLevel(val level: Int) : Participation
    }

    data class Picture(
        val state: State,
        val remoteUrl: String? = null,
    ) {
        sealed interface State {
            data object Processing : State
            data object Uploading : State
            data object Uploaded : State
            data class Failed(val message: String) : State
        }

        val isUploaded: Boolean
            get() = state == State.Uploaded && remoteUrl != null

        companion object {
            fun uploaded(url: String): Picture = Picture(State.Uploaded, url)
        }
    }

    data class Option(
        val id: String = UUID.randomUUID().toString(),
        var text: String = "",
        var picture: Picture? = null,
    ) {
        val trimmedText: String
            get() = text.trim()
    }

    enum class Issue {
        MissingQuestion,
        QuestionTooLong,
        TooFewOptions,
        TooManyOptions,
        BlankOption,
        OptionTooLong,
        MissingPicture,
        PictureUploadFailed,
        PicturesUploading,
        PictureDescriptionTooLong,
        MinimumAboveMaximum,
        DeadlinePassed,
    }

    var contentKind: ContentKind = contentKind
        private set

    val options: MutableList<Option> = (options ?: emptyOptions(contentKind)).toMutableList()

    private var storedMinimumChoices: Int = minimumChoices
    private var storedMaximumChoices: Int = maximumChoices

    val trimmedQuestion: String
        get() = question.trim()

    val minimumChoiceRange: IntRange
        get() = 1..maxOf(1, options.size)

    val maximumChoiceRange: IntRange
        get() = 2..maxOf(2, options.size)

    var minimumChoices: Int
        get() = storedMinimumChoices.coerceIn(minimumChoiceRange.first, minimumChoiceRange.last)
        set(value) { storedMinimumChoices = value }

    var maximumChoices: Int
        get() = storedMaximumChoices.coerceIn(maximumChoiceRange.first, maximumChoiceRange.last)
        set(value) { storedMaximumChoices = value }

    val rawStoredMinimumChoices: Int get() = storedMinimumChoices
    val rawStoredMaximumChoices: Int get() = storedMaximumChoices

    val canAddOption: Boolean
        get() = options.size < MaximumOptionCount

    val canRemoveOption: Boolean
        get() = contentKind == ContentKind.Picture || options.size > MinimumOptionCount

    fun addOption() {
        if (canAddOption && contentKind == ContentKind.Text) {
            options.add(Option())
        }
    }

    val hasOptionContent: Boolean
        get() = options.any { it.trimmedText.isNotEmpty() || it.picture != null }

    fun setContentKind(kind: ContentKind) {
        if (kind == contentKind) return
        contentKind = kind
        options.clear()
        options.addAll(emptyOptions(kind))
    }

    fun removeUnfinishedPictures(): Int {
        if (contentKind != ContentKind.Picture) return 0
        val before = options.size
        options.removeAll { it.picture?.isUploaded != true }
        return before - options.size
    }

    fun firstIssue(now: Instant = Instant.now()): Issue? {
        if (trimmedQuestion.isEmpty()) return Issue.MissingQuestion
        if (length(trimmedQuestion) > MaximumQuestionLength) return Issue.QuestionTooLong
        if (options.size < MinimumOptionCount) return Issue.TooFewOptions
        if (options.size > MaximumOptionCount) return Issue.TooManyOptions
        optionIssue()?.let { return it }
        if (selectionMode == SelectionMode.Multiple && minimumChoices > maximumChoices) {
            return Issue.MinimumAboveMaximum
        }
        val currentDeadline = deadline
        if (currentDeadline is Deadline.At && !currentDeadline.instant.isAfter(now)) {
            return Issue.DeadlinePassed
        }
        return null
    }

    private fun optionIssue(): Issue? = when (contentKind) {
        ContentKind.Text -> {
            val texts = options.map { it.trimmedText }
            when {
                texts.any { it.isEmpty() } -> Issue.BlankOption
                texts.any { length(it) > MaximumOptionLength } -> Issue.OptionTooLong
                else -> null
            }
        }
        ContentKind.Picture -> {
            val pictures = options.map { it.picture }
            when {
                pictures.any { it == null } -> Issue.MissingPicture
                pictures.any { it?.state is Picture.State.Failed } -> Issue.PictureUploadFailed
                pictures.any { it?.isUploaded != true } -> Issue.PicturesUploading
                options.any { length(it.trimmedText) > MaximumPictureDescriptionLength } ->
                    Issue.PictureDescriptionTooLong
                else -> null
            }
        }
    }

    fun payload(
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): OfficialForumPostVotePayload? {
        if (firstIssue(now) != null) return null
        val endDate: Instant? = when (val d = deadline) {
            Deadline.Unlimited -> null
            is Deadline.DaysLater -> now.atZone(zoneId).plusDays(d.days.toLong()).toInstant()
            is Deadline.At -> d.instant
        }
        val levelRequirement: Int? = when (val p = participation) {
            Participation.Anyone -> null
            is Participation.MinimumLevel -> p.level.coerceIn(
                LevelRequirementRange.first,
                LevelRequirementRange.last,
            )
        }
        return OfficialForumPostVotePayload(
            title = trimmedQuestion,
            contentKind = contentKind,
            options = options.map { option ->
                when (contentKind) {
                    ContentKind.Text -> OfficialForumPostVotePayload.Option(
                        value = option.trimmedText,
                        description = null,
                    )
                    ContentKind.Picture -> OfficialForumPostVotePayload.Option(
                        value = option.picture?.remoteUrl.orEmpty(),
                        description = option.trimmedText.takeIf { it.isNotEmpty() },
                    )
                }
            },
            selectionMode = selectionMode,
            minimumChoices = if (selectionMode == SelectionMode.Multiple) minimumChoices else null,
            maximumChoices = if (selectionMode == SelectionMode.Multiple) maximumChoices else null,
            endDate = endDate,
            levelRequirement = levelRequirement,
        )
    }

    fun copy(): OfficialForumPostVoteDraft = OfficialForumPostVoteDraft(
        question = question,
        contentKind = contentKind,
        options = options.map { it.copy() },
        selectionMode = selectionMode,
        minimumChoices = storedMinimumChoices,
        maximumChoices = storedMaximumChoices,
        deadline = deadline,
        participation = participation,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfficialForumPostVoteDraft) return false
        return question == other.question &&
            contentKind == other.contentKind &&
            options.map { it.text } == other.options.map { it.text } &&
            options.map { it.picture } == other.options.map { it.picture } &&
            selectionMode == other.selectionMode &&
            storedMinimumChoices == other.storedMinimumChoices &&
            storedMaximumChoices == other.storedMaximumChoices &&
            deadline == other.deadline &&
            participation == other.participation
    }

    override fun hashCode(): Int {
        var result = question.hashCode()
        result = 31 * result + contentKind.hashCode()
        result = 31 * result + options.map { it.text to it.picture }.hashCode()
        result = 31 * result + selectionMode.hashCode()
        result = 31 * result + storedMinimumChoices
        result = 31 * result + storedMaximumChoices
        result = 31 * result + deadline.hashCode()
        result = 31 * result + participation.hashCode()
        return result
    }

    companion object {
        const val CurrentVersion: Int = 2
        const val MaximumQuestionLength: Int = 100
        const val MinimumOptionCount: Int = 2
        const val MaximumOptionCount: Int = 20
        const val MaximumOptionLength: Int = 50
        const val MaximumPictureDescriptionLength: Int = 12
        val LevelRequirementRange: IntRange = 0..100
        val DeadlinePresetDays: List<Int> = listOf(3, 7, 14)
        const val MinimumCommunityLevel: Int = RisingStonesCommunityLevel.minimumLevelToStartVote

        fun length(text: String): Int = text.length

        private fun emptyOptions(kind: ContentKind): List<Option> =
            if (kind == ContentKind.Text) listOf(Option(), Option()) else emptyList()
    }
}

/** Validated vote payload ready for `OfficialForumPostVoteForm`. */
data class OfficialForumPostVotePayload(
    val title: String,
    val contentKind: OfficialForumPostVoteDraft.ContentKind,
    val options: List<Option>,
    val selectionMode: OfficialForumPostVoteDraft.SelectionMode,
    val minimumChoices: Int?,
    val maximumChoices: Int?,
    val endDate: Instant?,
    val levelRequirement: Int?,
) {
    data class Option(
        val value: String,
        val description: String?,
    )
}
