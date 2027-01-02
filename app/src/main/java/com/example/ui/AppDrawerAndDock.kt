package com.example.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.launcher.LauncherAppCatalog
import com.example.launcher.LauncherAppInfo
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.toGameBoyPixels
import androidx.compose.ui.graphics.FilterQuality
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.MonochromeIconColorFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class HomeSectionTarget {
    CLOCK,
    MUSIC,
    CALENDAR,
    TASKS,
    FEED,
    STARRED,
    APPS
}

@Composable
fun AppIconBadge(
    packageName: String,
    label: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val calmPrefs = LocalCalmVisualPrefs.current
    val palette = LocalNephoPalette.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, packageName) {
        value = withContext(Dispatchers.IO) {
            LauncherAppCatalog.loadAppIconBitmap(context, packageName)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.highSurface),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null) {
            val gameBoy = calmPrefs.gameBoyMode
            val shown = remember(loaded, gameBoy, calmPrefs.gameBoyBrightness, calmPrefs.gameBoyBgColor, calmPrefs.gameBoyInkColor) {
                if (gameBoy) {
                    loaded.toGameBoyPixels(
                        com.example.ui.theme.gameBoyShades(
                            calmPrefs.gameBoyBrightness, calmPrefs.gameBoyBgColor, calmPrefs.gameBoyInkColor
                        )
                    )
                } else loaded
            }
            Image(
                bitmap = shown,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = if (gameBoy) FilterQuality.None else FilterQuality.Low,
                colorFilter = if (calmPrefs.monochromeIcons && !gameBoy) MonochromeIconColorFilter else null,
                modifier = Modifier
                    .size(size)
                    .alpha(if (calmPrefs.monochromeIcons && !gameBoy) 0.86f else 1f)
            )
        } else {
            Text(
                text = label.trim().take(2).uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.accent,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun LazyListScope.appDrawerSectionItems(
    totalInstalledCount: Int,
    searchQuery: String,
    groupedApps: Map<String, List<LauncherAppInfo>>,
    pinnedPackages: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onJumpToLetter: (String) -> Unit,
    onLaunchApp: (LauncherAppInfo) -> Unit,
    onTogglePin: (LauncherAppInfo) -> Unit,
    onSearchWeb: (String) -> Unit = {},
    onSearchFocusChanged: (Boolean) -> Unit = {},
    onMinimize: (() -> Unit)? = null
) {
    item(key = "app_drawer_header") {
        val palette = LocalNephoPalette.current
        val calmPrefs = LocalCalmVisualPrefs.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Apps,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.drawer_section_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!calmPrefs.hideUnreadCounts) {
                        val countShape = RoundedCornerShape(8.dp)
                        Surface(
                            shape = countShape,
                            color = palette.highSurface,
                            modifier = Modifier
                                .clip(countShape)
                                .calmingLitBorder(
                                    accentColor = palette.accent,
                                    cornerRadius = 8.dp,
                                    strokeWidth = 1.dp,
                                    intensity = CalmBorderIntensity.SUBTLE
                                )
                        ) {
                            Text(
                                text = stringResource(R.string.drawer_app_count, totalInstalledCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (onMinimize != null) {
                        SectionCollapseIconButton(
                            minimized = false,
                            sectionName = stringResource(R.string.drawer_section_title),
                            onToggle = onMinimize,
                            testTag = "minimize_section_apps"
                        )
                    }
                }
            }

            val keyboardController = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .keepKeyboardOpenArea("app_drawer_search")
                    .onFocusChanged { focusState ->
                        onSearchFocusChanged(focusState.isFocused)
                    }
                    .testTag("app_drawer_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.drawer_search_hint),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    IconButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onSearchWeb(searchQuery)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("app_drawer_search_google")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.drawer_search_google)
                        )
                    }
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_app_drawer_search")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.drawer_clear_search)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        onSearchWeb(searchQuery)
                    }
                ),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.border
                )
            )

            val letters = groupedApps.keys.toList()
            if (letters.isNotEmpty() && searchQuery.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    letters.forEach { letter ->
                        val letterShape = RoundedCornerShape(10.dp)
                        Surface(
                            shape = letterShape,
                            color = palette.surface,
                            modifier = Modifier
                                .clip(letterShape)
                                .calmingLitBorder(
                                    accentColor = palette.accent,
                                    cornerRadius = 10.dp,
                                    strokeWidth = 1.dp,
                                    intensity = CalmBorderIntensity.SUBTLE
                                )
                                .clickable { onJumpToLetter(letter) }
                                .testTag("drawer_letter_$letter")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 36.dp, height = 34.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }

    val isSearching = searchQuery.isNotBlank()

    if (isSearching && groupedApps.isEmpty()) {
        item(key = "app_drawer_web_suggestions") {
            WebSuggestionsBlock(query = searchQuery, onPick = onSearchWeb)
        }
    }

    if (groupedApps.isEmpty()) {
        item(key = "app_drawer_empty") {
            val palette = LocalNephoPalette.current
            val emptyShape = RoundedCornerShape(16.dp)
            Card(
                modifier = Modifier
                    .then(if (isSearching) Modifier else Modifier.animateItem())
                    .fillMaxWidth()
                    .clip(emptyShape)
                    .calmingLitBorder(
                        accentColor = palette.accent,
                        cornerRadius = 16.dp,
                        strokeWidth = 1.1.dp,
                        intensity = CalmBorderIntensity.AMBIENT
                    )
                    .testTag("app_drawer_empty_card"),
                shape = emptyShape,
                colors = CardDefaults.cardColors(containerColor = palette.surface)
            ) {
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        stringResource(R.string.drawer_empty_search, searchQuery.trim())
                    } else {
                        stringResource(R.string.drawer_empty_installed)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
    } else {
        groupedApps.forEach { (letter, appsInSection) ->
            item(key = "drawer_section_$letter") {
                val palette = LocalNephoPalette.current
                Row(
                    modifier = Modifier
                        .then(if (isSearching) Modifier else Modifier.animateItem())
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.accentContainer
                    ) {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        color = palette.border
                    )
                }
            }

            items(items = appsInSection, key = { "drawer_app_${it.packageName}" }) { app ->
                val palette = LocalNephoPalette.current
                val isPinned = app.packageName in pinnedPackages
                val rowShape = RoundedCornerShape(14.dp)
                var showActions by remember { mutableStateOf(false) }
                if (showActions) AppActionsDialog(app = app, onDismiss = { showActions = false })
                Surface(
                    shape = rowShape,
                    color = palette.surface,
                    modifier = Modifier
                        .then(if (isSearching) Modifier else Modifier.animateItem())
                        .fillMaxWidth()
                        .clip(rowShape)
                        .calmingLitBorder(
                            accentColor = if (isPinned) palette.calmBlue else palette.accent,
                            cornerRadius = 14.dp,
                            strokeWidth = 1.dp,
                            intensity = if (isPinned) CalmBorderIntensity.AMBIENT else CalmBorderIntensity.SUBTLE
                        )
                        .combinedClickable(
                            onClick = { onLaunchApp(app) },
                            onLongClick = { showActions = true }
                        )
                        .testTag("drawer_app_row_${app.packageName}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconBadge(
                            packageName = app.packageName,
                            label = app.label,
                            size = 40.dp
                        )

                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        IconButton(
                            onClick = { onTogglePin(app) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("drawer_pin_${app.packageName}")
                        ) {
                            Icon(
                                imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (isPinned) {
                                    stringResource(R.string.drawer_unpin_shortcut)
                                } else {
                                    stringResource(R.string.drawer_pin_shortcut)
                                },
                                tint = if (isPinned) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (isSearching && groupedApps.isNotEmpty()) {
        item(key = "app_drawer_web_suggestions_after_apps") {
            WebSuggestionsBlock(query = searchQuery, onPick = onSearchWeb)
        }
    }
}

@Composable
fun BottomShortcutDock(
    pinnedApps: List<LauncherAppInfo>,
    onLaunchApp: (LauncherAppInfo) -> Unit,
    onExpandDrawer: () -> Unit,
    onSwipeUp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current
    val lightingPhase = LocalCalmLightingPhase.current
    val visibleDockApps = remember(pinnedApps) {
        pinnedApps.take(LauncherAppCatalog.MAX_DOCK_VISIBLE)
    }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    val animatedPullGlow by animateFloatAsState(
        targetValue = dragProgress,
        animationSpec = tween(durationMillis = if (lightingPhase.isMotionEnabled) 160 else 0),
        label = "bottom_dock_pull_glow"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .calmingLitBorder(
                accentColor = if (animatedPullGlow > 0.08f) palette.calmBlueBright else palette.accent,
                strokeWidth = 1.15.dp,
                intensity = CalmBorderIntensity.AMBIENT,
                topEdgeOnly = true,
                extraGlowBoost = animatedPullGlow
            )
            .swipeUpGestureOverlay(
                onSwipeUp = onSwipeUp,
                onDragProgress = { dragProgress = it }
            )
            .testTag("bottom_shortcut_dock"),
        color = palette.surface,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            if (visibleDockApps.isEmpty()) {
                Text(
                    text = stringResource(R.string.dock_expand_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onExpandDrawer)
                        .padding(horizontal = 8.dp)
                )
            } else {
                visibleDockApps.forEach { app ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onLaunchApp(app) }
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .testTag("dock_shortcut_${app.packageName}")
                    ) {
                        AppIconBadge(
                            packageName = app.packageName,
                            label = app.label,
                            size = 38.dp
                        )
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            val expandShape = RoundedCornerShape(14.dp)
            Surface(
                shape = expandShape,
                color = palette.accentContainer,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .minimumInteractiveComponentSize()
                    .clip(expandShape)
                    .calmingLitBorder(
                        accentColor = palette.accent,
                        cornerRadius = 14.dp,
                        strokeWidth = 1.dp,
                        intensity = CalmBorderIntensity.SUBTLE
                    )
                    .clickable(onClick = onExpandDrawer)
                    .testTag("dock_expand_button")
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.dock_expand_label),
                        tint = palette.accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShortcutDrawerSheet(
    pinnedApps: List<LauncherAppInfo>,
    allInstalledApps: List<LauncherAppInfo>,
    isDefaultHome: Boolean,
    unreadCount: Int,
    starredCount: Int,
    onLaunchApp: (LauncherAppInfo) -> Unit,
    onTogglePin: (LauncherAppInfo) -> Unit,
    onMovePinnedShortcut: (packageName: String, delta: Int) -> Unit,
    onJumpToSection: (HomeSectionTarget) -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val calmPrefs = LocalCalmVisualPrefs.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var showAddPicker by rememberSaveable { mutableStateOf(false) }
    var pickerQuery by rememberSaveable { mutableStateOf("") }

    val pinnedSet = remember(pinnedApps) { pinnedApps.map { it.packageName }.toSet() }
    val filteredPickerApps = remember(allInstalledApps, pickerQuery) {
        LauncherAppCatalog.filterApps(allInstalledApps, pickerQuery)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("shortcut_drawer_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dock_drawer_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shortcut_drawer_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.dock_close)
                    )
                }
            }

            // Quick section navigation pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionJumpChip(
                    label = stringResource(R.string.dock_jump_clock),
                    icon = Icons.Filled.AccessTime,
                    tag = "drawer_jump_clock",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.CLOCK)
                        onDismiss()
                    }
                )
                SectionJumpChip(
                    label = stringResource(R.string.dock_jump_music),
                    icon = Icons.Filled.MusicNote,
                    tag = "drawer_jump_music",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.MUSIC)
                        onDismiss()
                    }
                )
                SectionJumpChip(
                    label = stringResource(R.string.dock_jump_calendar),
                    icon = Icons.Filled.CalendarToday,
                    tag = "drawer_jump_calendar",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.CALENDAR)
                        onDismiss()
                    }
                )
                SectionJumpChip(
                    label = stringResource(R.string.dock_jump_tasks),
                    icon = Icons.Filled.CheckCircleOutline,
                    tag = "drawer_jump_tasks",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.TASKS)
                        onDismiss()
                    }
                )
                SectionJumpChip(
                    label = if (unreadCount > 0 && !calmPrefs.hideUnreadCounts) {
                        "${stringResource(R.string.dock_jump_feed)} ($unreadCount)"
                    } else {
                        stringResource(R.string.dock_jump_feed)
                    },
                    icon = Icons.Filled.DynamicFeed,
                    tag = "drawer_jump_feed",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.FEED)
                        onDismiss()
                    }
                )
                SectionJumpChip(
                    label = stringResource(R.string.dock_jump_apps),
                    icon = Icons.Filled.Apps,
                    tag = "drawer_jump_apps",
                    onClick = {
                        onJumpToSection(HomeSectionTarget.APPS)
                        onDismiss()
                    }
                )
            }

            // Default Home promotion banner when Nepho isn't yet default
            if (!isDefaultHome) {
                val promoShape = RoundedCornerShape(16.dp)
                Surface(
                    shape = promoShape,
                    color = palette.elevatedSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(promoShape)
                        .calmingLitBorder(
                            accentColor = palette.secondaryAccent,
                            cornerRadius = 16.dp,
                            strokeWidth = 1.1.dp,
                            intensity = CalmBorderIntensity.AMBIENT
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Home,
                            contentDescription = null,
                            tint = palette.secondaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.default_home_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.default_home_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                onOpenDefaultHomeSettings()
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.background
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("drawer_set_default_home_button")
                        ) {
                            Text(
                                text = "Set",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.border)

            // Pinned Favorites header + Edit / Add controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pinned (${pinnedApps.size}/${LauncherAppCatalog.MAX_PINNED_SHORTCUTS})",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.accent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            isEditing = !isEditing
                            if (isEditing) showAddPicker = false
                        },
                        modifier = Modifier.testTag("drawer_edit_shortcuts_button")
                    ) {
                        Icon(
                            imageVector = if (isEditing) Icons.Filled.Check else Icons.Filled.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isEditing) {
                                stringResource(R.string.dock_done_editing)
                            } else {
                                stringResource(R.string.dock_edit_shortcuts)
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showAddPicker = !showAddPicker
                            if (showAddPicker) isEditing = false
                        },
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("drawer_add_shortcut_button")
                    ) {
                        Icon(
                            imageVector = if (showAddPicker) Icons.Filled.Close else Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dock_add_shortcut))
                    }
                }
            }

            if (showAddPicker) {
                OutlinedTextField(
                    value = pickerQuery,
                    onValueChange = { pickerQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dock_picker_search_input"),
                    placeholder = { Text(stringResource(R.string.dock_picker_search)) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.elevatedSurface,
                        unfocusedContainerColor = palette.elevatedSurface,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border
                    )
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items = filteredPickerApps, key = { "picker_${it.packageName}" }) { app ->
                        val isPinned = app.packageName in pinnedSet
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPinned) palette.accentContainer.copy(alpha = 0.55f) else palette.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isPinned) palette.accent.copy(alpha = 0.45f) else palette.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onTogglePin(app) }
                                .testTag("dock_picker_item_${app.packageName}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconBadge(app.packageName, app.label, size = 34.dp)
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (isPinned) Icons.Filled.Check else Icons.Filled.Add,
                                    contentDescription = if (isPinned) {
                                        stringResource(R.string.drawer_unpin_shortcut)
                                    } else {
                                        stringResource(R.string.drawer_pin_shortcut)
                                    },
                                    tint = if (isPinned) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (pinnedApps.isEmpty()) {
                Text(
                    text = stringResource(R.string.dock_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = 4
                ) {
                    pinnedApps.forEachIndexed { index, app ->
                        val tileShape = RoundedCornerShape(14.dp)
                        Surface(
                            shape = tileShape,
                            color = palette.elevatedSurface,
                            modifier = Modifier
                                .width(82.dp)
                                .clip(tileShape)
                                .calmingLitBorder(
                                    accentColor = palette.accent,
                                    cornerRadius = 14.dp,
                                    strokeWidth = 1.dp,
                                    intensity = CalmBorderIntensity.SUBTLE
                                )
                                .clickable(enabled = !isEditing) {
                                    onLaunchApp(app)
                                    onDismiss()
                                }
                                .testTag("sheet_shortcut_${app.packageName}")
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                AppIconBadge(app.packageName, app.label, size = 42.dp)
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                if (isEditing) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onMovePinnedShortcut(app.packageName, -1) },
                                            enabled = index > 0,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .testTag("sheet_move_left_${app.packageName}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                contentDescription = stringResource(R.string.dock_move_left),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onTogglePin(app) },
                                            modifier = Modifier
                                                .size(24.dp)
                                                .testTag("sheet_remove_${app.packageName}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.dock_remove_shortcut),
                                                tint = palette.crimson,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMovePinnedShortcut(app.packageName, 1) },
                                            enabled = index < pinnedApps.lastIndex,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .testTag("sheet_move_right_${app.packageName}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = stringResource(R.string.dock_move_right),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SectionJumpChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val palette = LocalNephoPalette.current
    AssistChip(
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = palette.highSurface,
            labelColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.testTag(tag)
    )
}
