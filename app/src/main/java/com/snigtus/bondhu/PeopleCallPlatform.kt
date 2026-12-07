package com.snigtus.dost

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object PeopleCallNotifications {
    private const val INCOMING_CHANNEL_ID = "people_calls_incoming"
    private const val ONGOING_CHANNEL_ID = "people_calls_ongoing"
    private const val INCOMING_ID_BASE = 73000
    const val ONGOING_NOTIFICATION_ID = 73001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val incomingChannel = NotificationChannel(
            INCOMING_CHANNEL_ID,
            "People calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming People call alerts"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            enableVibration(true)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        val ongoingChannel = NotificationChannel(
            ONGOING_CHANNEL_ID,
            "Ongoing People calls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Controls for active audio calls"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setSound(null, null)
            enableVibration(false)
        }
        context.getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(incomingChannel)
            createNotificationChannel(ongoingChannel)
        }
    }

    fun cancelIncoming(context: Context, callId: String) {
        NotificationManagerCompat.from(context).cancel(
            INCOMING_ID_BASE + callId.hashCode().and(0x7fff)
        )
    }

    fun showIncoming(
        context: Context,
        chatId: String,
        callId: String,
        callerUid: String,
        calleeUid: String,
        callerName: String,
        mediaType: String = "audio",
        circle: Boolean = false
    ) {
        if (!ReplyNotifier.canNotify(context)) return
        ensureChannel(context)
        val notificationId = INCOMING_ID_BASE + callId.hashCode().and(0x7fff)
        val person = Person.Builder().setName(callerName).setImportant(true).build()
        val openIntent = activityIntent(
            context,
            ACTION_OPEN_INCOMING,
            chatId,
            callId,
            callerUid,
            calleeUid,
            callerName,
            mediaType,
            circle
        )
        val answerIntent = activityIntent(
            context,
            ACTION_ANSWER,
            chatId,
            callId,
            callerUid,
            calleeUid,
            callerName,
            mediaType,
            circle
        )
        val declineIntent = receiverIntent(context, ACTION_DECLINE, chatId, callId, circle)
        val answerPendingIntent = pendingActivity(context, notificationId xor 0x20000, answerIntent)
        val declinePendingIntent = pendingBroadcast(context, notificationId xor 0x10000, declineIntent)
        val language = DostStore(context).language()
        fun incomingNotificationBuilder() = NotificationCompat.Builder(context, INCOMING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(
                callLabel(
                    language,
                    if (mediaType == "video") "Incoming video call" else "Incoming audio call",
                    if (mediaType == "video") "ভিডিও কল আসছে" else "অডিও কল আসছে",
                    if (mediaType == "video") "वीडियो कॉल आ रही है" else "ऑडियो कॉल आ रही है"
                )
            )
            .setContentText(callerName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(60_000L)
            .setContentIntent(pendingActivity(context, notificationId, openIntent))
            .setFullScreenIntent(pendingActivity(context, notificationId xor 0x40000, openIntent), true)
        val canUseFullScreenIntent = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        val useCallStyle = shouldUseIncomingCallStyle(Build.VERSION.SDK_INT, canUseFullScreenIntent)
        if (!useCallStyle) {
            Log.i(TAG, "Full-screen access is unavailable; using standard incoming-call actions.")
        }
        val callStyleNotification = if (useCallStyle) {
            incomingNotificationBuilder()
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(
                    person,
                    declinePendingIntent,
                    answerPendingIntent
                ))
                .build()
        } else {
            null
        }
        val fallbackNotification = incomingNotificationBuilder()
            .addAction(
                android.R.drawable.sym_call_missed,
                LocalizedText.DECLINE.resolve(language),
                declinePendingIntent
            )
            .addAction(
                android.R.drawable.sym_call_outgoing,
                LocalizedText.ANSWER.resolve(language),
                answerPendingIntent
            )
            .build()
        val notification = callStyleNotification ?: fallbackNotification
        val notificationManager = NotificationManagerCompat.from(context)
        try {
            notificationManager.notify(notificationId, notification)
        } catch (error: IllegalArgumentException) {
            if (callStyleNotification == null) {
                Log.e(TAG, "Incoming-call notification could not be posted.", error)
                return
            }
            Log.w(TAG, "CallStyle was rejected; retrying with standard incoming-call actions.", error)
            try {
                notificationManager.notify(notificationId, fallbackNotification)
            } catch (fallbackError: RuntimeException) {
                Log.e(TAG, "Incoming-call fallback notification could not be posted.", fallbackError)
            }
        } catch (error: SecurityException) {
            Log.e(TAG, "Incoming-call notification permission is unavailable.", error)
        }
    }

    fun ongoing(
        context: Context,
        uid: String,
        chatId: String,
        callId: String,
        peerName: String,
        localIsCaller: Boolean,
        mediaType: String = "audio",
        circle: Boolean = false
    ): Notification {
        ensureChannel(context)
        val person = Person.Builder().setName(peerName).setImportant(true).build()
        val activity = activityIntent(
            context,
            ACTION_RESUME,
            chatId,
            callId,
            if (localIsCaller) uid else "",
            if (localIsCaller) "" else uid,
            peerName,
            mediaType,
            circle
        )
        val end = receiverIntent(context, ACTION_END, chatId, callId, circle)
        return NotificationCompat.Builder(context, ONGOING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setContentTitle(
                callLabel(
                    DostStore(context).language(),
                    if (mediaType == "video") "Ongoing video call" else "Ongoing audio call",
                    if (mediaType == "video") "চলমান ভিডিও কল" else "চলমান অডিও কল",
                    if (mediaType == "video") "जारी वीडियो कॉल" else "जारी ऑडियो कॉल"
                )
            )
            .setContentText(peerName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setContentIntent(pendingActivity(context, callId.hashCode(), activity))
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(
                person,
                pendingBroadcast(context, callId.hashCode() xor 0x30000, end)
            ))
            .build()
    }

    private fun activityIntent(
        context: Context,
        action: String,
        chatId: String,
        callId: String,
        callerUid: String,
        calleeUid: String,
        peerName: String,
        mediaType: String = "audio",
        circle: Boolean = false
    ) = Intent(context, PeopleCallActivity::class.java).apply {
        this.action = action
        putExtra(PeopleCallActivity.EXTRA_CHAT_ID, chatId)
        putExtra(PeopleCallActivity.EXTRA_CALL_ID, callId)
        putExtra(PeopleCallActivity.EXTRA_CALLER_UID, callerUid)
        putExtra(PeopleCallActivity.EXTRA_CALLEE_UID, calleeUid)
        putExtra(PeopleCallActivity.EXTRA_PEER_NAME, peerName)
        putExtra(PeopleCallActivity.EXTRA_MEDIA_TYPE, mediaType)
        putExtra(PeopleCallActivity.EXTRA_CIRCLE, circle)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private fun receiverIntent(
        context: Context,
        action: String,
        chatId: String,
        callId: String,
        circle: Boolean = false
    ) =
        Intent(context, PeopleCallNotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(PeopleCallActivity.EXTRA_CHAT_ID, chatId)
            putExtra(PeopleCallActivity.EXTRA_CALL_ID, callId)
            putExtra(PeopleCallActivity.EXTRA_CIRCLE, circle)
        }

    private fun pendingActivity(context: Context, requestCode: Int, intent: Intent) =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun pendingBroadcast(context: Context, requestCode: Int, intent: Intent) =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun callLabel(language: AppLanguage, english: String, bangla: String, hindi: String) = when (language) {
        AppLanguage.ENGLISH -> english
        AppLanguage.BANGLA -> bangla
        AppLanguage.HINDI -> hindi

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, english)}

    private const val TAG = "PeopleCall"
    const val ACTION_OPEN_INCOMING = "com.snigtus.dost.action.PEOPLE_CALL_OPEN"
    const val ACTION_ANSWER = "com.snigtus.dost.action.PEOPLE_CALL_ANSWER"
    const val ACTION_DECLINE = "com.snigtus.dost.action.PEOPLE_CALL_DECLINE"
    const val ACTION_RESUME = "com.snigtus.dost.action.PEOPLE_CALL_RESUME"
    const val ACTION_END = "com.snigtus.dost.action.PEOPLE_CALL_END"
}

internal object PeopleMessageNotifications {
    private const val CHANNEL_ID = "people_messages"
    private const val NOTIFICATION_ID_BASE = 74000

    fun cancel(context: Context, chatId: String) {
        NotificationManagerCompat.from(context).cancel(
            "people_message_$chatId",
            NOTIFICATION_ID_BASE + chatId.hashCode().and(0x7fff)
        )
    }

    fun show(context: Context, chatId: String, circleGroup: Boolean = false) {
        val store = DostStore(context)
        val conversationKey = if (circleGroup) "circle:$chatId" else "people:$chatId"
        val notificationKey = if (circleGroup) "circle_group_$chatId" else "people_message_$chatId"
        if (!store.peopleMessageNotificationsEnabled()
            || store.isConversationMuted(conversationKey)
            || !ReplyNotifier.canNotify(context)
        ) {
            return
        }
        ensureChannel(context, store.language())
        val (title, text) = when (store.language()) {
            AppLanguage.ENGLISH -> "New message" to "Open Dost to view it."
            AppLanguage.BANGLA -> "নতুন বার্তা" to "দেখতে Dost খুলুন।"
            AppLanguage.HINDI -> "नया संदेश" to "देखने के लिए Dost खोलें।"
            AppLanguage.JAPANESE -> "新着メッセージ" to "Dostを開いて確認してください。"
            AppLanguage.URDU -> "نیا پیغام" to "دیکھنے کے لیے Dost کھولیں۔"
        }
        val notificationId = NOTIFICATION_ID_BASE + chatId.hashCode().and(0x7fff)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(notificationKey, notificationId, notification)
        } catch (error: SecurityException) {
            Log.e(TAG, "People message notification permission is unavailable.", error)
        }
    }

    private fun ensureChannel(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            postsText(language, "People and Circle messages"),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = postsText(language, "New People and Circle message alerts")
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private const val TAG = "PeopleMessageNotify"
}

internal object PostsNotifications {
    const val EXTRA_OPEN_POSTS = "com.snigtus.dost.extra.OPEN_POSTS"
    private const val CHANNEL_ID = "posts_activity"
    private const val NOTIFICATION_ID_BASE = 75000

    fun show(context: Context, commentId: String, activity: String) {
        val store = DostStore(context)
        if (!store.peopleMessageNotificationsEnabled() || !ReplyNotifier.canNotify(context)) return
        val language = store.language()
        ensureChannel(context, language)
        val title = when (language) {
            AppLanguage.ENGLISH -> "Posts"
            AppLanguage.BANGLA -> "পোস্ট"
            AppLanguage.HINDI -> "पोस्ट"
            AppLanguage.JAPANESE -> "投稿"
            AppLanguage.URDU -> "پوسٹس"
        }
        val text = when (language) {
            AppLanguage.ENGLISH -> if (activity == "mention") "Someone mentioned you in a post."
                else "Someone commented on a post."
            AppLanguage.BANGLA -> if (activity == "mention") "কেউ একটি পোস্টে আপনাকে উল্লেখ করেছে।"
                else "কেউ একটি পোস্টে মন্তব্য করেছে।"
            AppLanguage.HINDI -> if (activity == "mention") "किसी ने एक पोस्ट में आपका उल्लेख किया।"
                else "किसी ने एक पोस्ट पर टिप्पणी की।"
            AppLanguage.JAPANESE -> if (activity == "mention") "投稿であなたがメンションされました。"
                else "投稿にコメントがありました。"
            AppLanguage.URDU -> if (activity == "mention") "کسی نے ایک پوسٹ میں آپ کا ذکر کیا۔"
                else "کسی نے ایک پوسٹ پر تبصرہ کیا۔"
        }
        val notificationId = NOTIFICATION_ID_BASE + commentId.hashCode().and(0x7fff)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_POSTS, true)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(postsText(language, "Open Dost to view it."))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(
                "post_activity_$commentId",
                notificationId,
                notification
            )
        } catch (error: SecurityException) {
            Log.e("PostsNotify", "Posts notification permission is unavailable.", error)
        }
    }

    private fun ensureChannel(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            postsText(language, "Post activity"),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = postsText(language, "Comment and mention alerts for posts")
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

class PeopleCallMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["type"] == "post_activity") {
            showPostActivityNotification(data)
            return
        }
        if (data["type"] == "people_message" || data["type"] == "cipher_message"
            || data["type"] == "circle_group_message" || data["type"] == "circle_direct_message"
        ) {
            showMessageNotification(data)
            return
        }
        val type = data["type"]
        if (type != "people_call" && type != "circle_call") return
        val circle = type == "circle_call"
        val chatId = data["chat_id"].orEmpty()
        val callId = data["call_id"].orEmpty()
        val callerUid = data["caller_uid"].orEmpty()
        val calleeUid = data["callee_uid"].orEmpty()
        val callerName = data["caller_name"].orEmpty().ifBlank { "Dost user" }.take(60)
        val mediaType = data["call_type"].orEmpty().ifBlank { "audio" }
        if (!chatId.matches(ID_PATTERN) || !callId.matches(ID_PATTERN)
            || !callerUid.matches(UID_PATTERN) || !calleeUid.matches(UID_PATTERN)
            || mediaType !in PEOPLE_CALL_MEDIA_TYPES
        ) {
            Log.w(TAG, "Ignoring an invalid incoming-call notification payload.")
            return
        }
        if (circle && !isCircleDirectCallChat(chatId, callerUid, calleeUid)) {
            Log.w(TAG, "Ignoring a Circle call notification for a mismatched chat.")
            return
        }
        val uid = FirebaseAuthRepository(applicationContext).currentAccount?.uid
        if (uid != calleeUid || callerUid == calleeUid) return
        PeopleCallNotifications.showIncoming(
            applicationContext,
            chatId,
            callId,
            callerUid,
            calleeUid,
            callerName,
            mediaType,
            circle
        )
    }

    private fun showPostActivityNotification(data: Map<String, String>) {
        val postId = data["post_id"].orEmpty()
        val commentId = data["comment_id"].orEmpty()
        val recipientUid = data["recipient_uid"].orEmpty()
        val activity = data["activity"].orEmpty()
        if (!postId.matches(Regex("[0-9a-fA-F-]{36}"))
            || !commentId.matches(Regex("[0-9a-fA-F-]{36}"))
            || !recipientUid.matches(UID_PATTERN)
            || activity !in setOf("comment", "mention")
        ) {
            Log.w(TAG, "Ignoring an invalid Posts notification payload.")
            return
        }
        if (FirebaseAuthRepository(applicationContext).currentAccount?.uid != recipientUid) return
        try {
            PostsNotifications.show(applicationContext, commentId, activity)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not show a Posts notification.", error)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (!ReplyNotifier.canNotify(applicationContext)) return@launch
                val uid = FirebaseAuthRepository(applicationContext).currentAccount?.uid ?: return@launch
                val store = DostStore(applicationContext)
                val repository = PeopleRepository(applicationContext)
                if (store.peopleCallAlertsEnabled(defaultEnabled = true)) {
                    repository.registerCallToken(uid, token)
                }
                if (store.peopleMessageNotificationsEnabled()) {
                    repository.registerPeopleMessageToken(uid, token)
                }
            } catch (error: Exception) {
                Log.e(TAG, "Could not register the refreshed call notification token.", error)
            }
        }
    }

    private fun showMessageNotification(data: Map<String, String>) {
        val chatId = data["chat_id"].orEmpty()
        val messageId = data["message_id"].orEmpty()
        val senderUid = data["sender_uid"].orEmpty()
        val recipientUid = data["recipient_uid"].orEmpty()
        val circleGroup = data["type"] == "circle_group_message" || data["type"] == "circle_direct_message"
        if (!chatId.matches(ID_PATTERN) || !messageId.matches(ID_PATTERN)
            || !senderUid.matches(UID_PATTERN) || !recipientUid.matches(UID_PATTERN)
            || senderUid == recipientUid
        ) {
            Log.w(TAG, "Ignoring an invalid People message notification payload.")
            return
        }
        val uid = FirebaseAuthRepository(applicationContext).currentAccount?.uid
        if (uid != recipientUid) return
        try {
            PeopleMessageNotifications.show(applicationContext, chatId, circleGroup)
        } catch (error: RuntimeException) {
            // A bad payload or local preference must never crash the FCM service.
            Log.w(TAG, "Could not show a People message notification.", error)
        }
    }

    private companion object {
        const val TAG = "PeopleCall"
        val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
        val UID_PATTERN = Regex("[A-Za-z0-9:_-]{1,128}")
    }
}

class PeopleCallNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val chatId = intent.getStringExtra(PeopleCallActivity.EXTRA_CHAT_ID).orEmpty()
        val callId = intent.getStringExtra(PeopleCallActivity.EXTRA_CALL_ID).orEmpty()
        if (!chatId.matches(ID_PATTERN) || !callId.matches(ID_PATTERN)) return
        val circle = intent.getBooleanExtra(PeopleCallActivity.EXTRA_CIRCLE, false)
        if (action != PeopleCallNotifications.ACTION_DECLINE && action != PeopleCallNotifications.ACTION_END) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val uid = FirebaseAuthRepository(context.applicationContext).currentAccount?.uid
                    ?: throw IllegalStateException("Sign in again to manage this call.")
                if (action == PeopleCallNotifications.ACTION_DECLINE) {
                    PeopleRepository(context.applicationContext)
                        .updateCallStatus(uid, chatId, callId, "rejected", circle)
                } else {
                    withContext(Dispatchers.Main.immediate) {
                        PeopleCallEngineProvider.get(context.applicationContext)
                            .endFromNotification(uid, chatId, callId, circle)
                    }
                    context.stopService(PeopleAudioCallService.intent(context))
                }
                PeopleCallNotifications.cancelIncoming(context, callId)
            } catch (error: Exception) {
                Log.e(TAG, "Could not update the People call from its notification.", error)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "PeopleCall"
        val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
    }
}

