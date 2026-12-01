package net.sentinelsafeguard.app.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.LoginResult
import net.sentinelsafeguard.app.ui.theme.SentinelDanger
import net.sentinelsafeguard.app.ui.theme.SentinelDangerBright
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow

/**
 * Enrollment sign-in (spec §2.1): the same display name + passphrase as
 * the web sign-in. The code field appears only when the server asks
 * for it (the account has the extra code step turned on).
 */
@Composable
fun SignInScreen(viewModel: AppViewModel) {
    var displayName by remember { mutableStateOf(viewModel.secure.displayName ?: "") }
    var passphrase by remember { mutableStateOf("") }
    var totpCode by remember { mutableStateOf("") }
    var needsTotp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // SOC2-G07 (1.7.28): self-serve recovery state — the
    // forgot flow's confirmation is the SERVER's unified
    // message, held verbatim; it is identical for a match
    // and a miss by design (anti-enumeration).
    var forgotOpen by remember { mutableStateOf(false) }
    var forgotEmail by remember { mutableStateOf("") }
    var forgotBusy by remember { mutableStateOf(false) }
    var forgotError by remember { mutableStateOf<String?>(null) }
    var forgotSent by remember { mutableStateOf<String?>(null) }
    val forgotScope = rememberCoroutineScope()
    val forgotFailedText = stringResource(R.string.signin_forgot_failed)
    val forgotEmptyText = stringResource(R.string.signin_forgot_empty)
    // Motion pass (2026-11-04): M-13 — each failed leg bumps the
    // shake key; the form shakes, the error text stays exactly
    // as generic as it was.
    var shakeKey by remember { mutableStateOf(0) }
    val totpFocus = remember { FocusRequester() }
    // hunt16: when the second leg appears, the keyboard lands on
    // the code field — no hunting for the field mid-sign-in.
    LaunchedEffect(needsTotp) {
        if (needsTotp) {
            try {
                totpFocus.requestFocus()
            } catch (ignored: Exception) {
                // Focus is garnish; the field is on screen either way.
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .errorShake(shakeKey),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "SENTINEL SAFEGUARD",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text("Sign in", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Sign in with the same name and passphrase you use for Sentinel Command.",
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(24.dp))

        // hunt16: an expired session returns here WITH its plain
        // explanation (set by the shell when a 401 ended it).
        val notice = viewModel.sessionNotice
        if (notice != null && !needsTotp) {
            // hunt17 (accessibility): the notice and errors are
            // live regions — TalkBack announces them as they
            // appear instead of leaving the owner to discover
            // them by swiping.
            Text(
                notice,
                color = SentinelDangerBright,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics {
                    liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                },
            )
            Spacer(Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = { Text("Display name") },
            singleLine = true,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = SentinelSurfaceLow,
                focusedContainerColor = SentinelSurfaceLow,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("Passphrase") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = SentinelSurfaceLow,
                focusedContainerColor = SentinelSurfaceLow,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (needsTotp) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Your account also asks for the 6-digit code from your authenticator app.",
                color = SentinelMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = totpCode,
                onValueChange = { totpCode = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("6-digit code") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = SentinelSurfaceLow,
                focusedContainerColor = SentinelSurfaceLow,
            ),
                modifier = Modifier.fillMaxWidth().focusRequester(totpFocus),
            )
        }

        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                error!!,
                color = SentinelDangerBright,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics {
                    liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                },
            )
        }

        Spacer(Modifier.height(20.dp))
        GradientPrimaryButton(
            text = if (busy) "Signing in…" else "Sign in",
            onClick = {
                busy = true
                error = null
                val callback: (LoginResult) -> Unit = { result ->
                    busy = false
                    when (result) {
                        is LoginResult.Success -> Unit // shell switches screens
                        is LoginResult.TotpRequired -> {
                            needsTotp = true
                            error = null
                        }
                        is LoginResult.Failed -> {
                            shakeKey++
                            // hunt16: a failed code clears
                            // for a clean retype and says
                            // how to recover — the leg
                            // stays open, Start over below
                            // restarts the whole sign-in.
                            // The wording mapping itself is
                            // SignInLogic.failureMessage
                            // (suite-pinned, incl. the paused
                            // sign-in's unified refusal).
                            if (needsTotp) totpCode = ""
                            error = SignInLogic.failureMessage(
                                result.message, needsTotp,
                            )
                        }
                    }
                }
                if (needsTotp) {
                    // Second leg answers the server challenge with
                    // the typed code; the passphrase is not resent.
                    viewModel.submitTotpCode(totpCode, callback)
                } else {
                    viewModel.signIn(displayName.trim(), passphrase, callback)
                }
            },
            enabled = !busy && displayName.isNotBlank() && passphrase.isNotEmpty() &&
                (!needsTotp || totpCode.length == 6),
            modifier = Modifier.fillMaxWidth(),
        )
        if (needsTotp) {
            TextButton(onClick = {
                // Start over: drop the challenge and the typed
                // secrets, back to a fresh first leg.
                needsTotp = false
                totpCode = ""
                passphrase = ""
                error = null
            }) { Text("Start over") }
        }
        if (!needsTotp) {
            // SOC2-G07 (1.7.28): self-serve recovery, web's own
            // words ("Forgot your passphrase?"). The form asks
            // for the account's EMAIL (sign-in itself uses a
            // display name); the field prefills from the name
            // only when it is shaped like an email. The answer
            // is the server's ONE unified message, shown
            // verbatim — the app never varies it by outcome.
            Spacer(Modifier.height(4.dp))
            val sent = forgotSent
            if (sent != null) {
                Text(
                    sent,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                )
                TextButton(onClick = {
                    forgotSent = null
                    forgotOpen = false
                    forgotEmail = ""
                    forgotError = null
                }) { Text(stringResource(R.string.signin_forgot_back)) }
            } else if (!forgotOpen) {
                TextButton(onClick = {
                    forgotEmail = SignInLogic.forgotPrefill(displayName)
                    forgotError = null
                    forgotOpen = true
                }) { Text(stringResource(R.string.signin_forgot_link)) }
            } else {
                Text(
                    stringResource(R.string.signin_forgot_explainer),
                    color = SentinelMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = forgotEmail,
                    onValueChange = { forgotEmail = it },
                    label = { Text(stringResource(R.string.signin_forgot_email_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = SentinelSurfaceLow,
                        focusedContainerColor = SentinelSurfaceLow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (forgotError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        forgotError!!,
                        color = SentinelDangerBright,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (!SignInLogic.forgotCanSubmit(forgotEmail)) {
                            // Blank is an inline prompt, never a call.
                            forgotError = forgotEmptyText
                        } else {
                            forgotBusy = true
                            forgotError = null
                            forgotScope.launch {
                                try {
                                    forgotSent = viewModel.api.forgotPassword(
                                        forgotEmail.trim(),
                                    )
                                } catch (e: Exception) {
                                    forgotError = plainError(e, forgotFailedText)
                                } finally {
                                    forgotBusy = false
                                }
                            }
                        }
                    },
                    enabled = !forgotBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (forgotBusy) {
                                R.string.signin_forgot_sending
                            } else {
                                R.string.signin_forgot_submit
                            },
                        ),
                    )
                }
                TextButton(
                    onClick = {
                        forgotOpen = false
                        forgotError = null
                    },
                    enabled = !forgotBusy,
                ) { Text(stringResource(R.string.signin_forgot_cancel)) }
            }
        }
        if (!needsTotp) {
            // APP-PARITY-B1 (1.7.32): the remaining pre-auth
            // legs — redeem an invite, activate from a setup
            // link, reset with a recovery code (contract §1.6).
            PreAuthLegs(
                viewModel = viewModel,
                onRedeemed = { displayName = it },
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "This phone is enrolled as its own device. You can revoke it any time from Settings here, or from Sentinel Command on the web.",
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * APP-PARITY-B1-2026-11-30 (1.7.32): the three pre-auth legs
 * of the sign-in screen — Redeem invite, Activate account,
 * Recovery-code reset — the app mirrors of the web's
 * redeeminvite / activateaccount / resetownerpassphrase
 * actions (contract §1.6). All three are UNAUTHENTICATED and
 * answer with the handler's ONE message per outcome (success
 * wording, or the unified refusal that never names a cause);
 * every word shown here is the server's, never a local guess.
 * A redeem success prefills the sign-in name via [onRedeemed].
 */
@Composable
private fun PreAuthLegs(
    viewModel: AppViewModel,
    onRedeemed: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var leg by remember { mutableStateOf(0) } // 0 none, 1 redeem, 2 activate, 3 recovery
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    // Redeem fields.
    var inviteCode by remember { mutableStateOf("") }
    var inviteName by remember { mutableStateOf("") }
    var invitePass by remember { mutableStateOf("") }
    // Activate fields.
    var setupToken by remember { mutableStateOf("") }
    var activatePass by remember { mutableStateOf("") }
    var activateConfirm by remember { mutableStateOf("") }
    // Recovery fields.
    var recoveryCode by remember { mutableStateOf("") }
    var recoveryPass by remember { mutableStateOf("") }
    var recoveryConfirm by remember { mutableStateOf("") }
    val failedText = stringResource(R.string.signin_preauth_failed)

    fun reset(next: Int) {
        leg = next
        error = null
        done = null
    }

    if (leg == 0) {
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { reset(1) }) {
            Text(stringResource(R.string.signin_preauth_redeem_link))
        }
        TextButton(onClick = { reset(2) }) {
            Text(stringResource(R.string.signin_preauth_activate_link))
        }
        TextButton(onClick = { reset(3) }) {
            Text(stringResource(R.string.signin_preauth_recovery_link))
        }
        return
    }

    val fieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = SentinelSurfaceLow,
        focusedContainerColor = SentinelSurfaceLow,
    )
    val finished = done
    if (finished != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            finished,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = { reset(0) }) {
            Text(stringResource(R.string.signin_preauth_back))
        }
        return
    }

    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(
            when (leg) {
                1 -> R.string.signin_preauth_redeem_explainer
                2 -> R.string.signin_preauth_activate_explainer
                else -> R.string.signin_preauth_recovery_explainer
            },
        ),
        color = SentinelMuted,
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(8.dp))
    when (leg) {
        1 -> {
            OutlinedTextField(
                value = inviteCode,
                onValueChange = { inviteCode = it },
                label = { Text(stringResource(R.string.signin_preauth_code_label)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = inviteName,
                onValueChange = { inviteName = it },
                label = { Text(stringResource(R.string.signin_preauth_name_label)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = invitePass,
                onValueChange = { invitePass = it },
                label = { Text(stringResource(R.string.signin_preauth_passphrase_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        2 -> {
            OutlinedTextField(
                value = setupToken,
                onValueChange = { setupToken = it },
                label = { Text(stringResource(R.string.signin_preauth_token_label)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = activatePass,
                onValueChange = { activatePass = it },
                label = { Text(stringResource(R.string.signin_preauth_passphrase_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = activateConfirm,
                onValueChange = { activateConfirm = it },
                label = { Text(stringResource(R.string.signin_preauth_confirm_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            if (activatePass.isNotEmpty() && activateConfirm.isNotEmpty() &&
                activatePass != activateConfirm
            ) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.signin_preauth_mismatch),
                    color = SentinelDangerBright,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        else -> {
            OutlinedTextField(
                value = recoveryCode,
                onValueChange = { recoveryCode = it },
                label = { Text(stringResource(R.string.signin_preauth_recovery_label)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = recoveryPass,
                onValueChange = { recoveryPass = it },
                label = { Text(stringResource(R.string.signin_preauth_passphrase_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = recoveryConfirm,
                onValueChange = { recoveryConfirm = it },
                label = { Text(stringResource(R.string.signin_preauth_confirm_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            if (recoveryPass.isNotEmpty() && recoveryConfirm.isNotEmpty() &&
                recoveryPass != recoveryConfirm
            ) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.signin_preauth_mismatch),
                    color = SentinelDangerBright,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (error != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            error!!,
            color = SentinelDangerBright,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Spacer(Modifier.height(12.dp))
    Button(
        onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    val response = when (leg) {
                        1 -> viewModel.api.redeemInvite(
                            inviteCode.trim(), inviteName.trim(), invitePass,
                        )
                        2 -> viewModel.api.activateAccount(
                            setupToken.trim(), activatePass,
                        )
                        else -> viewModel.api.recoveryReset(
                            recoveryCode.trim(), recoveryPass,
                        )
                    }
                    if (leg == 1) onRedeemed(inviteName.trim())
                    invitePass = ""
                    activatePass = ""
                    activateConfirm = ""
                    recoveryPass = ""
                    recoveryConfirm = ""
                    done = response.message
                } catch (e: Exception) {
                    error = plainError(e, failedText)
                } finally {
                    busy = false
                }
            }
        },
        enabled = !busy && when (leg) {
            1 -> ParityB1Logic.redeemReady(inviteCode, inviteName, invitePass)
            2 -> ParityB1Logic.newPassphraseReady(
                setupToken, activatePass, activateConfirm,
            )
            else -> ParityB1Logic.newPassphraseReady(
                recoveryCode, recoveryPass, recoveryConfirm,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(
                when {
                    busy && leg == 1 -> R.string.signin_preauth_redeem_submitting
                    busy && leg == 2 -> R.string.signin_preauth_activate_submitting
                    busy -> R.string.signin_preauth_recovery_submitting
                    leg == 1 -> R.string.signin_preauth_redeem_submit
                    leg == 2 -> R.string.signin_preauth_activate_submit
                    else -> R.string.signin_preauth_recovery_submit
                },
            ),
        )
    }
    TextButton(onClick = { reset(0) }, enabled = !busy) {
        Text(stringResource(R.string.signin_preauth_back))
    }
}

/**
 * The lock screen (spec §5): fingerprint unlocks; the passphrase
 * fallback signs out to the sign-in screen for a fresh enrollment.
 */
@Composable
fun LockScreen(viewModel: AppViewModel) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    // Motion pass (2026-11-04): M-13 shake on unlock failure too.
    var shakeKey by remember { mutableStateOf(0) }
    // Icon Morph Program (2026-11-07): M-18 (f) unlock spring —
    // the lock state genuinely changes on this screen. Biometric
    // success flips the visual state, the shackle springs open
    // (34% overshoot), and only then does the shell unlock.
    // Under reduced motion the swap + unlock are instant.
    var unlockedVisual by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    LaunchedEffect(unlockedVisual) {
        if (unlockedVisual) {
            unlockSpringSettle(reducedMotion)
            viewModel.unlock()
        }
    }

    fun promptBiometric() {
        val activity = context as? FragmentActivity ?: return
        val manager = BiometricManager.from(context)
        val can = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            shakeKey++
            error = "Fingerprint unlock is not set up on this phone. Use the passphrase instead."
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // M-18 (f): play the unlock spring, then the
                    // LaunchedEffect above unlocks the shell.
                    if (!unlockedVisual) unlockedVisual = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        shakeKey++
                        error = "Unlock did not work: $errString Try again, or use the passphrase."
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Command App")
            .setSubtitle("Use your fingerprint to continue")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) { promptBiometric() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .errorShake(shakeKey),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UnlockSpringIcon(unlocked = unlockedVisual)
        Spacer(Modifier.height(16.dp))
        Text("Command App is locked", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Your sign-in is still saved on this phone. Unlock to continue.",
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error!!, color = SentinelDangerBright, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(24.dp))
        GradientPrimaryButton(
            text = "Unlock with fingerprint",
            onClick = { promptBiometric() },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { viewModel.signOut { } }) {
            Text("Use passphrase instead (signs this device out first)")
        }
    }
}
