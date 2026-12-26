package org.schabi.newpipe.sync.settings

import android.content.Context
import android.content.SharedPreferences
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.utils.KeywordMatcher
import org.schabi.newpipe.extractor.utils.ServiceScopedId
import org.schabi.newpipe.player.music.MusicMode
import java.security.MessageDigest

internal enum class Section(val label: Int, val selected: Boolean = true) {
    SPONSORS(R.string.sync_sponsors),
    FILTERS(R.string.sync_filters),
    BLOCKS(R.string.video_filtering),
    COMMENTS(R.string.comment_filtering),
    DEARROW(R.string.sync_dearrow),
    LANGUAGE(R.string.sync_language),
    SEARCH(R.string.sync_search),
    QUEUE(R.string.sync_queue),
    PLAYER(R.string.sync_playback, false)
}

internal enum class Format { SWITCH, TEXT, MULTIPLE, LIST }

internal class Field(
    val key: String,
    val label: String,
    val section: Section,
    val format: Format,
    val default: Set<String>,
    val member: ((String) -> String)? = null,
    private val valid: (String) -> Boolean
) {
    fun checkValue(values: Set<String>) {
        require(values.size <= 10000)
        if (format == Format.SWITCH || format == Format.TEXT) require(values.size == 1)
        require(values.all { it.length <= 2048 && valid(it) })
        if (member != null) require(values.mapTo(hashSetOf(), member).size == values.size)
    }

    fun read(preferences: SharedPreferences): Set<String> = when (format) {
        Format.SWITCH -> setOf(preferences.getBoolean(key, default.single().toBoolean()).toString())
        Format.TEXT -> setOf(requireNotNull(preferences.getString(key, default.single())))
        else -> preferences.getStringSet(key, default)!!.toSet()
    }

    fun write(editor: SharedPreferences.Editor, values: Set<String>) {
        checkValue(values)
        when (format) {
            Format.SWITCH -> editor.putBoolean(key, values.single().toBooleanStrict())
            Format.TEXT -> editor.putString(key, values.single())
            else -> editor.putStringSet(key, values.toSet())
        }
    }
}

/** This is the complete wire allowlist. Never iterate preferences.all or import backup JSON. */
internal class SettingsRegistry(context: Context) {
    private val fields = mutableMapOf<String, Field>()
    val all: Map<String, Field> get() = fields
    val defaults get() = fields.values.filter { it.section.selected }.mapTo(linkedSetOf()) { it.key }

