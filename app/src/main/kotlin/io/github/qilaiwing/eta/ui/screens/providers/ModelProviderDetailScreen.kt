@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.qilaiwing.eta.ui.screens.providers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AnthropicProviderSetting
import io.github.qilaiwing.eta.data.model.CustomProviderSetting
import io.github.qilaiwing.eta.data.model.GeminiEndpointMode
import io.github.qilaiwing.eta.data.model.GeminiProviderSetting
import io.github.qilaiwing.eta.data.model.OpenAiEndpointMode
import io.github.qilaiwing.eta.data.model.ProviderSetting
import io.github.qilaiwing.eta.data.model.withId
import io.github.qilaiwing.eta.data.model.withModels
import io.github.qilaiwing.eta.data.provider.BuiltinProviders
import io.github.qilaiwing.eta.data.provider.OfficialModelCatalog
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.data.repository.catalog.RemoteModelFetcher
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import io.github.qilaiwing.eta.ui.components.PageBottomSpacer
import io.github.qilaiwing.eta.ui.components.PageScaffold
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSegmentedControl
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.horizontalCutoutPadding
import io.github.qilaiwing.eta.ui.navigation.AppRoute
import io.github.qilaiwing.eta.ui.navigation.NewProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
internal fun ModelProviderDetailScreen(
    providerId: String? = null,
    newType: NewProviderType? = null,
    onNavigate: (AppRoute) -> Unit = {},
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    var createdId by remember { mutableStateOf<String?>(null) }
    val effectiveId = providerId ?: createdId
    val provider = remember(providers, effectiveId) {
        effectiveId?.let { id -> providers.firstOrNull { it.id == id } }
    }
    val draft = remember(newType) {
        when (newType) {
            NewProviderType.Custom,
            NewProviderType.Anthropic -> AnthropicProviderSetting(
                id = "",
                name = "",
                baseUrl = "",
            )
            NewProviderType.OpenAiCompatible -> CustomProviderSetting(
                id = "",
                name = "",
                baseUrl = "",
                endpointMode = OpenAiEndpointMode.CHAT_COMPLETIONS,
            )
            NewProviderType.Gemini -> GeminiProviderSetting(
                id = "",
                name = "",
                endpointMode = GeminiEndpointMode.AI_STUDIO,
                baseUrl = "",
            )
            null -> null
        }
    }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    if (provider == null && draft == null) {
        ScaffoldPage(
            title = stringResource(R.string.route_provider_details),
            onBack = onBack,
        ) {
            item(key = "missing_provider") {
                Column(
                    modifier = Modifier.fillParentMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EtaText(
                        text = stringResource(R.string.ui_provider_does_not_exist_83cee6),
                        color = EtaTheme.colors.onSurface,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    EtaButton(
                        onClick = onBack,
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = stringResource(R.string.ui_return_11d024), kind = CouiTextKind.Button)
                    }
                }
            }
        }
        return
    }

    val initial = provider ?: draft!!
    val isNew = provider == null
    val providerDisplayName = BuiltinProviders.defaultNameRes(initial.id, initial.name)?.let { stringResource(it) } ?: initial.name
    var currentTab by remember { mutableIntStateOf(0) }
    var configDraft by rememberSaveable(
        initial.id,
        stateSaver = ProviderConfigDraftSaver,
    ) {
        mutableStateOf(
            ProviderConfigDraft.from(initial).let { base ->
                if (isNew) base else base.copy(name = providerDisplayName)
            },
        )
    }
    val title = if (isNew) stringResource(R.string.page_create_new_provider_36cab9) else providerDisplayName
    val tabs = listOf(
        stringResource(R.string.page_configuration_d7d7ce),
        stringResource(R.string.page_model_98fd0c),
    )

    val pagerState = rememberPagerState(initialPage = currentTab, pageCount = { if (isNew) 1 else tabs.size })
    val currentPage by remember { derivedStateOf { pagerState.currentPage } }
    val configListState = rememberLazyListState()
    val modelsListState = rememberLazyListState()
    val configScrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrollState = configListState)
    val modelsScrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrollState = modelsListState)
    val scrollBehavior = if (currentPage == 0) configScrollBehavior else modelsScrollBehavior
    PageScaffold(
        title = title,
        onBack = onBack,
        scrollBehavior = scrollBehavior,
        topBarBottomContent = {
            if (!isNew) {
                EtaSegmentedControl(
                    labels = tabs,
                    selectedIndex = pagerState.targetPage,
                    onSelected = { index ->
                        currentTab = index
                        scope.launch { pagerState.animateScrollToPage(index) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp, bottom = 12.dp),
                )
            }
        },
    ) { paddingValues, _, sidePadding ->
        val topPadding = paddingValues.calculateTopPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding(),
        ) {
            if (isNew) {
                ProviderConfigTab(
                    provider = initial,
                    draft = configDraft,
                    onDraftChange = { configDraft = it },
                    scope = scope,
                    isNew = true,
                    scrollBehavior = configScrollBehavior,
                    contentSidePadding = sidePadding,
                    contentTopPadding = topPadding,
                    listState = configListState,
                    onCreated = { id -> createdId = id },
                    onDeleted = onBack,
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                    beyondViewportPageCount = 1,
                    key = { it },
                ) { page ->
                    when (page) {
                        0 -> ProviderConfigTab(
                            provider = initial,
                            draft = configDraft,
                            onDraftChange = { configDraft = it },
                            scope = scope,
                            isNew = false,
                            scrollBehavior = configScrollBehavior,
                            contentSidePadding = sidePadding,
                            contentTopPadding = topPadding,
                            listState = configListState,
                            onCreated = { id -> createdId = id },
                            onDeleted = onBack,
                        )
                        1 -> ProviderModelsTab(
                            provider = initial,
                            scope = scope,
                            scrollBehavior = modelsScrollBehavior,
                            contentSidePadding = sidePadding,
                            contentTopPadding = topPadding,
                            listState = modelsListState,
                            onNavigate = onNavigate,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderConfigTab(
    provider: ProviderSetting,
    draft: ProviderConfigDraft,
    onDraftChange: (ProviderConfigDraft) -> Unit,
    scope: CoroutineScope,
    isNew: Boolean,
    scrollBehavior: CouiTopAppBarScrollBehavior? = null,
    contentSidePadding: Dp,
    contentTopPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onCreated: (String) -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    var headersExpanded by rememberSaveable { mutableStateOf(false) }
    var customBodyExpanded by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var creationCommitted by remember { mutableStateOf(false) }
    var loginInProgress by rememberSaveable(provider.id) { mutableStateOf(false) }
    var pendingInterruption by remember(provider.id) { mutableStateOf(loginInProgress) }
    val loginStore = remember(provider.id, scope) { ProviderLoginStore(provider.id, scope) }
    val loginState by loginStore.state.collectAsStateWithLifecycle()
    var browserError by remember(loginState.prompt) { mutableStateOf<String?>(null) }
    val openBrowser: () -> Unit = {
        loginState.prompt?.let { browserError = openProviderAccountLink(context, it.authorizationUrl) }
    }
    DisposableEffect(loginStore) {
        onDispose { loginStore.close() }
    }
    LaunchedEffect(loginStore, draft.authMode, provider.authMode) {
        loginStore.load(draft.authMode, interrupted = pendingInterruption)
        pendingInterruption = false
    }
    LaunchedEffect(loginState.phase) {
        loginInProgress = loginState.phase == ProviderLoginPhase.Saving || loginState.phase == ProviderLoginPhase.Authorizing
    }
    LaunchedEffect(loginState.prompt) {
        val prompt = loginState.prompt
        if (prompt != null && prompt.userCode == null) openBrowser()
    }
    val onTestConnection: () -> Unit = {
        val validationError = validateProviderDraft(context, draft)
        if (validationError != null) {
            testStatus = context.getString(R.string.provider_error, validationError)
        } else {
            scope.launch {
                isWorking = true
                testStatus = context.getString(R.string.page_testing_f43705)
                try {
                    testStatus = testConnection(
                        context,
                        draft.toProvider(provider),
                    )
                } finally {
                    isWorking = false
                }
            }
        }
    }
    val onSaveOrCreate: () -> Unit = {
        val validationError = validateProviderDraft(context, draft)
        if (validationError != null) {
            status = context.getString(R.string.provider_error, validationError)
        } else {
            scope.launch {
                isWorking = true
                val built = draft.toProvider(provider)
                try {
                    if (isNew) {
                        val seeded = if (built is GeminiProviderSetting && built.isVertexAi && built.models.isEmpty()) {
                            val presets = OfficialModelCatalog.modelsForProvider(built).map { model ->
                                model.copy(id = ProviderRepository.newId(), isBuiltIn = false)
                            }
                            built.withModels(presets)
                        } else {
                            built
                        }
                        val added = ProviderRepository.addProvider(
                            seeded.withId(ProviderRepository.newId()),
                        )
                        if (added.isEnabled) {
                            RuntimeConfigRepository.setSelectedProviderId(added.id)
                        }
                        RuntimeConfigRepository.syncToRemotePreferences(
                            EtaApp.serviceInstance,
                        )
                        status = context.getString(R.string.capability_provider_created)
                        creationCommitted = true
                        onCreated(added.id)
                    } else {
                        ProviderRepository.updateProvider(built)
                        if (built.isEnabled) {
                            RuntimeConfigRepository.setSelectedProviderId(built.id)
                        }
                        RuntimeConfigRepository.syncToRemotePreferences(
                            EtaApp.serviceInstance,
                        )
                        status = when {
                            !built.isEnabled -> context.getString(R.string.page_saved_provider_not_enabled_7afa54)
                            else -> context.getString(R.string.capability_provider_saved)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    status = context.getString(
                        R.string.provider_error,
                        throwable.message ?: context.getString(R.string.provider_save_failed),
                    )
                } finally {
                    isWorking = false
                }
            }
        }
    }

    val nestedScrollConnection = scrollBehavior?.nestedScrollConnection
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(if (nestedScrollConnection != null) Modifier.nestedScroll(nestedScrollConnection) else Modifier),
        contentPadding = PaddingValues(
            start = contentSidePadding,
            top = contentTopPadding,
            end = contentSidePadding,
        ),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        item(key = "connection") {
            ProviderSection(title = stringResource(R.string.ui_connection_configuration_7d057b)) {
                ProviderConnectionFields(
                    provider = provider,
                    isNew = isNew,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    loginState = loginState,
                    enabled = !isWorking && !loginState.isBusy,
                    browserError = browserError,
                    onOpenBrowser = openBrowser,
                    onManageUsage = { browserError = openProviderAccountLink(context, "https://chatgpt.com/codex/settings/usage") },
                    onLogin = {
                        val validationError = validateProviderDraft(context, draft)
                        if (validationError != null) {
                            status = context.getString(R.string.provider_error, validationError)
                        } else {
                            loginStore.login(draft.toProvider(provider))
                        }
                    },
                    onDisconnect = loginStore::disconnect,
                    onCancel = loginStore::cancel,
                )
                EtaNavItem(
                    title = stringResource(R.string.ui_test_connection_10b7d8),
                    summary = testStatus,
                    enabled = !isWorking && !loginState.isBusy,
                    onClick = onTestConnection,
                )
            }
        }

        providerHeadersEditor(
            headers = draft.headers,
            expanded = headersExpanded,
            onExpandedChange = { headersExpanded = it },
            onHeadersChange = { onDraftChange(draft.copy(headers = it)) },
        )

        providerCustomBodyEditor(
            customBodyJson = draft.customBodyJson,
            expanded = customBodyExpanded,
            onExpandedChange = { customBodyExpanded = it },
            onCustomBodyJsonChange = { onDraftChange(draft.copy(customBodyJson = it)) },
        )

        item(key = "preferences_and_prompt") {
            ProviderSection(title = stringResource(R.string.ui_preferences_and_strategies_2abd3c)) {
                EtaSwitchItem(
                    title = stringResource(R.string.ui_enable_this_provider_683a76),
                    checked = draft.isEnabled,
                    onCheckedChange = { onDraftChange(draft.copy(isEnabled = it)) },
                )
            }
            EtaSettingsGroup(title = stringResource(R.string.ui_system_prompt_word_193981)) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    TextField(
                        state = rememberDraftTextFieldState(draft.systemPrompt) { onDraftChange(draft.copy(systemPrompt = it)) },
                        title = stringResource(R.string.ui_leave_blank_to_use_the_default_mobile_agent_prompt_w_21e7c8),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        maxLines = 10,
                    )
                }
            }
        }

        item(key = "actions") {
            val saveText = stringResource(
                when {
                    isWorking -> R.string.page_saving_d70d42
                    creationCommitted -> R.string.page_created_62cfc5
                    isNew -> R.string.page_create_fcbd09
                    else -> R.string.page_save_configuration_817af1
                },
            )
            val removeText = stringResource(
                if (provider.isBuiltIn) {
                    R.string.page_reset_built_in_configuration_35b6ec
                } else {
                    R.string.page_remove_provider_9f848f
                },
            )
            val failPrefix = stringResource(R.string.page_fail_3e3c80)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                EtaButton(
                    onClick = onSaveOrCreate,
                    enabled = !isWorking && !loginState.isBusy && !creationCommitted,
                    modifier = Modifier.fillMaxWidth(),
                    style = CouiButtonStyle.Primary,
                ) {
                    Text(text = saveText, kind = CouiTextKind.Button)
                }
                if (!isNew) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val destructiveColors = CouiButtonDefaults.primaryColors(EtaTheme.colors.error)
                    EtaButton(
                        onClick = {
                            if (provider.isBuiltIn) showResetDialog = true else showDeleteDialog = true
                        },
                        enabled = !isWorking && !loginState.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                        style = CouiButtonStyle.Primary,
                        colors = destructiveColors,
                    ) {
                        Text(text = removeText, kind = CouiTextKind.Button, color = destructiveColors.content)
                    }
                }
                status?.let { message ->
                    EtaText(
                        text = message,
                        style = EtaTheme.textStyles.footnote2,
                        color = if (message.startsWith(failPrefix)) StatusError else StatusSuccess,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        item(key = "bottom_spacer") {
            PageBottomSpacer()
        }
    }

    val providerDisplayName = BuiltinProviders.defaultNameRes(provider.id, provider.name)?.let { stringResource(it) } ?: provider.name
    val deleteConfirmText = stringResource(if (isWorking) R.string.page_deleting_6f941d else R.string.page_delete_3755f5)
    val onConfirmDelete: () -> Unit = {
        scope.launch {
            isWorking = true
            try {
                ProviderRepository.deleteProvider(provider.id)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                showDeleteDialog = false
                onDeleted()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                status = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_delete_failed),
                )
                showDeleteDialog = false
            } finally {
                isWorking = false
            }
        }
    }
    val resetConfirmText = stringResource(if (isWorking) R.string.page_resetting_616090 else R.string.page_reset_3d8134)
    val onConfirmReset: () -> Unit = {
        scope.launch {
            isWorking = true
            try {
                ProviderRepository.resetBuiltIn(provider.id)
                ProviderRepository.providerById(provider.id)?.let { reset ->
                    val resetName = BuiltinProviders.defaultNameRes(reset.id, reset.name)
                        ?.let(context::getString)
                        ?: reset.name
                    onDraftChange(ProviderConfigDraft.from(reset).copy(name = resetName))
                }
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                status = context.getString(R.string.page_reset_a0cc65)
                showResetDialog = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                status = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_reset_failed),
                )
                showResetDialog = false
            } finally {
                isWorking = false
            }
        }
    }

    EtaConfirmDialog(
        visible = showDeleteDialog,
        title = stringResource(R.string.ui_remove_provider_9f848f),
        message = stringResource(R.string.provider_delete_summary, providerDisplayName),
        confirmText = deleteConfirmText,
        cancelText = stringResource(R.string.action_cancel),
        cancelEnabled = !isWorking,
        confirmEnabled = !isWorking,
        destructive = true,
        onConfirm = onConfirmDelete,
        onDismissRequest = { if (!isWorking) showDeleteDialog = false },
    )
    EtaConfirmDialog(
        visible = showResetDialog,
        title = stringResource(R.string.ui_reset_built_in_configuration_35b6ec),
        message = stringResource(R.string.provider_reset_summary, providerDisplayName),
        confirmText = resetConfirmText,
        cancelText = stringResource(R.string.action_cancel),
        cancelEnabled = !isWorking,
        confirmEnabled = !isWorking,
        destructive = true,
        onConfirm = onConfirmReset,
        onDismissRequest = { if (!isWorking) showResetDialog = false },
    )
}

private suspend fun testConnection(
    context: android.content.Context,
    provider: ProviderSetting,
): String {
    if (provider is GeminiProviderSetting && provider.isVertexAi) {
        val selectedModelId = RuntimeConfigRepository.cachedSelectedModelId()
            ?.takeIf { selected -> provider.models.any { it.id == selected && it.isEnabled } }
            ?: provider.id.takeIf(String::isNotBlank)?.let { SettingsDataStore.selectedModelIdForProvider(it) }
        return RemoteModelFetcher.testVertexConnection(provider, preferredModelId = selectedModelId)
            .map { modelId -> context.getString(R.string.provider_i18n_vertex_test_ok, modelId) }
            .getOrElse { throwable ->
                context.getString(
                    R.string.provider_error,
                    throwable.message ?: throwable.javaClass.simpleName,
                )
            }
    }
    return RemoteModelFetcher.fetch(provider)
        .map { context.resources.getQuantityString(R.plurals.provider_models_fetched, it.size, it.size) }
        .getOrElse { throwable ->
            context.getString(
                R.string.provider_error,
                throwable.message ?: throwable.javaClass.simpleName,
            )
        }
}
