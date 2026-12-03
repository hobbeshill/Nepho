package com.example.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Contact entry resolved from Android's Contacts Provider (shared by Messages & Gmail),
 * carrying both the exact saved [displayName] and channel-specific [address] (phone or email).
 */
data class DeviceContactCandidate(
    val channel: PriorityChannel,
    val displayName: String,
    val address: String
) {
    val uniqueKey: String
        get() = "${channel.name}|${address.trim().lowercase(Locale.ROOT)}|${displayName.trim().lowercase(Locale.ROOT)}"

    val primaryText: String
        get() = displayName.trim().ifEmpty { address.trim() }

    val secondaryText: String
        get() = if (displayName.isNotBlank() && !displayName.equals(address, ignoreCase = true)) {
            address.trim()
        } else {
            ""
        }
}

/**
 * Helps fill exact contact names, phone numbers (Messages), and email addresses (Gmail)
 * using either:
 * 1. The zero-permission Android Contact Picker ([buildContactPickIntent] + [resolvePickedContact]), or
 * 2. Opt-in inline contact list autocomplete when [Manifest.permission.READ_CONTACTS] is granted.
 */
object PriorityContactsProvider {

    fun hasReadContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Builds a zero-permission system Contact Picker intent scoped to the selected app:
     * - [PriorityChannel.MESSAGES] -> contacts with phone numbers
     * - [PriorityChannel.GMAIL] -> contacts with email addresses
     */
    fun buildContactPickIntent(channel: PriorityChannel): Intent {
        val contentUri = when (channel) {
            PriorityChannel.MESSAGES -> ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            PriorityChannel.GMAIL -> ContactsContract.CommonDataKinds.Email.CONTENT_URI
        }
        return Intent(Intent.ACTION_PICK, contentUri)
    }

    /**
     * Resolves a temporary read-granted [Uri] returned by the system Contact Picker without
     * requiring [Manifest.permission.READ_CONTACTS].
     */
    fun resolvePickedContact(
        context: Context,
        uri: Uri,
        channel: PriorityChannel
    ): DeviceContactCandidate? {
        val dataColumn = when (channel) {
            PriorityChannel.MESSAGES -> ContactsContract.CommonDataKinds.Phone.NUMBER
            PriorityChannel.GMAIL -> ContactsContract.CommonDataKinds.Email.ADDRESS
        }
        val projection = arrayOf(
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            dataColumn
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val dataIdx = cursor.getColumnIndex(dataColumn)
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val address = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty().trim() else ""
                if (address.isEmpty() && name.isEmpty()) {
                    null
                } else {
                    DeviceContactCandidate(
                        channel = channel,
                        displayName = name,
                        address = address.ifEmpty { name }
                    )
                }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Loads contacts relevant to [channel] (phone numbers for Messages, email addresses for Gmail)
     * when the user has opted into inline contact lookup ([Manifest.permission.READ_CONTACTS]).
     */
    suspend fun loadContactsForChannel(
        context: Context,
        channel: PriorityChannel,
        limit: Int = 250
    ): List<DeviceContactCandidate> = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission(context)) return@withContext emptyList()

        val uri = when (channel) {
            PriorityChannel.MESSAGES -> ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            PriorityChannel.GMAIL -> ContactsContract.CommonDataKinds.Email.CONTENT_URI
        }
        val dataColumn = when (channel) {
            PriorityChannel.MESSAGES -> ContactsContract.CommonDataKinds.Phone.NUMBER
            PriorityChannel.GMAIL -> ContactsContract.CommonDataKinds.Email.ADDRESS
        }
        val projection = arrayOf(
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            dataColumn
        )
        val sortOrder = "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"

        val results = ArrayList<DeviceContactCandidate>()
        val seenKeys = HashSet<String>()

        try {
            context.contentResolver.query(uri, projection, null, null, sortOrder)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val dataIdx = cursor.getColumnIndex(dataColumn)
                while (cursor.moveToNext() && results.size < limit) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val rawAddress = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty().trim() else ""
                    if (rawAddress.isEmpty()) continue

                    val dedupeToken = if (channel == PriorityChannel.MESSAGES) {
                        val digits = PriorityShieldPolicy.normalizePhoneDigits(rawAddress)
                        if (digits.length >= 7) digits else rawAddress.lowercase(Locale.ROOT)
                    } else {
                        rawAddress.lowercase(Locale.ROOT)
                    }
                    val seenKey = "${name.lowercase(Locale.ROOT)}|$dedupeToken"
                    if (seenKeys.add(seenKey)) {
                        results.add(
                            DeviceContactCandidate(
                                channel = channel,
                                displayName = name,
                                address = rawAddress
                            )
                        )
                    }
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        results
    }

    /**
     * Pure filter & rank helper for inline contact autocomplete in [PriorityShieldDialog].
     * Excludes contacts already added to the Priority Circle for [channel] and matches typed
     * input against exact saved names, email addresses, and formatted/unformatted phone numbers.
     */
    fun filterCandidates(
        candidates: List<DeviceContactCandidate>,
        query: String,
        existingContacts: List<PriorityContact>,
        channel: PriorityChannel,
        maxResults: Int = 8
    ): List<DeviceContactCandidate> {
        if (candidates.isEmpty() || maxResults <= 0) return emptyList()

        val channelExisting = existingContacts.filter { it.channel == channel }
        val trimmedQuery = query.trim()
        val queryLower = trimmedQuery.lowercase(Locale.ROOT)
        val queryDigits = PriorityShieldPolicy.normalizePhoneDigits(trimmedQuery)

        val available = candidates.filter { candidate ->
            candidate.channel == channel && !isAlreadyPriority(candidate, channelExisting)
        }

        if (queryLower.isEmpty()) {
            return available.take(maxResults)
        }

        val scored = available.mapNotNull { candidate ->
            val nameLower = candidate.displayName.lowercase(Locale.ROOT)
            val addressLower = candidate.address.lowercase(Locale.ROOT)
            val addressDigits = if (channel == PriorityChannel.MESSAGES) {
                PriorityShieldPolicy.normalizePhoneDigits(candidate.address)
            } else {
                ""
            }

            val rank = when {
                nameLower.startsWith(queryLower) -> 0
                addressLower.startsWith(queryLower) -> 1
                nameLower.split(' ', '-', '.').any { part -> part.startsWith(queryLower) } -> 2
                nameLower.contains(queryLower) -> 3
                addressLower.contains(queryLower) -> 4
                queryDigits.length >= 3 && addressDigits.contains(queryDigits) -> 5
                else -> null
            }
            rank?.let { it to candidate }
        }

        return scored
            .sortedWith(
                compareBy<Pair<Int, DeviceContactCandidate>> { it.first }
                    .thenBy { it.second.primaryText.lowercase(Locale.ROOT) }
            )
            .take(maxResults)
            .map { it.second }
    }

    /**
     * Resolves display name, phone numbers, and email addresses for a `content://com.android.contacts/...`
     * lookup URI (such as Google Messages' `Person.uri`) when [Manifest.permission.READ_CONTACTS] is granted.
     */
    fun resolveHintsForContactUri(
        context: Context,
        uriString: String
    ): List<String> {
        val clean = uriString.trim()
        if (!clean.startsWith("content://com.android.contacts/")) return emptyList()
        if (!hasReadContactsPermission(context)) return emptyList()

        val hints = LinkedHashSet<String>()
        val contactUri = runCatching { Uri.parse(clean) }.getOrNull() ?: return emptyList()
        var contactId: String? = null

        try {
            val lookupProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY
            )
            context.contentResolver.query(contactUri, lookupProjection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    if (idIdx >= 0) contactId = cursor.getString(idIdx)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { hints.add(it) }
                    }
                }
            }