class PeopleAudioCallService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val uid = intent.getStringExtra(EXTRA_UID).orEmpty()
        val chatId = intent.getStringExtra(PeopleCallActivity.EXTRA_CHAT_ID).orEmpty()
        val callId = intent.getStringExtra(PeopleCallActivity.EXTRA_CALL_ID).orEmpty()
        val peerName = intent.getStringExtra(PeopleCallActivity.EXTRA_PEER_NAME).orEmpty()
        val mediaType = intent.getStringExtra(PeopleCallActivity.EXTRA_MEDIA_TYPE).orEmpty().ifBlank { "audio" }
        val localIsCaller = intent.getBooleanExtra(EXTRA_LOCAL_IS_CALLER, false)
        val circle = intent.getBooleanExtra(PeopleCallActivity.EXTRA_CIRCLE, false)
        if (!uid.matches(UID_PATTERN) || !chatId.matches(ID_PATTERN)
            || !callId.matches(ID_PATTERN) || peerName.isBlank()
            || mediaType !in PEOPLE_CALL_MEDIA_TYPES
        ) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val notification = PeopleCallNotifications.ongoing(
            this,
            uid,
            chatId,
            callId,
            peerName,
            localIsCaller,
            mediaType,
            circle
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                PeopleCallNotifications.ONGOING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    if (mediaType == "video") ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            )
        } else {
            startForeground(PeopleCallNotifications.ONGOING_NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_START = "com.snigtus.dost.action.PEOPLE_CALL_START"
        private const val EXTRA_UID = "people_call_uid"
        private const val EXTRA_LOCAL_IS_CALLER = "people_call_local_is_caller"
        private val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
        private val UID_PATTERN = Regex("[A-Za-z0-9:_-]{1,128}")

        fun intent(context: Context) = Intent(context, PeopleAudioCallService::class.java)

        fun start(
            context: Context,
            uid: String,
            chatId: String,
            callId: String,
            peerName: String,
            localIsCaller: Boolean,
            mediaType: String = "audio",
            circle: Boolean = false
        ) {
            val intent = intent(context)
                .setAction(ACTION_START)
                .putExtra(EXTRA_UID, uid)
                .putExtra(PeopleCallActivity.EXTRA_CHAT_ID, chatId)
                .putExtra(PeopleCallActivity.EXTRA_CALL_ID, callId)
                .putExtra(PeopleCallActivity.EXTRA_PEER_NAME, peerName)
                .putExtra(PeopleCallActivity.EXTRA_MEDIA_TYPE, mediaType)
                .putExtra(EXTRA_LOCAL_IS_CALLER, localIsCaller)
                .putExtra(PeopleCallActivity.EXTRA_CIRCLE, circle)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

/** A Circle call push must name the deterministic 1:1 Circle chat of its caller and callee. */
internal fun isCircleDirectCallChat(chatId: String, callerUid: String, calleeUid: String): Boolean =
    callerUid.isNotBlank() && calleeUid.isNotBlank() && callerUid != calleeUid &&
        chatId == circleDirectChatId(callerUid, calleeUid)

internal fun shouldUseIncomingCallStyle(apiLevel: Int, canUseFullScreenIntent: Boolean): Boolean =
    apiLevel < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || canUseFullScreenIntent
