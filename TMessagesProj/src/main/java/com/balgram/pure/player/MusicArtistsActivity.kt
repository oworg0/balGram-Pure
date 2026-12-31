package com.balgram.pure.player

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import java.util.Locale

/**
 * Groups all known local tracks (imported files, Telegram playlists, and Music Recap history)
 * by normalized artist name with zero extra network requests.
 */
object MusicArtistsRepository {

    data class ArtistTrack(
        val id: String,
        val title: String,
        val artist: String,
        val durationSec: Int,
        val playCount: Int,
        val localTrack: LocalAudioLibraryManager.LocalTrack? = null,
        val playlistRef: BalgramPlaylistManager.TrackRef? = null
    )

    data class ArtistSummary(
        val normalizedKey: String,
        val displayName: String,
        val trackCount: Int,
        val playCount: Int,
        val coverTrack: LocalAudioLibraryManager.LocalTrack?,
        val tracks: List<ArtistTrack>
    )

    fun normalizeArtist(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().replace(Regex("\\s+"), " ")
        return cleaned.lowercase(Locale.ROOT).replace('ё', 'е')
    }

    fun getArtists(): List<ArtistSummary> {
        val displayNames = HashMap<String, String>()
        val tracksByArtist = LinkedHashMap<String, LinkedHashMap<String, ArtistTrack>>()
        val playsByArtist = HashMap<String, Int>()
        val playsByTrackKey = HashMap<String, Int>()

        // 1. Collect play counts from Music Recap history
        val recapEntries = BalgramMusicRecapManager.getAllListenEntries()
        for (e in recapEntries) {
            val aKey = normalizeArtist(e.artist).ifEmpty { "unknown" }
            if (!displayNames.containsKey(aKey) && e.artist.isNotBlank()) {
                displayNames[aKey] = e.artist.trim()
            }
            playsByArtist[aKey] = (playsByArtist[aKey] ?: 0) + 1
            val tKey = "$aKey|${e.title.trim().lowercase(Locale.ROOT)}"
            playsByTrackKey[tKey] = (playsByTrackKey[tKey] ?: 0) + 1
        }

        // 2. Imported local audio tracks
        for (lt in LocalAudioLibraryManager.getTracks()) {
            val aKey = normalizeArtist(lt.artist).ifEmpty { "unknown" }
            if (!displayNames.containsKey(aKey) && lt.artist.isNotBlank()) {
                displayNames[aKey] = lt.artist.trim()
            }
            val map = tracksByArtist.getOrPut(aKey) { LinkedHashMap() }
            val tKey = "$aKey|${lt.title.trim().lowercase(Locale.ROOT)}"
            if (!map.containsKey(tKey)) {
                map[tKey] = ArtistTrack(
                    id = "local:${lt.id}",
                    title = lt.title,
                    artist = lt.artist,
                    durationSec = lt.durationSec,
                    playCount = playsByTrackKey[tKey] ?: 0,
                    localTrack = lt
                )
            }
        }

        // 3. Tracks from local Telegram playlists
        for (pl in BalgramPlaylistManager.getPlaylists()) {
            for (ref in pl.tracks) {
                val aKey = normalizeArtist(ref.artist).ifEmpty { "unknown" }
                if (!displayNames.containsKey(aKey) && ref.artist.isNotBlank()) {
                    displayNames[aKey] = ref.artist.trim()
                }
                val map = tracksByArtist.getOrPut(aKey) { LinkedHashMap() }
                val tKey = "$aKey|${ref.title.trim().lowercase(Locale.ROOT)}"
                if (!map.containsKey(tKey)) {
                    map[tKey] = ArtistTrack(
                        id = "pl:${ref.id}",
                        title = ref.title,
                        artist = ref.artist,
                        durationSec = ref.durationSec,
                        playCount = playsByTrackKey[tKey] ?: 0,
                        playlistRef = ref
                    )
                }
            }
        }

        // 4. Add Recap-only tracks if artist has history
        for (e in recapEntries) {
            val aKey = normalizeArtist(e.artist).ifEmpty { "unknown" }
            val map = tracksByArtist.getOrPut(aKey) { LinkedHashMap() }
            val tKey = "$aKey|${e.title.trim().lowercase(Locale.ROOT)}"
            if (!map.containsKey(tKey)) {
                map[tKey] = ArtistTrack(
                    id = "recap:${e.trackKey}",
                    title = e.title,
                    artist = e.artist,
                    durationSec = e.durationSec,
                    playCount = playsByTrackKey[tKey] ?: 1
                )
            }
        }

        return tracksByArtist.entries.map { (aKey, trackMap) ->
            val list = trackMap.values.sortedWith(
                compareByDescending<ArtistTrack> { it.localTrack != null || it.playlistRef != null }
                    .thenByDescending { it.playCount }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            val display = displayNames[aKey]?.takeIf { it.isNotBlank() }
                ?: BalgramLocale.tr("Неизвестный исполнитель", "Unknown Artist")
            ArtistSummary(
                normalizedKey = aKey,
                displayName = display,
                trackCount = list.size,
                playCount = playsByArtist[aKey] ?: 0,
                coverTrack = list.firstOrNull { it.localTrack != null }?.localTrack,
                tracks = list
            )
        }.sortedWith(
            compareByDescending<ArtistSummary> { it.playCount }
                .thenByDescending { it.trackCount }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    fun getArtistCount(): Int = getArtists().size
}

/**
 * «Артисты» / "Artists" screen grouped from local playlists, imported files, and Recap history.
 */
class MusicArtistsActivity : BaseFragment(),
    LocalAudioLibraryManager.Listener,
    BalgramPlaylistManager.Listener {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onFragmentCreate(): Boolean {
        LocalAudioLibraryManager.addListener(this)
        BalgramPlaylistManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        LocalAudioLibraryManager.removeListener(this)
        BalgramPlaylistManager.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onLocalLibraryChanged() {
        parentActivity?.let { rebuildUi(it) }
    }

    override fun onPlaylistsChanged() {
        parentActivity?.let { rebuildUi(it) }
    }

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Артисты", "Artists"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 28)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll
        rebuildUi(context)
        return scroll
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Артисты", "Artists"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()
        val artists = MusicArtistsRepository.getArtists()

        if (artists.isEmpty()) {
            val emptyCard = BalgramSettingsUi.createSurfaceCard(context, 18f, 28f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            emptyCard.addView(ImageView(context).apply {
                setImageResource(R.drawable.msg_filled_data_music)
                setColorFilter(textSecondary)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, LinearLayout.LayoutParams(AndroidUtilities.dp(36f), AndroidUtilities.dp(36f)))
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Исполнителей пока нет", "No artists yet")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            })
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "Импортируйте музыку с устройства, добавьте треки в плейлисты или послушайте аудио в чатах.",
                    "Import local music, add tracks to playlists, or listen to audio in chats."
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(6f)
            })
            BalgramSettingsUi.addCardWithEdges(container, emptyCard, topDp = 12f)
            return
        }

        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.trFmt("Исполнители (%d)", "Artists (%d)", artists.size),
                topDp = 10f
            )
        )
        val card = BalgramSettingsUi.createCard(context)
        artists.forEachIndexed { idx, artist ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BalgramSettingsUi.createRowRipple()
                setPadding(
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    presentFragment(MusicArtistDetailActivity(artist.normalizedKey, artist.displayName))
                }
            }
            BalgramSettingsUi.markSegmentRow(row)

            val avatarWrap = FrameLayout(context).apply {
                background = PureDrawableFactory.createRoundedRect(
                    PureThemePalette.withAlpha(accent, if (isDark) 0x2E else 0x1A),
                    12f
                )
                clipToOutline = true
            }
            val initialTv = TextView(context).apply {
                text = artist.displayName.take(1).uppercase(Locale.ROOT)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
                typeface = AndroidUtilities.bold()
                setTextColor(accent)
                gravity = Gravity.CENTER
            }
            val coverIv = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.GONE
            }
            avatarWrap.addView(initialTv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
            avatarWrap.addView(coverIv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

            artist.coverTrack?.let { ct ->
                val cached = LocalAudioLibraryManager.getCachedCover(ct.id)
                if (cached != null) {
                    coverIv.setImageBitmap(cached)
                    coverIv.visibility = View.VISIBLE
                    initialTv.visibility = View.GONE
                } else {
                    LocalAudioLibraryManager.loadCoverAsync(ct) { bmp ->
                        if (bmp != null) {
                            coverIv.setImageBitmap(bmp)
                            coverIv.visibility = View.VISIBLE
                            initialTv.visibility = View.GONE
                        }
                    }
                }
            }

            row.addView(avatarWrap, LinearLayout.LayoutParams(AndroidUtilities.dp(44f), AndroidUtilities.dp(44f)).apply {
                rightMargin = AndroidUtilities.dp(12f)
            })

            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(context).apply {
                text = artist.displayName
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val meta = if (artist.playCount > 0) {
                BalgramLocale.trFmt(
                    "Треков: %d · Прослушиваний: %d",
                    "Tracks: %d · Plays: %d",
                    artist.trackCount,
                    artist.playCount
                )
            } else {
                BalgramLocale.trFmt("Треков: %d", "Tracks: %d", artist.trackCount)
            }
            col.addView(TextView(context).apply {
                text = meta
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.8f)
                setTextColor(textSecondary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(2f)
            })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(ImageView(context).apply {
                setImageResource(R.drawable.msg_arrowright)
                setColorFilter(textSecondary)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, LinearLayout.LayoutParams(AndroidUtilities.dp(18f), AndroidUtilities.dp(18f)))

            card.addView(row)
            if (idx < artists.lastIndex) {
                card.addView(BalgramSettingsUi.createDivider(context, 70f))
            }
        }
        BalgramSettingsUi.addCardWithEdges(container, card)
    }
}

/**
 * Detail screen for a single artist with "Play all" and "Shuffle" actions.
 */
class MusicArtistDetailActivity(
    private val artistKey: String,
    private val artistDisplayName: String
) : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(artistDisplayName)
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 28)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll
        rebuildUi(context)
        return scroll
    }