            val resolvedId = contactId ?: return hints.toList()

            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(resolvedId),
                null
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && numIdx >= 0) {
                    cursor.getString(numIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { hints.add(it) }
                }
            }

            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                arrayOf(resolvedId),
                null
            )?.use { cursor ->
                val addrIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                while (cursor.moveToNext() && addrIdx >= 0) {
                    cursor.getString(addrIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { hints.add(it) }
                }
            }
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        } catch (_: Exception) {
            // Malformed or stale contact lookup URI
        }

        return hints.toList()
    }

    /**
     * When the user manually types a phone number, email address, or display name into Priority
     * Contacts and [Manifest.permission.READ_CONTACTS] is already granted, resolves the matching
     * device contact so both display name AND address are stored for reliable matching.
     */
    suspend fun lookupCompanionContactInfo(
        context: Context,
        channel: PriorityChannel,
        rawQuery: String
    ): DeviceContactCandidate? {
        val clean = PriorityShieldPolicy.sanitizeMatchText(rawQuery)
        if (clean.isEmpty() || !hasReadContactsPermission(context)) return null
        val contacts = loadContactsForChannel(context, channel, limit = 500)
        if (contacts.isEmpty()) return null

        val queryLower = clean.lowercase(Locale.ROOT)
        val isPhone = channel == PriorityChannel.MESSAGES && PriorityShieldPolicy.isPhoneLikeQuery(clean)
        val queryDigits = if (isPhone) PriorityShieldPolicy.normalizePhoneDigits(clean) else ""

        return contacts.firstOrNull { candidate ->
            val nameLower = PriorityShieldPolicy.sanitizeMatchText(candidate.displayName).lowercase(Locale.ROOT)
            val addrLower = PriorityShieldPolicy.sanitizeMatchText(candidate.address).lowercase(Locale.ROOT)
            when {
                isPhone && queryDigits.length >= 7 -> {
                    val candDigits = PriorityShieldPolicy.normalizePhoneDigits(candidate.address)
                    candDigits.length >= 7 && (
                        candDigits == queryDigits ||
                            (queryDigits.length >= 10 && candDigits.endsWith(queryDigits.takeLast(10)))
                        )
                }
                '@' in queryLower -> addrLower == queryLower
                else -> nameLower == queryLower || addrLower == queryLower
            }
        }
    }

    private fun isAlreadyPriority(
        candidate: DeviceContactCandidate,
        existing: List<PriorityContact>
    ): Boolean {
        val candidateAddressLower = candidate.address.trim().lowercase(Locale.ROOT)
        val candidateNameLower = candidate.displayName.trim().lowercase(Locale.ROOT)
        val candidateDigits = if (candidate.channel == PriorityChannel.MESSAGES) {
            PriorityShieldPolicy.normalizePhoneDigits(candidate.address)
        } else {
            ""
        }

        return existing.any { saved ->
            val savedQueryLower = saved.query.trim().lowercase(Locale.ROOT)
            val savedLabelLower = saved.label.trim().lowercase(Locale.ROOT)
            if (savedQueryLower == candidateAddressLower) return@any true
            if (candidateNameLower.isNotEmpty() && (savedQueryLower == candidateNameLower || savedLabelLower == candidateNameLower)) {
                return@any true
            }
            if (candidateDigits.length >= 7 && PriorityShieldPolicy.isPhoneLikeQuery(saved.query)) {
                val savedDigits = PriorityShieldPolicy.normalizePhoneDigits(saved.query)
                if (savedDigits.length >= 7 && savedDigits == candidateDigits) return@any true
            }
            false
        }
    }
}
