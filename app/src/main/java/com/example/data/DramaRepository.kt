package com.example.data

import com.example.util.UrlSecurity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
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
import kotlin.coroutines.cancellation.CancellationException

class DramaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google first.")

    private fun cleanOptionalString(raw: String?, maxLen: Int): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.take(maxLen)

    private fun cleanOptionalUrl(raw: String?, maxLen: Int): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalized = UrlSecurity.normalizeHttpUrl(trimmed)
        return if (UrlSecurity.isSyntacticallySafeHttpUrl(normalized, maxLen)) normalized else null
    }

    private fun walletRef(uid: String) =
        db.collection("users").document(uid).collection("wallet").document("main")

    // --- Wallet, Daily Check-In & Rewards ---

    suspend fun ensureWallet(): Result<UserWallet> {
        var path = "users/unknown/wallet/main"
        return try {
            val uid = requireUserId()
            val ref = walletRef(uid)
            path = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf<String, Any>(
                    "coins" to WELCOME_COINS,
                    "streak" to 0L,
                    "completedTasks" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.set(payload).await()
                Result.success(UserWallet(coins = WELCOME_COINS, streak = 0L))
            } else {
                val wallet = snap.toObject(UserWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserWallet()
                Result.success(wallet)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeWallet(userId: String): Flow<UserWallet> {
        val ref = walletRef(userId)
        return ref.snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(UserWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: UserWallet()
                } else {
                    UserWallet(coins = WELCOME_COINS, streak = 0L)
                }
            }
            .logAndRethrow(OperationType.GET, ref.path)
    }

    suspend fun claimDailyCheckIn(): Result<Long> {
        var path = "users/unknown/wallet/main"
        return try {
            val uid = requireUserId()
            ensureWallet()
            val ref = walletRef(uid)
            path = ref.path
            val today = todayDateKey()
            val yesterday = yesterdayDateKey()

            val reward = db.runTransaction { tx ->
                val snap = tx.get(ref)
                val lastDate = snap.getString("lastCheckInDate")
                if (lastDate == today) return@runTransaction 0L
                val currentCoins = snap.getLong("coins") ?: WELCOME_COINS
                val currentStreak = snap.getLong("streak") ?: 0L
                val nextStreak = if (lastDate == yesterday) currentStreak + 1L else 1L
                val earned = CHECK_IN_REWARDS[((nextStreak - 1L) % 7L).toInt()]
                tx.update(
                    ref,
                    mapOf(
                        "coins" to (currentCoins + earned).coerceAtMost(1_000_000L),
                        "streak" to nextStreak.coerceAtMost(3650L),
                        "lastCheckInDate" to today,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                earned
            }.await()
            Result.success(reward)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun claimRewardTask(task: RewardTaskType): Result<Long> {
        var path = "users/unknown/wallet/main"
        return try {
            val uid = requireUserId()
            ensureWallet()
            val ref = walletRef(uid)
            path = ref.path
            val key = task.dailyKey()

            val earned = db.runTransaction { tx ->
                val snap = tx.get(ref)
                val currentCoins = snap.getLong("coins") ?: WELCOME_COINS
                @Suppress("UNCHECKED_CAST")
                val existing = (snap.get("completedTasks") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                if (key in existing) return@runTransaction 0L
                val trimmed = (existing.takeLast(29) + key)
                tx.update(
                    ref,
                    mapOf(
                        "coins" to (currentCoins + task.reward).coerceAtMost(1_000_000L),
                        "completedTasks" to trimmed,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                task.reward
            }.await()
            Result.success(earned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Unlocked Episodes ---

    fun observeUnlockedIds(userId: String): Flow<Set<String>> {
        val path = "users/$userId/unlocked"
        return db.collection("users").document(userId).collection("unlocked")
            .snapshots()
            .map { snap -> snap.documents.mapTo(mutableSetOf()) { it.id } }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun spendCoinsAndUnlock(episode: DramaEpisode, cost: Long): Result<Unit> {
        var path = "users/unknown/unlocked/${episode.id}"
        return try {
            val uid = requireUserId()
            require(episode.id.isNotBlank() && episode.seriesId.isNotBlank()) { "Invalid episode." }
            val safeCost = cost.coerceAtLeast(0L)
            ensureWallet()
            val wRef = walletRef(uid)
            val uRef = db.collection("users").document(uid).collection("unlocked").document(episode.id)
            path = uRef.path

            db.runTransaction { tx ->
                val uSnap = tx.get(uRef)
                if (uSnap.exists()) return@runTransaction Unit
                val wSnap = tx.get(wRef)
                val balance = wSnap.getLong("coins") ?: 0L
                if (balance < safeCost) {
                    throw IllegalStateException("Not enough coins. Need $safeCost, have $balance.")
                }
                if (safeCost > 0L) {
                    tx.update(
                        wRef,
                        mapOf(
                            "coins" to (balance - safeCost),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                tx.set(
                    uRef,
                    mapOf(
                        "seriesId" to episode.seriesId.take(128),
                        "episodeId" to episode.id.take(128),
                        "method" to "COINS",
                        "coinsSpent" to safeCost,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun unlockWithPromo(episode: DramaEpisode): Result<Unit> {
        var path = "users/unknown/unlocked/${episode.id}"
        return try {
            val uid = requireUserId()
            val uRef = db.collection("users").document(uid).collection("unlocked").document(episode.id)
            path = uRef.path
            if (!uRef.get().await().exists()) {
                uRef.set(
                    mapOf(
                        "seriesId" to episode.seriesId.take(128),
                        "episodeId" to episode.id.take(128),
                        "method" to "PROMO",
                        "coinsSpent" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun unlockBundle(seriesId: String, episodes: List<DramaEpisode>, totalCost: Long): Result<Int> {
        var path = "users/unknown/unlocked"
        return try {
            val uid = requireUserId()
            if (episodes.isEmpty()) return Result.success(0)
            val capped = episodes.take(40)
            val safeCost = totalCost.coerceAtLeast(0L)
            ensureWallet()
            val wRef = walletRef(uid)
            path = "users/$uid/unlocked"

            db.runTransaction { tx ->
                val wSnap = tx.get(wRef)
                val balance = wSnap.getLong("coins") ?: 0L
                if (balance < safeCost) {
                    throw IllegalStateException("Not enough coins for bundle. Need $safeCost, have $balance.")
                }
                val perEp = if (capped.isNotEmpty()) safeCost / capped.size else 0L
                if (safeCost > 0L) {
                    tx.update(
                        wRef,
                        mapOf(
                            "coins" to (balance - safeCost),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                for (ep in capped) {
                    val uRef = db.collection("users").document(uid).collection("unlocked").document(ep.id)
                    tx.set(
                        uRef,
                        mapOf(
                            "seriesId" to seriesId.take(128),
                            "episodeId" to ep.id.take(128),
                            "method" to "BUNDLE",
                            "coinsSpent" to perEp,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }.await()
            Result.success(capped.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Likes ---

    fun observeLikedIds(userId: String): Flow<Set<String>> {
        val path = "users/$userId/likes"
        return db.collection("users").document(userId).collection("likes")
            .snapshots()
            .map { snap -> snap.documents.mapTo(mutableSetOf()) { it.id } }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun toggleEpisodeLike(seriesId: String, episodeId: String, currentlyLiked: Boolean): Result<Boolean> {
        var path = "users/unknown/likes/$episodeId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("likes").document(episodeId)
            path = ref.path
            if (currentlyLiked) {
                ref.delete().await()
                Result.success(false)
            } else {
                ref.set(
                    mapOf(
                        "seriesId" to seriesId.take(128),
                        "episodeId" to episodeId.take(128),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (currentlyLiked) OperationType.DELETE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- Watch Progress (Continue Watching) ---

    fun observeWatchProgress(userId: String): Flow<List<WatchProgress>> {
        val path = "users/$userId/progress"
        return db.collection("users").document(userId).collection("progress")
            .snapshots()
            .map { snap ->
                snap.toObjects(WatchProgress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    .take(15)
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun saveWatchProgress(
        series: DramaSeries,
        episode: DramaEpisode,
        positionMs: Long,
        durationMs: Long,
    ): Result<Unit> {
        var path = "users/unknown/progress/${series.id}"
        return try {
            val uid = requireUserId()
            if (series.id.isBlank() || episode.id.isBlank()) return Result.success(Unit)
            val ref = db.collection("users").document(uid).collection("progress").document(series.id)
            path = ref.path
            val safePos = positionMs.coerceIn(0L, 86_400_000L)
            val safeDur = durationMs.coerceIn(0L, 86_400_000L)
            val safePoster = cleanOptionalUrl(series.posterUrl, 2000)
            val safeTitle = series.title.trim().ifBlank { "Show" }.take(120)

            val exists = ref.get().await().exists()
            if (!exists) {
                val payload = buildMap<String, Any> {
                    put("seriesId", series.id.take(128))
                    put("seriesTitle", safeTitle)
                    if (safePoster != null) put("posterUrl", safePoster)
                    put("episodeId", episode.id.take(128))
                    put("episodeNumber", episode.episodeNumber.coerceIn(1, 2000))
                    put("positionMs", safePos)
                    put("durationMs", safeDur)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "seriesTitle" to safeTitle,
                    "episodeId" to episode.id.take(128),
                    "episodeNumber" to episode.episodeNumber.coerceIn(1, 2000),
                    "positionMs" to safePos,
                    "durationMs" to safeDur,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (safePoster != null) updates["posterUrl"] = safePoster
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

    // --- Micro-Drama Series & Episodes ---

    fun observePublishedSeries(): Flow<List<DramaSeries>> {
        val path = "series"
        return db.collection(path)
            .whereEqualTo("published", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(DramaSeries::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    fun observeAdminSeries(adminUid: String, bootstrapAdmin: Boolean): Flow<List<DramaSeries>> {
        val path = "series"
        val query = if (bootstrapAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("createdBy", adminUid)
        }
        return query
            .snapshots()
            .map { snap ->
                snap.toObjects(DramaSeries::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    fun observeEpisodes(
        seriesId: String,
        adminMode: Boolean = false,
        adminUid: String? = null,
        bootstrapAdmin: Boolean = false,
    ): Flow<List<DramaEpisode>> {
        if (seriesId.startsWith(SAMPLE_SERIES_PREFIX)) {
            return flowOf(SampleDramaSeries.episodesForSeries(seriesId))
        }
        if (seriesId.isBlank()) return flowOf(emptyList())
        val path = "series/$seriesId/episodes"
        val col = db.collection("series").document(seriesId).collection("episodes")
        val query = when {
            bootstrapAdmin && adminMode -> col
            adminMode && !adminUid.isNullOrBlank() -> col.whereEqualTo("createdBy", adminUid)
            else -> col.whereEqualTo("published", true)
        }
        return query.snapshots()
            .map { snap ->
                snap.toObjects(DramaEpisode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.episodeNumber }
            }
            .logAndRethrow(OperationType.LIST, path)
    }

    suspend fun saveSeries(input: DramaSeriesDraftInput): Result<String> {
        var path = "series"
        return try {
            val uid = requireUserId()
            val title = input.title.trim().take(120)
            require(title.isNotEmpty()) { "Show title is required." }
            val genre = input.genre.trim().ifBlank { "Drama" }.take(40)
            val language = input.language.trim().ifBlank { "Hindi" }.take(30)
            val synopsis = input.synopsis.trim().take(1000)
            val poster = cleanOptionalUrl(input.posterUrl, 2000)
            val rating = cleanOptionalString(input.rating, 10)
            val badge = cleanOptionalString(input.badge, 20)?.uppercase()
            val freeCount = input.freeEpisodeCount.coerceIn(0, 500)
            val cost = input.episodeCost.coerceIn(0L, 1000L)

            val existingId = input.id?.trim()?.takeIf { it.isNotEmpty() }
            if (existingId == null) {
                val ref = db.collection("series").document()
                path = ref.path
                val payload = buildMap<String, Any> {
                    put("title", title)
                    put("genre", genre)
                    put("language", language)
                    put("synopsis", synopsis)
                    if (poster != null) put("posterUrl", poster)
                    if (rating != null) put("rating", rating)
                    if (badge != null) put("badge", badge)
                    put("freeEpisodeCount", freeCount)
                    put("episodeCost", cost)
                    put("episodeCount", 0)
                    put("featured", input.featured)
                    put("trending", input.trending)
                    put("published", input.published)
                    put("createdBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
                Result.success(ref.id)
            } else {
                val ref = db.collection("series").document(existingId)
                path = ref.path
                val updates = mutableMapOf<String, Any>(
                    "title" to title,
                    "genre" to genre,
                    "language" to language,
                    "synopsis" to synopsis,
                    "posterUrl" to (poster ?: FieldValue.delete()),
                    "rating" to (rating ?: FieldValue.delete()),
                    "badge" to (badge ?: FieldValue.delete()),
                    "freeEpisodeCount" to freeCount,
                    "episodeCost" to cost,
                    "featured" to input.featured,
                    "trending" to input.trending,
                    "published" to input.published,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.update(updates).await()
                Result.success(existingId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (input.id.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSeriesFlags(
        seriesId: String,
        published: Boolean? = null,
        featured: Boolean? = null,
        trending: Boolean? = null,
    ): Result<Unit> {
        val path = "series/$seriesId"
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (published != null) updates["published"] = published
            if (featured != null) updates["featured"] = featured
            if (trending != null) updates["trending"] = trending
            db.collection("series").document(seriesId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSeries(seriesId: String): Result<Unit> {
        val path = "series/$seriesId"
        return try {
            requireUserId()
            val seriesRef = db.collection("series").document(seriesId)
            val eps = seriesRef.collection("episodes").get().await()
            if (!eps.isEmpty) {
                val batch = db.batch()
                eps.documents.take(100).forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            seriesRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveEpisode(input: DramaEpisodeDraftInput, published: Boolean = true): Result<Unit> {
        var path = "series/${input.seriesId}/episodes"
        return try {
            val uid = requireUserId()
            require(input.seriesId.isNotBlank()) { "Select a series first." }
            val title = input.title.trim().take(120)
            require(title.isNotEmpty()) { "Episode title is required." }
            val streamUrl = UrlSecurity.normalizeHttpUrl(input.streamUrl)
            require(UrlSecurity.isSyntacticallySafeHttpUrl(streamUrl, 2000)) {
                "Please enter a valid public http:// or https:// video link."
            }
            val thumb = cleanOptionalUrl(input.thumbnailUrl, 2000)
            val synopsis = cleanOptionalString(input.synopsis, 400)
            val duration = input.durationLabel.trim().ifBlank { "1:30" }.take(20)
            val epNum = input.episodeNumber.coerceIn(1, 2000)

            val seriesRef = db.collection("series").document(input.seriesId)
            val existingId = input.id?.trim()?.takeIf { it.isNotEmpty() }
            if (existingId == null) {
                val ref = seriesRef.collection("episodes").document()
                path = ref.path
                val payload = buildMap<String, Any> {
                    put("seriesId", input.seriesId.take(128))
                    put("episodeNumber", epNum)
                    put("title", title)
                    if (synopsis != null) put("synopsis", synopsis)
                    put("streamUrl", streamUrl)
                    if (thumb != null) put("thumbnailUrl", thumb)
                    put("durationLabel", duration)
                    put("published", published)
                    put("createdBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
                seriesRef.update(
                    mapOf("episodeCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            } else {
                val ref = seriesRef.collection("episodes").document(existingId)
                path = ref.path
                ref.update(
                    mapOf(
                        "episodeNumber" to epNum,
                        "title" to title,
                        "synopsis" to (synopsis ?: FieldValue.delete()),
                        "streamUrl" to streamUrl,
                        "thumbnailUrl" to (thumb ?: FieldValue.delete()),
                        "durationLabel" to duration,
                        "published" to published,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (input.id.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEpisode(seriesId: String, episodeId: String): Result<Unit> {
        val path = "series/$seriesId/episodes/$episodeId"
        return try {
            requireUserId()
            val seriesRef = db.collection("series").document(seriesId)
            seriesRef.collection("episodes").document(episodeId).delete().await()
            seriesRef.update(
                mapOf("episodeCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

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