    private fun playArtistTracks(
        context: Context,
        tracks: List<MusicArtistsRepository.ArtistTrack>,
        shuffle: Boolean,
        startTrack: MusicArtistsRepository.ArtistTrack? = null
    ) {
        val localTracks = tracks.mapNotNull { it.localTrack }
        val playlistRefs = tracks.mapNotNull { it.playlistRef }
        if (startTrack?.localTrack != null) {
            LocalAudioLibraryManager.playTracks(context, localTracks, startTrack.localTrack.id, shuffle, this)
            return
        }
        if (startTrack?.playlistRef != null) {
            val tempPl = BalgramPlaylistManager.Playlist(
                id = "artist_$artistKey",
                name = artistDisplayName,
                description = "",
                color = BalgramSettingsUi.accentColor(),
                createdAtMs = 0L,
                tracks = ArrayList(playlistRefs)
            )
            BalgramPlaylistManager.playPlaylist(context, tempPl, shuffle, startTrack.playlistRef.id, this)
            return
        }
        when {
            localTracks.isNotEmpty() -> {
                LocalAudioLibraryManager.playTracks(context, localTracks, null, shuffle, this)
            }
            playlistRefs.isNotEmpty() -> {
                val tempPl = BalgramPlaylistManager.Playlist(
                    id = "artist_$artistKey",
                    name = artistDisplayName,
                    description = "",
                    color = BalgramSettingsUi.accentColor(),
                    createdAtMs = 0L,
                    tracks = ArrayList(playlistRefs)
                )
                BalgramPlaylistManager.playPlaylist(context, tempPl, shuffle, null, this)
            }
            else -> {
                Toast.makeText(
                    context,
                    BalgramLocale.tr(
                        "Треки из истории доступны только для статистики",
                        "History-only tracks are shown for stats only"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val artist = MusicArtistsRepository.getArtists().firstOrNull { it.normalizedKey == artistKey }
        val tracks = artist?.tracks ?: emptyList()
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()

        val headerCard = BalgramSettingsUi.createSurfaceCard(context, 16f, 16f)
        headerCard.addView(TextView(context).apply {
            text = artist?.displayName ?: artistDisplayName
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        })
        val plays = artist?.playCount ?: 0
        headerCard.addView(TextView(context).apply {
            text = if (plays > 0) {
                BalgramLocale.trFmt(
                    "Треков: %d · Прослушиваний: %d",
                    "Tracks: %d · Plays: %d",
                    tracks.size,
                    plays
                )
            } else {
                BalgramLocale.trFmt("Треков: %d", "Tracks: %d", tracks.size)
            }
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(textSecondary)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(4f)
        })

        val hasPlayable = tracks.any { it.localTrack != null || it.playlistRef != null }
        if (hasPlayable) {
            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            btnRow.addView(
                BalgramSettingsUi.createPrimaryButton(
                    context = context,
                    label = BalgramLocale.tr("Воспроизвести всё", "Play all"),
                    bgColor = accent,
                    fgColor = onAccent
                ) { playArtistTracks(context, tracks, shuffle = false) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = AndroidUtilities.dp(8f)
                }
            )
            btnRow.addView(
                BalgramSettingsUi.createSecondaryButton(
                    context = context,
                    label = BalgramLocale.tr("Вперемешку", "Shuffle"),
                    tintColor = accent
                ) { playArtistTracks(context, tracks, shuffle = true) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            headerCard.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(14f)
            })
        }
        BalgramSettingsUi.addCardWithEdges(container, headerCard, topDp = 10f, bottomDp = 6f)

        if (tracks.isEmpty()) return

        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.trFmt("Треки (%d)", "Tracks (%d)", tracks.size)
            )
        )
        val card = BalgramSettingsUi.createCard(context)
        tracks.forEachIndexed { idx, t ->
            val playable = t.localTrack != null || t.playlistRef != null
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (playable) BalgramSettingsUi.createRowRipple() else null
                setPadding(
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(10f)
                )
                isClickable = playable
                isFocusable = playable
                if (playable) {
                    setOnClickListener { playArtistTracks(context, tracks, shuffle = false, startTrack = t) }
                }
            }
            BalgramSettingsUi.markSegmentRow(row)

            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(context).apply {
                text = t.title
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.2f)
                typeface = if (playable) Typeface.DEFAULT else Typeface.DEFAULT
                setTextColor(if (playable) textPrimary else textSecondary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val sub = buildString {
                if (t.localTrack != null) {
                    append(BalgramLocale.tr("С устройства", "Local file"))
                } else if (t.playlistRef != null) {
                    append(BalgramLocale.tr("Плейлист", "Playlist"))
                } else {
                    append(BalgramLocale.tr("История", "History"))
                }
                if (t.playCount > 0) {
                    append(" · ").append(t.playCount).append("×")
                }
            }
            col.addView(TextView(context).apply {
                text = sub
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                setTextColor(textSecondary)
                maxLines = 1
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(1f)
            })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (t.durationSec > 0) {
                row.addView(TextView(context).apply {
                    text = AndroidUtilities.formatShortDuration(t.durationSec)
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                    setTextColor(textSecondary)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = AndroidUtilities.dp(8f)
                })
            }
            card.addView(row)
            if (idx < tracks.lastIndex) {
                card.addView(BalgramSettingsUi.createDivider(context, 16f))
            }
        }
        BalgramSettingsUi.addCardWithEdges(container, card)
    }
}
