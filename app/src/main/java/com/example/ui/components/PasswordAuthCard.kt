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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.example.auth.PasswordAuthValidator
import kotlinx.coroutines.delay

@Composable
fun PasswordAuthCard(
    isSignUp: Boolean,
    isBackendConfigured: Boolean,
    isBusy: Boolean,
    serverError: String?,
    serverFieldErrors: Map<String, String>,
    retryAfterSec: Int?,
    onSubmitRegister: (displayName: String, email: String, password: String) -> Unit,
    onSubmitSignIn: (email: String, password: String) -> Unit,
    onClearError: () -> Unit,
    initialEmail: String = "",
    onForgotPasswordClick: ((currentEmail: String) -> Unit)? = null,
) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable(initialEmail) { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }

    var localNameError by remember { mutableStateOf<String?>(null) }
    var localEmailError by remember { mutableStateOf<String?>(null) }
    var localPasswordError by remember { mutableStateOf<String?>(null) }
    var localConfirmError by remember { mutableStateOf<String?>(null) }
    var countdown by remember(retryAfterSec) { mutableIntStateOf(retryAfterSec ?: 0) }

    LaunchedEffect(retryAfterSec) {
        countdown = retryAfterSec ?: 0
        while (countdown > 0) {
            delay(1000L)
            countdown -= 1
        }
    }

    LaunchedEffect(isSignUp) {
        localNameError = null
        localEmailError = null
        localPasswordError = null
        localConfirmError = null
        confirmPassword = ""
    }

    val policy = remember(password, email) {
        PasswordAuthValidator.evaluatePassword(password, email)
    }

    val nameError = localNameError ?: serverFieldErrors["displayName"]
    val emailError = localEmailError ?: serverFieldErrors["email"]
    val passwordError = localPasswordError ?: serverFieldErrors["password"]

    val invalidNameMsg = stringResource(R.string.auth_err_invalid_name)
    val invalidEmailMsg = stringResource(R.string.auth_err_invalid_email)
    val weakPasswordMsg = stringResource(R.string.auth_err_weak_password)
    val emptyPasswordMsg = stringResource(R.string.auth_err_empty_password)
    val mismatchMsg = stringResource(R.string.auth_err_password_mismatch)

    fun handleSubmit() {
        localNameError = null
        localEmailError = null
        localPasswordError = null
        localConfirmError = null
        onClearError()

        var valid = true
        if (isSignUp && !PasswordAuthValidator.isValidDisplayName(displayName)) {
            localNameError = invalidNameMsg
            valid = false
        }
        if (!PasswordAuthValidator.isValidEmail(email)) {
            localEmailError = invalidEmailMsg
            valid = false
        }
        if (isSignUp) {
            if (!policy.valid) {
                localPasswordError = weakPasswordMsg
                valid = false
            }
            if (password != confirmPassword) {
                localConfirmError = mismatchMsg
                valid = false
            }
        } else if (!PasswordAuthValidator.isValidPinFormat(password)) {
            localPasswordError = emptyPasswordMsg
            valid = false
        }
        if (!valid) return

        if (isSignUp) {
            onSubmitRegister(displayName.trim(), email.trim(), password)
        } else {
            onSubmitSignIn(email.trim(), password)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(
                if (isSignUp) R.string.auth_password_section_signup
                else R.string.auth_password_section_signin
            ),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (serverError != null) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = serverError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (isSignUp) {
            OutlinedTextField(
                value = displayName,
                onValueChange = {
                    displayName = it.take(80)
                    localNameError = null
                    onClearError()
                },
                enabled = !isBusy,
                singleLine = true,
                label = { Text(stringResource(R.string.auth_label_full_name)) },
                isError = nameError != null,
                supportingText = nameError?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_name_input"),
            )
        }

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it.take(160)
                localEmailError = null
                onClearError()
            },
            enabled = !isBusy,
            singleLine = true,
            label = { Text(stringResource(R.string.auth_label_email_userid)) },
            placeholder = { Text(stringResource(R.string.auth_placeholder_email)) },
            isError = emailError != null,
            supportingText = emailError?.let { msg -> { Text(msg) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auth_email_input"),
        )

        OutlinedTextField(
            value = password,
            onValueChange = { input ->
                password = input.filter(Char::isDigit).take(PasswordAuthValidator.MAX_PASSWORD_LEN)
                localPasswordError = null
                onClearError()
            },
            enabled = !isBusy,
            singleLine = true,
            label = { Text(stringResource(R.string.auth_label_password)) },
            placeholder = { Text(stringResource(R.string.auth_placeholder_pin)) },
            isError = passwordError != null,
            supportingText = passwordError?.let { msg -> { Text(msg) } },
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(
                    onClick = { showPassword = !showPassword },
                    modifier = Modifier.testTag("auth_toggle_password"),
                ) {
                    Icon(
                        imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (showPassword) R.string.cd_hide_password else R.string.cd_show_password
                        ),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = if (isSignUp) ImeAction.Next else ImeAction.Done,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auth_password_input"),
        )

        if (!isSignUp && onForgotPasswordClick != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { onForgotPasswordClick(email.trim()) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("auth_forgot_password_button"),
                ) {
                    Text(
                        text = stringResource(R.string.auth_forgot_password_link),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        if (isSignUp) {
            RuleItem(
                label = stringResource(R.string.auth_rule_pin_digits),
                met = policy.isDigitsAndLengthValid,
            )

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { input ->
                    confirmPassword = input.filter(Char::isDigit).take(PasswordAuthValidator.MAX_PASSWORD_LEN)
                    localConfirmError = null
                },
                enabled = !isBusy,
                singleLine = true,
                label = { Text(stringResource(R.string.auth_label_confirm_password)) },
                placeholder = { Text(stringResource(R.string.auth_placeholder_pin)) },
                isError = localConfirmError != null,
                supportingText = localConfirmError?.let { msg -> { Text(msg) } },
                visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { showConfirm = !showConfirm },
                        modifier = Modifier.testTag("auth_toggle_confirm_password"),
                    ) {
                        Icon(
                            imageVector = if (showConfirm) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (showConfirm) R.string.cd_hide_password else R.string.cd_show_password
                            ),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_confirm_password_input"),
            )
        }

        Button(
            onClick = ::handleSubmit,
            enabled = isBackendConfigured && !isBusy && countdown <= 0,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("auth_password_submit_button"),
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.5.dp,
                )
                Spacer(Modifier.width(10.dp))
            }
            val label = when {
                countdown > 0 -> stringResource(R.string.auth_retry_countdown, countdown)
                isSignUp -> stringResource(R.string.auth_password_submit_signup)
                else -> stringResource(R.string.auth_password_submit_signin)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun RuleItem(
    label: String,
    met: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = if (met) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = if (met) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}
