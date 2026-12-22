package com.example.auth

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * In-memory authenticated session returned by the MakeMyTV stream-proxy backend.
 * The opaque bearer token is never persisted to disk or SharedPreferences.
 */
data class PasswordSession(
    val uid: String,
    val displayName: String,
    val email: String,
    val token: String,
    val expiresInSec: Int,
    val role: String = "user",
    val authMethod: String = "password",
)

data class AdminOtpChallenge(
    val challenge: String,
    val expiresInSec: Int,
    val message: String,
)

data class PasswordPolicyResult(
    val valid: Boolean,
    val score: Int,
    val isDigitsAndLengthValid: Boolean,
)

data class PasswordAuthFailure(
    val message: String,
    val fieldErrors: Map<String, String> = emptyMap(),
    val retryAfterSec: Int? = null,
    val code: String? = null,
)

sealed interface PasswordAuthResult<out T> {
    data class Success<T>(val data: T) : PasswordAuthResult<T>
    data class Error(val failure: PasswordAuthFailure) : PasswordAuthResult<Nothing>
}

object PasswordAuthValidator {
    const val MIN_PASSWORD_LEN = 6
    const val MAX_PASSWORD_LEN = 8
    private const val MIN_NAME_LEN = 2
    private const val MAX_NAME_LEN = 80
    private const val MAX_EMAIL_LEN = 160

    private val EMAIL_REGEX = Regex(
        """^[^\s@<>()\[\]\\,;:"]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$"""
    )
    private val NUMERIC_PIN_REGEX = Regex("""^\d{6,8}$""")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase(Locale.US)

    fun isValidEmail(raw: String): Boolean {
        val normalized = normalizeEmail(raw)
        return normalized.isNotEmpty() &&
            normalized.length <= MAX_EMAIL_LEN &&
            EMAIL_REGEX.matches(normalized)
    }

    fun isValidDisplayName(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.length in MIN_NAME_LEN..MAX_NAME_LEN &&
            trimmed.none { it.code < 0x20 || it.code == 0x7F }
    }

    fun isValidPinFormat(password: String): Boolean = NUMERIC_PIN_REGEX.matches(password)

    fun evaluatePassword(password: String, @Suppress("UNUSED_PARAMETER") email: String = ""): PasswordPolicyResult {
        val isDigitsAndLengthValid = NUMERIC_PIN_REGEX.matches(password)
        val score = when {
            !isDigitsAndLengthValid -> 0
            password.length == MAX_PASSWORD_LEN -> 4
            password.length == 7 -> 3
            else -> 2
        }
        return PasswordPolicyResult(
            valid = isDigitsAndLengthValid,
            score = score,
            isDigitsAndLengthValid = isDigitsAndLengthValid,
        )
    }
}

/**
 * Client for the MakeMyTV stream-proxy email/password authentication endpoints.
 * Uses scrypt-backed server verification, HMAC-bound CSRF tokens, and in-memory bearer sessions.
 */
