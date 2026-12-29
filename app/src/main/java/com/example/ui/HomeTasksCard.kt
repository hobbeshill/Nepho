package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.TaskItemEntity
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette

/**
 * Pure helper summarizing open vs completed counts for the Home Tasks drawer.
 */
internal data class TaskDrawerSummary(
    val openCount: Int,
    val completedCount: Int,
    val importantOpenCount: Int = 0
)

internal fun summarizeTasks(tasks: List<TaskItemEntity>): TaskDrawerSummary {
    val completed = tasks.count { it.isCompleted }
    return TaskDrawerSummary(
        openCount = tasks.size - completed,
        completedCount = completed,
        importantOpenCount = tasks.count { it.isImportant && !it.isCompleted }
    )
}

/**
 * Moves the task at [fromIndex] to [toIndex], clamped within its own completion group
 * (open tasks reorder among open tasks; completed tasks reorder among completed tasks),
 * and updates sequential `sortOrder` values for that group.
 */
internal fun reorderTaskInGroup(
    tasks: List<TaskItemEntity>,
    fromIndex: Int,
    toIndex: Int
): List<TaskItemEntity> {
    if (fromIndex !in tasks.indices || tasks.size < 2) return tasks
    val moving = tasks[fromIndex]
    val groupStart = tasks.indexOfFirst { it.isCompleted == moving.isCompleted }
    val groupEnd = tasks.indexOfLast { it.isCompleted == moving.isCompleted }
    if (groupStart < 0 || groupEnd <= groupStart) return tasks
    val clampedTo = toIndex.coerceIn(groupStart, groupEnd)
    if (clampedTo == fromIndex) return tasks
    val mutable = tasks.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(clampedTo, item)
    return mutable.mapIndexed { idx, task ->
        if (task.isCompleted == moving.isCompleted) {
            task.copy(sortOrder = idx - groupStart)
        } else {
            task
        }
    }
}

/**
 * Collapsible Home section card for calm, checkable tasks with drag-to-reorder and one-tap Clear Completed.
 */
