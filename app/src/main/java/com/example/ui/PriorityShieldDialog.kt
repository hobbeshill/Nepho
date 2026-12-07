package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppShadePreference
import com.example.data.DeviceContactCandidate
import com.example.data.PriorityContactsProvider
import com.example.R
import com.example.data.PriorityChannel
import com.example.data.PriorityContact
import com.example.data.PriorityShieldPrefs
import com.example.data.SupportedApp
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette

/**
 * Compact, calming Quiet Shield bar shown at the top of the Priority tab when Priority Shield
 * is active. Never shows waiting message counts, badges, or prompts to open non-priority messages.
 */
@Composable
fun PriorityShieldFeedBar(
    prefs: PriorityShieldPrefs,
    heldCount: Int = 0,
    isPulling: Boolean = false,
    onPullMessages: () -> Unit = {},
    onOpenPriorityDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current
    val barShape = RoundedCornerShape(16.dp)
    val statusText = stringResource(R.string.priority_bar_quiet_ready)

    Surface(
        shape = barShape,
        color = palette.surface,
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .calmingLitBorder(
                accentColor = palette.emerald,
                cornerRadius = 16.dp,
                strokeWidth = 1.1.dp,
                intensity = CalmBorderIntensity.SUBTLE
            )
            .testTag("priority_shield_feed_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenPriorityDialog),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.emerald.copy(alpha = 0.14f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = stringResource(R.string.action_priority_shield),
                            tint = palette.emerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPriorityDialog),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.priority_bar_active_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val totalPriorityCount = prefs.contacts.size + prefs.priorityAppPackages.size
                    if (totalPriorityCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.emerald.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "$totalPriorityCount",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.emerald,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("priority_shield_status_text")
                )
            }

            // Manage Priority Contacts & Apps
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.elevatedSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .calmingLitBorder(
                        accentColor = palette.emerald,
                        cornerRadius = 10.dp,
                        strokeWidth = 1.dp,
                        intensity = CalmBorderIntensity.SUBTLE
                    )
                    .clickable(onClick = onOpenPriorityDialog)
                    .testTag("open_priority_shield_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = palette.emerald,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.priority_bar_manage_action),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Dialog to toggle Nepho's Priority Quiet Shield and manage Priority text (Messages) and
 * email (Gmail) addresses/names that always break through immediately.
 *
 * Supports both:
 * 1. Zero-permission Android Contact Picker (filtered to phone numbers for Messages or
 *    email addresses for Gmail), and
 * 2. Opt-in inline device contact search/autofill so users never guess saved spelling.
 */
@Composable
fun PriorityShieldDialog(
    prefs: PriorityShieldPrefs,
    recentSuggestions: List<Pair<PriorityChannel, String>>,
    onSetEnabled: (Boolean) -> Unit,
    onAddContact: (PriorityChannel, String) -> Unit,
    onRemoveContact: (String) -> Unit,
    onDismiss: () -> Unit,
    onAddContactWithLabel: (PriorityChannel, String, String) -> Unit = { ch, query, _ ->
        onAddContact(ch, query)
    },
    availableApps: List<AppShadePreference> = emptyList(),
    onSetAppPriority: (String, Boolean) -> Unit = { _, _ -> },
    onOpenAppRules: (() -> Unit)? = null,
    onSetRepeatSenderEscalation: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    var selectedChannel by rememberSaveable { mutableStateOf(PriorityChannel.MESSAGES) }
    var queryInput by rememberSaveable { mutableStateOf("") }
    var contactFeedback by remember { mutableStateOf<String?>(null) }

    var hasContactsPermission by remember {
        mutableStateOf(PriorityContactsProvider.hasReadContactsPermission(context))
    }
    var channelContacts by remember { mutableStateOf<List<DeviceContactCandidate>>(emptyList()) }
    var isLoadingContacts by remember { mutableStateOf(false) }

    val pickerUnavailableMsg = stringResource(R.string.priority_contacts_picker_unavailable)
    val permissionDeniedMsg = stringResource(R.string.priority_contacts_permission_denied)

    // Zero-permission Android Contact Picker scoped to Phone (Messages) or Email (Gmail)
    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                val picked = PriorityContactsProvider.resolvePickedContact(
                    context = context,
                    uri = uri,
                    channel = selectedChannel
                )
                if (picked != null) {
                    onAddContactWithLabel(picked.channel, picked.address, picked.displayName)
                    queryInput = ""
                    contactFeedback = null
                }
            }
        }
    }

    // Opt-in runtime READ_CONTACTS permission for live inline contact autofill
    val readContactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted || PriorityContactsProvider.hasReadContactsPermission(context)
        contactFeedback = if (hasContactsPermission) null else permissionDeniedMsg
    }

    // Automatically load phone or email contacts whenever permission is granted or channel switches
    LaunchedEffect(hasContactsPermission, selectedChannel) {
        if (!hasContactsPermission) {
            channelContacts = emptyList()
            isLoadingContacts = false
            return@LaunchedEffect
        }
        isLoadingContacts = true
        channelContacts = PriorityContactsProvider.loadContactsForChannel(
            context = context,
            channel = selectedChannel
        )
        isLoadingContacts = false
    }

    val filteredContactMatches = remember(channelContacts, queryInput, prefs.contacts, selectedChannel) {
        PriorityContactsProvider.filterCandidates(
            candidates = channelContacts,
            query = queryInput,
            existingContacts = prefs.contacts,
            channel = selectedChannel,
            maxResults = if (queryInput.isBlank()) 5 else 8
        )
    }

    fun submitInput() {
        val trimmed = queryInput.trim()
        if (trimmed.isNotEmpty()) {
            onAddContactWithLabel(selectedChannel, trimmed, "")
            queryInput = ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = palette.emerald,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.priority_shield_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("priority_shield_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.priority_shield_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Master Priority Quiet Shield toggle
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.elevatedSurface.copy(alpha = 0.65f),
                    border = BorderStroke(
                        1.dp,
                        if (prefs.enabled) palette.emerald.copy(alpha = 0.45f) else palette.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.priority_shield_toggle_label),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.priority_shield_toggle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = prefs.enabled,
                            onCheckedChange = onSetEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.background,
                                checkedTrackColor = palette.emerald
                            ),
                            modifier = Modifier.testTag("priority_shield_enabled_switch")
                        )
                    }
                }

                // Repeat-sender escalation safety net (only meaningful while the shield holds messages)
                if (prefs.enabled) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.elevatedSurface.copy(alpha = 0.65f),
                        border = BorderStroke(
                            1.dp,
                            if (prefs.repeatSenderEscalation) palette.emerald.copy(alpha = 0.45f) else palette.border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.priority_repeat_sender_label),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.priority_repeat_sender_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = prefs.repeatSenderEscalation,
                                onCheckedChange = onSetRepeatSenderEscalation,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.background,
                                    checkedTrackColor = palette.emerald
                                ),
                                modifier = Modifier.testTag("priority_repeat_sender_switch")
                            )
                        }
                    }
                }

                // Channel picker (Messages vs Gmail only)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedChannel == PriorityChannel.MESSAGES,
                        onClick = {
                            selectedChannel = PriorityChannel.MESSAGES
                            contactFeedback = null
                        },
                        label = { Text(stringResource(R.string.priority_channel_messages)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Sms,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.emerald.copy(alpha = 0.20f),
                            selectedLabelColor = palette.emerald,
                            selectedLeadingIconColor = palette.emerald
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("priority_channel_messages")
                    )
                    FilterChip(
                        selected = selectedChannel == PriorityChannel.GMAIL,
                        onClick = {
                            selectedChannel = PriorityChannel.GMAIL
                            contactFeedback = null
                        },
                        label = { Text(stringResource(R.string.priority_channel_gmail)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Email,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentContainer,
                            selectedLabelColor = palette.accent,
                            selectedLeadingIconColor = palette.accent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("priority_channel_gmail")
                    )
                }

                // Contact picker (zero-permission) + optional inline Contacts list access
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            try {
                                contactFeedback = null
                                contactPickerLauncher.launch(
                                    PriorityContactsProvider.buildContactPickIntent(selectedChannel)
                                )
                            } catch (_: ActivityNotFoundException) {
                                contactFeedback = pickerUnavailableMsg
                            } catch (_: SecurityException) {
                                contactFeedback = pickerUnavailableMsg
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.emerald.copy(alpha = 0.50f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = palette.emerald
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("priority_pick_contact_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Contacts,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (selectedChannel == PriorityChannel.MESSAGES) {
                                stringResource(R.string.priority_pick_phone_contact)
                            } else {
                                stringResource(R.string.priority_pick_email_contact)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    if (!hasContactsPermission) {
                        OutlinedButton(
                            onClick = {
                                contactFeedback = null
                                readContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("priority_enable_contacts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonSearch,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.priority_browse_contacts_action),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                if (!contactFeedback.isNullOrBlank()) {
                    Text(
                        text = contactFeedback.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.amber,
                        modifier = Modifier.testTag("priority_contacts_feedback")
                    )
                }

                // Add Priority input + button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                text = if (selectedChannel == PriorityChannel.MESSAGES) {
                                    stringResource(R.string.priority_input_messages_hint)
                                } else {
                                    stringResource(R.string.priority_input_gmail_hint)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (selectedChannel == PriorityChannel.GMAIL) {
                                KeyboardType.Email
                            } else {
                                KeyboardType.Text
                            },
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitInput() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.emerald,
                            unfocusedBorderColor = palette.border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("priority_contact_input")
                    )

                    Button(
                        onClick = { submitInput() },
                        enabled = queryInput.trim().isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.emerald,
                            contentColor = palette.background
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("priority_contact_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.priority_add_button),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Live inline Contacts list & autocomplete (when READ_CONTACTS is granted)
                if (hasContactsPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("priority_contact_autocomplete_section"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (selectedChannel == PriorityChannel.MESSAGES) {
                                stringResource(R.string.priority_contacts_messages_header)
                            } else {
                                stringResource(R.string.priority_contacts_gmail_header)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        when {
                            isLoadingContacts -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = palette.emerald
                                    )
                                    Text(
                                        text = stringResource(R.string.priority_contacts_loading),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            filteredContactMatches.isEmpty() -> {
                                val kindText = if (selectedChannel == PriorityChannel.MESSAGES) {
                                    stringResource(R.string.priority_contacts_kind_phone)
                                } else {
                                    stringResource(R.string.priority_contacts_kind_email)
                                }
                                Text(
                                    text = if (queryInput.isBlank()) {
                                        stringResource(R.string.priority_contacts_empty_channel, kindText)
                                    } else {
                                        stringResource(R.string.priority_contacts_no_match, queryInput.trim())
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            else -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("priority_contact_autocomplete_list"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    filteredContactMatches.forEach { candidate ->
                                        DeviceContactSuggestionRow(
                                            candidate = candidate,
                                            onSelect = {
                                                onAddContactWithLabel(
                                                    candidate.channel,
                                                    candidate.address,
                                                    candidate.displayName
                                                )
                                                queryInput = ""
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick-add chips from recent Gmail / Messages senders
                if (recentSuggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.priority_suggested_header),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            recentSuggestions.take(6).forEach { (channel, sender) ->
                                AssistChip(
                                    onClick = { onAddContactWithLabel(channel, sender, "") },
                                    label = {
                                        Text(
                                            text = sender,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (channel == PriorityChannel.GMAIL) {
                                                Icons.Filled.Email
                                            } else {
                                                Icons.Filled.Sms
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = palette.elevatedSurface,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        leadingIconContentColor = palette.emerald
                                    ),
                                    modifier = Modifier.testTag("priority_suggest_${channel.name.lowercase()}_${sender.lowercase()}")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.border)

                Text(
                    text = stringResource(R.string.priority_saved_header),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (prefs.contacts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.priority_empty_contacts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .testTag("priority_empty_contacts_text")
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("priority_contacts_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        prefs.contacts.forEach { contact ->
                            PriorityContactRow(
                                contact = contact,
                                onRemove = { onRemoveContact(contact.id) }
                            )
                        }
                    }
                }

                if (prefs.priorityAppPackages.isNotEmpty() || onOpenAppRules != null) {
                    HorizontalDivider(color = palette.border)

                    Text(
                        text = stringResource(R.string.priority_apps_section_header),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    val priorityApps = remember(prefs.priorityAppPackages, availableApps) {
                        val labelsByPkg = availableApps.associate { it.packageName to it.appLabel }
                        prefs.priorityAppPackages
                            .map { pkg ->
                                val label = labelsByPkg[pkg]
                                    ?: SupportedApp.fromPackageName(pkg)
                                        .takeIf { it != SupportedApp.OTHER }?.displayName
                                    ?: pkg
                                pkg to label
                            }
                            .sortedBy { it.second.lowercase() }
                    }

                    if (priorityApps.isEmpty()) {
                        Text(
                            text = stringResource(R.string.priority_apps_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("priority_empty_apps_text")
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("priority_apps_list"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            priorityApps.forEach { (pkg, label) ->
                                PriorityAppRow(
                                    packageName = pkg,
                                    appLabel = label,
                                    onRemove = { onSetAppPriority(pkg, false) }
                                )
                            }
                        }
                    }

                    if (onOpenAppRules != null) {
                        OutlinedButton(
                            onClick = onOpenAppRules,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.emerald.copy(alpha = 0.50f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = palette.emerald
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("priority_manage_apps_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.priority_apps_manage_button),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("priority_shield_done_button")
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}

@Composable
private fun DeviceContactSuggestionRow(
    candidate: DeviceContactCandidate,
    onSelect: () -> Unit
) {
    val palette = LocalNephoPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.elevatedSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, palette.emerald.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .testTag("priority_contact_candidate_${candidate.address.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (candidate.channel == PriorityChannel.GMAIL) {
                    Icons.Filled.Email
                } else {
                    Icons.Filled.Sms
                },
                contentDescription = null,
                tint = palette.emerald,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.primaryText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (candidate.secondaryText.isNotEmpty()) {
                    Text(
                        text = candidate.secondaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.priority_add_button),
                tint = palette.emerald,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PriorityContactRow(
    contact: PriorityContact,
    onRemove: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val app = if (contact.channel == PriorityChannel.GMAIL) SupportedApp.GMAIL else SupportedApp.MESSAGES
    val channelLabel = if (contact.channel == PriorityChannel.GMAIL) {
        stringResource(R.string.priority_channel_gmail)
    } else {
        stringResource(R.string.priority_channel_messages)
    }
    val hasDistinctQuery = contact.label.isNotBlank() &&
        !contact.label.trim().equals(contact.query.trim(), ignoreCase = true)
    val subtitleText = if (hasDistinctQuery) {
        "$channelLabel • ${contact.query.trim()}"
    } else {
        channelLabel
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.elevatedSurface.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("priority_contact_row_${contact.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SupportedAppIcon(
                app = app,
                size = 24.dp,
                cornerRadius = 7.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.emerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("priority_contact_remove_${contact.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.priority_remove_desc, contact.displayTitle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PriorityAppRow(
    packageName: String,
    appLabel: String,
    onRemove: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val supportedApp = SupportedApp.fromPackageName(packageName)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.elevatedSurface.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, palette.emerald.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("priority_app_row_$packageName")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SupportedAppIcon(
                app = supportedApp,
                packageName = packageName,
                size = 24.dp,
                cornerRadius = 7.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.shade_prefs_priority_chip),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.emerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("priority_app_remove_$packageName")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.priority_remove_desc, appLabel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
