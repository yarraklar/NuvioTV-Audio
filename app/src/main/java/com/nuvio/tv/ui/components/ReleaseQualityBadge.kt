package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.repository.CubReleaseQualityRepository
import com.nuvio.tv.ui.util.releaseQualityLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Release quality per title, resolved from cub.best when a card composes. Cards ask for
 * themselves rather than receiving it as a parameter, so every poster surface — rows, grids,
 * see-all, library — shows the badge without threading a field through each card signature.
 */
internal class ReleaseQualityBadges(
    val enabled: Boolean,
    val labels: SnapshotStateMap<String, String>,
    val request: (itemId: String, apiType: String, isSeries: Boolean) -> Unit
) {
    /** Empty means cub answered and lists no quality for this title. */
    fun labelFor(itemId: String): String? = labels[itemId]?.takeIf { it.isNotEmpty() }
}

internal val LocalReleaseQualityBadges = compositionLocalOf {
    ReleaseQualityBadges(false, mutableStateMapOf(), { _, _, _ -> })
}

@HiltViewModel
internal class ReleaseQualityBadgeViewModel @Inject constructor(
    layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val cubReleaseQualityRepository: CubReleaseQualityRepository,
    private val tmdbService: TmdbService
) : ViewModel() {
    val enabled = layoutPreferenceDataStore.releaseQualityBadgeEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** A present key means "asked and answered"; the value is the display label, empty for none. */
    internal val labels = mutableStateMapOf<String, String>()

    /** Cleared after a failed lookup so the card can ask again when it next composes. */
    private val inFlight = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // A row of cards composes at once, and each lookup is two network calls (TMDB id, then cub).
    // Three at a time keeps a screenful of cards from arriving as a burst.
    private val permits = Semaphore(3)

    fun request(itemId: String, apiType: String, isSeries: Boolean) {
        // Only TMDB ids and IMDB ids resolve to the TMDB id cub keys on. Other ids (a YouTube id
        // on a trailer card, a plugin slug) would make ensureTmdbId log and return null every
        // time the card composes, so they are dropped here.
        // shortcut: no cub lookup for non-TMDB ids, revisit if cub gains an IMDB-id endpoint.
        if (!itemId.isTmdbLookupable()) return
        if (itemId in labels) return
        if (!inFlight.add(itemId)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                permits.withPermit {
                    val tmdbId = tmdbService.ensureTmdbId(itemId, apiType)
                    val slug = tmdbId?.let { cubReleaseQualityRepository.releaseQuality(it, isSeries) }
                    val label = releaseQualityLabel(slug).orEmpty()
                    withContext(Dispatchers.Main) {
                        if (itemId !in labels) labels[itemId] = label
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Left unanswered on purpose: a failed lookup must not stick for the session.
            } finally {
                inFlight.remove(itemId)
            }
        }
    }
}

private fun String.isTmdbLookupable(): Boolean {
    val id = removePrefix("tmdb:").removePrefix("movie:").removePrefix("series:")
        .substringBefore(':')
        .substringBefore('/')
        .trim()
    return id.isNotEmpty() && (id.all { it.isDigit() } || id.startsWith("tt", ignoreCase = true))
}

@Composable
internal fun ReleaseQualityBadgeProvider(content: @Composable () -> Unit) {
    val viewModel: ReleaseQualityBadgeViewModel = hiltViewModel()
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    // The map is read through the instance, so a new label must not rebuild the local: doing so
    // would invalidate every card reading it, which is a whole-screen recomposition per answer.
    val badges = remember(enabled) {
        ReleaseQualityBadges(enabled = enabled, labels = viewModel.labels, request = viewModel::request)
    }
    CompositionLocalProvider(LocalReleaseQualityBadges provides badges, content = content)
}

/**
 * The label for this title. Null while the answer is still outstanding, when cub has no quality
 * for it, or when the user turned the badge off.
 *
 * [focused] gates the lookup: a lazy row composes every card it holds, so asking from composition
 * would spend two network calls on each of them the moment the row scrolls into view. Only the
 * card the user actually lands on asks; a cached answer from an earlier visit is used regardless.
 */
@Composable
internal fun rememberReleaseQualityLabel(
    itemId: String,
    apiType: String,
    isSeries: Boolean,
    focused: Boolean
): String? {
    val badges = LocalReleaseQualityBadges.current
    if (!badges.enabled) return null
    LaunchedEffect(itemId, focused) {
        if (!focused) return@LaunchedEffect
        // Focus moving on re-keys this effect, which cancels the delay, so a D-pad sweep over a
        // row costs nothing: only the card the user stops on is looked up.
        delay(RELEASE_QUALITY_FOCUS_SETTLE_MS)
        badges.request(itemId, apiType, isSeries)
    }
    // derivedStateOf, not a direct map read: a SnapshotStateMap invalidates every reader when any
    // key changes, so reading the map straight would recompose every visible card each time one
    // answer arrives. This recomputes cheaply and only reports a change for its own card.
    val label by remember(itemId, badges) {
        derivedStateOf { badges.labelFor(itemId) }
    }
    return label
}

/** Matches the debounce the home enrichment pipeline already waits before fetching. */
private const val RELEASE_QUALITY_FOCUS_SETTLE_MS = 220L

/** Bottom-right badge over poster artwork. */
@Composable
fun ReleaseQualityOverlay(
    itemId: String,
    apiType: String,
    isSeries: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier
) {
    val label = rememberReleaseQualityLabel(itemId, apiType, isSeries, focused) ?: return
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1
        )
    }
}

/**
 * Detail-hero variant: drawn like the age/status badge in the row below it (bordered, rounded),
 * because there it sits beside the director line instead of over artwork.
 */
@Composable
internal fun ReleaseQualityMetaBadge(label: String, modifier: Modifier = Modifier) {
    val color = NuvioTheme.colors.TextPrimary
    Box(
        modifier = modifier
            .border(
                border = BorderStroke(NuvioTheme.spacing.hairline, color.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1
        )
    }
}
