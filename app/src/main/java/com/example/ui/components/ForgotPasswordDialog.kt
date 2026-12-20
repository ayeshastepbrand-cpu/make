package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.PasswordAuthClient
import com.example.auth.PasswordAuthResult
import com.example.auth.PasswordAuthValidator
import kotlinx.coroutines.launch

@Composable
fun ForgotPasswordDialog(
    initialEmail: String,
    passwordAuthClient: PasswordAuthClient,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var resetMode by remember { mutableStateOf(false) }
    var resetToken by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val invalidEmailMsg = stringResource(R.string.auth_err_invalid_email)
    val weakPinMsg = stringResource(R.string.auth_err_weak_password)
    val mismatchMsg = stringResource(R.string.auth_err_password_mismatch)
    val emptyTokenMsg = stringResource(R.string.auth_reset_empty_token)
    val backendMissingMsg = stringResource(R.string.auth_forgot_backend_missing)

    fun submitEmailRequest() {
        val trimmed = email.trim()
        if (!PasswordAuthValidator.isValidEmail(trimmed)) {
            isError = true
            statusMessage = invalidEmailMsg
            return
        }
        if (!passwordAuthClient.isConfigured) {
            isError = true
            statusMessage = backendMissingMsg
            return
        }
        isBusy = true
        statusMessage = null
        scope.launch {
            when (val res = passwordAuthClient.requestAdminPasswordReset(trimmed)) {
                is PasswordAuthResult.Success -> {
                    isError = false
                    statusMessage = res.data
                }
                is PasswordAuthResult.Error -> {
                    isError = true
                    statusMessage = res.failure.message
                }
            }
            isBusy = false
        }
    }

    fun submitNewPin() {
        val trimmedToken = resetToken.trim()
        if (trimmedToken.isEmpty()) {
            isError = true
            statusMessage = emptyTokenMsg
            return
        }
        if (!PasswordAuthValidator.isValidPinFormat(newPin)) {
            isError = true
            statusMessage = weakPinMsg
            return
        }
        if (newPin != confirmPin) {
            isError = true
            statusMessage = mismatchMsg
            return
        }
        if (!passwordAuthClient.isConfigured) {
            isError = true
            statusMessage = backendMissingMsg
            return
        }
        isBusy = true
        statusMessage = null
        scope.launch {
            when (val res = passwordAuthClient.resetAdminPassword(trimmedToken, newPin)) {
                is PasswordAuthResult.Success -> {
                    isError = false
                    statusMessage = res.data
                    newPin = ""
                    confirmPin = ""
                    resetToken = ""
                }
                is PasswordAuthResult.Error -> {
                    isError = true
                    statusMessage = res.failure.message
                }
            }
            isBusy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.auth_forgot_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.auth_forgot_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (statusMessage != null) {
                    val accent = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = accent,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                if (!resetMode) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(160) },
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_label_email_userid)) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("forgot_email_input"),
                    )
                } else {
                    OutlinedTextField(
                        value = resetToken,
                        onValueChange = { resetToken = it.trim() },
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_reset_token_label)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_token_input"),
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it.filter(Char::isDigit).take(PasswordAuthValidator.MAX_PASSWORD_LEN) },
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_reset_new_pin_label)) },
                        visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPin = !showPin }) {
                                Icon(
                                    imageVector = if (showPin) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = stringResource(
                                        if (showPin) R.string.cd_hide_password else R.string.cd_show_password
                                    ),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_new_pin_input"),
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.filter(Char::isDigit).take(PasswordAuthValidator.MAX_PASSWORD_LEN) },
                        enabled = !isBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.auth_reset_confirm_pin_label)) },
                        visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_confirm_pin_input"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            resetMode = !resetMode
                            statusMessage = null
                        },
                        enabled = !isBusy,
                    ) {
                        Text(
                            text = stringResource(
                                if (resetMode) R.string.auth_forgot_back_to_email
                                else R.string.auth_forgot_have_token
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (resetMode) submitNewPin() else submitEmailRequest() },
                enabled = !isBusy,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("forgot_submit_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = when {
                        isBusy && !resetMode -> stringResource(R.string.auth_forgot_sending)
                        resetMode -> stringResource(R.string.auth_reset_save_cta)
                        else -> stringResource(R.string.auth_forgot_send_cta)
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
            ) {
                Text(stringResource(R.string.cd_close))
            }
        },
    )
}
