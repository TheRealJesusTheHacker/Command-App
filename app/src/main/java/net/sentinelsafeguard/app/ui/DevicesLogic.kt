package net.sentinelsafeguard.app.ui

import net.sentinelsafeguard.app.data.api.DeviceInfo

/**
 * PARITY-1731 (1.7.31): the My Devices row model for Settings.
 * Settings has always LOADED the account's devices (GET
 * /api/app/devices) but rendered only the current one; the
 * revoke call sat unused in the API layer (parity audit #13).
 * These rows are the management surface's whole model: every
 * device with its added / last-used facts, the current-device
 * marker, and the revoke rule — the CURRENT device is never
 * revocable here (signing out is its revoke path, and the card
 * says so), and an already-revoked device has nothing to do.
 */
object DevicesLogic {

    data class DeviceRow(
        val id: Int,
        val name: String,
        val meta: String,
        val current: Boolean,
        val revoked: Boolean,
        val canRevoke: Boolean,
    )

    fun rows(devices: List<DeviceInfo>): List<DeviceRow> = devices.map { device ->
        val meta = mutableListOf<String>()
        if (device.createdAt > 0) meta += "Added: ${formatEpochMs(device.createdAt)}"
        if (device.lastSeenAt > 0) meta += "Last used: ${formatEpochMs(device.lastSeenAt)}"
        if (device.revoked) meta += "Revoked"
        DeviceRow(
            id = device.id,
            name = device.deviceName,
            meta = meta.joinToString("\n"),
            current = device.current,
            revoked = device.revoked,
            canRevoke = !device.current && !device.revoked,
        )
    }
}
