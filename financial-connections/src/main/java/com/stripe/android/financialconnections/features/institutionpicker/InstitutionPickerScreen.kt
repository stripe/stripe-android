package com.stripe.android.financialconnections.features.institutionpicker

import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import com.stripe.android.financialconnections.R
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.features.common.FullScreenGenericLoading
import com.stripe.android.financialconnections.features.common.GroupedCardCornerRadius
import com.stripe.android.financialconnections.features.common.GroupedCardSeparatorInset
import com.stripe.android.financialconnections.features.common.IconSize
import com.stripe.android.financialconnections.features.common.InstitutionIcon
import com.stripe.android.financialconnections.features.common.LoadingShimmerEffect
import com.stripe.android.financialconnections.features.common.LoadingSpinner
import com.stripe.android.financialconnections.features.common.ShapedIcon
import com.stripe.android.financialconnections.features.common.groupedCardSurface
import com.stripe.android.financialconnections.features.institutionpicker.InstitutionPickerState.Payload
import com.stripe.android.financialconnections.model.FinancialConnectionsInstitution
import com.stripe.android.financialconnections.model.InstitutionResponse
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.presentation.Async.Fail
import com.stripe.android.financialconnections.presentation.Async.Loading
import com.stripe.android.financialconnections.presentation.Async.Success
import com.stripe.android.financialconnections.presentation.Async.Uninitialized
import com.stripe.android.financialconnections.presentation.paneViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.ui.components.AnnotatedText
import com.stripe.android.financialconnections.ui.components.FinancialConnectionsOutlinedTextField
import com.stripe.android.financialconnections.ui.components.StringAnnotation
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.colors
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.typography
import com.stripe.android.financialconnections.ui.theme.LazyLayout
import com.stripe.android.financialconnections.ui.theme.Theme
import com.stripe.android.financialconnections.ui.theme.isLink
import com.stripe.android.uicore.utils.collectAsState
import kotlinx.coroutines.launch
import com.stripe.android.uicore.R as StripeUiCoreR

@Composable
internal fun InstitutionPickerScreen(
    backStackEntry: NavBackStackEntry,
) {
    val viewModel: InstitutionPickerViewModel = paneViewModel {
        InstitutionPickerViewModel.factory(parentComponent = it, backStackEntry.arguments)
    }

    val state: InstitutionPickerState by viewModel.stateFlow.collectAsState()
    val listState = rememberLazyListState()

    InstitutionPickerContent(
        listState = listState,
        payload = state.payload,
        institutions = state.searchInstitutions,
        // This is just used to provide a text in Compose previews
        previewText = state.previewText,
        selectedInstitutionId = state.selectedInstitutionId,
        onQueryChanged = viewModel::onQueryChanged,
        onInstitutionSelected = viewModel::onInstitutionSelected,
        onManualEntryClick = viewModel::onManualEntryClick,
        onScrollChanged = viewModel::onScrollChanged,
    )
}

