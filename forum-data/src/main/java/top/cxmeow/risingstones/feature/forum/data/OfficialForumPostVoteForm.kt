package top.cxmeow.risingstones.feature.forum.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostVotePayload

/** Encodes `has_vote=1` form fields for `api/home/posts/create`, matching iOS `OfficialForumPostVoteForm`. */
object OfficialForumPostVoteForm {
    private val json = Json { encodeDefaults = true; explicitNulls = true }

    fun fields(vote: OfficialForumPostVotePayload): List<Pair<String, String>> = buildList {
        add("vote_title" to vote.title)
        add("vote_type" to vote.contentKind.wireValue.toString())
        add("options" to optionsJson(vote.options))
        add("option_type" to vote.selectionMode.wireValue.toString())
        val min = vote.minimumChoices
        val max = vote.maximumChoices
        if (min != null && max != null) {
            add("min_muti_choice" to min.toString())
            add("max_muti_choice" to max.toString())
        }
        vote.endDate?.let { add("end_date" to it.epochSecond.toString()) }
        vote.levelRequirement?.let { add("level_require" to it.toString()) }
    }

    fun optionsJson(options: List<OfficialForumPostVotePayload.Option>): String {
        val dtos = options.mapIndexed { index, option ->
            VoteOptionFormDto(
                option = option.value,
                optionDescription = option.description,
                optionId = index.toString(),
            )
        }
        return json.encodeToString(dtos)
    }

    @Serializable
    private data class VoteOptionFormDto(
        val option: String,
        @SerialName("option_des") val optionDescription: String?,
        @SerialName("option_id") val optionId: String,
    )
}
