package io.github.qilaiwing.eta.ui.screens.characters

import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSectionTitle
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaTextFieldSurface

import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator

import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.roleplay.CharacterProfile
import io.github.qilaiwing.eta.ui.app.LocalHorizontalCutoutSides
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.TopBarActionButton
import io.github.qilaiwing.eta.ui.layout.MaxPageContentWidth
import io.github.qilaiwing.eta.ui.layout.adaptiveGridColumnCount
import io.github.qilaiwing.eta.ui.navigation.AppRoute
import io.github.qilaiwing.eta.ui.state.CharacterLibraryStore
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTextButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme

internal val CharacterCardPadding = 12.dp
private val CharacterGridSpacing = 12.dp
private val CharacterGridMinColumnWidth = 176.dp

@Composable
internal fun CharacterLibraryScreen(
    store: CharacterLibraryStore,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) store.importCard(uri) { onNavigate(AppRoute.CharacterDetail(it)) }
    }
    val importCard = {
        importer.launch(arrayOf("image/png", "application/json", "text/plain", "application/octet-stream"))
    }
    val createCharacter = {
        store.prepareEditor(null)
        onNavigate(AppRoute.CharacterEditor())
    }
    val tiles = remember(store.characters, store.query) {
        val showAddTile = store.query.isBlank() && store.characters.isNotEmpty()
        val allTiles: List<CharacterProfile?> =
            store.filteredCharacters + if (showAddTile) listOf(null) else emptyList()
        allTiles
    }

    val libraryTitle = stringResource(R.string.character_library_title)
    val importCardDesc = stringResource(R.string.character_action_import_card)
    val createCharacterText = stringResource(R.string.character_action_create)
    val searchHint = stringResource(R.string.character_library_search_hint)
    val emptyTitle = stringResource(R.string.character_library_empty_title)
    val emptySummary = stringResource(R.string.character_library_empty_summary)
    val restoreDefaultText = stringResource(R.string.character_action_restore_default)
    val noResultsTitle = stringResource(R.string.character_library_no_results_title)
    val noResultsSummary = stringResource(R.string.character_library_no_results_summary)
    val mineSectionTitle = stringResource(R.string.character_library_section_mine)
    val personaTitle = stringResource(R.string.character_persona_title)
    val personaSummary = stringResource(R.string.character_persona_entry_summary)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val layoutDirection = LocalLayoutDirection.current
        val cutoutPadding = WindowInsets.displayCutout
            .union(WindowInsets.navigationBars)
            .only(LocalHorizontalCutoutSides.current)
            .asPaddingValues()
        val cutoutHorizontal = cutoutPadding.calculateStartPadding(layoutDirection) +
            cutoutPadding.calculateEndPadding(layoutDirection)
        val effectiveWidth = (maxWidth.coerceAtMost(MaxPageContentWidth) - cutoutHorizontal).coerceAtLeast(0.dp)
        val columns = adaptiveGridColumnCount(
            availableWidth = effectiveWidth,
            minColumnWidth = CharacterGridMinColumnWidth,
            minColumns = 2,
            maxColumns = 4,
        )
        val rows = remember(tiles, columns) { tiles.chunked(columns) }

        ScaffoldPage(
            title = libraryTitle,
            onBack = onBack,
            actions = {
                TopBarActionButton(
                    icon = EtaIcons.Import,
                    contentDescription = importCardDesc,
                    enabled = !store.busy,
                    onClick = importCard,
                )
                Spacer(Modifier.width(8.dp))
                TopBarActionButton(
                    icon = EtaIcons.Add,
                    contentDescription = createCharacterText,
                    enabled = !store.busy,
                    onClick = createCharacter,
                )
            },
        ) {
            item(key = "search") {
                val searchState = rememberDraftTextFieldState(store.query) { store.query = it }
                EtaTextFieldSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CharacterCardPadding)
                        .padding(top = 4.dp, bottom = 12.dp),
                ) {
                    TextField(
                        state = searchState,
                        minLines = 1,
                        maxLines = 1,
                        placeholder = searchHint,
                        leading = {
                            EtaIcon(
                                imageVector = EtaIcons.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = EtaTheme.colors.onSurfaceVariantActions,
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = searchHint },
                    )
                }
            }
            when {
                (store.isLoadingLibrary || store.busy) && store.characters.isEmpty() -> {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            EtaLoadingIndicator(size = 28.dp)
                        }
                    }
                }
                store.characters.isEmpty() -> {
                    item(key = "empty-library") {
                        ListEmptyState(
                            title = emptyTitle,
                            summary = emptySummary,
                            imageVector = EtaIcons.Contacts,
                            action = {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    EtaTextButton(
                                        text = restoreDefaultText,
                                        onClick = { store.restoreDefaultCharacter() },
                                        enabled = !store.busy,
                                    )
                                    EtaTextButton(
                                        text = createCharacterText,
                                        onClick = createCharacter,
                                        primary = true,
                                    )
                                }
                            },
                        )
                    }
                }
                store.filteredCharacters.isEmpty() -> {
                    item(key = "empty-search") {
                        ListEmptyState(
                            title = noResultsTitle,
                            summary = noResultsSummary,
                            imageVector = EtaIcons.ErrorCorrection,
                        )
                    }
                }
            }
            items(rows, key = { row -> row.joinToString("|") { it?.id ?: "add" } }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CharacterCardPadding)
                        .padding(bottom = CharacterGridSpacing),
                    horizontalArrangement = Arrangement.spacedBy(CharacterGridSpacing),
                ) {
                    row.forEach { profile ->
                        if (profile == null) {
                            CharacterAddTile(
                                enabled = !store.busy,
                                onCreate = createCharacter,
                                onImport = importCard,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            CharacterPortraitCard(
                                profile = profile,
                                onClick = { if (!store.busy) onNavigate(AppRoute.CharacterDetail(profile.id)) },
                                onToggleFavorite = { store.toggleFavorite(profile.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    repeat(columns - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            item(key = "persona") {
                EtaSectionTitle(mineSectionTitle)
                EtaSettingsGroup(modifier = Modifier.padding(bottom = 12.dp)) {
                    EtaNavItem(
                        title = personaTitle,
                        summary = personaSummary,
                        onClick = { onNavigate(AppRoute.CharacterPersona) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun CharacterPageMessage(text: String) {
    EtaText(
        text = text,
        style = EtaTheme.textStyles.body2,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
        color = EtaTheme.colors.onSurfaceVariantSummary,
    )
}
