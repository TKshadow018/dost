package com.snigtus.dost

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.Timestamp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.security.MessageDigest
import java.util.Date
import java.util.UUID

internal data class PeopleProfileDraft(
    val country: String = "",
    val bio: String = "",
    val interests: String = ""
)

internal enum class PeopleContactPolicy(val firestoreValue: String) {
    EVERYONE("everyone"),
    REQUESTS("requests"),
    MATCHES("matches"),
    NOBODY("nobody");

    companion object {
        fun fromFirestore(value: String?): PeopleContactPolicy =
            values().firstOrNull { it.firestoreValue == value }
                ?: if (value == null) EVERYONE else error("A profile has an invalid contact preference.")
    }
}

internal data class PublicPersonProfile(
    val uid: String,
    val displayName: String,
    val ageBand: String,
    val ageCohort: String,
    val gender: String,
    val country: String,
    val bio: String,
    val interests: String,
    val isPublic: Boolean,
    val contactPolicy: PeopleContactPolicy = PeopleContactPolicy.EVERYONE
)

internal fun filterPeopleByInterest(
    profiles: List<PublicPersonProfile>,
    interestQuery: String
): List<PublicPersonProfile> {
    val normalizedQuery = interestQuery.trim()
    if (normalizedQuery.isEmpty()) return profiles
    return profiles.filter { it.interests.contains(normalizedQuery, ignoreCase = true) }
}

internal data class SocialConversation(
    val id: String,
    val peer: PublicPersonProfile,
    val lastMessage: String,
    val lastMessageAtMillis: Long,
    val unreadCount: Int = 0
)

internal data class CircleGroup(
    val id: String,
    val name: String,
    val members: List<String>,
    val admins: List<String>,
    val lastMessage: String,
    val lastMessageAtMillis: Long,
    val ageCohort: String
)

internal data class SocialContactRequest(
    val id: String,
    val sender: PublicPersonProfile
)

internal enum class SocialContactRequestStatus(val firestoreValue: String) {
    PENDING("pending"),
    ACCEPTED("accepted"),
    IGNORED("ignored");

    companion object {
        fun fromFirestore(value: String?): SocialContactRequestStatus =
            values().firstOrNull { it.firestoreValue == value }
                ?: error("A contact request has an invalid status.")
    }
}

internal data class SocialOutgoingContactRequest(
    val recipientUid: String,
    val status: SocialContactRequestStatus
)

internal sealed class PeopleContactStartResult {
    data class Conversation(val value: SocialConversation) : PeopleContactStartResult()
    object RequestSent : PeopleContactStartResult()
    data class ExistingRequest(val status: SocialContactRequestStatus) : PeopleContactStartResult()
    object IncomingRequest : PeopleContactStartResult()
    object Unavailable : PeopleContactStartResult()
}

internal data class SocialChatMessage(
    val id: String,
    val senderUid: String,
    val text: String,
    val createdAtMillis: Long,
    val deliveryState: SocialMessageDeliveryState = SocialMessageDeliveryState.SENT,
    val readBy: Set<String> = emptySet()
)

internal fun searchSocialMessages(
    messages: List<SocialChatMessage>,
    query: String
): List<SocialChatMessage> {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isEmpty()) return messages
    return messages.filter { it.text.contains(normalizedQuery, ignoreCase = true) }
}

internal data class OlderSocialMessagePage(
    val messages: List<SocialChatMessage>,
    val hasMore: Boolean
)

internal enum class SocialMessageDeliveryState { SENDING, WAITING, SENT, FAILED }

internal enum class PendingPeopleMessageStatus { WAITING, FAILED }

internal data class PendingPeopleMessage(
    val uid: String,
    val conversationId: String,
    val messageId: String,
    val text: String,
    val createdAtMillis: Long,
    val status: PendingPeopleMessageStatus
)

internal data class PeopleMessageDeliveryUpdate(
    val uid: String,
    val conversationId: String,
    val messageId: String,
    val deliveryState: SocialMessageDeliveryState
)

private val SOCIAL_MESSAGE_ID_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
internal const val MAX_SOCIAL_CHAT_MESSAGES = 500

internal fun isValidSocialMessageId(messageId: String): Boolean =
    SOCIAL_MESSAGE_ID_PATTERN.matches(messageId)

internal fun PendingPeopleMessage.toSocialChatMessage(): SocialChatMessage =
    SocialChatMessage(
        id = messageId,
        senderUid = uid,
        text = text,
        createdAtMillis = createdAtMillis,
        deliveryState = when (status) {
            PendingPeopleMessageStatus.WAITING -> SocialMessageDeliveryState.WAITING
            PendingPeopleMessageStatus.FAILED -> SocialMessageDeliveryState.FAILED
        }
    )

internal fun isRetryablePeopleMessageFailure(exception: Throwable): Boolean {
    var cause: Throwable? = exception
    while (cause != null) {
        when (cause) {
            is FirebaseFirestoreException -> return cause.code in setOf(
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED
            )
            is FirebaseNetworkException, is IOException -> return true
        }
        cause = cause.cause
    }
    return false
}

internal fun peopleFailureMessage(
    error: Throwable,
    language: AppLanguage,
    fallback: String
): String {
    var cause: Throwable? = error
    while (cause != null) {
        if (cause is kotlinx.coroutines.CancellationException) throw cause
        if (cause is FirebaseFirestoreException) {
            peopleFailureMessageForFirestoreCode(cause.code.name, language)?.let { return it }
        }
        if (cause is PeopleApiStatusException && cause.status in 400..499) {
            // The server answered, so this is not a connection problem.
            return if (cause.status == 429) {
                peopleFailureMessageForFirestoreCode("RESOURCE_EXHAUSTED", language) ?: fallback
            } else {
                fallback
            }
        }
        if (cause is FirebaseNetworkException || cause is IOException) {
            return peopleConnectionFailureMessage(language)
        }
        cause = cause.cause
    }
    return fallback
}

/**
 * Circle contacts are not limited by age group. A PERMISSION_DENIED in the add-contact flows now means
 * a block, an expired or used invite, or the other person's account state, so say that neutrally
 * instead of the generic "unavailable for this profile or account" text.
 */
internal fun circleContactFailureMessage(
    error: Throwable,
    language: AppLanguage,
    fallback: String
): String {
    var cause: Throwable? = error
    while (cause != null) {
        if (cause is CircleAlreadyConnectedException) {
            return circleAlreadyConnectedMessage(language, cause.pending)
        }
        if (cause is FirebaseFirestoreException && cause.code.name == "PERMISSION_DENIED") {
            return circleContactDeniedMessage(language)
        }
        cause = cause.cause
    }
    return peopleFailureMessage(error, language, fallback)
}

/** Thrown before writing when the person is already a contact, or a request to them is already waiting. */
internal class CircleAlreadyConnectedException(val pending: Boolean) :
    IllegalStateException(if (pending) "Request already sent." else "Already in your Circle.")

internal fun circleAlreadyConnectedMessage(language: AppLanguage, pending: Boolean): String {
    val english = if (pending) {
        "Your request is already waiting for them to accept."
    } else {
        "You're already Circle contacts. Open Chats to message them."
    }
    return when (language) {
        AppLanguage.BANGLA -> if (pending) "আপনার অনুরোধ ইতিমধ্যে তাদের গ্রহণের অপেক্ষায় আছে।" else "আপনারা ইতিমধ্যে Circle পরিচিতি। মেসেজ করতে চ্যাট খুলুন।"
        AppLanguage.HINDI -> if (pending) "आपका अनुरोध पहले से उनके स्वीकार करने का इंतज़ार कर रहा है।" else "आप पहले से Circle संपर्क हैं। संदेश भेजने के लिए चैट खोलें।"
        AppLanguage.ENGLISH -> english
        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, english)
    }
}

internal fun circleContactDeniedMessage(language: AppLanguage): String = when (language) {
    AppLanguage.BANGLA -> "এই অনুরোধটি এখন সম্পন্ন করা যাচ্ছে না। লিংক বা হ্যান্ডেল ঠিক আছে কিনা দেখে পরে আবার চেষ্টা করুন।"
    AppLanguage.HINDI -> "यह अनुरोध अभी पूरा नहीं हो सका। लिंक या हैंडल जाँचकर बाद में फिर कोशिश करें।"
    AppLanguage.ENGLISH -> CIRCLE_CONTACT_DENIED_ENGLISH
    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, CIRCLE_CONTACT_DENIED_ENGLISH)
}

private const val CIRCLE_CONTACT_DENIED_ENGLISH =
    "This request couldn't be completed. Check the link or handle and try again later."

internal fun peopleFailureMessageForFirestoreCode(code: String, language: AppLanguage): String? =
    when (code) {
        "RESOURCE_EXHAUSTED" -> when (language) {
            AppLanguage.BANGLA -> "অনেকবার চেষ্টা হয়েছে। একটু অপেক্ষা করে আবার চেষ্টা করুন।"
            AppLanguage.HINDI -> "बहुत अधिक प्रयास हुए। थोड़ी देर बाद फिर कोशिश करें।"
            AppLanguage.ENGLISH -> "Too many attempts. Wait a little and try again."

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Too many attempts. Wait a little and try again.")}
        "PERMISSION_DENIED" -> when (language) {
            AppLanguage.BANGLA -> "এই কাজটি এই প্রোফাইল বা অ্যাকাউন্টের জন্য উপলভ্য নয়। পরে আবার চেষ্টা করুন।"
            AppLanguage.HINDI -> "यह कार्रवाई इस प्रोफ़ाइल या खाते के लिए उपलब्ध नहीं है। बाद में फिर कोशिश करें।"
            AppLanguage.ENGLISH -> "This action is unavailable for this profile or account. Try again later."

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "This action is unavailable for this profile or account. Try again later.")}
        "UNAVAILABLE", "DEADLINE_EXCEEDED", "ABORTED" -> peopleConnectionFailureMessage(language)
        else -> null
    }

