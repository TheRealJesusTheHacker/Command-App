package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): the forced
 * flows, resolved IN the app — the mirror of the web session
 * landing in _gate_refusal and of the server's route-aware
 * _app_blocked_flow, which confines a flagged device token to
 * exactly `me` + the routes that resolve its flag(s). Before
 * this release the app dead-ended a flagged account with
 * "sign in on the web"; that was the pre-E2 server design and
 * the mirror break the parity program closed.
 *
 * AppRoot renders exactly one of these screens (and nothing
 * else — no drawer, no other surface) while /me carries the
 * flag, in [ParityB1Logic.forcedStep] order: passphrase first.
 * A passphrase change revokes this device server-side, so its
 * success state ends at sign-in; a TOTP confirmation clears
 * the flag on /me and the shell simply opens.
 */

@Composable
fun ForcedPassphraseScreen(viewModel: AppViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(
            "SENTINEL SAFEGUARD",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.forced_passphrase_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.forced_passphrase_body),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        ChangePassphraseContent(viewModel)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { viewModel.signOut { } }) {
            Text(stringResource(R.string.forced_sign_out))
        }
    }
}

@Composable
fun ForcedTotpScreen(viewModel: AppViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(
            "SENTINEL SAFEGUARD",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.forced_totp_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.forced_totp_body),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        TotpEnrollmentContent(viewModel)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { viewModel.signOut { } }) {
            Text(stringResource(R.string.forced_sign_out))
        }
    }
}
