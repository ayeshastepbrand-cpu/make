package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.OAuthProfileHint
import com.example.auth.PasswordAuthClient
import com.example.auth.PasswordAuthResult
import com.example.auth.PasswordSession
import com.example.auth.onGoogleSignInClicked
import com.example.data.SampleDramaSeries
import com.example.ui.components.ForgotPasswordDialog
import com.example.ui.components.PasswordAuthCard
import com.example.ui.components.ShareBottomSheet
import com.example.ui.components.ShareRequest
import com.example.ui.components.SocialProofBadgeRow
import com.example.ui.components.VerifiedTestimonialsSection
import com.example.ui.components.VibeBrandMark
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class AuthStep {
    WELCOME,
    ACCOUNT,
}

private enum class AuthMode {
    SIGN_UP,
    SIGN_IN,
}

@Composable
fun AuthScreen(
    passwordAuthClient: PasswordAuthClient = remember { PasswordAuthClient() },
    onProfileHintReady: (OAuthProfileHint) -> Unit = {},
    onClearProfileHint: () -> Unit = {},
    onPasswordAuthSuccess: (PasswordSession) -> Unit = {},
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Created lazily on user tap so frame-1 startup never waits on Play Services binder setup.
    var credentialManager by remember(context) { mutableStateOf<CredentialManager?>(null) }

    var step by rememberSaveable { mutableStateOf(AuthStep.WELCOME) }
    var authMode by rememberSaveable { mutableStateOf(AuthMode.SIGN_UP) }
    var isAdminLoginContext by rememberSaveable { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var googleErrorMessage by remember { mutableStateOf<String?>(null) }
    var isPasswordLoading by remember { mutableStateOf(false) }
    var passwordErrorMessage by remember { mutableStateOf<String?>(null) }
    var passwordFieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var retryAfterSec by remember { mutableStateOf<Int?>(null) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var forgotInitialEmail by remember { mutableStateOf("") }
    var authJob by remember { mutableStateOf<Job?>(null) }

    val anyBusy = isGoogleLoading || isPasswordLoading

    fun clearAllErrors() {
        googleErrorMessage = null
        passwordErrorMessage = null
        passwordFieldErrors = emptyMap()
        retryAfterSec = null
    }

    fun shareApp() {
        showShareSheet = true
    }

    // Only opens the interactive Google account picker when explicitly tapped —
    // never auto-selects or rushes into a single account automatically.
    fun launchGoogleAuth() {
        if (anyBusy) return
        authJob?.cancel()
        clearAllErrors()
        isGoogleLoading = true
        val manager = credentialManager ?: CredentialManager.create(context).also {
            credentialManager = it
        }
        authJob = onGoogleSignInClicked(
            context = context,
            credentialManager = manager,
            scope = scope,
            onProfileHintReady = onProfileHintReady,
            onClearProfileHint = onClearProfileHint,
            onAuthSuccess = {
                isGoogleLoading = false
                onAuthSuccess()
            },
            onAuthError = { msg ->
                isGoogleLoading = false
                googleErrorMessage = msg
            },
            onAuthCancelled = {
                isGoogleLoading = false
            },
        )
    }

    fun submitRegister(displayName: String, email: String, password: String) {
        if (anyBusy) return
        clearAllErrors()
        isPasswordLoading = true
        scope.launch {
            when (val res = passwordAuthClient.register(displayName, email, password)) {
                is PasswordAuthResult.Success -> {
                    isPasswordLoading = false
                    onPasswordAuthSuccess(res.data)
                }
                is PasswordAuthResult.Error -> {
                    isPasswordLoading = false
                    passwordErrorMessage = res.failure.message
                    passwordFieldErrors = res.failure.fieldErrors
                    retryAfterSec = res.failure.retryAfterSec
                }
            }
        }
    }

    fun submitPasswordSignIn(email: String, password: String) {
        if (anyBusy) return
        clearAllErrors()
        isPasswordLoading = true
        scope.launch {
            when (val res = passwordAuthClient.login(email, password)) {
                is PasswordAuthResult.Success -> {
                    isPasswordLoading = false
                    onPasswordAuthSuccess(res.data)
                }
                is PasswordAuthResult.Error -> {
                    isPasswordLoading = false
                    passwordErrorMessage = res.failure.message
                    passwordFieldErrors = res.failure.fieldErrors
                    retryAfterSec = res.failure.retryAfterSec
                }
            }
        }
    }

    BackHandler(enabled = step == AuthStep.ACCOUNT) {
        if (!anyBusy) {
            clearAllErrors()
            isAdminLoginContext = false
            step = AuthStep.WELCOME
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (targetState == AuthStep.ACCOUNT) {
                    (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 4 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 4 } + fadeOut())
                }
            },
            label = "auth_step_transition",
        ) { currentStep ->
            when (currentStep) {
                AuthStep.WELCOME -> WelcomeFrontPage(
                    isGoogleLoading = isGoogleLoading,
                    googleErrorMessage = googleErrorMessage,
                    onContinueWithGoogle = ::launchGoogleAuth,
                    onCreateAccountClick = {
                        clearAllErrors()
                        isAdminLoginContext = false
                        authMode = AuthMode.SIGN_UP
                        step = AuthStep.ACCOUNT
                    },
                    onSignInClick = {
                        clearAllErrors()
                        isAdminLoginContext = false
                        authMode = AuthMode.SIGN_IN
                        step = AuthStep.ACCOUNT
                    },
                    onAdminLoginClick = {
                        clearAllErrors()
                        isAdminLoginContext = true
                        authMode = AuthMode.SIGN_IN
                        step = AuthStep.ACCOUNT
                    },
                    onShareApp = ::shareApp,
                )

                AuthStep.ACCOUNT -> AccountAuthPage(
                    authMode = authMode,
                    isAdminLoginContext = isAdminLoginContext,
                    isBackendConfigured = passwordAuthClient.isConfigured,
                    isGoogleLoading = isGoogleLoading,
                    isPasswordLoading = isPasswordLoading,
                    googleErrorMessage = googleErrorMessage,
                    passwordErrorMessage = passwordErrorMessage,
                    passwordFieldErrors = passwordFieldErrors,
                    retryAfterSec = retryAfterSec,
                    onSelectMode = { mode ->
                        clearAllErrors()
                        if (mode == AuthMode.SIGN_UP) isAdminLoginContext = false
                        authMode = mode
                    },
                    onSubmitRegister = ::submitRegister,
                    onSubmitPasswordSignIn = ::submitPasswordSignIn,
                    onClearPasswordError = {
                        passwordErrorMessage = null
                        passwordFieldErrors = emptyMap()
                    },
                    onContinueWithGoogle = ::launchGoogleAuth,
                    onForgotPasswordClick = { email ->
                        forgotInitialEmail = email.ifBlank {
                            if (isAdminLoginContext) com.example.data.BOOTSTRAP_ADMIN_EMAIL else ""
                        }
                        showForgotDialog = true
                    },
                    onShareApp = ::shareApp,
                    onBack = {
                        if (!anyBusy) {
                            clearAllErrors()
                            isAdminLoginContext = false
                            step = AuthStep.WELCOME
                        }
                    },
                )
            }
        }
    }

    if (showForgotDialog) {
        ForgotPasswordDialog(
            initialEmail = forgotInitialEmail,
            passwordAuthClient = passwordAuthClient,
            onDismiss = { showForgotDialog = false },
        )
    }

    if (showShareSheet) {
        val appTitle = stringResource(R.string.app_name)
        val message = stringResource(R.string.default_share_message)
        val url = stringResource(R.string.default_promo_url)
        ShareBottomSheet(
            request = ShareRequest(
                title = stringResource(R.string.welcome_share_title),
                subject = appTitle,
                text = "$message\n$url",
                copyText = url,
            ),
            onDismiss = { showShareSheet = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeFrontPage(
    isGoogleLoading: Boolean,
    googleErrorMessage: String?,
    onContinueWithGoogle: () -> Unit,
    onCreateAccountClick: () -> Unit,
    onSignInClick: () -> Unit,
    onAdminLoginClick: () -> Unit,
    onShareApp: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // 2x2 showcase collage of the 4 AI-cast MakeMyTV stories behind the scrim
        StoryPosterBackdropMosaic(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .align(Alignment.TopCenter),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                            0.36f to MaterialTheme.colorScheme.background.copy(alpha = 0.32f),
                            0.60f to MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                            0.74f to MaterialTheme.colorScheme.background,
                            1.0f to MaterialTheme.colorScheme.background,
                        )
                    )
                )
        )

        val landingScrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(landingScrollState)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VibeBrandMark(size = 50.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.auth_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(18.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AuthFeaturePill(Icons.Filled.PlayCircle, stringResource(R.string.auth_feature_reels))
                    AuthFeaturePill(Icons.Filled.LiveTv, stringResource(R.string.auth_feature_live))
                    AuthFeaturePill(Icons.Filled.Bolt, stringResource(R.string.auth_feature_direct))
                }

                Spacer(Modifier.height(14.dp))

                SocialProofBadgeRow()

                Spacer(Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.social_proof_trust_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(16.dp))

                VerifiedTestimonialsSection(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    showHeading = true,
                )

                Spacer(Modifier.height(22.dp))

                if (googleErrorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = googleErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Button(
                    onClick = onContinueWithGoogle,
                    enabled = !isGoogleLoading,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("welcome_google_sign_in_button"),
                ) {
                    if (isGoogleLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.auth_signup_google),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.auth_gmail_verified_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onSignInClick,
                    enabled = !isGoogleLoading,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("welcome_sign_in_button"),
                ) {
                    Text(
                        text = stringResource(R.string.auth_use_userid_pin),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Spacer(Modifier.height(4.dp))

                TextButton(
                    onClick = onCreateAccountClick,
                    enabled = !isGoogleLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("welcome_create_account_button"),
                ) {
                    Text(
                        text = stringResource(R.string.auth_new_here_signup),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Spacer(Modifier.height(6.dp))

                Surface(
                    onClick = onAdminLoginClick,
                    enabled = !isGoogleLoading,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("welcome_admin_login_button"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.auth_admin_login_button),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        Surface(
            onClick = onShareApp,
            color = Color.Black.copy(alpha = 0.56f),
            contentColor = Color.White,
            shape = CircleShape,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .minimumInteractiveComponentSize()
                .testTag("welcome_share_app_button"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.action_share_app),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        com.example.ui.components.ScreenVerticalScrollbar(
            scrollState = landingScrollState,
            topPadding = 72.dp,
            bottomPadding = 40.dp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .statusBarsPadding()
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun AccountAuthPage(
    authMode: AuthMode,
    isAdminLoginContext: Boolean,
    isBackendConfigured: Boolean,
    isGoogleLoading: Boolean,
    isPasswordLoading: Boolean,
    googleErrorMessage: String?,
    passwordErrorMessage: String?,
    passwordFieldErrors: Map<String, String>,
    retryAfterSec: Int?,
    onSelectMode: (AuthMode) -> Unit,
    onSubmitRegister: (String, String, String) -> Unit,
    onSubmitPasswordSignIn: (String, String) -> Unit,
    onClearPasswordError: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onForgotPasswordClick: (String) -> Unit,
    onShareApp: () -> Unit,
    onBack: () -> Unit,
) {
    val isSignUp = authMode == AuthMode.SIGN_UP
    val isLoading = isGoogleLoading || isPasswordLoading

    Box(modifier = Modifier.fillMaxSize()) {
        val authBackdropContext = LocalContext.current
        val authBackdropReq = remember(authBackdropContext) {
            ImageRequest.Builder(authBackdropContext)
                .data(R.drawable.img_auth_backdrop_1797602277891)
                .size(720, 1280)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = authBackdropReq,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                            1.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("auth_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                VibeBrandMark(size = 30.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    IconButton(
                        onClick = onShareApp,
                        modifier = Modifier.testTag("auth_share_app_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.cd_share_app),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            val formScrollState = rememberScrollState()
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(formScrollState)
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!isAdminLoginContext) {
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                AuthMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = authMode == mode,
                                        onClick = { onSelectMode(mode) },
                                        enabled = !isLoading,
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = AuthMode.entries.size,
                                        ),
                                        modifier = Modifier.testTag(
                                            if (mode == AuthMode.SIGN_UP) "auth_mode_signup" else "auth_mode_signin"
                                        ),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (mode == AuthMode.SIGN_UP) R.string.auth_tab_sign_up
                                                else R.string.auth_tab_sign_in
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(24.dp))
                        }

                        if (isAdminLoginContext) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(100.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.auth_admin_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        Text(
                            text = stringResource(
                                when {
                                    isAdminLoginContext -> R.string.auth_admin_title
                                    isSignUp -> R.string.auth_signup_title
                                    else -> R.string.auth_signin_title
                                }
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = stringResource(
                                when {
                                    isAdminLoginContext -> R.string.auth_admin_subtitle
                                    isSignUp -> R.string.auth_signup_subtitle
                                    else -> R.string.auth_signin_subtitle
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(Modifier.height(14.dp))

                        SocialProofBadgeRow(centered = true)

                        Spacer(Modifier.height(18.dp))

                        if (!isAdminLoginContext) {
                            if (googleErrorMessage != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = googleErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                            }

                            Button(
                                onClick = onContinueWithGoogle,
                                enabled = !isLoading,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("google_sign_in_button"),
                            ) {
                                if (isGoogleLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.5.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.AccountCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(
                                            if (isSignUp) R.string.auth_signup_google else R.string.auth_signin_google
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.auth_gmail_verified_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Spacer(Modifier.height(20.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                Text(
                                    text = stringResource(R.string.auth_or_divider),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }

                            Spacer(Modifier.height(16.dp))
                        }

                        PasswordAuthCard(
                            isSignUp = isSignUp,
                            isBackendConfigured = isBackendConfigured,
                            isBusy = isPasswordLoading,
                            serverError = passwordErrorMessage,
                            serverFieldErrors = passwordFieldErrors,
                            retryAfterSec = retryAfterSec,
                            onSubmitRegister = onSubmitRegister,
                            onSubmitSignIn = onSubmitPasswordSignIn,
                            onClearError = onClearPasswordError,
                            initialEmail = if (isAdminLoginContext) com.example.data.BOOTSTRAP_ADMIN_EMAIL else "",
                            onForgotPasswordClick = onForgotPasswordClick,
                        )

                        if (!isAdminLoginContext) {
                            Spacer(Modifier.height(10.dp))

                            TextButton(
                                onClick = {
                                    onSelectMode(if (isSignUp) AuthMode.SIGN_IN else AuthMode.SIGN_UP)
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("auth_switch_mode_button"),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isSignUp) R.string.auth_already_have_account
                                        else R.string.auth_new_here_signup
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
                }

                com.example.ui.components.ScreenVerticalScrollbar(
                    scrollState = formScrollState,
                    topPadding = 16.dp,
                    bottomPadding = 88.dp,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

@Composable
private fun StoryPosterBackdropMosaic(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MosaicTile(
                resId = R.drawable.img_story_ishq_1797607248054,
                biasY = SampleDramaSeries.posterBiasYFor(SampleDramaSeries.ID_ISHQ_EXPRESS),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            MosaicTile(
                resId = R.drawable.img_story_raaz_1797607250962,
                biasY = SampleDramaSeries.posterBiasYFor(SampleDramaSeries.ID_RAAT_RAAZ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MosaicTile(
                resId = R.drawable.img_story_shahi_1797607252835,
                biasY = SampleDramaSeries.posterBiasYFor(SampleDramaSeries.ID_SHAHI_KARZ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            MosaicTile(
                resId = R.drawable.img_story_signal_1797607250166,
                biasY = SampleDramaSeries.posterBiasYFor(SampleDramaSeries.ID_KALA_SIGNAL),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun MosaicTile(
    @DrawableRes resId: Int,
    biasY: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(context, resId) {
        ImageRequest.Builder(context)
            .data(resId)
            .size(540, 720)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0f, biasY),
        modifier = modifier.clip(RoundedCornerShape(14.dp)),
    )
}

@Composable
private fun AuthFeaturePill(icon: ImageVector, label: String) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shape = RoundedCornerShape(100.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