private fun peopleConnectionFailureMessage(language: AppLanguage): String = when (language) {
    AppLanguage.BANGLA -> "সংযোগে সমস্যা হয়েছে। ইন্টারনেট পরীক্ষা করে আবার চেষ্টা করুন।"
    AppLanguage.HINDI -> "कनेक्शन में समस्या है। इंटरनेट जाँचकर फिर कोशिश करें।"
    AppLanguage.ENGLISH -> "Connection problem. Check your internet and try again."

    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Connection problem. Check your internet and try again.")}

internal fun mergeSocialMessages(
    confirmedMessages: List<SocialChatMessage>,
    pendingMessages: List<SocialChatMessage>
): List<SocialChatMessage> {
    val uniqueConfirmedMessages = confirmedMessages.distinctBy { it.id }
    val confirmedIds = uniqueConfirmedMessages.mapTo(mutableSetOf()) { it.id }
    return (uniqueConfirmedMessages + pendingMessages.filterNot { it.id in confirmedIds })
        .sortedBy { it.createdAtMillis }
}

private fun DocumentSnapshot.toSocialChatMessage(): SocialChatMessage =
    SocialChatMessage(
        id = id,
        senderUid = getString("senderUid")
            ?: error("A chat message is missing its sender."),
        text = getString("text")
            ?: error("A chat message is missing its text."),
        createdAtMillis = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
        readBy = (get("readAtByUid") as? Map<*, *>)
            ?.keys
            ?.filterIsInstance<String>()
            ?.toSet()
            .orEmpty()
    )

internal data class PeopleCallDescription(
    val type: String,
    val sdp: String
)

internal data class PeopleCallRecord(
    val id: String,
    val chatId: String,
    val callerUid: String,
    val calleeUid: String,
    val mediaType: String,
    val status: String,
    val offer: PeopleCallDescription,
    val answer: PeopleCallDescription?,
    val ringExpiresAtMillis: Long,
    val expiresAtMillis: Long,
    val recordingRequested: Boolean = false,
    val calleeRecordingConsent: Boolean = false
)

internal val PEOPLE_CALL_MEDIA_TYPES = setOf("audio", "video")

internal data class PeopleCallCandidate(
    val id: String,
    val sdp: String,
    val sdpMid: String?,
    val sdpMLineIndex: Int
)

internal fun socialAgeCohort(age: String): String? {
    val years = age.toIntOrNull() ?: return null
    if (years !in ROMANCE_MINIMUM_AGE..MAX_PROFILE_AGE) return null
    return "adult"
}

internal const val CIRCLE_COHORT_UNVERIFIED = "unverified"

internal fun circleAgeCohort(age: String): String {
    val years = age.toIntOrNull() ?: return CIRCLE_COHORT_UNVERIFIED
    return when {
        years in MINIMUM_ACCOUNT_AGE until ROMANCE_MINIMUM_AGE -> "teen"
        years in ROMANCE_MINIMUM_AGE..MAX_PROFILE_AGE -> "adult"
        else -> CIRCLE_COHORT_UNVERIFIED
    }
}

internal fun socialAgeBand(age: String): String? {
    val years = age.toIntOrNull() ?: return null
    if (years !in ROMANCE_MINIMUM_AGE..MAX_PROFILE_AGE) return null
    return when {
        years <= 24 -> "18–24"
        years <= 34 -> "25–34"
        else -> "35+"
    }
}

internal fun socialConversationId(firstUid: String, secondUid: String): String {
    require(firstUid.isNotBlank() && secondUid.isNotBlank() && firstUid != secondUid)
    val canonical = listOf(firstUid, secondUid).sorted().joinToString("\u0000")
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

internal class PeopleRepository(context: Context) {
    private val applicationContext = context.applicationContext
    private val app = FirebaseApp.getApps(applicationContext).firstOrNull()
    private val firestore = app?.let(FirebaseFirestore::getInstance)
    private val callApiClient = PeopleCallApiClient(applicationContext, app)

    private fun database(): FirebaseFirestore =
        firestore ?: throw IllegalStateException("Firebase is not configured for this app.")

    private fun requireSignedIn(uid: String) {
        val currentUid = app?.let { FirebaseAuth.getInstance(it).currentUser?.uid }
        check(!uid.isBlank() && currentUid == uid) { "Sign in again to use People." }
    }

    suspend fun getOwnProfile(uid: String): PublicPersonProfile? {
        requireSignedIn(uid)
        val snapshot = database().collection(PROFILES).document(uid).get().await()
        return if (snapshot.exists()) snapshot.toPublicPersonProfile() else null
    }

    suspend fun saveProfile(profile: PublicPersonProfile) {
        requireSignedIn(profile.uid)
        validateProfile(profile)
        database().collection(PROFILES).document(profile.uid).set(
            profile.toFirestoreMap() + ("updatedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun deleteOwnProfile(uid: String) {
        requireSignedIn(uid)
        database().collection(PROFILES).document(uid).delete().await()
    }

    suspend fun discover(uid: String, ageCohort: String): List<PublicPersonProfile> {
        requireSignedIn(uid)
        require(ageCohort == "adult") { "An adult account is required." }
        val blockedIds = blockedIds(uid)
        return database().collection(PROFILES)
            .whereEqualTo("isPublic", true)
            .whereEqualTo("ageCohort", ageCohort)
            .limit(MAX_DISCOVERED_PEOPLE.toLong())
            .get()
            .await()
            .documents
            .asSequence()
            .filterNot { it.id == uid || it.id in blockedIds }
            .map { it.toPublicPersonProfile() }
            .sortedBy { it.displayName.lowercase() }
            .toList()
    }

    suspend fun blockedIds(uid: String): Set<String> {
        requireSignedIn(uid)
        return database().collection(BLOCKS).document(uid)
            .collection(BLOCKED_USERS).get().await().documents.map { it.id }.toSet()
    }

    suspend fun startConversationOrRequest(
        uid: String,
        ownProfile: PublicPersonProfile,
        peer: PublicPersonProfile
    ): PeopleContactStartResult {
        requireSignedIn(uid)
        require(ownProfile.uid == uid && ownProfile.isPublic) { "Publish your profile before starting a chat." }
        require(peer.uid != uid && peer.isPublic && peer.ageCohort == ownProfile.ageCohort) {
            "This profile is not available for a chat."
        }
        val database = database()
        val conversationRef = database.collection(CHATS).document(socialConversationId(uid, peer.uid))
        val ownProfileRef = database.collection(PROFILES).document(uid)
        val peerProfileRef = database.collection(PROFILES).document(peer.uid)
        val requestRef = database.collection(CONTACT_REQUESTS).document(peer.uid)
            .collection(INCOMING_REQUESTS).document(uid)
        val incomingRequestRef = database.collection(CONTACT_REQUESTS).document(uid)
            .collection(INCOMING_REQUESTS).document(peer.uid)
        return database.runTransaction { transaction ->
            val existing = transaction.get(conversationRef)
            if (existing.exists()) {
                val members = existing.get("members") as? List<*>
                check(members?.contains(uid) == true && members.contains(peer.uid)) {
                    "This conversation is not available."
                }
                PeopleContactStartResult.Conversation(existing.toSocialConversation(uid))
            } else {
                val ownSnapshot = transaction.get(ownProfileRef)
                val peerSnapshot = transaction.get(peerProfileRef)
                val currentProfile = ownSnapshot.toPublicPersonProfile()
                val currentPeer = peerSnapshot.toPublicPersonProfile()
                if (!currentProfile.isPublic || !currentPeer.isPublic
                    || currentProfile.ageCohort != currentPeer.ageCohort
                ) {
                    PeopleContactStartResult.Unavailable
                } else {
                    val incomingRequest = transaction.get(incomingRequestRef)
                    if (incomingRequest.exists()
                        && incomingRequest.getString("status") == SocialContactRequestStatus.PENDING.firestoreValue
                    ) {
                        PeopleContactStartResult.IncomingRequest
                    } else {
                        when (currentPeer.contactPolicy) {
                            PeopleContactPolicy.EVERYONE -> {
                                transaction.set(conversationRef, newConversationData(uid, currentProfile, currentPeer))
                                PeopleContactStartResult.Conversation(
                                    SocialConversation(conversationRef.id, currentPeer, "", 0L)
                                )
                            }
                            PeopleContactPolicy.REQUESTS, PeopleContactPolicy.MATCHES -> {
                                val existingRequest = transaction.get(requestRef)
                                if (existingRequest.exists()) {
                                    PeopleContactStartResult.ExistingRequest(
                                        SocialContactRequestStatus.fromFirestore(existingRequest.getString("status"))
                                    )
                                } else {
                                    transaction.set(requestRef, mapOf(
                                        "senderUid" to uid,
                                        "recipientUid" to peer.uid,
                                        "conversationId" to conversationRef.id,
                                        "status" to SocialContactRequestStatus.PENDING.firestoreValue,
                                        "senderProfile" to currentProfile.toFirestoreMap().filterKeys { it != "isPublic" },
                                        "createdAt" to FieldValue.serverTimestamp(),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    ))
                                    PeopleContactStartResult.RequestSent
                                }
                            }
                            PeopleContactPolicy.NOBODY -> PeopleContactStartResult.Unavailable
                        }
                    }
                }
            }
        }.await()
    }

    fun listenIncomingRequests(
        uid: String,
        onChange: (List<SocialContactRequest>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CONTACT_REQUESTS).document(uid)
            .collection(INCOMING_REQUESTS)
            .whereEqualTo("recipientUid", uid)
            .whereEqualTo("status", "pending")
            .limit(MAX_CONTACT_REQUESTS.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                    return@addSnapshotListener
                }
                if (snapshot == null) {
                    onError(IllegalStateException("Could not load contact requests."))
                    return@addSnapshotListener
                }
                try {
                    onChange(snapshot.documents.map { it.toSocialContactRequest() })
                } catch (exception: Exception) {
                    onError(exception)
                }
            }
    }

    fun listenOutgoingRequests(
            uid: String,
            onChange: (List<SocialOutgoingContactRequest>) -> Unit,
            onError: (Exception) -> Unit
    ): ListenerRegistration {
            requireSignedIn(uid)
            return database().collectionGroup(INCOMING_REQUESTS)
                .whereEqualTo("senderUid", uid)
                .whereIn(
                    "status",
                    SocialContactRequestStatus.values().map(SocialContactRequestStatus::firestoreValue)
                )
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(MAX_CONTACT_REQUESTS.toLong())
                .addSnapshotListener { snapshot, listenerError ->
                    if (listenerError != null) {
                        onError(listenerError)
                        return@addSnapshotListener
                    }
                    if (snapshot == null) {
                        onError(IllegalStateException("Could not load sent contact requests."))
                        return@addSnapshotListener
                    }
                    try {
                        onChange(snapshot.documents.map { document ->
                            check(document.getString("senderUid") == uid) {
                                "A sent contact request has an invalid sender."
                            }
                            SocialOutgoingContactRequest(
                                recipientUid = document.getString("recipientUid")
                                    ?: error("A sent contact request is missing its recipient."),
                                status = SocialContactRequestStatus.fromFirestore(document.getString("status"))
                            )
                        })
                    } catch (exception: Exception) {
                        onError(exception)
                    }
                }
    }

    suspend fun acceptContactRequest(uid: String, request: SocialContactRequest): SocialConversation {
        requireSignedIn(uid)
        require(request.id == request.sender.uid)
        val database = database()
        val requestRef = database.collection(CONTACT_REQUESTS).document(uid)
            .collection(INCOMING_REQUESTS).document(request.id)
        val conversationRef = database.collection(CHATS).document(socialConversationId(uid, request.id))
        val approvalRef = database.collection(CONTACT_APPROVALS).document(conversationRef.id)
        val ownProfileRef = database.collection(PROFILES).document(uid)
        val senderProfileRef = database.collection(PROFILES).document(request.id)
        return database.runTransaction { transaction ->
            val requestSnapshot = transaction.get(requestRef)
            check(requestSnapshot.exists() && requestSnapshot.getString("status") == "pending") {
                "This contact request is no longer available."
            }
            check(requestSnapshot.getString("conversationId") == conversationRef.id) {
                "This contact request is invalid."
            }
            val existing = transaction.get(conversationRef)
            val ownProfile = transaction.get(ownProfileRef).toPublicPersonProfile()
            val senderProfile = transaction.get(senderProfileRef).toPublicPersonProfile()
            check(ownProfile.isPublic && senderProfile.isPublic
                && ownProfile.ageCohort == senderProfile.ageCohort
            ) { "Both public profiles must remain available to start a chat." }
            val conversation = if (existing.exists()) {
                val members = existing.get("members") as? List<*>
                check(members?.contains(uid) == true && members.contains(request.id)) {
                    "This conversation is not available."
                }
                existing.toSocialConversation(uid)
            } else {
                transaction.set(conversationRef, newConversationData(uid, ownProfile, senderProfile))
                transaction.set(approvalRef, mapOf(
                    "conversationId" to conversationRef.id,
                    "recipientUid" to uid,
                    "senderUid" to request.id,
                    "members" to listOf(uid, request.id).sorted(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                ))
                SocialConversation(conversationRef.id, senderProfile, "", 0L)
            }
            transaction.update(requestRef, mapOf(
                "status" to "accepted",
                "respondedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            ))
            conversation
        }.await()
    }

    suspend fun ignoreContactRequest(uid: String, request: SocialContactRequest) {
        updateContactRequest(uid, request, "ignored")
    }

    suspend fun blockContactRequest(uid: String, request: SocialContactRequest) {
        requireSignedIn(uid)
        require(request.id == request.sender.uid)
        val database = database()
        val requestRef = database.collection(CONTACT_REQUESTS).document(uid)
            .collection(INCOMING_REQUESTS).document(request.id)
        val blockRef = database.collection(BLOCKS).document(uid)
            .collection(BLOCKED_USERS).document(request.id)
        database.runTransaction { transaction ->
            val requestSnapshot = transaction.get(requestRef)
            check(requestSnapshot.exists() && requestSnapshot.getString("status") == "pending") {
                "This contact request is no longer available."
            }
            transaction.set(blockRef, mapOf("createdAt" to FieldValue.serverTimestamp()))
            transaction.update(requestRef, mapOf(
                "status" to "ignored",
                "respondedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            ))
        }.await()
    }

    private suspend fun updateContactRequest(uid: String, request: SocialContactRequest, status: String) {
        requireSignedIn(uid)
        require(request.id == request.sender.uid)
        database().collection(CONTACT_REQUESTS).document(uid)
            .collection(INCOMING_REQUESTS).document(request.id)
            .update(mapOf(
                "status" to status,
                "respondedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )).await()
    }

    fun listenConversations(
        uid: String,
        onChange: (List<SocialConversation>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CHATS)
            .whereArrayContains("members", uid)
            .limit(MAX_CONVERSATIONS.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                    return@addSnapshotListener
                }
                if (snapshot == null) {
                    onError(IllegalStateException("Could not load conversations."))
                    return@addSnapshotListener
                }
                try {
                    onChange(snapshot.documents.map { it.toSocialConversation(uid) }
                        .sortedByDescending { it.lastMessageAtMillis })
                } catch (exception: Exception) {
                    onError(exception)
                }
            }
    }

    suspend fun markConversationRead(uid: String, conversationId: String) {
            requireSignedIn(uid)
            val conversation = database().collection(CHATS).document(conversationId)
            database().runTransaction { transaction ->
                val snapshot = transaction.get(conversation)
                check(snapshot.exists()) { "This conversation is not available." }
                val members = snapshot.get("members") as? List<*>
                    ?: error("A conversation is missing its participants.")
                check(uid in members) { "This conversation is not available." }
                val peerUid = members.filterIsInstance<String>().firstOrNull { it != uid }
                    ?: error("A conversation is missing the other participant.")
                val unreadCounts = snapshot.get("unreadCounts") as? Map<*, *>
                val ownUnreadCount = (unreadCounts?.get(uid) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                if (ownUnreadCount > 0L) {
                    val peerUnreadCount = (unreadCounts?.get(peerUid) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                    transaction.update(conversation, "unreadCounts", mapOf(uid to 0L, peerUid to peerUnreadCount))
                }
            }.await()
    }

    fun listenMessages(
        uid: String,
        conversationId: String,
        onChange: (List<SocialChatMessage>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CHATS).document(conversationId)
            .collection(MESSAGES)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(MAX_SOCIAL_CHAT_MESSAGES.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                    return@addSnapshotListener
                }
                if (snapshot == null) {
                    onError(IllegalStateException("Could not load messages."))
                    return@addSnapshotListener
                }
                try {
                    onChange(snapshot.documents.map { it.toSocialChatMessage() }
                        .sortedBy { it.createdAtMillis })
                } catch (exception: Exception) {
                    onError(exception)
                }
            }
    }

    suspend fun loadOlderMessages(
        uid: String,
        conversationId: String,
        beforeMessageId: String
    ): OlderSocialMessagePage {
        requireSignedIn(uid)
        require(isValidSocialMessageId(beforeMessageId)) { "The message history cursor is invalid." }
        val collection = database().collection(CHATS).document(conversationId).collection(MESSAGES)
        val cursor = collection.document(beforeMessageId).get().await()
        check(cursor.exists()) { "The last visible message is no longer available." }
        val page = collection
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .startAfter(cursor)
            .limit((MAX_SOCIAL_CHAT_MESSAGES + 1).toLong())
            .get()
            .await()
            .documents
        return OlderSocialMessagePage(
            messages = page.take(MAX_SOCIAL_CHAT_MESSAGES)
                .map { it.toSocialChatMessage() }
                .sortedBy { it.createdAtMillis },
            hasMore = page.size > MAX_SOCIAL_CHAT_MESSAGES
        )
    }

    suspend fun getConversation(uid: String, conversationId: String): SocialConversation? {
        requireSignedIn(uid)
        val snapshot = database().collection(CHATS).document(conversationId).get().await()
        return if (snapshot.exists()) snapshot.toSocialConversation(uid) else null
    }

    private fun circleGroupsCollection(ageCohort: String) = database().collection(
        when (ageCohort) {
            UNVERIFIED_COHORT -> UNVERIFIED_CIRCLE_GROUPS
            "teen", "adult" -> CIRCLE_GROUPS
            else -> error("The Circle age cohort is invalid.")
        }
    )

    private fun circleGroupDocument(groupId: String, ageCohort: String) =
        circleGroupsCollection(ageCohort).document(groupId)

    private fun circleGroupInvites(group: DocumentReference, ageCohort: String) =
        group.collection(
            if (ageCohort == UNVERIFIED_COHORT) UNVERIFIED_CIRCLE_GROUP_INVITES
            else CIRCLE_GROUP_INVITES
        )

    fun listenCircleGroups(
        uid: String,
        ageCohort: String,
        onChange: (List<CircleGroup>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        if (ageCohort == UNVERIFIED_COHORT) {
            return listenCircleGroupsIn(uid, ageCohort, onChange, onError)
        }
        // After an 18+ check moves the account from "unverified" to "teen"/"adult", groups joined
        // before the switch stay visible (read-only) next to the current cohort's groups.
        var current: List<CircleGroup> = emptyList()
        var legacy: List<CircleGroup> = emptyList()
        var currentLoaded = false
        fun publish() {
            if (currentLoaded) {
                onChange((current + legacy).distinctBy { it.ageCohort + "/" + it.id }
                    .sortedByDescending { it.lastMessageAtMillis })
            }
        }
        val currentRegistration = listenCircleGroupsIn(uid, ageCohort, {
            current = it
            currentLoaded = true
            publish()
        }, onError)
        val legacyRegistration = listenCircleGroupsIn(uid, UNVERIFIED_COHORT, {
            legacy = it
            publish()
        }, {
            // Legacy history is best effort; never block the current cohort's groups on it.
            legacy = emptyList()
            publish()
        })
        return ListenerRegistration {
            currentRegistration.remove()
            legacyRegistration.remove()
        }
    }

    private fun listenCircleGroupsIn(
        uid: String,
        ageCohort: String,
        onChange: (List<CircleGroup>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        return circleGroupsCollection(ageCohort)
            .whereArrayContains("members", uid)
            .limit(MAX_CONVERSATIONS.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                } else if (snapshot == null) {
                    onError(IllegalStateException("Could not load Circle groups."))
                } else {
                    try {
                        onChange(snapshot.documents.map { it.toCircleGroup(ageCohort) }
                            .sortedByDescending { it.lastMessageAtMillis })
                    } catch (exception: Exception) {
                        onError(exception)
                    }
                }
            }
    }

    suspend fun createCircleGroup(uid: String, name: String, ageCohort: String): CircleGroup {
        requireSignedIn(uid)
        val trimmed = name.trim()
        require(trimmed.length in 1..80) { "Group names must contain 1–80 characters." }
        val group = circleGroupsCollection(ageCohort).document()
        group.set(mapOf(
            "members" to listOf(uid),
            "admins" to listOf(uid),
            "createdBy" to uid,
            "name" to trimmed,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "lastMessage" to "",
            "lastMessageSenderUid" to "",
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "lastMessageId" to ""
        )).await()
        return CircleGroup(group.id, trimmed, listOf(uid), listOf(uid), "", System.currentTimeMillis(), ageCohort)
    }

    suspend fun inviteCircleGroupMember(uid: String, groupId: String, inviteeUid: String, ageCohort: String) {
        requireSignedIn(uid)
        require(groupId.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        require(inviteeUid.matches(Regex("[A-Za-z0-9:_-]{1,128}")) && inviteeUid != uid)
        val group = circleGroupDocument(groupId, ageCohort)
        val groupSnapshot = group.get().await()
        check(groupSnapshot.exists()) { "This group is no longer available." }
        val invite = mapOf(
                "groupId" to groupId,
                "groupName" to (groupSnapshot.getString("name") ?: "Circle group"),
                "inviteeUid" to inviteeUid,
                "invitedBy" to uid,
                "status" to "pending",
                "createdAt" to FieldValue.serverTimestamp()
            )
        circleGroupInvites(group, ageCohort).document(inviteeUid).set(invite).await()
    }

    fun listenCircleGroupInvites(
        uid: String,
        ageCohort: String,
        onChange: (List<Pair<String, String>>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        val invites = database().collectionGroup(
            if (ageCohort == UNVERIFIED_COHORT) UNVERIFIED_CIRCLE_GROUP_INVITES
            else CIRCLE_GROUP_INVITES
        )
            .whereEqualTo("inviteeUid", uid)
            .whereEqualTo("status", "pending")
        return invites
            .limit(MAX_CONTACT_REQUESTS.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                } else if (snapshot == null) {
                    onError(IllegalStateException("Could not load group invitations."))
                } else {
                    onChange(snapshot.documents.mapNotNull { invite ->
                        val groupId = invite.getString("groupId") ?: return@mapNotNull null
                        groupId to (invite.getString("groupName") ?: "Circle group")
                    })
                }
            }
    }

    suspend fun acceptCircleGroupInvite(uid: String, groupId: String, ageCohort: String) {
        requireSignedIn(uid)
        val database = database()
        val group = circleGroupDocument(groupId, ageCohort)
        val invite = circleGroupInvites(group, ageCohort).document(uid)
        database.runTransaction { transaction ->
            val groupSnapshot = transaction.get(group)
            val inviteSnapshot = transaction.get(invite)
            check(groupSnapshot.exists() && inviteSnapshot.getString("status") == "pending") {
                "This group invitation is no longer available."
            }
            val members = (groupSnapshot.get("members") as? List<*>)
                ?.filterIsInstance<String>() ?: error("The group membership is invalid.")
            check(uid !in members && members.size < MAX_CIRCLE_GROUP_MEMBERS) {
                "This group is full or you are already a member."
            }
            transaction.update(group, mapOf(
                "members" to (members + uid),
                "updatedAt" to FieldValue.serverTimestamp()
            ))
            transaction.update(invite, mapOf(
                "status" to "accepted",
                "acceptedAt" to FieldValue.serverTimestamp()
            ))
        }.await()
    }

    suspend fun renameCircleGroup(uid: String, groupId: String, name: String, ageCohort: String) {
        requireSignedIn(uid)
        val trimmed = name.trim()
        require(trimmed.length in 1..80) { "Group names must contain 1–80 characters." }
        circleGroupDocument(groupId, ageCohort).update(mapOf(
            "name" to trimmed,
            "updatedAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun leaveCircleGroup(uid: String, groupId: String, ageCohort: String) {
        requireSignedIn(uid)
        val database = database()
        val group = circleGroupDocument(groupId, ageCohort)
        database.runTransaction { transaction ->
            val snapshot = transaction.get(group)
            check(snapshot.exists()) { "This group is no longer available." }
            val members = (snapshot.get("members") as? List<*>)
                ?.filterIsInstance<String>() ?: error("The group membership is invalid.")
            check(uid in members) { "You are not a member of this group." }
            transaction.update(group, mapOf(
                "members" to members.filterNot { it == uid },
                "admins" to ((snapshot.get("admins") as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList()).filterNot { it == uid },
                "updatedAt" to FieldValue.serverTimestamp()
            ))
        }.await()
    }

    suspend fun removeCircleGroupMember(uid: String, groupId: String, memberUid: String, ageCohort: String) {
        requireSignedIn(uid)
        require(memberUid != uid)
        val database = database()
        val group = circleGroupDocument(groupId, ageCohort)
        database.runTransaction { transaction ->
            val snapshot = transaction.get(group)
            check(snapshot.exists()) { "This group is no longer available." }
            val members = (snapshot.get("members") as? List<*>)
                ?.filterIsInstance<String>() ?: error("The group membership is invalid.")
            check(memberUid in members) { "This person is not a member of the group." }
            transaction.update(group, mapOf(
                "members" to members.filterNot { it == memberUid },
                "updatedAt" to FieldValue.serverTimestamp()
            ))
        }.await()
    }

    suspend fun promoteCircleGroupAdmin(uid: String, groupId: String, memberUid: String, ageCohort: String) {
        requireSignedIn(uid)
        val group = circleGroupDocument(groupId, ageCohort)
        database().runTransaction { transaction ->
            val snapshot = transaction.get(group)
            check(snapshot.exists()) { "This group is no longer available." }
            val members = (snapshot.get("members") as? List<*>)
                ?.filterIsInstance<String>() ?: error("The group membership is invalid.")
            val admins = (snapshot.get("admins") as? List<*>)
                ?.filterIsInstance<String>() ?: error("The group admins are invalid.")
            check(memberUid in members && memberUid !in admins) {
                "This person cannot be made a group admin."
            }
            transaction.update(group, mapOf(
                "admins" to (admins + memberUid),
                "updatedAt" to FieldValue.serverTimestamp()
            ))
        }.await()
    }

    fun listenCircleGroupMessages(
        uid: String,
        groupId: String,
        ageCohort: String,
        onChange: (List<SocialChatMessage>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return circleGroupDocument(groupId, ageCohort)
            .collection(MESSAGES)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(MAX_SOCIAL_CHAT_MESSAGES.toLong())
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                } else if (snapshot == null) {
                    onError(IllegalStateException("Could not load group messages."))
                } else {
                    try {
                        onChange(snapshot.documents.map { it.toSocialChatMessage() }
                            .sortedBy { it.createdAtMillis })
                    } catch (exception: Exception) {
                        onError(exception)
                    }
                }
            }
    }

    suspend fun markCircleGroupMessagesRead(
        uid: String,
        groupId: String,
        ageCohort: String,
        messages: List<SocialChatMessage>
    ) {
        requireSignedIn(uid)
        require(uid.matches(Regex("[A-Za-z0-9:_-]{1,128}")))
        val unread = messages.filter { it.senderUid != uid && uid !in it.readBy }
        val group = circleGroupDocument(groupId, ageCohort)
        unread.chunked(450).forEach { page ->
            val batch = database().batch()
            page.forEach { message ->
                batch.update(
                    group.collection(MESSAGES).document(message.id),
                    "readAtByUid.$uid",
                    FieldValue.serverTimestamp()
                )
            }
            batch.commit().await()
        }
    }

    fun listenCircleGroupTyping(
        uid: String,
        groupId: String,
        ageCohort: String,
        onChange: (List<Pair<String, Long>>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return circleGroupDocument(groupId, ageCohort)
            .collection(TYPING_INDICATORS)
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                } else if (snapshot == null) {
                    onError(IllegalStateException("Could not load typing indicators."))
                } else {
                    val now = System.currentTimeMillis()
                    onChange(snapshot.documents.mapNotNull { document ->
                        val expiresAt = document.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
                        if (document.id != uid && expiresAt > now) document.id to expiresAt else null
                    })
                }
            }
    }

    suspend fun setCircleGroupTyping(uid: String, groupId: String, ageCohort: String, typing: Boolean) {
        requireSignedIn(uid)
        require(uid.matches(Regex("[A-Za-z0-9:_-]{1,128}")))
        val indicator = circleGroupDocument(groupId, ageCohort)
            .collection(TYPING_INDICATORS).document(uid)
        if (typing) {
            indicator.set(mapOf(
                "updatedAt" to FieldValue.serverTimestamp(),
                "expiresAt" to Timestamp(Date(System.currentTimeMillis() + 15_000L))
            )).await()
        } else {
            indicator.delete().await()
        }
    }

    suspend fun sendCircleGroupMessage(
        uid: String,
        groupId: String,
        ageCohort: String,
        text: String,
        clientMessageId: String
    ) {
        requireSignedIn(uid)
        val trimmed = text.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX_SOCIAL_MESSAGE_LENGTH)
        require(isValidSocialMessageId(clientMessageId))
        val database = database()
        val group = circleGroupDocument(groupId, ageCohort)
        val message = group.collection(MESSAGES).document(clientMessageId)
        val created = database.runTransaction { transaction ->
            val groupSnapshot = transaction.get(group)
            val existing = transaction.get(message)
            check(groupSnapshot.exists() && uid in (groupSnapshot.get("members") as? List<*>).orEmpty()) {
                "This group is not available."
            }
            if (existing.exists()) {
                check(existing.getString("senderUid") == uid && existing.getString("text") == trimmed) {
                    "A different message already uses this ID."
                }
                return@runTransaction false
            }
            transaction.update(group, mapOf(
                "lastMessage" to trimmed,
                "lastMessageSenderUid" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "lastMessageId" to clientMessageId
            ))
            transaction.set(message, mapOf(
                "senderUid" to uid,
                "text" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            ))
            true
        }.await()
        if (created) {
            try {
                PeopleMessageNotificationWork.enqueue(
                    applicationContext,
                    activeProfileNamespace(applicationContext),
                    uid,
                    groupId,
                    clientMessageId,
                    circleGroup = true,
                    circleGroupUnverified = ageCohort == UNVERIFIED_COHORT
                )
            } catch (error: Exception) {
                Log.e(TAG, "A sent Circle group message could not be queued for notification delivery.", error)
            }
        }
    }

    suspend fun registerCallToken(uid: String, token: String) {
        requireSignedIn(uid)
        require(token.length in 32..4096) { "Firebase returned an invalid call notification token." }
        database().collection(CALL_TOKENS).document(uid)
            .collection(CALL_TOKEN_DEVICES).document(notificationTokenId(token))
            .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    suspend fun registerPeopleMessageToken(uid: String, token: String) {
        requireSignedIn(uid)
        require(token.length in 32..4096) { "Firebase returned an invalid message notification token." }
        database().collection(MESSAGE_TOKENS).document(uid)
            .collection(CALL_TOKEN_DEVICES).document(notificationTokenId(token))
            .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    suspend fun removePeopleMessageToken(uid: String, token: String) {
        requireSignedIn(uid)
        database().collection(MESSAGE_TOKENS).document(uid)
            .collection(CALL_TOKEN_DEVICES).document(notificationTokenId(token))
            .delete()
            .await()
    }

    suspend fun removePeopleMessageToken(uid: String) {
        requireSignedIn(uid)
        val firebaseApp = app ?: throw IllegalStateException("Firebase is not configured for People notifications.")
        val token = FirebaseMessaging.getInstance().token.await()
        removePeopleMessageToken(uid, token)
    }

    suspend fun peopleMessageMessagingToken(uid: String): String {
        requireSignedIn(uid)
        val firebaseApp = app ?: throw IllegalStateException("Firebase is not configured for People notifications.")
        return FirebaseMessaging.getInstance().token.await()
            .also { registerPeopleMessageToken(uid, it) }
    }

    suspend fun removeCallToken(uid: String, token: String) {
        requireSignedIn(uid)
        database().collection(CALL_TOKENS).document(uid)
            .collection(CALL_TOKEN_DEVICES).document(notificationTokenId(token))
            .delete()
            .await()
    }

    suspend fun messagingToken(uid: String): String {
        requireSignedIn(uid)
        val firebaseApp = app ?: throw IllegalStateException("Firebase is not configured for People calls.")
        return FirebaseMessaging.getInstance().token.await()
            .also { registerCallToken(uid, it) }
    }

    suspend fun createCall(
        uid: String,
        chatId: String,
        peerUid: String,
        mediaType: String,
        offerSdp: String,
        ringExpiresAtMillis: Long,
        expiresAtMillis: Long,
        circle: Boolean = false,
        recordingRequested: Boolean = false
    ): String {
        requireSignedIn(uid)
        require(peerUid.isNotBlank() && peerUid != uid)
        require(mediaType in PEOPLE_CALL_MEDIA_TYPES) { "This call type is not supported." }
        require(offerSdp.isNotBlank() && offerSdp.length <= MAX_CALL_SDP_LENGTH)
        require(ringExpiresAtMillis > System.currentTimeMillis() && expiresAtMillis > ringExpiresAtMillis)
        if (circle) {
            require(chatId == circleDirectChatId(uid, peerUid)) { "This Circle chat does not match the call." }
        }
        val call = database().collection(callChatCollection(circle)).document(chatId)
            .collection(CALLS).document(UUID.randomUUID().toString())
        call.set(mapOf(
            "callerUid" to uid,
            "calleeUid" to peerUid,
            "mediaType" to mediaType,
            "status" to "ringing",
            "offer" to mapOf("type" to "offer", "sdp" to offerSdp),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "ringExpiresAt" to Timestamp(Date(ringExpiresAtMillis)),
            "expiresAt" to Timestamp(Date(expiresAtMillis)),
            "recordingRequested" to recordingRequested
        )).await()
        return call.id
    }

    suspend fun getCall(
        uid: String,
        chatId: String,
        callId: String,
        circle: Boolean = false
    ): PeopleCallRecord? {
        requireSignedIn(uid)
        val snapshot = callReference(chatId, callId, circle).get().await()
        return if (snapshot.exists()) snapshot.toPeopleCallRecord(chatId) else null
    }

    fun listenCall(
        uid: String,
        chatId: String,
        callId: String,
        onChange: (PeopleCallRecord?) -> Unit,
        onError: (Exception) -> Unit,
        circle: Boolean = false
    ): ListenerRegistration {
        requireSignedIn(uid)
        return callReference(chatId, callId, circle).addSnapshotListener { snapshot, listenerError ->
            if (listenerError != null) {
                onError(listenerError)
                return@addSnapshotListener
            }
            try {
                onChange(snapshot?.takeIf { it.exists() }?.toPeopleCallRecord(chatId))
            } catch (exception: Exception) {
                onError(exception)
            }
        }
    }

    fun listenCallCandidates(
        uid: String,
        chatId: String,
        callId: String,
        remoteIsCallee: Boolean,
        onChange: (List<PeopleCallCandidate>) -> Unit,
        onError: (Exception) -> Unit,
        circle: Boolean = false
    ): ListenerRegistration {
        requireSignedIn(uid)
        val collection = if (remoteIsCallee) CALLEE_CANDIDATES else CALLER_CANDIDATES
        return callReference(chatId, callId, circle).collection(collection)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, listenerError ->
                if (listenerError != null) {
                    onError(listenerError)
                    return@addSnapshotListener
                }
                if (snapshot == null) {
                    onError(IllegalStateException("Could not load call connection data."))
                    return@addSnapshotListener
                }
                try {
                    onChange(snapshot.documents.map { document ->
                        PeopleCallCandidate(
                            id = document.id,
                            sdp = document.getString("sdp")
                                ?: error("A call candidate is missing its SDP."),
                            sdpMid = document.getString("sdpMid"),
                            sdpMLineIndex = document.getLong("sdpMLineIndex")?.toInt()
                                ?: error("A call candidate is missing its media line.")
                        )
                    })
                } catch (exception: Exception) {
                    onError(exception)
                }
            }
    }

    suspend fun addCallCandidate(
        uid: String,
        chatId: String,
        callId: String,
        localIsCaller: Boolean,
        candidate: PeopleCallCandidate,
        expiresAtMillis: Long,
        circle: Boolean = false
    ) {
        requireSignedIn(uid)
        require(candidate.sdp.isNotBlank() && candidate.sdp.length <= MAX_CALL_CANDIDATE_LENGTH)
        val collection = if (localIsCaller) CALLER_CANDIDATES else CALLEE_CANDIDATES
        callReference(chatId, callId, circle).collection(collection).document()
            .set(mapOf(
                "sdp" to candidate.sdp,
                "sdpMid" to candidate.sdpMid,
                "sdpMLineIndex" to candidate.sdpMLineIndex,
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to Timestamp(Date(expiresAtMillis))
            )).await()
    }

    suspend fun answerCall(
        uid: String,
        chatId: String,
        callId: String,
        answerSdp: String,
        circle: Boolean = false,
        recordingConsent: Boolean = false
    ) {
        requireSignedIn(uid)
        require(answerSdp.isNotBlank() && answerSdp.length <= MAX_CALL_SDP_LENGTH)
        callReference(chatId, callId, circle).update(mapOf(
            "status" to "accepted",
            "answer" to mapOf("type" to "answer", "sdp" to answerSdp),
            "updatedAt" to FieldValue.serverTimestamp(),
            "calleeRecordingConsent" to recordingConsent
        )).await()
    }

    suspend fun updateCallStatus(
        uid: String,
        chatId: String,
        callId: String,
        status: String,
        circle: Boolean = false
    ) {
        requireSignedIn(uid)
        require(status in setOf("rejected", "cancelled", "missed", "ended"))
        callReference(chatId, callId, circle).update(mapOf(
            "status" to status,
            "updatedAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun notifyIncomingCall(uid: String, chatId: String, callId: String, circle: Boolean = false) {
        requireSignedIn(uid)
        callApiClient.notifyIncomingCall(uid, chatId, callId, circle)
    }

    suspend fun notifyNewMessage(uid: String, chatId: String, messageId: String) {
        requireSignedIn(uid)
        callApiClient.notifyNewMessage(uid, chatId, messageId)
    }

    suspend fun notifyCircleGroupMessage(uid: String, groupId: String, messageId: String, unverified: Boolean) {
        requireSignedIn(uid)
        callApiClient.notifyCircleGroupMessage(uid, groupId, messageId, unverified)
    }

    suspend fun callIceServers(uid: String, chatId: String, callId: String): List<PeopleIceServer> {
        requireSignedIn(uid)
        return callApiClient.iceServers(uid, chatId, callId)
    }

    suspend fun sendMessage(uid: String, conversationId: String, text: String, clientMessageId: String) {
        requireSignedIn(uid)
        val trimmed = text.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX_SOCIAL_MESSAGE_LENGTH) {
            "Messages must contain 1–2,000 characters."
        }
        require(isValidSocialMessageId(clientMessageId)) { "The message ID is invalid." }
        val database = database()
        val conversation = database.collection(CHATS).document(conversationId)
        val message = conversation.collection(MESSAGES).document(clientMessageId)
        val created = database.runTransaction { transaction ->
            val conversationSnapshot = transaction.get(conversation)
            val existingMessage = transaction.get(message)
            check(conversationSnapshot.exists()) { "This conversation is not available." }
            val members = conversationSnapshot.get("members") as? List<*>
                ?: error("A conversation is missing its participants.")
            check(uid in members) { "This conversation is not available." }
            if (existingMessage.exists()) {
                check(
                    existingMessage.getString("senderUid") == uid
                        && existingMessage.getString("text") == trimmed
                ) { "A different message already uses this ID." }
                return@runTransaction false
            }
            val peerUid = members.filterIsInstance<String>().firstOrNull { it != uid }
                ?: error("A conversation is missing the other participant.")
            val unreadCounts = conversationSnapshot.get("unreadCounts") as? Map<*, *>
            val ownUnreadCount = (unreadCounts?.get(uid) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            val peerUnreadCount = (unreadCounts?.get(peerUid) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            transaction.update(conversation, mapOf(
                "lastMessage" to trimmed,
                "lastMessageSenderUid" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "lastMessageId" to message.id,
                "unreadCounts" to mapOf(uid to ownUnreadCount, peerUid to peerUnreadCount + 1L)
            ))
            transaction.set(message, mapOf(
                "senderUid" to uid,
                "text" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            ))
            true
        }.await()
        if (created) {
            try {
                PeopleMessageNotificationWork.enqueue(
                    applicationContext,
                    activeProfileNamespace(applicationContext),
                    uid,
                    conversationId,
                    clientMessageId
                )
            } catch (error: Exception) {
                Log.e(TAG, "A sent People message could not be queued for notification delivery.", error)
            }
        }
    }

    suspend fun blockUser(uid: String, peerUid: String) {
        requireSignedIn(uid)
        require(peerUid.isNotBlank() && peerUid != uid)
        database().collection(BLOCKS).document(uid)
            .collection(BLOCKED_USERS).document(peerUid)
            .set(mapOf("createdAt" to FieldValue.serverTimestamp())).await()
    }

    suspend fun blockCircleGroupMember(uid: String, groupId: String, peerUid: String, ageCohort: String) {
        requireSignedIn(uid)
        require(groupId.isNotBlank() && peerUid.isNotBlank() && peerUid != uid)
        circleGroupDocument(groupId, ageCohort)
            .collection("blockedUsers").document(peerUid)
            .set(
                mapOf(
                    "blockedUid" to peerUid,
                    "blockedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun reportUser(uid: String, peerUid: String, conversationId: String, reason: String) {
        val trimmed = validatedReportReason(uid, peerUid, reason)
        database().collection(REPORTS).add(mapOf(
            "reporterUid" to uid,
            "targetUid" to peerUid,
            "conversationId" to conversationId,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun reportContactRequest(uid: String, peerUid: String, reason: String) {
        val trimmed = validatedReportReason(uid, peerUid, reason)
        database().collection(REPORTS).add(mapOf(
            "reporterUid" to uid,
            "targetUid" to peerUid,
            "contactRequestId" to peerUid,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun reportPublicProfile(uid: String, peerUid: String, reason: String) {
        val trimmed = validatedReportReason(uid, peerUid, reason)
        database().collection(REPORTS).add(mapOf(
            "reporterUid" to uid,
            "targetUid" to peerUid,
            "profileUid" to peerUid,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun reportCircleGroupMember(
        uid: String,
        groupId: String,
        peerUid: String,
        reason: String,
        ageCohort: String
    ) {
        val trimmed = validatedReportReason(uid, peerUid, reason)
        require(groupId.isNotBlank())
        database().collection(SAFETY_REPORTS).add(mapOf(
            "reporterUid" to uid,
            "surface" to if (ageCohort == UNVERIFIED_COHORT) "unverified_circle_group" else "circle_group",
            "groupId" to groupId,
            "targetId" to peerUid,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun reportAiCharacter(uid: String, friendId: String, reason: String) {
        requireSignedIn(uid)
        val trimmed = reason.trim()
        require(friendId.isNotBlank() && friendId.length <= 128 && trimmed.length in 3..500)
        database().collection(SAFETY_REPORTS).add(mapOf(
            "reporterUid" to uid,
            "surface" to "explore_ai",
            "targetId" to friendId,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun reportCipherMember(uid: String, chatId: String, peerUid: String, reason: String) {
        val trimmed = validatedReportReason(uid, peerUid, reason)
        require(chatId.isNotBlank())
        database().collection(SAFETY_REPORTS).add(mapOf(
            "reporterUid" to uid,
            "surface" to "cipher",
            "conversationId" to chatId,
            "targetId" to peerUid,
            "reason" to trimmed,
            "priorityReview" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    private fun validatedReportReason(uid: String, peerUid: String, reason: String): String {
        requireSignedIn(uid)
        val trimmed = reason.trim()
        require(peerUid.isNotBlank() && peerUid != uid && trimmed.length in 3..500) {
            "Choose a reason between 3 and 500 characters."
        }
        return trimmed
    }

    private fun validateProfile(profile: PublicPersonProfile) {
        require(profile.uid.isNotBlank())
        require(profile.displayName.isNotBlank() && profile.displayName.length <= 60)
        require(profile.ageCohort == "adult")
        require(profile.ageBand in setOf("18–24", "25–34", "35+"))
        require(profile.gender.isNotBlank() && profile.gender.length <= 40)
        require(profile.country.isNotBlank() && profile.country.length <= 80)
        require(profile.bio.length <= 500 && profile.interests.length <= 300)
        require(profile.contactPolicy in PeopleContactPolicy.values())
    }

    private fun callReference(chatId: String, callId: String, circle: Boolean = false) =
        database().collection(callChatCollection(circle)).document(chatId).collection(CALLS).document(callId)

    /** People (18+) calls live under peopleChats; Friend Circle 1:1 calls live under circleDirectChats. */
    private fun callChatCollection(circle: Boolean) = if (circle) CIRCLE_DIRECT_CHATS else CHATS

    private fun DocumentSnapshot.toPeopleCallRecord(chatId: String): PeopleCallRecord {
        fun description(key: String, required: Boolean): PeopleCallDescription? {
            val fields = get(key) as? Map<*, *> ?: if (required) error("A call is missing its $key.") else return null
            if (!required && fields.isEmpty()) return null
            return PeopleCallDescription(
                type = fields["type"] as? String ?: error("A call has an invalid $key type."),
                sdp = fields["sdp"] as? String ?: error("A call is missing its $key SDP.")
            )
        }
        return PeopleCallRecord(
            id = id,
            chatId = chatId,
            callerUid = getString("callerUid") ?: error("A call is missing its caller."),
            calleeUid = getString("calleeUid") ?: error("A call is missing its recipient."),
            mediaType = (getString("mediaType") ?: "audio").also {
                require(it in PEOPLE_CALL_MEDIA_TYPES) { "A call has an unsupported media type." }
            },
            status = getString("status") ?: error("A call is missing its status."),
            offer = checkNotNull(description("offer", true)) { "A call is missing its offer." },
            answer = description("answer", false),
            ringExpiresAtMillis = getTimestamp("ringExpiresAt")?.toDate()?.time
                ?: error("A call is missing its ring expiry."),
            expiresAtMillis = getTimestamp("expiresAt")?.toDate()?.time
                ?: error("A call is missing its expiry."),
            recordingRequested = getBoolean("recordingRequested") ?: false,
            calleeRecordingConsent = getBoolean("calleeRecordingConsent") ?: false
        )
    }

    private fun PublicPersonProfile.toFirestoreMap(): Map<String, Any> = mapOf(
        "displayName" to displayName,
        "ageBand" to ageBand,
        "ageCohort" to ageCohort,
        "gender" to gender,
        "country" to country,
        "bio" to bio,
        "interests" to interests,
        "contactPolicy" to contactPolicy.firestoreValue,
        "isPublic" to isPublic
    )

    private fun newConversationData(
        createdBy: String,
        firstProfile: PublicPersonProfile,
        secondProfile: PublicPersonProfile
    ): Map<String, Any> {
        val members = listOf(firstProfile.uid, secondProfile.uid).sorted()
        return mapOf(
            "members" to members,
            "ageCohort" to firstProfile.ageCohort,
            "memberProfiles" to mapOf(
                firstProfile.uid to firstProfile.toFirestoreMap().filterKeys { it != "isPublic" },
                secondProfile.uid to secondProfile.toFirestoreMap().filterKeys { it != "isPublic" }
            ),
            "createdBy" to createdBy,
            "createdAt" to FieldValue.serverTimestamp(),
            "lastMessage" to "",
            "lastMessageSenderUid" to "",
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "lastMessageId" to "",
            "unreadCounts" to mapOf(firstProfile.uid to 0L, secondProfile.uid to 0L)
        )
    }

    private fun DocumentSnapshot.toPublicPersonProfile(): PublicPersonProfile {
        fun requiredString(field: String): String =
            getString(field)?.takeIf(String::isNotBlank)
                ?: error("A public profile is missing $field.")

        return PublicPersonProfile(
            uid = id,
            displayName = requiredString("displayName"),
            ageBand = requiredString("ageBand"),
            ageCohort = requiredString("ageCohort"),
            gender = requiredString("gender"),
            country = requiredString("country"),
            bio = getString("bio").orEmpty(),
            interests = getString("interests").orEmpty(),
            isPublic = getBoolean("isPublic") ?: error("A public profile is missing its visibility setting."),
            contactPolicy = PeopleContactPolicy.fromFirestore(getString("contactPolicy"))
        )
    }

    private fun DocumentSnapshot.toSocialContactRequest(): SocialContactRequest {
        val profile = get("senderProfile") as? Map<*, *>
            ?: error("A contact request is missing the sender profile.")
        fun requiredString(key: String) = profile[key] as? String
            ?: error("A contact request profile is missing $key.")
        val senderUid = getString("senderUid")
            ?: error("A contact request is missing its sender.")
        return SocialContactRequest(
            id = senderUid,
            sender = PublicPersonProfile(
                uid = senderUid,
                displayName = requiredString("displayName"),
                ageBand = requiredString("ageBand"),
                ageCohort = requiredString("ageCohort"),
                gender = requiredString("gender"),
                country = requiredString("country"),
                bio = profile["bio"] as? String ?: "",
                interests = profile["interests"] as? String ?: "",
                isPublic = false,
                contactPolicy = PeopleContactPolicy.fromFirestore(profile["contactPolicy"] as? String)
            )
        )
    }

    private fun DocumentSnapshot.toSocialConversation(uid: String): SocialConversation {
        val members = get("members") as? List<*>
            ?: error("A conversation is missing its participants.")
        val peerUid = members.filterIsInstance<String>().firstOrNull { it != uid }
            ?: error("A conversation is missing the other participant.")
        val memberProfiles = get("memberProfiles") as? Map<*, *>
            ?: error("A conversation is missing its participant profiles.")
        val peerFields = memberProfiles[peerUid] as? Map<*, *>
            ?: error("A conversation is missing the other participant's profile.")
        fun peerString(key: String) = peerFields[key] as? String
            ?: error("A conversation profile is missing $key.")
        val ageCohort = getString("ageCohort")
            ?: error("A conversation is missing its age group.")
        val peer = PublicPersonProfile(
            uid = peerUid,
            displayName = peerString("displayName"),
            ageBand = peerString("ageBand"),
            ageCohort = ageCohort,
            gender = peerString("gender"),
            country = peerString("country"),
            bio = peerString("bio"),
            interests = peerString("interests"),
            isPublic = false,
            contactPolicy = PeopleContactPolicy.fromFirestore(peerFields["contactPolicy"] as? String)
        )
        return SocialConversation(
            id = id,
            peer = peer,
            lastMessage = getString("lastMessage").orEmpty(),
            lastMessageAtMillis = getTimestamp("lastMessageAt")?.toDate()?.time ?: 0L,
            unreadCount = ((get("unreadCounts") as? Map<*, *>)?.get(uid) as? Number)
                ?.toInt()?.coerceAtLeast(0) ?: 0
        )
    }

    private fun DocumentSnapshot.toCircleGroup(ageCohort: String): CircleGroup {
        val members = (get("members") as? List<*>)?.filterIsInstance<String>()
            ?: error("A Circle group is missing its members.")
        val admins = (get("admins") as? List<*>)?.filterIsInstance<String>()
            ?: error("A Circle group is missing its admins.")
        return CircleGroup(
            id = id,
            name = getString("name") ?: error("A Circle group is missing its name."),
            members = members,
            admins = admins,
            lastMessage = getString("lastMessage").orEmpty(),
            lastMessageAtMillis = getTimestamp("lastMessageAt")?.toDate()?.time ?: 0L,
            ageCohort = ageCohort
        )
    }


    fun listenCircleContacts(
        uid: String,
        onError: (Exception) -> Unit,
        onContacts: (List<CircleContact>) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val contacts = snapshot?.documents.orEmpty().mapNotNull { document ->
                    val peer = document.id
                    val status = document.getString("status").orEmpty()
                    val source = document.getString("source").orEmpty()
                    if (peer.isBlank() || status !in setOf("pending", "accepted")) null
                    else CircleContact(peer, status, source, incoming = status == "pending")
                }
                onContacts(contacts)
            }
    }

    fun listenIncomingCircleContactRequests(
        uid: String,
        onError: (Exception) -> Unit,
        onRequests: (List<CircleContact>) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS)
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val requests = snapshot?.documents.orEmpty().map { document ->
                    CircleContact(
                        uid = document.id,
                        status = "pending",
                        source = document.getString("source").orEmpty(),
                        incoming = true
                    )
                }
                onRequests(requests)
            }
    }

    suspend fun ensureCirclePrivacyProfile(uid: String, ageCohort: String): CirclePrivacyProfile {
        requireSignedIn(uid)
        require(ageCohort in setOf("unverified", "teen", "adult"))
        val document = database().collection(CIRCLE_PROFILES).document(uid)
        val existing = document.get().await()
        if (existing.exists()) {
            if (existing.getString("ageCohort") != ageCohort && ageCohort != "adult") {
                document.update(
                    mapOf(
                        "ageCohort" to ageCohort,
                        "handleLookupEnabled" to false,
                        "lastSeenVisibility" to "nobody",
                        "onlineVisibility" to "nobody",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                return document.get().await().toCirclePrivacyProfile(uid, ageCohort)
            }
            if (existing.getString("ageCohort") != ageCohort) {
                document.update(
                    mapOf(
                        "ageCohort" to ageCohort,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                return document.get().await().toCirclePrivacyProfile(uid, ageCohort)
            }
            return existing.toCirclePrivacyProfile(uid, ageCohort)
        }
        val privateDefaults = ageCohort != "adult"
        val profile = mapOf(
            "uid" to uid,
            "ageCohort" to ageCohort,
            "handleLookupEnabled" to false,
            "lastSeenVisibility" to if (privateDefaults) "nobody" else "contacts",
            "onlineVisibility" to if (privateDefaults) "nobody" else "contacts",
            "photoVisibility" to "contacts",
            "updatedAt" to FieldValue.serverTimestamp()
        )
        document.set(profile).await()
        return CirclePrivacyProfile(
            uid = uid,
            ageCohort = ageCohort,
            handleLookupEnabled = false,
            lastSeenVisibility = if (privateDefaults) "nobody" else "contacts",
            onlineVisibility = if (privateDefaults) "nobody" else "contacts",
            photoVisibility = "contacts"
        )
    }

    suspend fun updateCirclePrivacyProfile(
        uid: String,
        ageCohort: String,
        handleLookupEnabled: Boolean,
        lastSeenVisibility: String,
        onlineVisibility: String
    ) {
        requireSignedIn(uid)
        require(ageCohort in setOf("unverified", "teen", "adult"))
        val privateDefaults = ageCohort != "adult"
        val lastSeen = if (privateDefaults) "nobody" else lastSeenVisibility
        val online = if (privateDefaults) "nobody" else onlineVisibility
        database().collection(CIRCLE_PROFILES).document(uid).update(
            mapOf(
                "uid" to uid,
                "ageCohort" to ageCohort,
                "handleLookupEnabled" to handleLookupEnabled,
                "lastSeenVisibility" to lastSeen,
                "onlineVisibility" to online,
                "photoVisibility" to "contacts",
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun claimCircleHandle(uid: String, ageCohort: String, handle: String) {
        requireSignedIn(uid)
        val normalized = normalizeCircleHandle(handle)
        require(isValidCircleHandle(normalized)) { "Choose a handle that starts with a letter and uses 3 to 20 letters, numbers, or underscores." }
        ensureCirclePrivacyProfile(uid, ageCohort)
        if (ageCohort != "adult") {
            val profile = database().collection(CIRCLE_PROFILES).document(uid).get().await()
            check(profile.getBoolean("handleLookupEnabled") == true) {
                "Turn on handle lookup before claiming a handle."
            }
        }
        database().collection(CIRCLE_HANDLES).document(normalized).set(
            mapOf(
                "ownerUid" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun currentCircleHandle(uid: String): String? {
        requireSignedIn(uid)
        val snapshot = database().collection(CIRCLE_HANDLES).whereEqualTo("ownerUid", uid).limit(5).get().await()
        // list is denied by rules; owner get of known id only. Keep local cache via returned claims.
        return null
    }

    suspend fun createCircleInviteLink(uid: String, ageCohort: String): String {
        requireSignedIn(uid)
        ensureCirclePrivacyProfile(uid, ageCohort)
        val token = newCircleInviteToken()
        database().collection(CIRCLE_INVITE_LINKS).document(token).set(
            mapOf(
                "ownerUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to com.google.firebase.Timestamp(Date(System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000))
            )
        ).await()
        return token
    }

    suspend fun revokeCircleInviteLink(uid: String, token: String) {
        requireSignedIn(uid)
        require(token.matches(CIRCLE_INVITE_TOKEN_PATTERN.toRegex()))
        database().collection(CIRCLE_INVITE_LINKS).document(token).delete().await()
    }

    /**
     * Publishes the name (and @handle, if claimed) that your Circle contacts see instead of your uid.
     * Needs the circleProfileCards rules; until they are live this fails quietly and peers see a neutral label.
     */
    suspend fun publishCircleProfileCard(uid: String, displayName: String, handle: String) {
        requireSignedIn(uid)
        val name = sanitizeCircleDisplayName(displayName)
        if (name.isBlank()) return
        val normalizedHandle = normalizeCircleHandle(handle).takeIf(::isValidCircleHandle).orEmpty()
        val cached = CircleProfileCardCache.get(uid)
        if (cached != null && cached.displayName == name && cached.handle == normalizedHandle) return
        database().collection(CIRCLE_PROFILE_CARDS).document(uid).set(
            mapOf(
                "displayName" to name,
                "handle" to normalizedHandle,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        CircleProfileCardCache.put(CircleProfileCard(uid, name, normalizedHandle))
    }

    /** A contact's card, or null when it is missing or not readable (older rules, removed contact, block). */
    suspend fun circleProfileCard(uid: String, peerUid: String): CircleProfileCard? {
        requireSignedIn(uid)
        if (peerUid.isBlank()) return null
        CircleProfileCardCache.get(peerUid)?.let { return it }
        return try {
            val snapshot = database().collection(CIRCLE_PROFILE_CARDS).document(peerUid).get().await()
            if (!snapshot.exists()) return null
            CircleProfileCard(
                uid = peerUid,
                displayName = sanitizeCircleDisplayName(snapshot.getString("displayName").orEmpty()),
                handle = snapshot.getString("handle").orEmpty().takeIf(::isValidCircleHandle).orEmpty()
            ).also(CircleProfileCardCache::put)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            Log.w("PeopleRepository", "Circle profile card unavailable.", error)
            null
        }
    }

    suspend fun lookupCircleHandle(uid: String, handle: String): String {
        requireSignedIn(uid)
        return callApiClient.lookupCircleHandle(uid, normalizeCircleHandle(handle))
    }

    suspend fun sendCircleHandleRequest(uid: String, peerUid: String, ageCohort: String) {
        requireSignedIn(uid)
        require(uid != peerUid)
        ensureCirclePrivacyProfile(uid, ageCohort)
        val database = database()
        // Re-sending to someone you're already connected to used to fail the write and leave a
        // "This action is unavailable" banner. Both reads are allowed for the signed-in user.
        val own = runCatching {
            database.collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS).document(peerUid).get().await()
        }.getOrNull()
        if (own?.getString("status") == "accepted") throw CircleAlreadyConnectedException(pending = false)
        val outgoing = runCatching {
            database.collection(CIRCLE_CONTACTS).document(peerUid).collection(CONTACTS).document(uid).get().await()
        }.getOrNull()
        when (outgoing?.getString("status")) {
            "accepted" -> throw CircleAlreadyConnectedException(pending = false)
            "pending" -> throw CircleAlreadyConnectedException(pending = true)
        }
        database.collection(CIRCLE_CONTACTS).document(peerUid).collection(CONTACTS).document(uid)
            .set(mapOf(
                "status" to "pending",
                "source" to "handle",
                "contactUid" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )).await()
    }

    suspend fun acceptCircleHandleRequest(uid: String, peerUid: String, ageCohort: String) {
        requireSignedIn(uid)
        ensureCirclePrivacyProfile(uid, ageCohort)
        val database = database()
        val incoming = database.collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS).document(peerUid)
        val reciprocal = database.collection(CIRCLE_CONTACTS).document(peerUid).collection(CONTACTS).document(uid)
        database.runTransaction { transaction ->
            val current = transaction.get(incoming)
            check(current.exists() && current.getString("status") == "pending") { "This request is no longer pending." }
            transaction.update(incoming, mapOf(
                "status" to "accepted",
                "acceptedAt" to FieldValue.serverTimestamp()
            ))
            transaction.set(reciprocal, mapOf(
                "status" to "accepted",
                "source" to "handle",
                "contactUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "acceptedAt" to FieldValue.serverTimestamp()
            ))
            null
        }.await()
    }

    suspend fun redeemCircleInvite(
        uid: String,
        token: String,
        ageCohort: String,
        source: String = "invite"
    ) {
        requireSignedIn(uid)
        ensureCirclePrivacyProfile(uid, ageCohort)
        require(token.matches(CIRCLE_INVITE_TOKEN_PATTERN.toRegex()))
        require(source in setOf("invite", "qr"))
        val invite = database().collection(CIRCLE_INVITE_LINKS).document(token).get().await()
        check(invite.exists()) { "This invite link is invalid or has expired." }
        val ownerUid = invite.getString("ownerUid").orEmpty()
        val expiresAt = invite.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
        if (ownerUid.isNotBlank() && ownerUid != uid) {
            val existing = runCatching {
                database().collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS).document(ownerUid).get().await()
            }.getOrNull()
            if (existing?.getString("status") == "accepted") throw CircleAlreadyConnectedException(pending = false)
        }
        check(ownerUid.isNotBlank() && ownerUid != uid && invite.getString("redeemedBy").isNullOrBlank()) {
            "This invite link has already been used or is invalid."
        }
        check(expiresAt > System.currentTimeMillis()) { "This invite link has expired." }
        val database = database()
        val batch = database.batch()
        val ownContactPayload = mapOf(
            "status" to "accepted",
            "source" to source,
            "contactUid" to ownerUid,
            "inviteToken" to token,
            "createdAt" to FieldValue.serverTimestamp(),
            "acceptedAt" to FieldValue.serverTimestamp()
        )
        val ownerContactPayload = ownContactPayload + ("contactUid" to uid)
        batch.set(
            database.collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS).document(ownerUid),
            ownContactPayload
        )
        batch.set(
            database.collection(CIRCLE_CONTACTS).document(ownerUid).collection(CONTACTS).document(uid),
            ownerContactPayload
        )
        batch.update(invite.reference, mapOf(
            "redeemedBy" to uid,
            "redeemedAt" to FieldValue.serverTimestamp()
        ))
        batch.commit().await()
    }

    suspend fun removeCircleContact(uid: String, peerUid: String) {
        requireSignedIn(uid)
        val database = database()
        val batch = database.batch()
        batch.delete(database.collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS).document(peerUid))
        batch.delete(database.collection(CIRCLE_CONTACTS).document(peerUid).collection(CONTACTS).document(uid))
        batch.commit().await()
    }

    fun listenCircleDirectChats(
        uid: String,
        onError: (Exception) -> Unit,
        onChats: (List<CircleDirectChat>) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CIRCLE_DIRECT_CHATS)
            .whereArrayContains("members", uid)
            .orderBy("lastMessageAt", Query.Direction.DESCENDING)
            .limit(MAX_CONVERSATIONS.toLong())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val chats = snapshot?.documents.orEmpty().mapNotNull { document ->
                    val members = (document.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val peer = members.firstOrNull { it != uid } ?: return@mapNotNull null
                    CircleDirectChat(
                        id = document.id,
                        peerUid = peer,
                        lastMessage = document.getString("lastMessage").orEmpty(),
                        lastMessageAtMillis = document.getTimestamp("lastMessageAt")?.toDate()?.time ?: 0L
                    )
                }
                onChats(chats)
            }
    }

    suspend fun openCircleDirectChat(uid: String, peerUid: String): CircleDirectChat {
        requireSignedIn(uid)
        require(uid != peerUid)
        val chatId = circleDirectChatId(uid, peerUid)
        val members = listOf(uid, peerUid).sorted()
        val document = database().collection(CIRCLE_DIRECT_CHATS).document(chatId)
        val existing = document.get().await()
        if (!existing.exists()) {
            document.set(
                mapOf(
                    "members" to members,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "lastMessage" to "",
                    "lastMessageSenderUid" to "",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "lastMessageId" to ""
                )
            ).await()
        }
        return CircleDirectChat(chatId, peerUid, existing.getString("lastMessage").orEmpty(), existing.getTimestamp("lastMessageAt")?.toDate()?.time ?: 0L)
    }

    fun listenCircleDirectMessages(
        uid: String,
        chatId: String,
        onError: (Exception) -> Unit,
        onMessages: (List<SocialChatMessage>) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CIRCLE_DIRECT_CHATS).document(chatId).collection(MESSAGES)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(200)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val messages = snapshot?.documents.orEmpty().map { document ->
                    val readBy = (document.get("readBy") as? Map<*, *>)?.keys?.map { it.toString() }?.toSet()
                        ?: emptySet()
                    SocialChatMessage(
                        id = document.id,
                        senderUid = document.getString("senderUid").orEmpty(),
                        text = document.getString("text").orEmpty(),
                        createdAtMillis = document.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        readBy = readBy
                    )
                }
                onMessages(messages)
            }
    }

    fun listenCircleDirectTyping(
        uid: String,
        chatId: String,
        onError: (Exception) -> Unit,
        onTyping: (List<Pair<String, Long>>) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(CIRCLE_DIRECT_CHATS).document(chatId).collection(TYPING_INDICATORS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val typing = snapshot?.documents.orEmpty().mapNotNull { document ->
                    val expires = document.getTimestamp("expiresAt")?.toDate()?.time ?: return@mapNotNull null
                    if (expires <= System.currentTimeMillis() || document.id == uid) null
                    else document.id to expires
                }
                onTyping(typing)
            }
    }

    suspend fun setCircleDirectTyping(uid: String, chatId: String, typing: Boolean) {
        requireSignedIn(uid)
        val document = database().collection(CIRCLE_DIRECT_CHATS).document(chatId)
            .collection(TYPING_INDICATORS).document(uid)
        if (!typing) {
            document.delete().await()
            return
        }
        document.set(
            mapOf(
                "updatedAt" to FieldValue.serverTimestamp(),
                "expiresAt" to com.google.firebase.Timestamp(Date(System.currentTimeMillis() + 20_000))
            )
        ).await()
    }

    suspend fun sendCircleDirectMessage(
        uid: String,
        chatId: String,
        text: String,
        clientMessageId: String
    ) {
        requireSignedIn(uid)
        val trimmed = text.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX_SOCIAL_MESSAGE_LENGTH)
        require(isValidSocialMessageId(clientMessageId))
        val database = database()
        val chat = database.collection(CIRCLE_DIRECT_CHATS).document(chatId)
        val message = chat.collection(MESSAGES).document(clientMessageId)
        val created = database.runTransaction { transaction ->
            val chatSnapshot = transaction.get(chat)
            val existing = transaction.get(message)
            check(chatSnapshot.exists() && uid in (chatSnapshot.get("members") as? List<*>).orEmpty()) {
                "This chat is not available."
            }
            if (existing.exists()) {
                check(existing.getString("senderUid") == uid && existing.getString("text") == trimmed) {
                    "A different message already uses this ID."
                }
                return@runTransaction false
            }
            transaction.update(chat, mapOf(
                "lastMessage" to trimmed,
                "lastMessageSenderUid" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "lastMessageId" to clientMessageId,
                "updatedAt" to FieldValue.serverTimestamp()
            ))
            transaction.set(message, mapOf(
                "senderUid" to uid,
                "text" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            ))
            true
        }.await()
        if (created) {
            try {
                PeopleMessageNotificationWork.enqueue(
                    applicationContext,
                    activeProfileNamespace(applicationContext),
                    uid,
                    chatId,
                    clientMessageId,
                    circleDirect = true
                )
            } catch (error: Exception) {
                Log.e(TAG, "A sent Circle message could not be queued for notification delivery.", error)
            }
        }
    }

    suspend fun notifyCircleDirectMessage(uid: String, chatId: String, messageId: String) {
        requireSignedIn(uid)
        callApiClient.notifyCircleDirectMessage(uid, chatId, messageId)
    }

    suspend fun reportCircleDirectContact(uid: String, chatId: String, peerUid: String, reason: String) {
        requireSignedIn(uid)
        val trimmed = reason.trim()
        require(trimmed.length in 3..500)
        val teen = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()
            ?.claims?.get("dostAgeCohort") == "teen"
        database().collection(SAFETY_REPORTS).document().set(
            mapOf(
                "reporterUid" to uid,
                "surface" to "circle_direct",
                "conversationId" to chatId,
                "targetId" to peerUid,
                "reason" to trimmed,
                "priorityReview" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (teen) {
            // Teen reports stay priority-labelled by rule; the unused flag documents the path.
        }
    }

    suspend fun blockCircleContact(uid: String, peerUid: String) {
        requireSignedIn(uid)
        require(uid != peerUid)
        database().collection(BLOCKS).document(uid).collection(BLOCKED_USERS).document(peerUid)
            .set(mapOf("createdAt" to FieldValue.serverTimestamp())).await()
    }

    private companion object {
        const val TAG = "PeopleRepository"
        const val PROFILES = "publicProfiles"
        const val CHATS = "peopleChats"
        const val MESSAGES = "messages"
        const val BLOCKS = "peopleBlocks"
        const val BLOCKED_USERS = "blockedUsers"
        const val REPORTS = "peopleReports"
        const val SAFETY_REPORTS = "safetyReports"
        const val CONTACT_REQUESTS = "peopleContactRequests"
        const val INCOMING_REQUESTS = "incoming"
        const val CONTACT_APPROVALS = "peopleContactApprovals"
        const val CIRCLE_GROUPS = "circleGroups"
        const val UNVERIFIED_CIRCLE_GROUPS = "unverifiedCircleGroups"
        const val UNVERIFIED_COHORT = CIRCLE_COHORT_UNVERIFIED
        const val CIRCLE_CONTACTS = "circleContacts"
        const val CONTACTS = "contacts"
        const val CIRCLE_PROFILES = "circleProfiles"
        const val CIRCLE_PROFILE_CARDS = "circleProfileCards"
        const val CIRCLE_HANDLES = "circleHandles"
        const val CIRCLE_INVITE_LINKS = "circleInviteLinks"
        const val CIRCLE_DIRECT_CHATS = "circleDirectChats"
        const val CIRCLE_GROUP_INVITES = "invites"
        const val UNVERIFIED_CIRCLE_GROUP_INVITES = "unverifiedInvites"
        const val TYPING_INDICATORS = "typingIndicators"
        const val CALLS = "calls"
        const val CALLER_CANDIDATES = "callerCandidates"
        const val CALLEE_CANDIDATES = "calleeCandidates"
        const val CALL_TOKENS = "peopleCallTokens"
        const val MESSAGE_TOKENS = "peopleMessageTokens"
        const val CALL_TOKEN_DEVICES = "devices"
        const val MAX_DISCOVERED_PEOPLE = 100
        const val MAX_CONVERSATIONS = 100
        const val MAX_CONTACT_REQUESTS = 100
        const val MAX_SOCIAL_MESSAGE_LENGTH = 2_000
        const val MAX_CIRCLE_GROUP_MEMBERS = 32
        const val MAX_CALL_SDP_LENGTH = 65_536
        const val MAX_CALL_CANDIDATE_LENGTH = 4_096

        fun notificationTokenId(token: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

private fun DocumentSnapshot.toCirclePrivacyProfile(uid: String, fallbackCohort: String): CirclePrivacyProfile =
    CirclePrivacyProfile(
        uid = getString("uid") ?: uid,
        ageCohort = getString("ageCohort") ?: fallbackCohort,
        handleLookupEnabled = getBoolean("handleLookupEnabled") ?: false,
        lastSeenVisibility = getString("lastSeenVisibility") ?: "nobody",
        onlineVisibility = getString("onlineVisibility") ?: "nobody",
        photoVisibility = getString("photoVisibility") ?: "contacts"
    )

/** Process-wide cache so the home list, contacts list and chat title don't re-read the same cards. */
internal object CircleProfileCardCache {
    private val cards = java.util.concurrent.ConcurrentHashMap<String, CircleProfileCard>()
    fun get(uid: String): CircleProfileCard? = cards[uid]
    fun put(card: CircleProfileCard) {
        cards[card.uid] = card
    }
    fun clear() = cards.clear()
}
