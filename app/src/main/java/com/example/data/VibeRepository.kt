package com.example.data

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.auth.OAuthProfileHint
import com.example.auth.resolvedEmail
import com.example.auth.resolvedExplicitDisplayName
import com.example.auth.resolvedPhotoUrl
import com.example.player.MAX_MID_ROLL_INTERVAL_SEC
import com.example.player.MIN_MID_ROLL_INTERVAL_SEC
import com.example.player.StreamProxyClient
import com.example.player.VideoAdSupport
import com.example.util.UrlSecurity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

data class UserProfileSyncResult(
    val profile: UserProfile,
    val isNewAccount: Boolean,
)

class VibeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google first.")

    private fun isCurrentUserBootstrapAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return isBootstrapAdminEmail(user.resolvedEmail()) && user.isEmailVerified
    }

    private fun sanitizeDocId(raw: String, prefix: String = "item"): String {
        val clean = raw.replace(Regex("""[^a-zA-Z0-9_\-]"""), "_")
        if (clean.length in 1..120 && clean.matches(Regex("""^[a-zA-Z0-9_\-]+$"""))) {
            return clean
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        return "${prefix}_$hex"
    }

    private fun cleanOptionalString(raw: String?, maxLen: Int): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.take(maxLen)

    private fun cleanOptionalUrl(raw: String?, maxLen: Int): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalized = UrlSecurity.normalizeHttpUrl(trimmed)
        return if (UrlSecurity.isSyntacticallySafeHttpUrl(normalized, maxLen)) normalized else null
    }

    // --- User Profile & Admin Status ---

    fun observeUserProfile(uid: String): Flow<UserProfile?> {
        if (uid.isBlank() || auth.currentUser?.uid != uid) return flowOf(null)
        val path = "users/$uid"
        return db.collection("users")
            .document(uid)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .logAndRethrow(OperationType.GET, path)
    }

    suspend fun syncUserProfile(hint: OAuthProfileHint? = null): Result<UserProfileSyncResult> {
        var path = "users/unknown"
        return try {
            val user = auth.currentUser ?: error("Not signed in")
            val uid = user.uid
            require(uid.isNotBlank()) { "Authenticated user ID is missing." }
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()

            val authEmail = user.resolvedEmail()
            val usableHint = hint?.takeIf { it.matchesEmail(authEmail) }

            val oauthName = cleanOptionalString(
                user.resolvedExplicitDisplayName() ?: usableHint?.displayName,
                80,
            )
            val safeEmail = cleanOptionalString(authEmail ?: usableHint?.email, 160)
                ?.lowercase(Locale.US)
            val safePhoto = cleanOptionalUrl(user.resolvedPhotoUrl() ?: usableHint?.photoUrl, 1000)

            // Backfill FirebaseAuth profile metadata if Google OAuth supplied them
            // while the root FirebaseUser object still had blank fields.
            if ((user.displayName.isNullOrBlank() && oauthName != null) ||
                (user.photoUrl == null && safePhoto != null)
            ) {
                try {
                    val changeRequest = userProfileChangeRequest {
                        if (user.displayName.isNullOrBlank() && oauthName != null) {
                            displayName = oauthName
                        }
                        if (user.photoUrl == null && safePhoto != null) {
                            photoUri = Uri.parse(safePhoto)
                        }
                    }
                    user.updateProfile(changeRequest).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Best-effort backfill; Firestore profile remains the source of truth.
                }
            }

            if (!snap.exists()) {
                val safeName = (oauthName
                    ?: safeEmail?.substringBefore('@')?.trim()?.ifBlank { null }
                    ?: "Viewer").take(80)
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    if (safePhoto != null) put("photoUrl", safePhoto)
                    put("sharePromptSeen", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
                Result.success(
                    UserProfileSyncResult(
                        profile = UserProfile(
                            id = uid,
                            userId = uid,
                            displayName = safeName,
                            email = safeEmail,
                            photoUrl = safePhoto,
                            sharePromptSeen = false,
                        ),
                        isNewAccount = true,
                    )
                )
            } else {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val resolvedName = (oauthName
                    ?: existing?.displayName?.trim()?.ifBlank { null }
                    ?: safeEmail?.substringBefore('@')?.trim()?.ifBlank { null }
                    ?: "Viewer").take(80)
                val resolvedEmail = safeEmail ?: existing?.email
                val resolvedPhoto = safePhoto ?: existing?.photoUrl
                val updates = mutableMapOf<String, Any>(
                    "displayName" to resolvedName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (safeEmail != null) updates["email"] = safeEmail
                if (safePhoto != null) updates["photoUrl"] = safePhoto
                ref.update(updates).await()
                val synced = existing?.copy(
                    displayName = resolvedName,
                    email = resolvedEmail,
                    photoUrl = resolvedPhoto,
                ) ?: UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = resolvedName,
                    email = resolvedEmail,
                    photoUrl = resolvedPhoto,
                )
                Result.success(UserProfileSyncResult(profile = synced, isNewAccount = false))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markSharePromptSeen(): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            ref.update(
                mapOf(
                    "sharePromptSeen" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureBootstrapAdminRole(): Result<Boolean> {
        val user = auth.currentUser ?: return Result.success(false)
        val uid = user.uid.takeIf { it.isNotBlank() } ?: return Result.success(false)
        val email = user.resolvedEmail()?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
            ?: return Result.success(false)
        if (!isBootstrapAdminEmail(email) || !user.isEmailVerified) {
            return Result.success(false)
        }
        val ref = db.collection("admins").document(uid)
        val path = ref.path
        return try {
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "email" to email,
                        "role" to "admin",
                        "assignedBy" to "auto_bootstrap",
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun checkIsAdmin(): Boolean {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return false
        if (isCurrentUserBootstrapAdmin()) return true
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/$uid")
            false
        }
    }

    // --- Catalog (Media Items) ---

    fun observePublishedMedia(): Flow<List<MediaItem>> {
        val path = "media_items"
        return db.collection(path)
            .whereEqualTo("published", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(MediaItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    fun observeAdminMedia(adminUid: String, bootstrapAdmin: Boolean): Flow<List<MediaItem>> {
        val path = "media_items"
        val query = if (bootstrapAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("createdBy", adminUid)
        }
        return query
            .snapshots()
            .map { snap ->
                snap.toObjects(MediaItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun saveMediaItem(input: MediaDraftInput): Result<Unit> {
        var path = "media_items"
        return try {
            val uid = requireUserId()
            val title = input.title.trim().take(120)
            require(title.isNotEmpty()) { "Title is required." }
            val category = input.category.trim().ifBlank { "General" }.take(40)
            val streamUrl = UrlSecurity.normalizeHttpUrl(input.streamUrl)
            require(UrlSecurity.isSyntacticallySafeHttpUrl(streamUrl, 2000)) {
                "Please enter a valid public http:// or https:// stream link."
            }
            val desc = cleanOptionalString(input.description, 1000)
            val sourceUrl = cleanOptionalUrl(input.sourcePageUrl, 2000)
            val thumbUrl = cleanOptionalUrl(input.thumbnailUrl, 2000)
            val duration = cleanOptionalString(input.durationLabel, 30)
            val quality = cleanOptionalString(input.qualityLabel, 20)
            val language = cleanOptionalString(input.language, 30)

            val existingId = input.id?.trim()?.takeIf { it.isNotEmpty() }
            if (existingId == null) {
                val ref = db.collection("media_items").document()
                path = ref.path
                val payload = buildMap<String, Any> {
                    put("title", title)
                    if (desc != null) put("description", desc)
                    put("mediaType", input.mediaType.name)
                    put("category", category)
                    put("streamUrl", streamUrl)
                    if (sourceUrl != null) put("sourcePageUrl", sourceUrl)
                    if (thumbUrl != null) put("thumbnailUrl", thumbUrl)
                    if (duration != null) put("durationLabel", duration)
                    if (quality != null) put("qualityLabel", quality)
                    if (language != null) put("language", language)
                    put("featured", input.featured)
                    put("published", input.published)
                    put("createdBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
            } else {
                val ref = db.collection("media_items").document(existingId)
                path = ref.path
                val updates = mutableMapOf<String, Any>(
                    "title" to title,
                    "mediaType" to input.mediaType.name,
                    "category" to category,
                    "streamUrl" to streamUrl,
                    "featured" to input.featured,
                    "published" to input.published,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "description" to (desc ?: FieldValue.delete()),
                    "sourcePageUrl" to (sourceUrl ?: FieldValue.delete()),
                    "thumbnailUrl" to (thumbUrl ?: FieldValue.delete()),
                    "durationLabel" to (duration ?: FieldValue.delete()),
                    "qualityLabel" to (quality ?: FieldValue.delete()),
                    "language" to (language ?: FieldValue.delete()),
                )
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (input.id.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMediaFlags(mediaId: String, published: Boolean? = null, featured: Boolean? = null): Result<Unit> {
        var path = "media_items/$mediaId"
        return try {
            requireUserId()
            require(mediaId.isNotBlank()) { "Invalid item ID" }
            val ref = db.collection("media_items").document(mediaId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (published != null) updates["published"] = published
            if (featured != null) updates["featured"] = featured
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMediaItem(mediaId: String): Result<Unit> {
        var path = "media_items/$mediaId"
        return try {
            requireUserId()
            require(mediaId.isNotBlank())
            val ref = db.collection("media_items").document(mediaId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun importMultipleChannels(channels: List<ParsedM3uChannel>): Result<Int> {
        var path = "media_items"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            var count = 0
            for (channel in channels.take(25)) {
                val safeUrl = UrlSecurity.normalizeHttpUrl(channel.streamUrl)
                if (!UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl, 2000)) continue
                val safeThumb = cleanOptionalUrl(channel.thumbnailUrl, 2000)
                val ref = db.collection("media_items").document()
                val payload = buildMap<String, Any> {
                    put("title", channel.title.trim().ifBlank { "Live Channel" }.take(120))
                    put("mediaType", MediaType.LIVE_TV.name)
                    put("category", channel.category.trim().ifBlank { "Live TV" }.take(40))
                    put("streamUrl", safeUrl)
                    if (safeThumb != null) put("thumbnailUrl", safeThumb)
                    put("durationLabel", "LIVE")
                    put("qualityLabel", "Adaptive")
                    put("featured", false)
                    put("published", true)
                    put("createdBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(ref, payload)
                count++
            }
            if (count > 0) batch.commit().await()
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStarterStreams(): Result<Int> {
        var added = 0
        for (draft in StarterStreams.items) {
            val res = saveMediaItem(draft)
            if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: IllegalStateException("Seed failed"))
            added++
        }
        return Result.success(added)
    }

    // --- Watchlist & History (Owner-isolated) ---

    fun observeWatchlist(userId: String): Flow<List<WatchlistEntry>> {
        val path = "users/$userId/watchlist"
        return db.collection("users").document(userId).collection("watchlist")
            .snapshots()
            .map { snap ->
                snap.toObjects(WatchlistEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun toggleWatchlist(item: MediaItem, currentlySaved: Boolean): Result<Boolean> {
        var path = "users/unknown/watchlist"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId(item.id.ifBlank { item.streamUrl }, "wl")
            val ref = db.collection("users").document(uid).collection("watchlist").document(docId)
            path = ref.path
            if (currentlySaved) {
                ref.delete().await()
                Result.success(false)
            } else {
                val safeUrl = UrlSecurity.normalizeHttpUrl(item.streamUrl)
                require(UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl, 2000)) { "Invalid stream link." }
                val safeThumb = cleanOptionalUrl(item.thumbnailUrl, 2000)
                val safeCat = cleanOptionalString(item.category, 40)
                val payload = buildMap<String, Any> {
                    put("mediaId", docId)
                    put("title", item.title.trim().ifBlank { "Untitled" }.take(120))
                    put("mediaType", item.parsedType.name)
                    put("streamUrl", safeUrl)
                    if (safeThumb != null) put("thumbnailUrl", safeThumb)
                    if (safeCat != null) put("category", safeCat)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (currentlySaved) OperationType.DELETE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeHistory(userId: String): Flow<List<WatchHistoryEntry>> {
        val path = "users/$userId/history"
        return db.collection("users").document(userId).collection("history")
            .snapshots()
            .map { snap ->
                snap.toObjects(WatchHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    .take(20)
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun recordWatchHistory(item: MediaItem): Result<Unit> {
        var path = "users/unknown/history"
        return try {
            val uid = requireUserId()
            val safeUrl = UrlSecurity.normalizeHttpUrl(item.streamUrl)
            if (!UrlSecurity.isSyntacticallySafeHttpUrl(safeUrl, 2000)) return Result.success(Unit)
            val docId = sanitizeDocId(item.id.ifBlank { safeUrl }, "hist")
            val ref = db.collection("users").document(uid).collection("history").document(docId)
            path = ref.path
            val exists = ref.get().await().exists()
            val safeThumb = cleanOptionalUrl(item.thumbnailUrl, 2000)
            val safeCat = cleanOptionalString(item.category, 40)
            val safeTitle = item.title.trim().ifBlank { "Untitled Stream" }.take(120)
            if (!exists) {
                val payload = buildMap<String, Any> {
                    put("mediaId", docId)
                    put("title", safeTitle)
                    put("mediaType", item.parsedType.name)
                    put("streamUrl", safeUrl)
                    if (safeThumb != null) put("thumbnailUrl", safeThumb)
                    if (safeCat != null) put("category", safeCat)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "title" to safeTitle,
                    "mediaType" to item.parsedType.name,
                    "streamUrl" to safeUrl,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (safeThumb != null) updates["thumbnailUrl"] = safeThumb
                if (safeCat != null) updates["category"] = safeCat
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Ad Banners ---

    fun observeActiveAdBanners(): Flow<List<AdBanner>> {
        val path = "ad_banners"
        return db.collection(path)
            .whereEqualTo("active", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(AdBanner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareByDescending<AdBanner> { it.priority }.thenByDescending { it.createdAt ?: Timestamp(0, 0) })
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    fun observeAdminAdBanners(adminUid: String, bootstrapAdmin: Boolean): Flow<List<AdBanner>> {
        val path = "ad_banners"
        val query = if (bootstrapAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("createdBy", adminUid)
        }
        return query
            .snapshots()
            .map { snap ->
                snap.toObjects(AdBanner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareByDescending<AdBanner> { it.priority }.thenByDescending { it.createdAt ?: Timestamp(0, 0) })
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun saveAdBanner(input: AdBannerDraftInput): Result<Unit> {
        var path = "ad_banners"
        return try {
            val uid = requireUserId()
            val title = input.title.trim().take(80)
            require(title.isNotEmpty()) { "Headline is required." }
            val cta = input.ctaLabel.trim().ifBlank { "Visit" }.take(30)
            val targetUrl = UrlSecurity.normalizeHttpUrl(input.targetUrl)
            require(UrlSecurity.isSyntacticallySafeHttpUrl(targetUrl, 2000)) {
                "Please enter a valid public destination URL."
            }
            val subtitle = cleanOptionalString(input.subtitle, 160)
            val imageUrl = cleanOptionalUrl(input.imageUrl, 2000)
            val priority = input.priority.coerceIn(0L, 1000L)

            val existingId = input.id?.trim()?.takeIf { it.isNotEmpty() }
            if (existingId == null) {
                val ref = db.collection("ad_banners").document()
                path = ref.path
                val payload = buildMap<String, Any> {
                    put("title", title)
                    if (subtitle != null) put("subtitle", subtitle)
                    put("ctaLabel", cta)
                    if (imageUrl != null) put("imageUrl", imageUrl)
                    put("targetUrl", targetUrl)
                    put("placement", input.placement.name)
                    put("active", input.active)
                    put("priority", priority)
                    put("createdBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
            } else {
                val ref = db.collection("ad_banners").document(existingId)
                path = ref.path
                val updates = mutableMapOf<String, Any>(
                    "title" to title,
                    "subtitle" to (subtitle ?: FieldValue.delete()),
                    "ctaLabel" to cta,
                    "imageUrl" to (imageUrl ?: FieldValue.delete()),
                    "targetUrl" to targetUrl,
                    "placement" to input.placement.name,
                    "active" to input.active,
                    "priority" to priority,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (input.id.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleAdBannerActive(bannerId: String, active: Boolean): Result<Unit> {
        var path = "ad_banners/$bannerId"
        return try {
            requireUserId()
            require(bannerId.isNotBlank())
            val ref = db.collection("ad_banners").document(bannerId)
            path = ref.path
            ref.update(mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAdBanner(bannerId: String): Result<Unit> {
        var path = "ad_banners/$bannerId"
        return try {
            requireUserId()
            require(bannerId.isNotBlank())
            val ref = db.collection("ad_banners").document(bannerId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Ad Inquiries ---

    suspend fun submitAdInquiry(
        brandName: String,
        contactEmail: String,
        message: String,
        budgetLabel: String?,
    ): Result<Unit> {
        var path = "ad_inquiries"
        return try {
            val uid = requireUserId()
            val brand = brandName.trim().take(80)
            val email = contactEmail.trim().take(160)
            val msg = message.trim().take(500)
            require(brand.length >= 2) { "Brand name must be at least 2 characters." }
            require(email.length >= 5 && email.contains("@")) { "Please enter a valid contact email." }
            require(msg.length >= 5) { "Please add a short campaign message." }
            val budget = cleanOptionalString(budgetLabel, 60)

            val ref = db.collection("ad_inquiries").document()
            path = ref.path
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("brandName", brand)
                put("contactEmail", email)
                put("message", msg)
                if (budget != null) put("budgetLabel", budget)
                put("status", InquiryStatus.NEW.name)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeAdminInquiries(adminUid: String, bootstrapAdmin: Boolean): Flow<List<AdInquiry>> {
        val path = "ad_inquiries"
        val query = if (bootstrapAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("userId", adminUid)
        }
        return query
            .snapshots()
            .map { snap ->
                snap.toObjects(AdInquiry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun updateInquiryStatus(inquiryId: String, status: InquiryStatus): Result<Unit> {
        var path = "ad_inquiries/$inquiryId"
        return try {
            requireUserId()
            require(inquiryId.isNotBlank())
            val ref = db.collection("ad_inquiries").document(inquiryId)
            path = ref.path
            ref.update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Public App Promo Config ---

    fun observeAppConfig(): Flow<AppConfig> {
        val path = "app_config/public"
        return db.collection("app_config").document("public")
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: AppConfig()
                } else {
                    AppConfig()
                }
            }
            .logAndRethrow(OperationType.GET, path)
    }

    suspend fun saveAppConfig(
        channelName: String,
        shareMessage: String,
        promoUrl: String,
        advertiseContact: String?,
    ): Result<Unit> {
        val path = "app_config/public"
        return try {
            val uid = requireUserId()
            val name = channelName.trim().take(60)
            val msg = shareMessage.trim().take(400)
            val url = UrlSecurity.normalizeHttpUrl(promoUrl)
            require(name.isNotEmpty()) { "Channel name is required." }
            require(msg.isNotEmpty()) { "Share message is required." }
            require(UrlSecurity.isSyntacticallySafeHttpUrl(url, 1000)) { "Please enter a valid public promo URL." }
            val contact = cleanOptionalString(advertiseContact, 160)

            val payload = buildMap<String, Any> {
                put("channelName", name)
                put("shareMessage", msg)
                put("promoUrl", url)
                if (contact != null) put("advertiseContact", contact)
                put("updatedBy", uid)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("app_config").document("public").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeVideoAdConfig(): Flow<VideoAdConfig> {
        val path = "app_config/video_ads"
        return db.collection("app_config")
            .document("video_ads")
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(VideoAdConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: VideoAdConfig()
                } else {
                    VideoAdConfig()
                }
            }
            .logAndRethrow(OperationType.GET, path)
    }

    suspend fun saveVideoAdConfig(config: VideoAdConfig): Result<Unit> {
        val path = "app_config/video_ads"
        return try {
            val uid = requireUserId()
            val vmap = VideoAdSupport.normalizeAdTagUrl(config.vmapTagUrl)
            val preRoll = VideoAdSupport.normalizeAdTagUrl(config.preRollTagUrl)
            val midRoll = VideoAdSupport.normalizeAdTagUrl(config.midRollTagUrl)
            val postRoll = VideoAdSupport.normalizeAdTagUrl(config.postRollTagUrl)

            require(vmap == null || VideoAdSupport.isValidAdTagUrl(vmap)) {
                "Please enter a valid public HTTP/HTTPS VMAP tag URL."
            }
            require(preRoll == null || VideoAdSupport.isValidAdTagUrl(preRoll)) {
                "Please enter a valid public HTTP/HTTPS pre-roll VAST tag URL."
            }
            require(midRoll == null || VideoAdSupport.isValidAdTagUrl(midRoll)) {
                "Please enter a valid public HTTP/HTTPS mid-roll VAST tag URL."
            }
            require(postRoll == null || VideoAdSupport.isValidAdTagUrl(postRoll)) {
                "Please enter a valid public HTTP/HTTPS post-roll VAST tag URL."
            }
            val interval = config.midRollIntervalSec.coerceIn(MIN_MID_ROLL_INTERVAL_SEC, MAX_MID_ROLL_INTERVAL_SEC)

            val payload = buildMap<String, Any> {
                put("enabled", config.enabled)
                put("vpaidEnabled", config.vpaidEnabled)
                put("livePreRollEnabled", config.livePreRollEnabled)
                if (vmap != null) put("vmapTagUrl", vmap)
                if (preRoll != null) put("preRollTagUrl", preRoll)
                if (midRoll != null) put("midRollTagUrl", midRoll)
                if (postRoll != null) put("postRollTagUrl", postRoll)
                put("midRollIntervalSec", interval)
                put("updatedBy", uid)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("app_config").document("video_ads").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeStreamProxyConfig(): Flow<StreamProxyConfig> {
        val path = "app_config/stream_proxy"
        return db.collection("app_config")
            .document("stream_proxy")
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(StreamProxyConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: StreamProxyConfig()
                } else {
                    StreamProxyConfig()
                }
            }
            .logAndRethrow(OperationType.GET, path)
    }

    suspend fun saveStreamProxyConfig(config: StreamProxyConfig): Result<Unit> {
        val path = "app_config/stream_proxy"
        return try {
            val uid = requireUserId()
            val baseUrl = StreamProxyClient.normalizeProxyBaseUrl(config.proxyBaseUrl)
            require(baseUrl == null || StreamProxyClient.isValidProxyBaseUrl(baseUrl)) {
                "Please enter a valid public HTTP/HTTPS proxy server URL."
            }
            val payload = buildMap<String, Any> {
                put("enabled", config.enabled)
                if (baseUrl != null) put("proxyBaseUrl", baseUrl)
                put("updatedBy", uid)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("app_config").document("stream_proxy").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun watchlistDocIdFor(item: MediaItem): String =
        sanitizeDocId(item.id.ifBlank { item.streamUrl }, "wl")

    private fun <T> Flow<T>.logAndRethrow(op: OperationType, path: String): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser != null) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }
}
