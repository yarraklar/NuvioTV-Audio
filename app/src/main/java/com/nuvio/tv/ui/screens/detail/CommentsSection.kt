package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.CommentTranslationLanguages
import com.nuvio.tv.domain.model.TraktCommentReview
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.max
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun CommentsSection(
    comments: List<TraktCommentReview>,
    commentsMode: CommentsMode,
    canToggleEpisodeComments: Boolean,
    titleModeFocusRequester: FocusRequester? = null,
    episodeModeFocusRequester: FocusRequester? = null,
    selectedEpisode: Video?,
    allEpisodes: List<Video>,
    selectedSeason: Int?,
    availableSeasons: List<Int>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    canLoadMore: Boolean,
    error: String?,
    upFocusRequester: FocusRequester? = null,
    entryFocusToken: Int = 0,
    onEntryFocusHandled: () -> Unit = {},
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onCommentsModeSelected: (CommentsMode) -> Unit,
    onEpisodeSelected: (Video) -> Unit,
    onCommentClick: (TraktCommentReview) -> Unit,
    listState: LazyListState,
    rowEntryFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    windowResetKey: String? = null
) {
    val translationViewModel: CommentTranslationViewModel = hiltViewModel()
    val cardShape = RoundedCornerShape(NuvioTheme.radii.xl)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val firstItemFocusRequester = remember { FocusRequester() }
    val translateAllFocusRequester = remember { FocusRequester() }
    val internalTitleModeFocusRequester = remember { FocusRequester() }
    val internalEpisodeModeFocusRequester = remember { FocusRequester() }
    val resolvedTitleModeFocusRequester = titleModeFocusRequester ?: internalTitleModeFocusRequester
    val resolvedEpisodeModeFocusRequester = episodeModeFocusRequester ?: internalEpisodeModeFocusRequester
    val commentFocusRequesters = remember(comments) { mutableMapOf<Long, FocusRequester>() }
    var showEpisodePicker by remember { mutableStateOf(false) }
    var pickerSeason by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastFocusedCommentId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lockCommentFocusId by remember { mutableStateOf(false) }
    val controlsFocusRequester = if (commentsMode == CommentsMode.EPISODE) {
        resolvedEpisodeModeFocusRequester
    } else {
        resolvedTitleModeFocusRequester
    }
    val showTranslateAllButton = comments.isNotEmpty()
    val commentsScrollResetKey = "${commentsMode.name}:${selectedEpisode?.id.orEmpty()}"
    LaunchedEffect(comments, commentsScrollResetKey, translationViewModel.languageRevision) {
        translationViewModel.syncComments(comments, commentsScrollResetKey)
    }
    val commentWindowIds = remember(comments) { comments.map { it.id.toString() } }
    val anchoredCommentId = listState.keepDetailRowWindow(
        itemIds = commentWindowIds,
        lazyKeyAt = { index -> comments.getOrNull(index)?.id },
        resetKey = "${windowResetKey.orEmpty()}:$commentsScrollResetKey"
    )
    val visibleFirstCommentId = anchoredCommentId?.toLongOrNull()
        ?: comments.getOrNull(max(listState.firstVisibleItemIndex, 0))?.id
    val hasFocusableCommentContent = isLoading || !error.isNullOrBlank() || comments.isNotEmpty()
    val commentsFocusTargetId = if (!hasFocusableCommentContent) {
        null
    } else {
        lastFocusedCommentId?.takeIf { id -> comments.any { it.id == id } }
            ?: visibleFirstCommentId
            ?: comments.firstOrNull()?.id
    }
    val commentsTargetFocusRequester = remember(
        comments,
        commentsFocusTargetId,
        hasFocusableCommentContent
    ) {
        if (!hasFocusableCommentContent) return@remember null
        commentsFocusTargetId?.let { commentFocusRequesters.getOrPut(it) { FocusRequester() } }
            ?: firstItemFocusRequester
    }
    val pickerDefaultSeason = selectedEpisode?.season
        ?: selectedSeason
        ?: availableSeasons.firstOrNull()
    val pickerEpisodes = remember(allEpisodes, pickerSeason) {
        val season = pickerSeason
        if (season == null) {
            emptyList()
        } else {
            allEpisodes
                .filter { it.season == season }
                .sortedBy { it.episode }
        }
    }
    val upFocusModifier = if (upFocusRequester != null) {
        Modifier.focusProperties { up = upFocusRequester }
    } else {
        Modifier
    }
    val subtitleText = if (commentsMode == CommentsMode.EPISODE && selectedEpisode != null) {
        stringResource(
            R.string.detail_comments_subtitle_episode,
            selectedEpisode.season ?: 0,
            selectedEpisode.episode ?: 0
        )
    } else {
        stringResource(R.string.detail_comments_subtitle)
    }

    LaunchedEffect(listState, comments.size, canLoadMore, isLoadingMore, isLoading, error) {
        if (isLoading || !error.isNullOrBlank()) return@LaunchedEffect
        snapshotFlow {
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val totalItems = listState.layoutInfo.totalItemsCount
            canLoadMore && !isLoadingMore && totalItems > 0 && lastVisibleIndex >= totalItems - 3
        }
            .distinctUntilChanged()
            .collect { shouldLoadMore ->
                if (shouldLoadMore) onLoadMore()
            }
    }

    LaunchedEffect(showEpisodePicker, pickerDefaultSeason) {
        if (showEpisodePicker) {
            pickerSeason = pickerDefaultSeason
        }
    }

    var appliedCommentsScrollResetKey by rememberSaveable { mutableStateOf(commentsScrollResetKey) }
    LaunchedEffect(commentsScrollResetKey) {
        if (appliedCommentsScrollResetKey == commentsScrollResetKey) return@LaunchedEffect
        appliedCommentsScrollResetKey = commentsScrollResetKey
        lastFocusedCommentId = null
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(entryFocusToken) {
        if (entryFocusToken > 0) {
            controlsFocusRequester.requestFocusAfterFrames()
            onEntryFocusHandled()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = NuvioTheme.spacing.sm)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            Image(
                painter = painterResource(id = R.drawable.trakt_logo_wordmark),
                contentDescription = stringResource(R.string.cd_trakt_logo),
                modifier = Modifier
                    .offset(y = (-1).dp)
                    .width(47.dp)
                    .height(20.dp),
                colorFilter = ColorFilter.tint(NuvioTheme.colors.TextPrimary)
            )
            Text(
                text = stringResource(R.string.detail_comments_title),
                style = MaterialTheme.typography.titleLarge,
                color = NuvioTheme.colors.TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
        Text(
            text = subtitleText,
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl)
        )
        if (canToggleEpisodeComments || showTranslateAllButton) {
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
            Row(
                modifier = Modifier
                    .padding(horizontal = NuvioTheme.spacing.xxxl)
                    .then(
                        if (canToggleEpisodeComments) {
                            Modifier.focusRestorer(controlsFocusRequester)
                        } else {
                            Modifier
                        }
                    ),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canToggleEpisodeComments) {
                    CommentModeButton(
                        text = stringResource(R.string.detail_comments_mode_show),
                        selected = commentsMode == CommentsMode.TITLE,
                        focusRequester = resolvedTitleModeFocusRequester,
                        upFocusRequester = upFocusRequester,
                        downFocusRequester = commentsTargetFocusRequester,
                        leftFocusRequester = if (isRtl) resolvedEpisodeModeFocusRequester else FocusRequester.Cancel,
                        rightFocusRequester = if (isRtl) FocusRequester.Cancel else resolvedEpisodeModeFocusRequester,
                        onClick = { onCommentsModeSelected(CommentsMode.TITLE) }
                    )
                    CommentModeButton(
                        text = if (commentsMode == CommentsMode.EPISODE && selectedEpisode != null) {
                            stringResource(
                                R.string.detail_comments_mode_episode_change,
                                selectedEpisodeLabel(selectedEpisode)
                            )
                        } else {
                            stringResource(R.string.detail_comments_mode_episode)
                        },
                        selected = commentsMode == CommentsMode.EPISODE,
                        focusRequester = resolvedEpisodeModeFocusRequester,
                        upFocusRequester = upFocusRequester,
                        downFocusRequester = commentsTargetFocusRequester,
                        leftFocusRequester = if (isRtl) {
                            if (showTranslateAllButton) translateAllFocusRequester else FocusRequester.Cancel
                        } else {
                            resolvedTitleModeFocusRequester
                        },
                        rightFocusRequester = if (isRtl) {
                            resolvedTitleModeFocusRequester
                        } else {
                            if (showTranslateAllButton) translateAllFocusRequester else FocusRequester.Cancel
                        },
                        onClick = {
                            if (commentsMode == CommentsMode.EPISODE && allEpisodes.isNotEmpty()) {
                                showEpisodePicker = true
                            } else {
                                onCommentsModeSelected(CommentsMode.EPISODE)
                            }
                        }
                    )
                }
                if (showTranslateAllButton) {
                    val translateAllLabel = when {
                        translationViewModel.isBatchTranslating -> stringResource(R.string.detail_comments_translating)
                        translationViewModel.translateAllEnabled -> stringResource(R.string.detail_comments_show_originals)
                        else -> stringResource(R.string.detail_comments_translate_all)
                    }
                    CommentTranslateButton(
                        text = translateAllLabel,
                        selected = translationViewModel.translateAllEnabled,
                        focusRequester = translateAllFocusRequester,
                        upFocusRequester = upFocusRequester,
                        downFocusRequester = commentsTargetFocusRequester,
                        leftFocusRequester = when {
                            !canToggleEpisodeComments -> FocusRequester.Cancel
                            isRtl -> FocusRequester.Cancel
                            else -> resolvedEpisodeModeFocusRequester
                        },
                        rightFocusRequester = when {
                            !canToggleEpisodeComments -> FocusRequester.Cancel
                            isRtl -> resolvedEpisodeModeFocusRequester
                            else -> FocusRequester.Cancel
                        },
                        onClick = { translationViewModel.toggleTranslateAll(comments) }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        when {
            isLoading -> {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            commentsTargetFocusRequester?.let { Modifier.focusRestorer(it) } ?: Modifier
                        ),
                    contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xxxl, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    items(3) { index ->
                        LoadingCommentCard(
                            shape = cardShape,
                            modifier = Modifier.then(
                                if (index == 0) {
                                    Modifier
                                        .focusRequester(firstItemFocusRequester)
                                        .then(
                                            if (canToggleEpisodeComments) {
                                                Modifier.focusProperties {
                                                    up = controlsFocusRequester
                                                }
                                            } else {
                                                upFocusModifier
                                            }
                                        )
                                } else {
                                    Modifier.then(upFocusModifier)
                                }
                            )
                        )
                    }
                }
            }

            !error.isNullOrBlank() -> {
                Column(
                    modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = error.contentTextDirection()
                        ),
                        color = NuvioTheme.colors.TextSecondary
                    )
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .focusRequester(firstItemFocusRequester)
                            .then(
                                if (canToggleEpisodeComments) {
                                    Modifier.focusProperties {
                                        up = controlsFocusRequester
                                    }
                                } else {
                                    upFocusModifier
                                }
                            ),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }

            comments.isEmpty() -> {
                Text(
                    text = stringResource(R.string.detail_comments_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl)
                )
            }

            else -> {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            if (
                                event.type == KeyEventType.KeyDown &&
                                (event.key == Key.DirectionUp || event.key == Key.DirectionDown)
                            ) {
                                lockCommentFocusId = true
                            }
                            false
                        }
                        .onFocusChanged { state ->
                            if (!state.hasFocus) lockCommentFocusId = false
                        }
                        .focusProperties {
                            onEnter = {
                                commentsTargetFocusRequester?.requestFocus()
                            }
                        }
                        .focusGroup(),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xxxl, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    items(comments, key = { it.id }) { review ->
                        val commentFocusRequester = commentFocusRequesters.getOrPut(review.id) { FocusRequester() }
                        val showTranslatedCard = !review.hasSpoilerContent &&
                            translationViewModel.isShowingTranslation(review.id)
                        val cardTranslation = if (showTranslatedCard) {
                            translationViewModel.translationFor(review.id)
                        } else {
                            null
                        }
                        CommentCard(
                            review = review,
                            translatedComment = cardTranslation?.translatedText,
                            isTranslated = cardTranslation != null && !cardTranslation.isAlreadyInTargetLanguage,
                            shape = cardShape,
                            modifier = Modifier
                                .then(
                                    if (rowEntryFocusRequester != null && review.id == commentsFocusTargetId) {
                                        Modifier.focusRequester(rowEntryFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .focusRequester(commentFocusRequester)
                                .then(
                                    when {
                                        canToggleEpisodeComments -> Modifier.focusProperties { up = controlsFocusRequester }
                                        showTranslateAllButton -> Modifier.focusProperties { up = translateAllFocusRequester }
                                        else -> upFocusModifier
                                    }
                                )
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused && !lockCommentFocusId) {
                                        lastFocusedCommentId = review.id
                                    }
                                },
                            onClick = { onCommentClick(review) }
                        )
                    }
                    if (isLoadingMore) {
                        item(key = "loading_more_comments") {
                            LoadingCommentCard(shape = cardShape)
                        }
                    }
                }
            }
        }
    }

    if (showEpisodePicker && pickerEpisodes.isNotEmpty()) {
        EpisodeCommentPickerDialog(
            seasons = availableSeasons,
            episodes = pickerEpisodes,
            season = pickerSeason ?: pickerDefaultSeason,
            selectedEpisodeId = selectedEpisode?.id,
            onDismiss = { showEpisodePicker = false },
            onSeasonSelected = { pickerSeason = it },
            onEpisodeSelected = {
                showEpisodePicker = false
                onEpisodeSelected(it)
            }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentModeButton(
    text: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .focusRequester(focusRequester)
            .focusProperties {
                if (upFocusRequester != null) {
                    up = upFocusRequester
                }
                if (downFocusRequester != null) {
                    down = downFocusRequester
                }
                if (leftFocusRequester != null) {
                    left = leftFocusRequester
                }
                if (rightFocusRequester != null) {
                    right = rightFocusRequester
                }
            }
            .semantics {
                role = Role.Tab
                this.selected = selected
            },
        colors = ButtonDefaults.colors(
            containerColor = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
            contentColor = if (selected) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary
        )
    ) {
        Text(text)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentTranslateButton(
    text: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    onPreviewKeyEvent: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null,
    unselectedContainerColor: Color = NuvioTheme.colors.BackgroundCard,
    unselectedContentColor: Color = NuvioTheme.colors.TextPrimary,
    focusedUnselectedContainerColor: Color = NuvioTheme.colors.FocusBackground,
    focusedUnselectedContentColor: Color = NuvioTheme.colors.TextPrimary,
    onClick: () -> Unit
) {
    val containerColor = if (selected) NuvioTheme.colors.Secondary else unselectedContainerColor
    val contentColor = if (selected) NuvioTheme.colors.OnSecondary else unselectedContentColor
    val focusedContainerColor = if (selected) NuvioTheme.colors.Secondary else focusedUnselectedContainerColor
    val focusedContentColor = if (selected) NuvioTheme.colors.OnSecondary else focusedUnselectedContentColor

    Button(
        onClick = onClick,
        modifier = Modifier
            .widthIn(max = 280.dp)
            .focusRequester(focusRequester)
            .focusProperties {
                if (upFocusRequester != null) up = upFocusRequester
                if (downFocusRequester != null) down = downFocusRequester
                if (leftFocusRequester != null) left = leftFocusRequester
                if (rightFocusRequester != null) right = rightFocusRequester
            }
            .then(
                if (onPreviewKeyEvent != null) Modifier.onPreviewKeyEvent(onPreviewKeyEvent) else Modifier
            )
            .semantics {
                this.selected = selected
            },
        colors = ButtonDefaults.colors(
            containerColor = containerColor,
            focusedContainerColor = focusedContainerColor,
            contentColor = contentColor,
            focusedContentColor = focusedContentColor
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = CircleShape
            )
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f)
    ) {
        Icon(
            imageVector = Icons.Default.Translate,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentCard(
    review: TraktCommentReview,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    translatedComment: String? = null,
    isTranslated: Boolean = false
) {
    val bodyText = if (review.hasSpoilerContent) {
        stringResource(R.string.detail_comments_spoiler_hidden)
    } else {
        translatedComment ?: review.comment
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .width(360.dp)
            .height(230.dp),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.BackgroundCard
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = shape
            )
        ),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.02f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = review.authorDisplayName,
                style = MaterialTheme.typography.titleMedium,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (review.review) {
                CommentChip(text = stringResource(R.string.detail_comments_badge_review))
            }

            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    lineHeight = 20.sp,
                    textDirection = bodyText.contentTextDirection()
                ),
                color = if (review.hasSpoilerContent) {
                    NuvioTheme.colors.Warning
                } else {
                    NuvioTheme.colors.TextSecondary
                },
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                review.rating?.let { rating ->
                    Text(
                        text = stringResource(R.string.detail_comments_badge_rating, rating),
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextTertiary,
                        maxLines = 1
                    )
                }
                Text(
                    text = stringResource(R.string.detail_comments_likes, review.likes),
                    style = MaterialTheme.typography.labelMedium,
                    color = NuvioTheme.colors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isTranslated) {
                    Text(
                        text = "• ${stringResource(R.string.detail_comments_badge_translated)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentChip(text: String) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .background(
                color = NuvioTheme.colors.BackgroundElevated,
                shape = shape
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeCommentPickerDialog(
    seasons: List<Int>,
    episodes: List<Video>,
    season: Int?,
    selectedEpisodeId: String?,
    onDismiss: () -> Unit,
    onSeasonSelected: (Int) -> Unit,
    onEpisodeSelected: (Video) -> Unit
) {
    val primaryFocusRequester = remember { FocusRequester() }
    val selectedSeasonFocusRequester = remember { FocusRequester() }
    val selectedEpisodeFocusRequester = remember { FocusRequester() }
    val seasonListState = rememberLazyListState()
    val episodeListState = rememberLazyListState()
    val sortedSeasons = remember(seasons) {
        seasons.filter { it > 0 }.sorted() + seasons.filter { it == 0 }
    }

    LaunchedEffect(season, selectedEpisodeId, episodes, sortedSeasons) {
        season?.let { activeSeason ->
            val selectedSeasonIndex = sortedSeasons.indexOf(activeSeason)
            if (selectedSeasonIndex >= 0) {
                seasonListState.scrollToItem(selectedSeasonIndex)
            }
        }
        selectedEpisodeId?.let { activeEpisodeId ->
            val selectedEpisodeIndex = episodes.indexOfFirst { it.id == activeEpisodeId }
            if (selectedEpisodeIndex >= 0) {
                episodeListState.scrollToItem(selectedEpisodeIndex)
            }
        }
        withFrameNanos { }
        if (selectedEpisodeId != null && episodes.any { it.id == selectedEpisodeId }) {
            selectedEpisodeFocusRequester.requestFocus()
        } else {
            primaryFocusRequester.requestFocus()
        }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.detail_comments_episode_picker_title),
        subtitle = stringResource(R.string.detail_comments_episode_picker_subtitle),
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (seasons.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    state = seasonListState,
                    contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    items(sortedSeasons, key = { it }) { seasonNumber ->
                        val seasonModifier = if (seasonNumber == season) {
                            Modifier.focusRequester(selectedSeasonFocusRequester)
                        } else {
                            Modifier
                        }
                        Button(
                            onClick = { onSeasonSelected(seasonNumber) },
                            modifier = seasonModifier.semantics {
                                role = Role.Tab
                                selected = seasonNumber == season
                            },
                            colors = ButtonDefaults.colors(
                                containerColor = if (seasonNumber == season) {
                                    NuvioTheme.colors.Secondary
                                } else {
                                    NuvioTheme.colors.BackgroundCard
                                },
                                contentColor = if (seasonNumber == season) {
                                    NuvioTheme.colors.OnSecondary
                                } else {
                                    NuvioTheme.colors.TextPrimary
                                }
                            )
                        ) {
                            Text(
                                text = if (seasonNumber == 0) {
                                    stringResource(R.string.episodes_specials)
                                } else {
                                    stringResource(R.string.episodes_season, seasonNumber)
                                }
                            )
                        }
                    }
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                state = episodeListState,
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(episodes, key = { it.id }) { episode ->
                    val episodeModifier = when {
                        episode.id == selectedEpisodeId -> Modifier
                            .fillMaxWidth()
                            .focusRequester(selectedEpisodeFocusRequester)
                        episode.id == episodes.firstOrNull()?.id -> Modifier
                            .fillMaxWidth()
                            .focusRequester(primaryFocusRequester)
                        else -> Modifier.fillMaxWidth()
                    }
                    Button(
                        onClick = { onEpisodeSelected(episode) },
                        modifier = episodeModifier,
                        colors = ButtonDefaults.colors(
                            containerColor = if (episode.id == selectedEpisodeId) {
                                NuvioTheme.colors.FocusBackground
                            } else {
                                NuvioTheme.colors.BackgroundCard
                            },
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(
                            text = "${selectedEpisodeLabel(episode)}  ${episode.title.localizeEpisodeTitle(androidx.compose.ui.platform.LocalContext.current)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun CommentOverlay(
    review: TraktCommentReview,
    episode: Video?,
    canNavigatePrevious: Boolean,
    canNavigateNext: Boolean,
    isLoadingNext: Boolean,
    transitionDirection: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    val translationViewModel: CommentTranslationViewModel = hiltViewModel()
    val primaryFocusRequester = remember { FocusRequester() }
    val mainContentFocusRequester = remember { FocusRequester() }
    val translateButtonFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val revealedSpoilerIds = remember { mutableStateMapOf<Long, Boolean>() }
    val activeScrollState = remember(review.id) { ScrollState(0) }
    val currentSpoilerRevealed = !review.hasSpoilerContent || revealedSpoilerIds[review.id] == true
    val canShowTranslateAction = currentSpoilerRevealed

    val scrollKeyHandler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else {
            when {
                event.key == Key.DirectionDown && activeScrollState.value < activeScrollState.maxValue -> {
                    coroutineScope.launch {
                        activeScrollState.animateScrollTo(
                            (activeScrollState.value + 260).coerceAtMost(activeScrollState.maxValue)
                        )
                    }
                    true
                }
                event.key == Key.DirectionUp && activeScrollState.value > 0 -> {
                    coroutineScope.launch {
                        activeScrollState.animateScrollTo(
                            (activeScrollState.value - 260).coerceAtLeast(0)
                        )
                    }
                    true
                }
                else -> false
            }
        }
    }

    LaunchedEffect(review.id) {
        withFrameNanos { }
        activeScrollState.scrollTo(0)
        withFrameNanos { }
        activeScrollState.scrollTo(0)
    }

    LaunchedEffect(review.id, canShowTranslateAction) {
        if (canShowTranslateAction) {
            translateButtonFocusRequester.requestFocusAfterFrames(frames = 1)
        } else {
            mainContentFocusRequester.requestFocusAfterFrames(frames = 1)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AmbientDialogEffect(onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF070707),
                            Color(0xFF101010),
                            Color(0xFF151515)
                        )
                    )
                )
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) {
                        false
                    } else {
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (canNavigatePrevious) {
                                    onPrevious()
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionRight -> {
                                if (canNavigateNext) {
                                    if (!isLoadingNext) onNext()
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                }
                .padding(horizontal = NuvioTheme.spacing.xl, vertical = 10.dp)
        ) {
            AnimatedContent(
                targetState = review,
                transitionSpec = {
                    when {
                        transitionDirection > 0 -> {
                            slideInHorizontally(initialOffsetX = { it / 5 }) + fadeIn() togetherWith
                                slideOutHorizontally(targetOffsetX = { -it / 5 }) + fadeOut()
                        }
                        transitionDirection < 0 -> {
                            slideInHorizontally(initialOffsetX = { -it / 5 }) + fadeIn() togetherWith
                                slideOutHorizontally(targetOffsetX = { it / 5 }) + fadeOut()
                        }
                        else -> fadeIn() togetherWith fadeOut()
                    }
                },
                label = "comment_overlay_transition",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 10.dp)
            ) {
                currentReview ->
                val itemSpoilerRevealed = !currentReview.hasSpoilerContent ||
                    revealedSpoilerIds[currentReview.id] == true
                val itemScrollState = if (currentReview.id == review.id) {
                    activeScrollState
                } else {
                    remember(currentReview.id) { ScrollState(0) }
                }
                CommentOverlayContent(
                    review = currentReview,
                    episode = episode,
                    isSpoilerRevealed = itemSpoilerRevealed,
                    onRevealSpoiler = { revealedSpoilerIds[currentReview.id] = true },
                    commentScrollState = itemScrollState,
                    scrollKeyHandler = scrollKeyHandler,
                    primaryFocusRequester = primaryFocusRequester,
                    mainContentFocusRequester = mainContentFocusRequester,
                    translateButtonFocusRequester = translateButtonFocusRequester,
                    isLoadingNext = isLoadingNext,
                    translationViewModel = translationViewModel
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(168.dp)
                    .padding(top = 6.dp, end = NuvioTheme.spacing.xs)
                    .focusRequester(primaryFocusRequester)
                    .focusable()
                    // The node itself has no text: it is the Trakt wordmark plus the
                    // "click back to close" hint, so merge those two children into its name.
                    .semantics(mergeDescendants = true) { }
                    .focusProperties {
                        down = mainContentFocusRequester
                    },
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.trakt_logo_wordmark),
                    contentDescription = stringResource(R.string.cd_trakt_logo),
                    modifier = Modifier.width(168.dp),
                    colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.92f))
                )
                Text(
                    text = stringResource(R.string.detail_comments_back_hint),
                    modifier = Modifier.padding(start = 18.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.34f)
                )
            }

            if (canShowTranslateAction) {
                val isShowingTranslation = translationViewModel.isShowingTranslation(review.id)
                val isTranslating = translationViewModel.isTranslating(review.id)
                val translationFailed = translationViewModel.hasFailed(review.id)
                val translateActionText = when {
                    isTranslating -> stringResource(R.string.detail_comments_translating)
                    isShowingTranslation && translationFailed -> stringResource(R.string.detail_comments_translate_retry)
                    isShowingTranslation -> stringResource(R.string.detail_comments_show_original)
                    else -> stringResource(R.string.detail_comments_translate)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = NuvioTheme.spacing.xs, bottom = 6.dp)
                ) {
                    CommentTranslateButton(
                        text = translateActionText,
                        selected = isShowingTranslation && !translationFailed,
                        focusRequester = translateButtonFocusRequester,
                        upFocusRequester = FocusRequester.Cancel,
                        downFocusRequester = FocusRequester.Cancel,
                        leftFocusRequester = FocusRequester.Cancel,
                        rightFocusRequester = FocusRequester.Cancel,
                        onPreviewKeyEvent = scrollKeyHandler,
                        unselectedContainerColor = Color.White.copy(alpha = 0.16f),
                        unselectedContentColor = Color.White,
                        focusedUnselectedContainerColor = Color.White,
                        focusedUnselectedContentColor = Color.Black,
                        onClick = { translationViewModel.toggleSingleComment(review, currentSpoilerRevealed) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CommentOverlayContent(
    review: TraktCommentReview,
    episode: Video?,
    isSpoilerRevealed: Boolean,
    onRevealSpoiler: () -> Unit,
    commentScrollState: ScrollState,
    scrollKeyHandler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    primaryFocusRequester: FocusRequester,
    mainContentFocusRequester: FocusRequester,
    translateButtonFocusRequester: FocusRequester,
    isLoadingNext: Boolean,
    translationViewModel: CommentTranslationViewModel
) {
    val isShowingTranslation = translationViewModel.isShowingTranslation(review.id)
    val translationFailed = translationViewModel.hasFailed(review.id)
    val translationResult = translationViewModel.translationFor(review.id)
    val canShowTranslateAction = !review.hasSpoilerContent || isSpoilerRevealed

    LaunchedEffect(review.id, isSpoilerRevealed, isShowingTranslation, translationViewModel.languageRevision) {
        translationViewModel.ensureTranslatedIfNeeded(review, isSpoilerRevealed)
    }

    val activeTranslation = if (isSpoilerRevealed && isShowingTranslation) translationResult else null
    val commentText = when {
        review.hasSpoilerContent && !isSpoilerRevealed -> stringResource(R.string.detail_comments_spoiler_hidden)
        activeTranslation != null -> activeTranslation.translatedText
        else -> review.comment
    }
    val commentStyle = readerCommentStyle(commentText.length)
    val formattedCommentDate = remember(review.createdAt, review.updatedAt) {
        formatCommentTimestamp(review.createdAt, review.updatedAt)
    }
    val overlayLabels = buildList {
        episode?.let { add(selectedEpisodeLabel(it)) }
        if (review.review) add(stringResource(R.string.detail_comments_badge_review))
        if (review.hasSpoilerContent) add(stringResource(R.string.detail_comments_badge_spoiler))
        review.rating?.let { add(stringResource(R.string.detail_comments_badge_rating, it)) }
        formattedCommentDate?.let { add(it) }
        if (activeTranslation != null && !activeTranslation.isAlreadyInTargetLanguage) {
            val detectedName = activeTranslation.detectedSourceLanguage
                ?.takeIf { it.isNotBlank() }
                ?.let { CommentTranslationLanguages.displayName(it) }
            if (detectedName != null) {
                add(stringResource(R.string.detail_comments_badge_translated_from, detectedName))
            } else {
                add(stringResource(R.string.detail_comments_badge_translated))
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.detail_comments_title),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.82f)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = review.authorDisplayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                review.authorUsername
                    ?.takeIf { it.isNotBlank() }
                    ?.let { username ->
                        Text(
                            text = "@$username",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.62f)
                        )
                    }
                if (overlayLabels.isNotEmpty()) {
                    OverlayMetaRow(labels = overlayLabels)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(commentScrollState)
                    .focusRequester(mainContentFocusRequester)
                    .focusable()
                    // The scrollable body captures D-pad scrolling, so it needs the comment text
                    // as its name rather than being an unnamed focus stop.
                    .semantics { contentDescription = commentText }
                    .focusProperties {
                        up = primaryFocusRequester
                        down = if (canShowTranslateAction) {
                            translateButtonFocusRequester
                        } else {
                            FocusRequester.Cancel
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        when {
                            scrollKeyHandler(event) -> true
                            event.type == KeyEventType.KeyDown &&
                                !isSpoilerRevealed && (
                                event.key == Key.DirectionCenter ||
                                    event.key == Key.Enter ||
                                    event.key == Key.NumPadEnter
                                ) -> {
                                onRevealSpoiler()
                                true
                            }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = commentText,
                    style = commentStyle.copy(textDirection = commentText.contentTextDirection()),
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 240.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.detail_comments_likes, review.likes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.56f)
                )
                if (isShowingTranslation && translationFailed && isSpoilerRevealed) {
                    Text(
                        text = stringResource(R.string.detail_comments_translate_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.Warning
                    )
                }
                if (review.hasSpoilerContent && !isSpoilerRevealed) {
                    Text(
                        text = stringResource(R.string.detail_comments_reveal_spoiler_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                }
                if (isLoadingNext) {
                    Text(
                        text = "...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.42f)
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayMetaRow(labels: List<String>) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.forEachIndexed { index, label ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .size(NuvioTheme.spacing.xs)
                        .background(Color.White.copy(alpha = 0.42f), CircleShape)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
private fun readerCommentStyle(length: Int): TextStyle {
    val typography = MaterialTheme.typography
    return when {
        length <= 160 -> typography.displaySmall.copy(fontSize = 40.sp, lineHeight = 48.sp)
        length <= 280 -> typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 38.sp)
        length <= 420 -> typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 31.sp)
        length <= 650 -> typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)
        length <= 900 -> typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 23.sp)
        else -> typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 21.sp)
    }
}

private fun formatCommentTimestamp(createdAt: String?, updatedAt: String?): String? {
    val rawTimestamp = createdAt?.trim()?.takeIf { it.isNotBlank() }
        ?: updatedAt?.trim()?.takeIf { it.isNotBlank() }
        ?: return null

    val instant = runCatching {
        if (rawTimestamp.all { it.isDigit() }) {
            val epoch = rawTimestamp.toLong()
            val epochMillis = if (epoch < 100_000_000_000L) epoch * 1000L else epoch
            Instant.ofEpochMilli(epochMillis)
        } else {
            runCatching { Instant.parse(rawTimestamp) }.getOrElse {
                runCatching { OffsetDateTime.parse(rawTimestamp).toInstant() }.getOrElse {
                    LocalDateTime.parse(rawTimestamp).atZone(ZoneId.systemDefault()).toInstant()
                }
            }
        }
    }.getOrNull() ?: return null

    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    return formatter.format(instant.atZone(ZoneId.systemDefault()))
}

private fun commentMaxLines(length: Int): Int = when {
    length <= 160 -> 7
    length <= 280 -> 10
    length <= 420 -> 13
    length <= 650 -> 17
    length <= 900 -> 22
    else -> 28
}

private fun selectedEpisodeLabel(video: Video): String {
    val season = video.season ?: 0
    val episode = video.episode ?: 0
    return "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
}

@Composable
private fun LoadingCommentCard(
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(360.dp)
            .height(230.dp)
            .background(
                color = NuvioTheme.colors.BackgroundCard,
                shape = shape
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(160.dp)
                .height(18.dp)
                .background(NuvioTheme.colors.BackgroundElevated, shape = shape)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(NuvioTheme.spacing.xl)
                        .background(NuvioTheme.colors.BackgroundElevated, shape = shape)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .background(NuvioTheme.colors.BackgroundElevated, shape = shape)
        )
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(NuvioTheme.spacing.lg)
                .background(NuvioTheme.colors.BackgroundElevated, shape = shape)
        )
    }
}