@Composable
@VisibleForTesting
internal fun InstitutionPickerContent(
    listState: LazyListState,
    payload: Async<Payload>,
    institutions: Async<InstitutionResponse>,
    previewText: String?,
    selectedInstitutionId: String?,
    onQueryChanged: (String) -> Unit,
    onInstitutionSelected: (FinancialConnectionsInstitution, Boolean) -> Unit,
    onManualEntryClick: () -> Unit,
    onScrollChanged: () -> Unit
) {
    Box {
        when (payload) {
            is Uninitialized,
            is Loading,
            is Fail -> FullScreenGenericLoading()

            is Success -> LoadedContent(
                listState = listState,
                previewText = previewText,
                selectedInstitutionId = selectedInstitutionId,
                onQueryChanged = onQueryChanged,
                institutions = institutions,
                onInstitutionSelected = onInstitutionSelected,
                payload = payload(),
                onManualEntryClick = onManualEntryClick,
                onScrollChanged = onScrollChanged
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LoadedContent(
    listState: LazyListState,
    previewText: String?,
    selectedInstitutionId: String?,
    onQueryChanged: (String) -> Unit,
    institutions: Async<InstitutionResponse>,
    onInstitutionSelected: (FinancialConnectionsInstitution, Boolean) -> Unit,
    payload: Payload,
    onManualEntryClick: () -> Unit,
    onScrollChanged: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf(previewText ?: "") }
    var shouldEmitScrollEvent by remember { mutableStateOf(true) }
    val searchInputFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    // Scroll event should be emitted just once per search
    LaunchedEffect(institutions) { shouldEmitScrollEvent = true }
    // Trigger onScrollChanged with the list of institutions when scrolling stops (true -> false)
    LaunchedEffect(listState.isScrollInProgress) {
        if (institutions()?.data?.isNotEmpty() == true &&
            !listState.isScrollInProgress &&
            shouldEmitScrollEvent
        ) {
            onScrollChanged()
            shouldEmitScrollEvent = false
        }
    }

    // DS 3.0 groups the rows into a grey card that runs edge to edge within the body inset, so the
    // per-row 8.dp padding moves out to `bodyPadding` and the title/search bar drop their own inset.
    // In DS 3.0 the card edges line up with the visible back arrow and close glyphs in the top app bar.
    val isLink = FinancialConnectionsTheme.theme.isLink
    val contentInset = if (isLink) 0.dp else 8.dp

    LazyLayout(
        lazyListState = listState,
        bodyPadding = if (isLink) LinkBodyPadding else DefaultBodyPadding,
    ) {
        item {
            SearchTitle(
                modifier = Modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag("loaded_picker_title")
                    .alpha(if (isLink && selectedInstitutionId != null) SELECTED_CONTENT_ALPHA else 1f)
                    .padding(horizontal = contentInset)
            )
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
        stickyHeader(key = "searchRow") {
            SearchRow(
                modifier = Modifier.alpha(
                    if (isLink && selectedInstitutionId != null) SELECTED_CONTENT_ALPHA else 1f
                ),
                horizontalPadding = contentInset,
                focusRequester = searchInputFocusRequester,
                query = input,
                onQueryChanged = {
                    input = it
                    onQueryChanged(input)
                },
            )
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }

        searchResults(
            isInputEmpty = input.isBlank(),
            payload = payload,
            selectedInstitutionId = selectedInstitutionId,
            onInstitutionSelected = onInstitutionSelected,
            institutions = institutions,
            onManualEntryClick = onManualEntryClick,
            onSearchMoreClick = {
                // Scroll to the top of the list and focus on the search input
                coroutineScope.launch { listState.animateScrollToItem(index = 1) }
                searchInputFocusRequester.requestFocus()
            }
        )
    }
}

/**
 * Per-row modifier for the institution list. Link DS 3.0 groups the rows into one grey card, so rows
 * sit flush and each carries a slice of the card surface; other themes keep the spaced-out rows.
 *
 * [isFirst] / [isLast] are ignored outside DS 3.0.
 */
@Composable
private fun Modifier.institutionRow(
    isFirst: Boolean,
    isLast: Boolean,
    highlighted: Boolean,
    separatorInset: Dp,
): Modifier = if (FinancialConnectionsTheme.theme.isLink) {
    groupedCardSurface(
        isFirst = isFirst,
        isLast = isLast,
        separatorInset = separatorInset,
        cornerRadius = GroupedCardCornerRadius,
        backgroundColor = if (highlighted) colors.backgroundHighlighted else colors.iconBackground,
        separatorColor = colors.dividerOnCard,
    )
        .padding(horizontal = 16.dp, vertical = 8.dp)
} else {
    padding(all = 8.dp)
}

private fun LazyListScope.searchResults(
    isInputEmpty: Boolean,
    payload: Payload,
    selectedInstitutionId: String?,
    onInstitutionSelected: (FinancialConnectionsInstitution, Boolean) -> Unit,
    institutions: Async<InstitutionResponse>,
    onManualEntryClick: () -> Unit,
    onSearchMoreClick: () -> Unit
) {
    when {
        // No input: Display featured institutions.
        isInputEmpty -> {
            val featured = payload.featuredInstitutions.data
            itemsIndexed(
                items = featured,
                key = { _, institution -> institution.id },
                itemContent = { index, institution ->
                    InstitutionResultTile(
                        // The "search more" row below is always the last card row.
                        modifier = Modifier.institutionRow(
                            isFirst = index == 0,
                            isLast = false,
                            highlighted = selectedInstitutionId == institution.id,
                            separatorInset = GroupedCardSeparatorInset,
                        ),
                        loading = selectedInstitutionId == institution.id,
                        enabled = selectedInstitutionId?.let { it == institution.id } ?: true,
                        institution = institution,
                        onInstitutionSelected = { onInstitutionSelected(it, true) }
                    )
                }
            )
            item(key = "search_more") {
                SearchMoreRow(
                    modifier = Modifier.institutionRow(
                        isFirst = featured.isEmpty(),
                        isLast = true,
                        highlighted = false,
                        separatorInset = GroupedCardSeparatorInset,
                    ),
                    onClick = onSearchMoreClick,
                    enabled = selectedInstitutionId == null,
                )
            }
        }

        else -> when (institutions) {
            // Load failure: Display error message.
            is Fail -> item {
                NoResultsTile(
                    // Not a card row: this is a standalone message, not part of the list.
                    modifier = Modifier.padding(8.dp),
                    showManualEntry = payload.featuredInstitutions.showManualEntry,
                    onManualEntryClick = onManualEntryClick
                )
            }

            // Loading: Display shimmer.
            is Uninitialized,
            is Loading -> {
                val shimmerRows = List(10) { it }
                itemsIndexed(shimmerRows) { index, _ ->
                    InstitutionResultShimmer(
                        modifier = Modifier.institutionRow(
                            isFirst = index == 0,
                            isLast = index == shimmerRows.lastIndex,
                            highlighted = false,
                            // The shimmer has no text to align a separator to.
                            separatorInset = Dp.Unspecified,
                        )
                    )
                }
            }

            // Success: Display search results.
            is Success -> if (institutions().data.isEmpty()) {
                // NO RESULTS CASE
                item {
                    NoResultsTile(
                        modifier = Modifier.padding(8.dp),
                        showManualEntry = institutions().showManualEntry,
                        onManualEntryClick = onManualEntryClick
                    )
                }
            } else {
                // RESULTS CASE: Institution List + Manual Entry final row if needed.
                val results = institutions().data
                val showManualEntry = institutions().showManualEntry == true
                itemsIndexed(
                    items = results,
                    key = { _, institution -> institution.id },
                    itemContent = { index, institution ->
                        InstitutionResultTile(
                            modifier = Modifier.institutionRow(
                                isFirst = index == 0,
                                // The manual entry row, when shown, takes the bottom corners.
                                isLast = showManualEntry.not() && index == results.lastIndex,
                                highlighted = selectedInstitutionId == institution.id,
                                separatorInset = GroupedCardSeparatorInset,
                            ),
                            loading = selectedInstitutionId == institution.id,
                            enabled = selectedInstitutionId?.let { it == institution.id } ?: true,
                            institution = institution,
                            onInstitutionSelected = { onInstitutionSelected(it, false) }
                        )
                    }
                )
                if (showManualEntry) {
                    item {
                        ManualEntryRow(
                            modifier = Modifier.institutionRow(
                                isFirst = false,
                                isLast = true,
                                highlighted = false,
                                separatorInset = GroupedCardSeparatorInset,
                            ),
                            enabled = selectedInstitutionId == null,
                            onManualEntryClick = onManualEntryClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoResultsTile(
    modifier: Modifier = Modifier,
    showManualEntry: Boolean?,
    onManualEntryClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(id = R.string.stripe_institutionpicker_pane_error_title),
            style = typography.headingLarge
        )
        Spacer(modifier = Modifier.height(16.dp))
        AnnotatedText(
            text = when (showManualEntry ?: false) {
                true -> manualEntryDescription()
                false -> TextResource.StringId(R.string.stripe_institutionpicker_pane_error_desc)
            },
            onClickableTextClick = { onManualEntryClick() },
            defaultStyle = typography.bodyMedium.copy(
                textAlign = TextAlign.Center,
                color = colors.textDefault
            ),
            annotationStyles = mapOf(
                StringAnnotation.CLICKABLE to typography.bodyMediumEmphasized.toSpanStyle().copy(
                    // DS 3.0's textAction is green, which reads as a brand accent in body copy.
                    color = if (FinancialConnectionsTheme.theme.isLink) colors.textDefault else colors.textAction,
                )
            ),
        )
    }
}

/**
 * Builds "Try searching another bank or manually enter details." with the link text marked clickable.
 *
 * The link is inserted in code rather than written as an `<annotation>` in the string resource,
 * because inline markup does not survive the Lokalise sync.
 */
@Composable
private fun manualEntryDescription(): TextResource {
    val description = stringResource(R.string.stripe_institutionpicker_pane_error_desc_with_manual_entry)
    val link = stringResource(R.string.stripe_institutionpicker_pane_error_manual_entry_link)
    return remember(description, link) {
        TextResource.Text(buildManualEntryDescription(description = description, link = link))
    }
}

@VisibleForTesting
internal fun buildManualEntryDescription(description: String, link: String): CharSequence {
    // Non-breaking spaces keep the link on a single line.
    val clickableLink = SpannableString(link.replace(' ', '\u00A0')).apply {
        setSpan(
            Annotation(StringAnnotation.CLICKABLE.value, MANUAL_ENTRY_LINK),
            0,
            length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    return TextUtils.replace(description, arrayOf("%1\$s"), arrayOf(clickableLink))
}

@Composable
private fun SearchTitle(modifier: Modifier = Modifier) {
    val isLink = FinancialConnectionsTheme.theme.isLink
    Text(
        modifier = modifier.fillMaxWidth(),
        text = stringResource(R.string.stripe_institutionpicker_pane_select_bank),
        style = typography.headingXLarge,
        color = colors.textPrimary,
        textAlign = if (isLink) TextAlign.Center else TextAlign.Start,
    )
}

@Composable
private fun SearchRow(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 8.dp,
    focusRequester: FocusRequester,
    query: String,
    onQueryChanged: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            // The opaque background is what stops list rows showing through this sticky header.
            .background(colors.background)
            .padding(top = 0.dp, bottom = 8.dp, start = horizontalPadding, end = horizontalPadding)
    ) {
        FinancialConnectionsOutlinedTextField(
            modifier = modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            leadingIcon = {
                Icon(
                    painter = painterResource(id = R.drawable.stripe_ic_search),
                    tint = colors.icon,
                    contentDescription = "Search icon",
                )
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(
                onSearch = { focusManager.clearFocus() },
            ),
            trailingIcon = query
                .takeIf { it.isNotEmpty() }
                ?.let {
                    {
                        ClearSearchButton(onQueryChanged = onQueryChanged)
                    }
                },
            placeholder = {
                Text(
                    text = stringResource(id = R.string.stripe_search),
                    style = typography.labelLarge,
                    color = colors.textSubdued
                )
            },
            value = query,
            enabled = true,
            onValueChange = { onQueryChanged(it) }
        )
    }
}

@Composable
private fun ClearSearchButton(onQueryChanged: (String) -> Unit) {
    // A plain cross tinted to match the magnifier on the leading side. The text field already gives
    // its trailing icon a 48.dp slot, so the button's touch target fits without moving the glyph.
    val tint = colors.icon
    IconButton(onClick = { onQueryChanged("") }) {
        Icon(
            painter = painterResource(StripeUiCoreR.drawable.stripe_ic_material_close),
            tint = tint,
            contentDescription = "Clear search",
            modifier = Modifier.size(ClearSearchGlyphSize),
        )
    }
}

/** Size of the clear-search glyph, balanced against the leading search icon. */
private val ClearSearchGlyphSize = 20.dp

/**
 * Link DS 3.0 body insets. The top app bar icons sit 16.dp from the screen edge (4.dp bar padding plus
 * the 48.dp touch target centering a 24.dp icon), and the back arrow and close glyphs are inset a
 * further 4.dp and 5.dp within their 24.dp viewports.
 */
private val LinkBodyPadding = PaddingValues(start = 20.dp, end = 21.dp)
private val DefaultBodyPadding = PaddingValues(horizontal = 16.dp)

@Composable
private fun ManualEntryRow(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onManualEntryClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxSize()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onManualEntryClick
            )
            .alpha(institutionRowAlpha(enabled))
    ) {
        ShapedIcon(
            iconSize = if (FinancialConnectionsTheme.theme.isLink) IconSize.Compact else IconSize.Medium,
            backgroundShape = RoundedCornerShape(12.dp),
            // This row sits on the grouped card, so it needs the darker shade to stay visible.
            // Outside DS 3.0 this token is the same as `iconBackground`, so no branch is needed.
            backgroundColor = colors.iconBackgroundOnCard,
            painter = painterResource(id = R.drawable.stripe_ic_add),
            contentDescription = "Manually enter details"
        )

        Spacer(modifier = Modifier.size(if (FinancialConnectionsTheme.theme.isLink) 12.dp else 8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.stripe_institutionpicker_manual_entry_title),
                color = colors.textDefault,
                style = typography.labelLargeEmphasized,
            )
            Text(
                text = stringResource(R.string.stripe_institutionpicker_manual_entry_desc),
                color = colors.textSubdued,
                style = typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LinkInstitutionChevron()
    }
}

@Composable
private fun SearchMoreRow(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    enabled: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxSize()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .alpha(institutionRowAlpha(enabled))
    ) {
        ShapedIcon(
            iconSize = if (FinancialConnectionsTheme.theme.isLink) IconSize.Compact else IconSize.Medium,
            backgroundShape = RoundedCornerShape(12.dp),
            backgroundColor = colors.iconBackgroundOnCard,
            painter = painterResource(id = R.drawable.stripe_ic_search),
            contentDescription = "Add icon"
        )
        Spacer(modifier = Modifier.size(if (FinancialConnectionsTheme.theme.isLink) 12.dp else 8.dp))
        Text(
            modifier = Modifier.weight(1f),
            text = stringResource(R.string.stripe_institutionpicker_search_more_title),
            color = colors.textDefault,
            style = typography.labelLargeEmphasized,
        )
        LinkInstitutionChevron()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun InstitutionResultTile(
    modifier: Modifier = Modifier,
    institution: FinancialConnectionsInstitution,
    loading: Boolean = false,
    enabled: Boolean = true,
    onInstitutionSelected: (FinancialConnectionsInstitution) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .testTag(institution.id)
            .clickable(
                enabled = enabled && loading.not(),
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                focusManager.clearFocus()
                onInstitutionSelected(institution)
            }
            .alpha(institutionRowAlpha(enabled))
    ) {
        InstitutionIcon(
            institutionIcon = institution.icon?.default,
            size = if (FinancialConnectionsTheme.theme.isLink) 44.dp else 56.dp,
        )
        Spacer(modifier = Modifier.size(if (FinancialConnectionsTheme.theme.isLink) 12.dp else 8.dp))
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = institution.name,
                maxLines = 1,
                color = colors.textDefault,
                style = typography.labelLargeEmphasized,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = institution.formattedUrl,
                color = colors.textSubdued,
                style = typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // add a trailing icon if this is the manual entry row
        if (loading) {
            Spacer(modifier = Modifier.size(8.dp))
            LoadingSpinner(modifier = Modifier.size(24.dp))
        }
        // Drawn after the spinner so the chevron keeps its position while loading, matching iOS.
        LinkInstitutionChevron()
    }
}

@Composable
private fun LinkInstitutionChevron() {
    if (FinancialConnectionsTheme.theme.isLink) {
        Spacer(modifier = Modifier.size(8.dp))
        Icon(
            painter = painterResource(id = R.drawable.stripe_fc_ic_chevron_right),
            contentDescription = null,
            tint = colors.textSubdued,
            modifier = Modifier.size(ChevronSize),
        )
    }
}

@Composable
private fun institutionRowAlpha(enabled: Boolean): Float = when {
    enabled -> 1f
    FinancialConnectionsTheme.theme.isLink -> SELECTED_CONTENT_ALPHA
    else -> DISABLED_DEPTH_ALPHA
}

@Composable
private fun InstitutionResultShimmer(modifier: Modifier) {
    LoadingShimmerEffect(
        baseColor = if (FinancialConnectionsTheme.theme.isLink) {
            colors.iconBackgroundOnCard
        } else {
            colors.backgroundSecondary
        }
    ) { shimmer ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .size(if (FinancialConnectionsTheme.theme.isLink) 44.dp else 56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmer)
            )
            Spacer(modifier = Modifier.size(if (FinancialConnectionsTheme.theme.isLink) 12.dp else 8.dp))
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer)
                )
            }
        }
    }
}

private const val DISABLED_DEPTH_ALPHA = 0.3f
private const val SELECTED_CONTENT_ALPHA = 0.4f

// Only used to mark the span clickable; the click handler doesn't read it.
private const val MANUAL_ENTRY_LINK = "manual_entry"

/** Size of the Link DS 3.0 trailing disclosure chevron on each institution row. */
private val ChevronSize = 14.dp

@Preview(group = "Institution Picker Pane", name = "Link DS 3.0")
@Composable
internal fun InstitutionPickerLinkPreview() {
    val previewState = InstitutionPickerPreviewParameterProvider().searchSuccess()
    val state = previewState.state
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        InstitutionPickerContent(
            listState = rememberLazyListState(),
            payload = state.payload,
            institutions = state.searchInstitutions,
            previewText = state.previewText,
            selectedInstitutionId = state.selectedInstitutionId,
            onQueryChanged = {},
            onInstitutionSelected = { _, _ -> },
            onManualEntryClick = {},
            onScrollChanged = {},
        )
    }
}

@Preview(group = "Institution Picker Pane", name = "Link DS 3.0 no results")
@Composable
internal fun InstitutionPickerLinkNoResultsPreview() {
    val state = InstitutionPickerPreviewParameterProvider().searchNoResults().state
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        InstitutionPickerContent(
            listState = rememberLazyListState(),
            payload = state.payload,
            institutions = state.searchInstitutions,
            previewText = state.previewText,
            selectedInstitutionId = state.selectedInstitutionId,
            onQueryChanged = {},
            onInstitutionSelected = { _, _ -> },
            onManualEntryClick = {},
            onScrollChanged = {},
        )
    }
}

@Preview(group = "Institution Picker Pane")
@Composable
internal fun InstitutionPickerPreview(
    @PreviewParameter(InstitutionPickerPreviewParameterProvider::class)
    previewState: InstitutionPickerPreviewParameterProvider.InstitutionPreviewState
) {
    val state = previewState.state
    val listState = rememberLazyListState(
        initialFirstVisibleItemScrollOffset = previewState.initialScroll
    )
    FinancialConnectionsPreview {
        InstitutionPickerContent(
            listState = listState,
            payload = state.payload,
            institutions = state.searchInstitutions,
            previewText = state.previewText,
            selectedInstitutionId = state.selectedInstitutionId,
            onQueryChanged = {},
            onInstitutionSelected = { _, _ -> },
            onManualEntryClick = {},
            onScrollChanged = {},
        )
    }
}
