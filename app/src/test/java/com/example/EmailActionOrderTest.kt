package com.example

import com.example.data.SupportedApp
import com.example.data.orderSecondaryActionsForApp
import org.junit.Assert.assertEquals
import org.junit.Test

class EmailActionOrderTest {

    @Test
    fun `delete moves ahead of archive for gmail`() {
        assertEquals(
            listOf("Delete", "Archive", "Reply"),
            orderSecondaryActionsForApp(
                packageName = SupportedApp.GMAIL.packageName,
                actions = listOf("Archive", "Reply", "Delete")
            )
        )
    }

    @Test
    fun `delete moves ahead of archive for outlook`() {
        assertEquals(
            listOf("Delete", "Archive"),
            orderSecondaryActionsForApp(
                packageName = SupportedApp.OUTLOOK.packageName,
                actions = listOf("Archive", "Delete")
            )
        )
    }

    @Test
    fun `email actions without a delete keep their captured order`() {
        assertEquals(
            listOf("Archive", "Mark as read"),
            orderSecondaryActionsForApp(
                packageName = SupportedApp.GMAIL.packageName,
                actions = listOf("Archive", "Mark as read")
            )
        )
    }

    @Test
    fun `non email apps keep their captured order`() {
        assertEquals(
            listOf("Archive", "Delete"),
            orderSecondaryActionsForApp(
                packageName = SupportedApp.MESSAGES.packageName,
                actions = listOf("Archive", "Delete")
            )
        )
    }

    @Test
    fun `message save actions are not offered`() {
        assertEquals(
            listOf("Reply", "Delete"),
            orderSecondaryActionsForApp(
                SupportedApp.MESSAGES.packageName,
                listOf("Star", "Save message", "Reply", "Delete", "Unstar")
            )
        )
    }
}