@Composable
fun HomeTasksCard(
    tasks: List<TaskItemEntity>,
    onAddTask: (String) -> Unit,
    onToggleTask: (TaskItemEntity) -> Unit,
    onEditTask: (Long, String) -> Unit = { _, _ -> },
    onToggleImportant: (TaskItemEntity) -> Unit = {},
    onDeleteTask: (Long) -> Unit,
    onClearCompleted: () -> Unit,
    onReorderTasks: (List<TaskItemEntity>) -> Unit = {},
    onInputFocusChanged: (Boolean) -> Unit = {},
    onMinimize: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current
    val calmPrefs = LocalCalmVisualPrefs.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val cardShape = RoundedCornerShape(20.dp)

    var draftText by rememberSaveable { mutableStateOf("") }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editText by rememberSaveable { mutableStateOf("") }
    var displayTasks by remember { mutableStateOf(tasks) }
    var draggedTaskId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var pendingReorderIds by remember { mutableStateOf<List<Long>?>(null) }
    val rowHeights = remember { mutableStateMapOf<Long, Int>() }

    LaunchedEffect(tasks, draggedTaskId) {
        if (draggedTaskId == null) {
            val pending = pendingReorderIds
            if (pending != null) {
                val incomingIds = tasks.map { it.id }
                if (incomingIds == pending || incomingIds.toSet() != pending.toSet()) {
                    pendingReorderIds = null
                    displayTasks = tasks
                }
            } else {
                displayTasks = tasks
            }
        }
    }

    val currentDisplayTasks by rememberUpdatedState(displayTasks)
    val currentTasks by rememberUpdatedState(tasks)
    val currentOnReorderTasks by rememberUpdatedState(onReorderTasks)

    val rowSpacingPx = with(density) { 6.dp.toPx() }
    val defaultRowHeightPx = with(density) { 52.dp.roundToPx() }
    val maxOvershootPx = with(density) { 12.dp.toPx() }

    val summary = summarizeTasks(displayTasks)

    val startDrag: (Long) -> Unit = { taskId ->
        draggedTaskId = taskId
        dragOffsetY = 0f
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val applyDragDelta: (Long, Float) -> Unit = { taskId, deltaY ->
        if (draggedTaskId == taskId) {
            var list = currentDisplayTasks
            var idx = list.indexOfFirst { it.id == taskId }
            if (idx >= 0) {
                val groupCompleted = list[idx].isCompleted
                val groupStart = list.indexOfFirst { it.isCompleted == groupCompleted }
                val groupEnd = list.indexOfLast { it.isCompleted == groupCompleted }
                if (groupStart >= 0 && groupEnd > groupStart) {
                    var offset = dragOffsetY + deltaY
                    val currentHeight = (rowHeights[taskId] ?: defaultRowHeightPx).toFloat()

                    while (offset > 0f && idx < groupEnd) {
                        val nextHeight = (rowHeights[list[idx + 1].id] ?: currentHeight.toInt()).toFloat()
                        val step = nextHeight + rowSpacingPx
                        if (offset >= step * 0.5f) {
                            list = reorderTaskInGroup(list, idx, idx + 1)
                            displayTasks = list
                            offset -= step
                            idx += 1
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else {
                            break
                        }
                    }

                    while (offset < 0f && idx > groupStart) {
                        val prevHeight = (rowHeights[list[idx - 1].id] ?: currentHeight.toInt()).toFloat()
                        val step = prevHeight + rowSpacingPx
                        if (offset <= -step * 0.5f) {
                            list = reorderTaskInGroup(list, idx, idx - 1)
                            displayTasks = list
                            offset += step
                            idx -= 1
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else {
                            break
                        }
                    }

                    if (idx == groupStart && offset < -maxOvershootPx) offset = -maxOvershootPx
                    if (idx == groupEnd && offset > maxOvershootPx) offset = maxOvershootPx
                    dragOffsetY = offset
                }
            }
        }
    }

    val finishDrag: () -> Unit = {
        val latestList = currentDisplayTasks
        val originalIds = currentTasks.map { it.id }
        val newIds = latestList.map { it.id }
        draggedTaskId = null
        dragOffsetY = 0f
        if (newIds != originalIds && latestList.isNotEmpty()) {
            pendingReorderIds = newIds
            currentOnReorderTasks(latestList)
        }
    }

    val moveTaskByStep: (Long, Int) -> Boolean = { taskId, delta ->
        val list = currentDisplayTasks
        val fromIdx = list.indexOfFirst { it.id == taskId }
        if (fromIdx >= 0) {
            val reordered = reorderTaskInGroup(list, fromIdx, fromIdx + delta)
            val newIds = reordered.map { it.id }
            if (newIds != list.map { it.id }) {
                displayTasks = reordered
                pendingReorderIds = newIds
                currentOnReorderTasks(reordered)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                true
            } else {
                false
            }
        } else {
            false
        }
    }

    val submitDraft: () -> Unit = {
        val trimmed = draftText.trim()
        if (trimmed.isNotEmpty()) {
            onAddTask(trimmed)
            draftText = ""
        }
    }

    val hasImportantOpen = tasks.any { it.isImportant && !it.isCompleted }

    Surface(
        shape = cardShape,
        color = if (hasImportantOpen) palette.highSurface else palette.surface,
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .calmingLitBorder(
                accentColor = palette.accent,
                cornerRadius = 20.dp,
                strokeWidth = if (hasImportantOpen) 3.dp else 1.15.dp,
                intensity = CalmBorderIntensity.AMBIENT
            )
            .testTag("home_tasks_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircleOutline,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_section_tasks),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!calmPrefs.hideUnreadCounts && summary.openCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.elevatedSurface
                        ) {
                            Text(
                                text = stringResource(R.string.tasks_open_count, summary.openCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (summary.completedCount > 0) {
                        val clearShape = RoundedCornerShape(10.dp)
                        Surface(
                            shape = clearShape,
                            color = palette.accentContainer,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(clearShape)
                                .calmingLitBorder(
                                    accentColor = palette.emerald,
                                    cornerRadius = 10.dp,
                                    strokeWidth = 1.dp,
                                    intensity = CalmBorderIntensity.SUBTLE
                                )
                                .clickable(onClick = onClearCompleted)
                                .testTag("tasks_clear_completed_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CleaningServices,
                                    contentDescription = null,
                                    tint = palette.emerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (calmPrefs.hideUnreadCounts) {
                                        stringResource(R.string.tasks_clear_completed)
                                    } else {
                                        stringResource(R.string.tasks_clear_completed_count, summary.completedCount)
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.emerald,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (onMinimize != null) {
                        SectionCollapseIconButton(
                            minimized = false,
                            sectionName = stringResource(R.string.home_section_tasks),
                            onToggle = onMinimize,
                            testTag = "minimize_section_tasks"
                        )
                    }
                }
            }

            // Quick-add task input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    modifier = Modifier
                        .weight(1f)
                        .keepKeyboardOpenArea("home_tasks_input")
                        .onFocusChanged { onInputFocusChanged(it.isFocused) }
                        .testTag("tasks_input_field"),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.tasks_add_hint),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitDraft() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.elevatedSurface,
                        unfocusedContainerColor = palette.elevatedSurface,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border
                    )
                )

                val canAdd = draftText.trim().isNotEmpty()
                val addShape = RoundedCornerShape(14.dp)
                Surface(
                    shape = addShape,
                    color = if (canAdd) palette.accentContainer else palette.elevatedSurface,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(addShape)
                        .calmingLitBorder(
                            accentColor = if (canAdd) palette.accent else palette.border,
                            cornerRadius = 14.dp,
                            strokeWidth = 1.dp,
                            intensity = CalmBorderIntensity.SUBTLE
                        )
                        .clickable(enabled = canAdd, onClick = submitDraft)
                        .testTag("tasks_add_button")
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.tasks_add_desc),
                            tint = if (canAdd) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Task list or calm empty state
            if (displayTasks.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("tasks_empty_state"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tasks_empty_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.tasks_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    displayTasks.forEachIndexed { index, task ->
                        val groupSize = if (task.isCompleted) summary.completedCount else summary.openCount
                        val canReorder = groupSize > 1
                        val canMoveUp = index > 0 && displayTasks[index - 1].isCompleted == task.isCompleted
                        val canMoveDown = index < displayTasks.lastIndex && displayTasks[index + 1].isCompleted == task.isCompleted
                        val isDragging = draggedTaskId == task.id

                        key(task.id) {
                            TaskChecklistRow(
                                task = task,
                                canReorder = canReorder,
                                canMoveUp = canMoveUp,
                                canMoveDown = canMoveDown,
                                isDragging = isDragging,
                                dragOffsetY = if (isDragging) dragOffsetY else 0f,
                                onToggle = { onToggleTask(task) },
                                isEditing = editingTaskId == task.id,
                                editText = editText,
                                onEditTextChange = { editText = it },
                                onEdit = {
                                    val previous = tasks.firstOrNull { it.id == editingTaskId }
                                    val clean = editText.trim()
                                    if (previous != null && clean.isNotEmpty() && clean != previous.text) {
                                        onEditTask(previous.id, clean)
                                    }
                                    editText = task.text
                                    editingTaskId = task.id
                                },
                                onCommitEdit = {
                                    if (editingTaskId == task.id) {
                                        val clean = editText.trim()
                                        if (clean.isNotEmpty() && clean != task.text) onEditTask(task.id, clean)
                                        editingTaskId = null
                                    }
                                },
                                onToggleImportant = { onToggleImportant(task) },
                                onDelete = { onDeleteTask(task.id) },
                                onStartDrag = { startDrag(task.id) },
                                onDragDelta = { deltaY -> applyDragDelta(task.id, deltaY) },
                                onFinishDrag = finishDrag,
                                onMoveUp = { moveTaskByStep(task.id, -1) },
                                onMoveDown = { moveTaskByStep(task.id, +1) },
                                onRowHeightMeasured = { heightPx -> rowHeights[task.id] = heightPx }
                            )
                        }

                        if (index < displayTasks.lastIndex && !task.isCompleted && displayTasks[index + 1].isCompleted) {
                            Spacer(Modifier.height(2.dp))
                            HorizontalDivider(color = palette.border.copy(alpha = 0.65f))
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }

    if (editingTaskId != null && tasks.none { it.id == editingTaskId }) editingTaskId = null
}

@Composable
private fun TaskChecklistRow(
    task: TaskItemEntity,
    canReorder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    dragOffsetY: Float,
    onToggle: () -> Unit,
    isEditing: Boolean,
    editText: String,
    onEditTextChange: (String) -> Unit,
    onEdit: () -> Unit,
    onCommitEdit: () -> Unit,
    onToggleImportant: () -> Unit,
    onDelete: () -> Unit,
    onStartDrag: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onFinishDrag: () -> Unit,
    onMoveUp: () -> Boolean,
    onMoveDown: () -> Boolean,
    onRowHeightMeasured: (Int) -> Unit
) {
    val palette = LocalNephoPalette.current
    val animMs = LocalCalmLightingPhase.current.transitionDurationMs
    val currentOnStartDrag by rememberUpdatedState(onStartDrag)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnFinishDrag by rememberUpdatedState(onFinishDrag)

    val rowBg by animateColorAsState(
        targetValue = when {
            isDragging -> palette.highSurface
            task.isImportant && !task.isCompleted -> palette.highSurface
            task.isCompleted -> palette.elevatedSurface.copy(alpha = 0.35f)
            else -> palette.elevatedSurface.copy(alpha = 0.78f)
        },
        animationSpec = tween(durationMillis = if (isDragging) 120 else animMs),
        label = "task_row_bg_${task.id}"
    )
    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "task_row_scale_${task.id}"
    )
    val dragElevation by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "task_row_elevation_${task.id}"
    )
    val density = LocalDensity.current
    val rowShape = RoundedCornerShape(14.dp)
    val toggleDesc = stringResource(R.string.tasks_toggle_complete_desc)
    val dragHandleDesc = stringResource(R.string.tasks_drag_handle_desc)
    val moveUpLabel = stringResource(R.string.tasks_move_up)
    val moveDownLabel = stringResource(R.string.tasks_move_down)

    val a11yActions = remember(canMoveUp, canMoveDown, moveUpLabel, moveDownLabel, onMoveUp, onMoveDown) {
        buildList {
            if (canMoveUp) add(CustomAccessibilityAction(moveUpLabel) { onMoveUp() })
            if (canMoveDown) add(CustomAccessibilityAction(moveDownLabel) { onMoveDown() })
        }
    }

    Surface(
        shape = rowShape,
        color = rowBg,
        border = when {
            isDragging -> BorderStroke(1.25.dp, palette.accent.copy(alpha = 0.75f))
            task.isImportant && !task.isCompleted -> BorderStroke(1.5.dp, palette.accent)
            else -> null
        },
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .onSizeChanged { onRowHeightMeasured(it.height) }
            .graphicsLayer {
                translationY = dragOffsetY
                scaleX = dragScale
                scaleY = dragScale
                shadowElevation = with(density) { dragElevation.toPx() }
            }
            .semantics {
                if (a11yActions.isNotEmpty()) {
                    customActions = a11yActions
                }
            }
            .clip(rowShape)
            .pointerInput(task.id, canReorder) {
                if (!canReorder) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { currentOnStartDrag() },
                    onDragEnd = { currentOnFinishDrag() },
                    onDragCancel = { currentOnFinishDrag() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOnDragDelta(dragAmount.y)
                    }
                )
            }
            .clickable(enabled = !isDragging && !isEditing, onClick = onEdit)
            .testTag("task_row_${task.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (canReorder) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics { contentDescription = dragHandleDesc }
                        .pointerInput(task.id) {
                            detectDragGestures(
                                onDragStart = { currentOnStartDrag() },
                                onDragEnd = { currentOnFinishDrag() },
                                onDragCancel = { currentOnFinishDrag() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    currentOnDragDelta(dragAmount.y)
                                }
                            )
                        }
                        .testTag("task_drag_handle_${task.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = null,
                        tint = if (isDragging) {
                            palette.accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Checkbox(
                checked = task.isCompleted,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.emerald,
                    uncheckedColor = palette.accent.copy(alpha = 0.75f),
                    checkmarkColor = palette.background
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = toggleDesc }
                    .testTag("task_checkbox_${task.id}")
            )

            if (isEditing) {
                val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
                var hadFocus by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                androidx.compose.foundation.text.BasicTextField(
                    value = editText,
                    onValueChange = onEditTextChange,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.accent),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onCommitEdit() }),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged {
                            if (it.isFocused) hadFocus = true
                            else if (hadFocus) onCommitEdit()
                        }
                        .testTag("task_edit_field")
                )
            } else {
                Text(
                    text = task.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (task.isCompleted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (task.isCompleted) 0.65f else 1f)
                        .padding(vertical = 8.dp)
                )
            }

            IconButton(
                onClick = onToggleImportant,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("task_important_${task.id}")
            ) {
                Icon(
                    imageVector = if (task.isImportant) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = stringResource(
                        if (task.isImportant) R.string.tasks_unmark_important_desc else R.string.tasks_mark_important_desc
                    ),
                    tint = if (task.isImportant) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("task_delete_${task.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.tasks_delete_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Compact collapsed bar for the Home Tasks section when minimized.
 */
@Composable
fun MinimizedTasksBar(
    tasks: List<TaskItemEntity>,
    onExpand: () -> Unit
) {
    val calmPrefs = LocalCalmVisualPrefs.current
    val palette = LocalNephoPalette.current
    val summary = summarizeTasks(tasks)

    MinimizedSectionContainer(
        icon = Icons.Filled.CheckCircleOutline,
        testTag = "minimized_section_tasks",
        onExpand = onExpand,
        iconTint = if (summary.openCount > 0) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
        containerColor = if (summary.importantOpenCount > 0) palette.highSurface else null,
        borderStrokeOverride = if (summary.importantOpenCount > 0) 3.dp else null,
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.minimized_tasks_label),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val statusLabel = when {
                    summary.openCount == 0 && summary.completedCount == 0 -> stringResource(R.string.tasks_all_clear)
                    calmPrefs.hideUnreadCounts && summary.openCount > 0 -> stringResource(R.string.tasks_open_count, summary.openCount)
                    summary.openCount > 0 -> stringResource(R.string.tasks_open_count, summary.openCount)
                    else -> stringResource(R.string.tasks_all_clear)
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("minimized_tasks_status")
                )
            }
        }
    )
}