    init {
        fun s(id: Int) = context.getString(id)
        fun options(id: Int) = context.resources.getStringArray(id).toSet()
        fun add(field: Field) = check(fields.put(field.key, field) == null)
        fun flag(section: Section, id: Int, label: Int, default: Boolean) {
            add(Field(s(id), s(label), section, Format.SWITCH, setOf(default.toString())) {
                it == "false" || it == "true"
            })
        }
        fun choice(section: Section, id: Int, label: Int, default: String, array: Int) {
            val valid = options(array) + default
            add(Field(s(id), s(label), section, Format.TEXT, setOf(default), valid = valid::contains))
        }
        fun multiple(section: Section, id: Int, label: Int, array: Int) {
            val valid = options(array)
            add(Field(s(id), s(label), section, Format.MULTIPLE, valid, valid = valid::contains))
        }
        fun number(section: Section, id: Int, label: Int, default: String, range: IntRange) {
            add(Field(s(id), s(label), section, Format.TEXT, setOf(default)) { it.toIntOrNull() in range })
        }
        fun entries(section: Section, id: Int, label: Int, validate: (String) -> Boolean) {
            val exceptions = id == R.string.sponsor_block_channel_exceptions_key
            // A tombstone can outlive the item. Do not keep deleted blocklist text in it.
            val identity = { item: String -> digest(if (exceptions) item.substringBefore('\n') else item) }
            add(Field(s(id) + if (exceptions) "" else "_set", s(label), section,
                Format.LIST, emptySet(), identity) { it.isNotBlank() && validate(it) })
        }
        fun category(id: Int, label: Int, mode: Int? = null, enabled: Boolean = true) {
            flag(Section.SPONSORS, id, label, enabled)
            if (mode != null) {
                val modes = options(R.array.sponsor_block_category_mode_values)
                add(Field(s(mode), s(label) + " · " + s(R.string.sync_skip_mode), Section.SPONSORS,
                    Format.TEXT, setOf(s(R.string.sponsor_block_skip_mode_automatic_value)), valid = modes::contains))
            }
        }
        flag(Section.SPONSORS, R.string.sponsor_block_enable_key, R.string.sponsor_block_enable_title, true)
        flag(Section.SPONSORS, R.string.sponsor_block_show_manual_skip_key, R.string.sponsor_block_show_manual_skip_title, true)
        flag(Section.SPONSORS, R.string.sponsor_block_graced_rewind_key, R.string.sponsor_block_graced_rewind_title, true)
        entries(Section.SPONSORS, R.string.sponsor_block_channel_exceptions_key, R.string.sponsor_block_channel_exceptions) { it.contains('\n') && ServiceScopedId.normalize(it.substringBefore('\n')) == it.substringBefore('\n') }
        category(R.string.sponsor_block_category_sponsor_key, R.string.sponsor_block_category_sponsor,
            R.string.sponsor_block_category_sponsor_mode_key)
        category(R.string.sponsor_block_category_intro_key, R.string.sponsor_block_category_intro,
            R.string.sponsor_block_category_intro_mode_key)
        category(R.string.sponsor_block_category_outro_key, R.string.sponsor_block_category_outro,
            R.string.sponsor_block_category_outro_mode_key)
        category(R.string.sponsor_block_category_interaction_key, R.string.sponsor_block_category_interaction,
            R.string.sponsor_block_category_interaction_mode_key)
        category(R.string.sponsor_block_category_highlight_key, R.string.sponsor_block_category_highlight)
        category(R.string.sponsor_block_category_self_promo_key, R.string.sponsor_block_category_self_promo,
            R.string.sponsor_block_category_self_promo_mode_key)
        category(R.string.sponsor_block_category_non_music_key, R.string.sponsor_block_category_non_music,
            R.string.sponsor_block_category_non_music_mode_key)
        category(R.string.sponsor_block_category_preview_key, R.string.sponsor_block_category_preview,
            R.string.sponsor_block_category_preview_mode_key)
        category(R.string.sponsor_block_category_hook_key, R.string.sponsor_block_category_hook,
            R.string.sponsor_block_category_hook_mode_key, enabled = false)
        category(R.string.sponsor_block_category_filler_key, R.string.sponsor_block_category_filler,
            R.string.sponsor_block_category_filler_mode_key)

        flag(Section.FILTERS, R.string.filter_shorts_key, R.string.filter_shorts_title, false)
        flag(Section.FILTERS, R.string.filter_paid_contents_key, R.string.filter_paid_contents_title, false)
        flag(Section.FILTERS, R.string.filter_future_items_key, R.string.filter_future_items_title, true)
        multiple(Section.FILTERS, R.string.filter_type_key, R.string.filter_field_summary, R.array.filter_type_values)

        entries(Section.BLOCKS, R.string.filter_by_keyword_key, R.string.filter_by_keyword_title) { if (KeywordMatcher.isRegex(it)) KeywordMatcher.compile(it); true }
        entries(Section.BLOCKS, R.string.filter_by_channel_key, R.string.filter_by_channel_title) { true }
        entries(Section.BLOCKS, R.string.filter_by_channel_id_key, R.string.filter_by_channel_id_title) { ServiceScopedId.normalize(it) == it }

        entries(Section.COMMENTS, R.string.comment_filter_by_keyword_key, R.string.filter_by_keyword_title) { if (KeywordMatcher.isRegex(it)) KeywordMatcher.compile(it); true }
        entries(Section.COMMENTS, R.string.comment_filter_by_username_key, R.string.filter_by_username_title) { true }
        entries(Section.COMMENTS, R.string.comment_filter_by_user_id_key, R.string.filter_by_channel_id_title) { ServiceScopedId.normalize(it) == it }
        number(Section.COMMENTS, R.string.comment_filter_min_likes_key, R.string.comment_filter_min_likes_title, "0", 0..Int.MAX_VALUE)

        flag(Section.DEARROW, R.string.dearrow_enable_key, R.string.dearrow_enable_title, false)
        flag(Section.DEARROW, R.string.dearrow_replace_titles_key, R.string.dearrow_replace_titles_title, true)
        flag(Section.DEARROW, R.string.dearrow_replace_thumbnails_key, R.string.dearrow_replace_thumbnails_title, true)
        flag(Section.DEARROW, R.string.dearrow_random_frame_key, R.string.dearrow_random_frame_title, true)
        flag(Section.DEARROW, R.string.dearrow_original_fallback_key, R.string.dearrow_original_fallback_title, true)
        flag(Section.DEARROW, R.string.dearrow_auto_format_key, R.string.dearrow_auto_format_title, true)

        choice(Section.LANGUAGE, R.string.content_country_key, R.string.default_content_country_title, s(R.string.default_localization_key), R.array.country_codes)
        choice(Section.LANGUAGE, R.string.preferred_audio_language_key, R.string.preferred_audio_language_title, "original", R.array.audio_lang_values)
        flag(Section.LANGUAGE, R.string.show_auto_translated_subtitles_key, R.string.show_auto_translated_subtitles_title, true)
        choice(Section.LANGUAGE, R.string.auto_translated_subtitles_language_key, R.string.auto_translated_subtitles_language_title, "en", R.array.auto_translated_subtitles_language_values)

        multiple(Section.SEARCH, R.string.show_search_suggestions_key, R.string.show_search_suggestions_title, R.array.show_search_suggestions_value_list)
        number(Section.SEARCH, R.string.search_suggestions_count_key, R.string.search_suggestions_count_title, "25", 1..1000)
        flag(Section.SEARCH, R.string.show_meta_info_key, R.string.show_meta_info_title, true)
        flag(Section.SEARCH, R.string.show_dislike_key, R.string.show_dislike_title, false)

        flag(Section.QUEUE, R.string.exclude_ai_auto_queue_key, R.string.exclude_ai_auto_queue_title, false)
        flag(Section.QUEUE, R.string.dont_auto_queue_long_key, R.string.dont_auto_queue_long_title, true)
        flag(Section.QUEUE, R.string.random_music_play_mode_key, R.string.random_play_order_title, false)
        add(Field(MusicMode.AUTO_QUEUE_KEY, s(R.string.music_auto_queue), Section.QUEUE,
            Format.SWITCH, setOf("true")) { it == "false" || it == "true" })

        flag(Section.PLAYER, R.string.auto_queue_key, R.string.auto_queue_title, false)
        choice(Section.PLAYER, R.string.autoplay_key, R.string.autoplay_title, s(R.string.autoplay_value), R.array.autoplay_type_key)
        flag(Section.PLAYER, R.string.always_start_from_beginning_key, R.string.always_start_from_beginning_title, false)
        flag(Section.PLAYER, R.string.youtube_drc_music_key, R.string.youtube_drc_music_title, false)
        flag(Section.PLAYER, R.string.youtube_drc_video_key, R.string.youtube_drc_video_title, false)
        flag(Section.PLAYER, R.string.remember_search_filters_key, R.string.remember_search_filters_title, false)
        choice(Section.PLAYER, R.string.seek_duration_key, R.string.seek_duration_title, s(R.string.seek_duration_default_value), R.array.seek_duration_value)
    }

    private fun digest(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }
}
