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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import com.example.R
import com.example.auth.PasswordAuthValidator

/**
 * Email OTP-only login card for MakeMyTV Admin Control Center.
 * Requests a 6-digit single-use code via email and verifies it against the signed challenge.
 */
@Composable
fun AdminOtpLoginCard(
    initialEmail: String,
    isBackendConfigured: Boolean,
    isBusy: Boolean,
    otpSent: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onRequestOtp: (email: String) -> Unit,
    onVerifyOtp: (email: String, otp: String) -> Unit,
    onChangeEmail: () -> Unit,
    onClearError: () -> Unit,
    @StringRes emailLabelRes: Int = R.string.auth_admin_otp_email_label,
    invalidEmailMessage: String = "Enter a valid admin email address.",
    tagPrefix: String = "admin_otp",
) {
    var email by rememberSaveable(initialEmail, tagPrefix) { mutableStateOf(initialEmail) }
    var otpCode by rememberSaveable(tagPrefix) { mutableStateOf("") }
    var localError by rememberSaveable(tagPrefix) { mutableStateOf<String?>(null) }

    val displayError = localError ?: errorMessage

    fun submitEmailRequest() {
        val cleaned = PasswordAuthValidator.normalizeEmail(email)
        if (!PasswordAuthValidator.isValidEmail(cleaned)) {
            localError = invalidEmailMessage
            return
        }
        localError = null
        onClearError()
        onRequestOtp(cleaned)
    }

    fun submitOtpVerify() {
        val digits = otpCode.filter { it.isDigit() }.take(6)
        if (digits.length != 6) {
            localError = "Enter the 6-digit OTP code from your email."
            return
        }
        localError = null
        onClearError()
        onVerifyOtp(PasswordAuthValidator.normalizeEmail(email), digits)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!isBackendConfigured) {
            Surface(
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.auth_admin_otp_backend_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (displayError != null) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.48f)),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = displayError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (statusMessage != null && displayError == null) {
            Surface(
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.42f)),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (!otpSent) {
            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    localError = null
                    onClearError()
                },
                enabled = !isBusy,
                singleLine = true,
                label = { Text(stringResource(emailLabelRes)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Email,
                        contentDescription = null,
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submitEmailRequest() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${tagPrefix}_email_input"),
            )

            Button(
                onClick = ::submitEmailRequest,
                enabled = !isBusy && isBackendConfigured,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("${tagPrefix}_send_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.auth_admin_otp_send_button),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            OutlinedTextField(
                value = otpCode,
                onValueChange = { raw ->
                    otpCode = raw.filter { it.isDigit() }.take(6)
                    localError = null
                    onClearError()
                },
                enabled = !isBusy,
                singleLine = true,
                label = { Text(stringResource(R.string.auth_admin_otp_code_label)) },
                placeholder = { Text("000000") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                    )
                },
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    letterSpacing = 6.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submitOtpVerify() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${tagPrefix}_code_input"),
            )

            Button(
                onClick = ::submitOtpVerify,
                enabled = !isBusy && otpCode.length == 6,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("${tagPrefix}_verify_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.auth_admin_otp_verify_button),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        otpCode = ""
                        localError = null
                        onClearError()
                        onChangeEmail()
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${tagPrefix}_change_email_button"),
                ) {
                    Text(
                        text = stringResource(R.string.auth_admin_otp_change_email),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.width(8.dp))

                TextButton(
                    onClick = {
                        otpCode = ""
                        submitEmailRequest()
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${tagPrefix}_resend_button"),
                ) {
                    Text(
                        text = stringResource(R.string.auth_admin_otp_resend_button),
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