class PasswordAuthClient(
    rawBaseUrl: String = BuildConfig.AUTH_BASE_URL,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val baseUrl: String? = sanitizeBaseUrl(rawBaseUrl) ?: DEFAULT_AUTH_BASE_URL
    val isConfigured: Boolean get() = baseUrl != null

    companion object {
        // Public frontend/serverless origin used when AUTH_BASE_URL is not overridden in AI Studio Secrets.
        private const val DEFAULT_AUTH_BASE_URL = "https://makemytvapp.netlify.app"
    }

    @Volatile
    private var cachedCsrfToken: String? = null

    @Volatile
    private var cachedCsrfCookie: String? = null

    private fun sanitizeBaseUrl(raw: String): String? {
        val cleaned = raw.trim().trim('"').trim('\'').trimEnd('/')
        if (cleaned.isEmpty()) return null
        return try {
            val uri = URI(cleaned)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val isLocalDebug = BuildConfig.DEBUG && (host == "10.0.2.2" || host == "127.0.0.1" || host == "localhost")
            if (scheme == "https" || (scheme == "http" && isLocalDebug)) {
                cleaned
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchCsrfTokenSync(forceRefresh: Boolean): Pair<String, String> {
        val existingToken = cachedCsrfToken
        val existingCookie = cachedCsrfCookie
        if (!forceRefresh && !existingToken.isNullOrBlank() && !existingCookie.isNullOrBlank()) {
            return existingToken to existingCookie
        }
        val root = baseUrl ?: throw IllegalStateException("Auth backend URL is not configured.")
        val request = Request.Builder()
            .url("$root/api/auth/csrf")
            .get()
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching { JSONObject(bodyStr).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Could not obtain security token."
                throw IOException(msg)
            }
            val token = JSONObject(bodyStr).optString("csrfToken")
            val cookiePair = response.headers("Set-Cookie")
                .firstOrNull { it.startsWith("makemytv_csrf=") }
                ?.substringBefore(';')
                .orEmpty()
            if (token.isBlank() || cookiePair.isBlank()) {
                throw IOException("Invalid CSRF token response from server.")
            }
            cachedCsrfToken = token
            cachedCsrfCookie = cookiePair
            return token to cookiePair
        }
    }

    private fun postJsonWithCsrfSync(
        path: String,
        payload: JSONObject,
        bearerToken: String? = null,
        allowRetry: Boolean = true,
    ): PasswordAuthResult<JSONObject> {
        val root = baseUrl ?: return PasswordAuthResult.Error(
            PasswordAuthFailure("Email/password backend URL is not configured yet.")
        )
        val (csrfToken, csrfCookie) = try {
            fetchCsrfTokenSync(forceRefresh = false)
        } catch (e: IOException) {
            return PasswordAuthResult.Error(
                PasswordAuthFailure(e.message ?: "Could not connect to the authentication server.")
            )
        }

        val builder = Request.Builder()
            .url("$root$path")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("Cookie", csrfCookie)
            .header("X-CSRF-Token", csrfToken)
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }

        return client.newCall(builder.build()).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            val code = json.optString("code").takeIf { it.isNotBlank() }

            if (
                response.code == 403 &&
                allowRetry &&
                (code == "CSRF_MISSING" || code == "CSRF_INVALID" || code == "CSRF_MISMATCH")
            ) {
                cachedCsrfToken = null
                cachedCsrfCookie = null
                fetchCsrfTokenSync(forceRefresh = true)
                return postJsonWithCsrfSync(path, payload, bearerToken, allowRetry = false)
            }

            if (response.isSuccessful) {
                return PasswordAuthResult.Success(json)
            }

            val fieldErrors = buildMap {
                val fe = json.optJSONObject("fieldErrors")
                if (fe != null) {
                    val keys = fe.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = fe.optString(k)
                        if (v.isNotBlank()) put(k, v)
                    }
                }
            }
            val retryAfter = response.header("Retry-After")?.toIntOrNull()?.takeIf { it > 0 }
            val message = json.optString("error").takeIf { it.isNotBlank() }
                ?: "Authentication failed (${response.code}). Please try again."
            PasswordAuthResult.Error(
                PasswordAuthFailure(
                    message = message,
                    fieldErrors = fieldErrors,
                    retryAfterSec = retryAfter,
                    code = code,
                )
            )
        }
    }

    private fun parseSession(json: JSONObject): PasswordSession? {
        val token = json.optString("token").takeIf { it.isNotBlank() } ?: return null
        val userObj = json.optJSONObject("user") ?: return null
        val uid = userObj.optString("uid").takeIf { it.isNotBlank() } ?: return null
        val email = userObj.optString("email").takeIf { it.isNotBlank() } ?: return null
        val name = userObj.optString("displayName").takeIf { it.isNotBlank() } ?: email.substringBefore('@')
        val expiresIn = json.optInt("expiresInSec", 7200)
        val role = userObj.optString("role").takeIf { it.isNotBlank() } ?: "user"
        val authMethod = userObj.optString("authMethod").takeIf { it.isNotBlank() } ?: "password"
        return PasswordSession(
            uid = uid,
            displayName = name,
            email = email,
            token = token,
            expiresInSec = expiresIn,
            role = role,
            authMethod = authMethod,
        )
    }

    suspend fun register(
        displayName: String,
        email: String,
        password: String,
    ): PasswordAuthResult<PasswordSession> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("displayName", displayName.trim())
                .put("email", PasswordAuthValidator.normalizeEmail(email))
                .put("password", password)
            when (val res = postJsonWithCsrfSync("/api/auth/register", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val session = parseSession(res.data)
                    if (session != null) {
                        PasswordAuthResult.Success(session)
                    } else {
                        PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected response while creating account.")
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not create account right now.")
            )
        }
    }

    suspend fun login(
        email: String,
        password: String,
    ): PasswordAuthResult<PasswordSession> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
                .put("password", password)
            when (val res = postJsonWithCsrfSync("/api/auth/login", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val session = parseSession(res.data)
                    if (session != null) {
                        PasswordAuthResult.Success(session)
                    } else {
                        PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected response while signing in.")
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not sign in right now.")
            )
        }
    }

    private fun postPublicJsonSync(
        path: String,
        payload: JSONObject,
    ): PasswordAuthResult<JSONObject> {
        val root = baseUrl ?: return PasswordAuthResult.Error(
            PasswordAuthFailure("Email/password backend URL is not configured yet.")
        )
        val request = Request.Builder()
            .url("$root$path")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()
        return client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: JSONObject()
            if (response.isSuccessful) {
                PasswordAuthResult.Success(json)
            } else {
                val retryAfter = response.header("Retry-After")?.toIntOrNull()?.takeIf { it > 0 }
                val message = json.optString("error").takeIf { it.isNotBlank() && it != "Not found." }
                    ?: when (response.code) {
                        401 -> "The server at $root returned 401 Unauthorized. Check that AUTH_BASE_URL points to your deployed OTP backend URL with public access enabled."
                        404 -> if (path.contains("/otp/")) {
                            "Email OTP backend ($path) is not deployed on $root yet (404). Push/deploy the latest files (netlify.toml and netlify/functions/) to Netlify, add SMTP_USER, SMTP_PASS (16-char Google App Password), and RESET_TOKEN_SECRET in Netlify Environment Variables, then redeploy."
                        } else {
                            "The route ($path) was not found (404) on $root. Redeploy the latest backend files and verify AUTH_BASE_URL in AI Studio Secrets."
                        }
                        else -> "Request failed (${response.code}). Please try again."
                    }
                PasswordAuthResult.Error(
                    PasswordAuthFailure(message = message, retryAfterSec = retryAfter)
                )
            }
        }
    }

    suspend fun requestAdminPasswordReset(email: String): PasswordAuthResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
            when (val res = postPublicJsonSync("/api/admin/forgot-password", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val message = res.data.optString("message").takeIf { it.isNotBlank() }
                        ?: "If this admin email is registered, a reset link has been sent. Please check your email."
                    PasswordAuthResult.Success(message)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not request reset link right now.")
            )
        }
    }

    suspend fun resetAdminPassword(token: String, newPin: String): PasswordAuthResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("token", token.trim())
                .put("newPin", newPin)
            when (val res = postPublicJsonSync("/api/admin/reset-password", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val message = res.data.optString("message").takeIf { it.isNotBlank() }
                        ?: "Your new PIN has been saved. You can sign in now."
                    PasswordAuthResult.Success(message)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not reset PIN right now.")
            )
        }
    }

    suspend fun requestAdminOtp(email: String): PasswordAuthResult<AdminOtpChallenge> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
            when (val res = postPublicJsonSync("/api/admin/otp/request", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val challenge = res.data.optString("challenge").takeIf { it.isNotBlank() }
                        ?: return@withContext PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected OTP response from server.")
                        )
                    val expiresInSec = res.data.optInt("expiresInSec", 600)
                    val message = res.data.optString("message").takeIf { it.isNotBlank() }
                        ?: "If this email is authorized for Admin access, a 6-digit OTP has been sent."
                    PasswordAuthResult.Success(AdminOtpChallenge(challenge, expiresInSec, message))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not send Email OTP right now.")
            )
        }
    }

    suspend fun verifyAdminOtp(
        email: String,
        otp: String,
        challenge: String,
    ): PasswordAuthResult<PasswordSession> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
                .put("otp", otp.trim())
                .put("challenge", challenge.trim())
            when (val res = postPublicJsonSync("/api/admin/otp/verify", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val session = parseSession(res.data)
                    if (session != null) {
                        PasswordAuthResult.Success(session)
                    } else {
                        PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected response while verifying OTP.")
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not verify OTP right now.")
            )
        }
    }

    suspend fun requestUserOtp(email: String): PasswordAuthResult<AdminOtpChallenge> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
            when (val res = postPublicJsonSync("/api/auth/otp/request", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val challenge = res.data.optString("challenge").takeIf { it.isNotBlank() }
                        ?: return@withContext PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected OTP response from server.")
                        )
                    val expiresInSec = res.data.optInt("expiresInSec", 600)
                    val message = res.data.optString("message").takeIf { it.isNotBlank() }
                        ?: "A 6-digit OTP code has been sent to your email."
                    PasswordAuthResult.Success(AdminOtpChallenge(challenge, expiresInSec, message))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not send Email OTP right now.")
            )
        }
    }

    suspend fun verifyUserOtp(
        email: String,
        otp: String,
        challenge: String,
    ): PasswordAuthResult<PasswordSession> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("email", PasswordAuthValidator.normalizeEmail(email))
                .put("otp", otp.trim())
                .put("challenge", challenge.trim())
            when (val res = postPublicJsonSync("/api/auth/otp/verify", payload)) {
                is PasswordAuthResult.Error -> res
                is PasswordAuthResult.Success -> {
                    val session = parseSession(res.data)
                    if (session != null) {
                        PasswordAuthResult.Success(session)
                    } else {
                        PasswordAuthResult.Error(
                            PasswordAuthFailure("Unexpected response while verifying OTP.")
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PasswordAuthResult.Error(
                PasswordAuthFailure("Network error. Check your internet connection and server URL.")
            )
        } catch (e: Exception) {
            PasswordAuthResult.Error(
                PasswordAuthFailure(e.localizedMessage ?: "Could not verify OTP right now.")
            )
        }
    }

    suspend fun logout(
        bearerToken: String,
        isOtpAdminSession: Boolean = false,
        isUserOtpSession: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured && bearerToken.isNotBlank()) {
                val otpLogoutPath = when {
                    isOtpAdminSession -> "/api/admin/otp/logout"
                    isUserOtpSession -> "/api/auth/otp/logout"
                    else -> null
                }
                if (otpLogoutPath != null) {
                    val root = baseUrl ?: return@withContext
                    val request = Request.Builder()
                        .url("$root$otpLogoutPath")
                        .post("{}".toRequestBody(jsonMediaType))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer $bearerToken")
                        .build()
                    client.newCall(request).execute().close()
                } else {
                    postJsonWithCsrfSync("/api/auth/logout", JSONObject(), bearerToken = bearerToken)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Clear local in-memory session even if network logout fails.
        } finally {
            cachedCsrfToken = null
            cachedCsrfCookie = null
        }
    }
}
