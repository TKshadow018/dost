package com.snigtus.dost

import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.snigtus.dost.ui.messaging.MessageActionPresentation
import com.snigtus.dost.ui.messaging.MessageBubblePresentation
import com.snigtus.dost.ui.messaging.MessageBubbleView
import com.snigtus.dost.ui.messaging.MessageComposerPresentation
import com.snigtus.dost.ui.messaging.MessageComposerView
import com.snigtus.dost.ui.messaging.messagingThemeTokens
import com.snigtus.dost.ui.theme.LocalDostThemePreset
import java.util.UUID
import kotlinx.coroutines.launch

internal const val CIRCLE_NOTICE_VISIBLE_MILLIS = 6_000L

internal fun circlePeerFallbackLabel(language: AppLanguage): String =
    socialLabel(language, "Circle friend", "Circle বন্ধু", "Circle मित्र")

/** Publishes your name and @handle for your contacts. Best effort: never shows an error. */
internal suspend fun publishOwnCircleProfileCard(repository: PeopleRepository, uid: String, store: DostStore) {
    if (uid.isBlank()) return
    try {
        repository.publishCircleProfileCard(uid, store.userName(), store.circleHandle())
    } catch (error: Exception) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        android.util.Log.w("CircleContacts", "Could not publish the Circle profile card.", error)
    }
}

/** Loads (and caches) the name cards for these Circle peers. Missing or unreadable cards are left out. */
@Composable
internal fun rememberCirclePeerCards(uid: String, peerUids: List<String>): Map<String, CircleProfileCard> {
    val context = LocalContext.current
    val repository = remember(context) { PeopleRepository(context) }
    val peers = remember(peerUids) { peerUids.filter { it.isNotBlank() && it != uid }.distinct().sorted() }
    var cards by remember(uid) { mutableStateOf(emptyMap<String, CircleProfileCard>()) }
    LaunchedEffect(uid, peers) {
        if (uid.isBlank()) return@LaunchedEffect
        val loaded = cards.toMutableMap()
        peers.forEach { peer -> CircleProfileCardCache.get(peer)?.let { loaded[peer] = it } }
        if (loaded != cards) cards = loaded.toMap()
        peers.filter { it !in loaded }.forEach { peer ->
            repository.circleProfileCard(uid, peer)?.let {
                loaded[peer] = it
                cards = loaded.toMap()
            }
        }
    }
    return cards
}

@Composable
internal fun CircleContactsPanel(
    language: AppLanguage,
    uid: String,
    ageCohort: String,
    store: DostStore,
    pendingInviteToken: String?,
    onConsumedInviteToken: () -> Unit,
    onOpenChat: (CircleDirectChat) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { PeopleRepository(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var contacts by remember(uid) { mutableStateOf(emptyList<CircleContact>()) }
    var chats by remember(uid) { mutableStateOf(emptyList<CircleDirectChat>()) }
    var notice by remember { mutableStateOf("") }
    var handleDraft by rememberSaveable(uid) { mutableStateOf(store.circleHandle()) }
    var lookupDraft by rememberSaveable(uid) { mutableStateOf("") }
    var inviteLink by remember { mutableStateOf("") }
    var lookupEnabled by remember(uid, ageCohort) { mutableStateOf(ageCohort == "adult") }
    var busy by remember { mutableStateOf(false) }
    val qr = remember(inviteLink) {
        if (inviteLink.isBlank()) null else circleQrBitmap(inviteLink)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bitmap = try {
                if (Build.VERSION.SDK_INT >= 28) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            } catch (_: Exception) {
                notice = socialLabel(language, "Could not open that photo.", "ছবিটি খোলা যায়নি।", "वह फ़ोटो नहीं खोली जा सकी।")
                return@launch
            }
            val token = decodeCircleInviteFromBitmap(bitmap)
            if (token == null) {
                notice = socialLabel(language, "No Dost invite QR was found in that photo.", "সেই ছবিতে Dost আমন্ত্রণ QR পাওয়া যায়নি।", "उस फ़ोटो में Dost आमंत्रण QR नहीं मिला।")
            } else {
                busy = true
                try {
                    repository.redeemCircleInvite(uid, token, ageCohort, "qr")
                    notice = socialLabel(language, "Contact added.", "পরিচিতি যোগ হয়েছে।", "संपर्क जोड़ दिया गया।")
                } catch (error: Exception) {
                    notice = circleContactFailureMessage(error, language, socialLabel(language, "Could not add that contact.", "পরিচিতি যোগ করা যায়নি।", "संपर्क नहीं जोड़ा जा सका।"))
                } finally {
                    busy = false
                }
            }
        }
    }

    DisposableEffect(uid) {
        val contactsReg = repository.listenCircleContacts(uid, {
            notice = peopleFailureMessage(
                it,
                language,
                socialLabel(language, "Could not load Circle contacts.", "Circle পরিচিতি লোড করা যায়নি।", "Circle संपर्क लोड नहीं हो सके।")
            )
        }) { contacts = it }
        val chatsReg = repository.listenCircleDirectChats(uid, {
            notice = peopleFailureMessage(
                it,
                language,
                socialLabel(language, "Could not load Circle chats.", "Circle চ্যাট লোড করা যায়নি।", "Circle चैट लोड नहीं हो सकीं।")
            )
        }) { chats = it }
        onDispose {
            contactsReg.remove()
            chatsReg.remove()
        }
    }
    val peerCards = rememberCirclePeerCards(uid, contacts.map { it.uid } + chats.map { it.peerUid })
    // Notices are feedback for the latest action or load. They used to stay on screen forever, so an
    // old failure looked like a current one.
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            kotlinx.coroutines.delay(CIRCLE_NOTICE_VISIBLE_MILLIS)
            notice = ""
        }
    }
    LaunchedEffect(uid, ageCohort) {
        try {
            val profile = repository.ensureCirclePrivacyProfile(uid, ageCohort)
            lookupEnabled = profile.handleLookupEnabled
        } catch (error: Exception) {
            notice = peopleFailureMessage(error, language, socialLabel(language, "Could not load your Circle profile.", "Circle প্রোফাইল লোড করা যায়নি।", "Circle प्रोफ़ाइल लोड नहीं हो सकी।"))
            return@LaunchedEffect
        }
        publishOwnCircleProfileCard(repository, uid, store)
    }
    LaunchedEffect(pendingInviteToken, uid) {
        val token = pendingInviteToken ?: return@LaunchedEffect
        busy = true
        try {
            repository.redeemCircleInvite(uid, token, ageCohort, "invite")
            notice = socialLabel(language, "Contact added from your invite link.", "আমন্ত্রণ লিংক থেকে পরিচিতি যোগ হয়েছে।", "आमंत्रण लिंक से संपर्क जोड़ दिया गया।")
        } catch (error: Exception) {
            notice = circleContactFailureMessage(error, language, socialLabel(language, "This invite link could not be used.", "এই আমন্ত্রণ লিংক ব্যবহার করা যায়নি।", "यह आमंत्रण लिंक इस्तेमाल नहीं हो सका।"))
        } finally {
            busy = false
            onConsumedInviteToken()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(socialLabel(language, "Add people you already know by QR, invite link, or exact handle. Circle is not a public directory.", "যাদের চেনেন তাদের QR, আমন্ত্রণ লিংক বা সঠিক হ্যান্ডেল দিয়ে যোগ করুন। Circle কোনো পাবলিক ডিরেক্টরি নয়।", "जिन्हें आप जानते हैं उन्हें QR, आमंत्रण लिंक या सही हैंडल से जोड़ें। Circle सार्वजनिक निर्देशिका नहीं है।"))
        if (notice.isNotBlank()) {
            Text(notice, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        Text(socialLabel(language, "Your handle", "আপনার হ্যান্ডেল", "आपका हैंडल"))
        OutlinedTextField(
            value = handleDraft,
            onValueChange = { handleDraft = normalizeCircleHandle(it).take(20) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("@handle") },
            enabled = !busy
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(
                checked = lookupEnabled,
                onCheckedChange = { enabled ->
                    scope.launch {
                        try {
                            repository.updateCirclePrivacyProfile(uid, ageCohort, enabled, "contacts", "contacts")
                            lookupEnabled = enabled
                        } catch (error: Exception) {
                            notice = peopleFailureMessage(error, language, socialLabel(language, "Could not update handle lookup.", "হ্যান্ডেল খোঁজা আপডেট করা যায়নি।", "हैंडल खोज अपडेट नहीं हो सकी।"))
                        }
                    }
                }
            )
            Text(socialLabel(
                language,
                "Allow people to find me by @handle. Off by default for unverified users and teens.",
                "অন্যরা @হ্যান্ডেল দিয়ে আমাকে খুঁজতে পারবে। যাচাই না হওয়া ব্যবহারকারী ও কিশোরদের জন্য ডিফল্টভাবে বন্ধ।",
                "लोग मुझे @हैंडल से ढूंढ सकते हैं। बिना सत्यापन वाले उपयोगकर्ताओं और किशोरों के लिए डिफ़ॉल्ट रूप से बंद।"
            ))
        }
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        repository.claimCircleHandle(uid, ageCohort, handleDraft)
                        store.setCircleHandle(normalizeCircleHandle(handleDraft))
                        notice = socialLabel(language, "Handle saved.", "হ্যান্ডেল সংরক্ষিত।", "हैंडल सहेजा गया।")
                        publishOwnCircleProfileCard(repository, uid, store)
                    } catch (error: Exception) {
                        notice = peopleFailureMessage(error, language, socialLabel(language, "That handle is not available.", "সেই হ্যান্ডেল পাওয়া যায়নি।", "वह हैंडल उपलब्ध नहीं है।"))
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && isValidCircleHandle(normalizeCircleHandle(handleDraft))
        ) { Text(socialLabel(language, "Save handle", "হ্যান্ডেল সংরক্ষণ করুন", "हैंडल सहेजें")) }

        OutlinedTextField(
            value = lookupDraft,
            onValueChange = { lookupDraft = it.take(32) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(socialLabel(language, "Find an exact @handle", "সঠিক @হ্যান্ডেল খুঁজুন", "सही @हैंडल खोजें")) },
            enabled = !busy
        )
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        val peer = repository.lookupCircleHandle(uid, lookupDraft)
                        if (peer == uid) {
                            notice = socialLabel(language, "That's your own handle.", "এটি আপনার নিজের হ্যান্ডেল।", "यह आपका अपना हैंडल है।")
                        } else {
                            repository.sendCircleHandleRequest(uid, peer, ageCohort)
                            notice = socialLabel(language, "Request sent. They need to accept before you can chat.", "অনুরোধ পাঠানো হয়েছে। চ্যাট করতে তাদের সম্মতি লাগবে।", "अनुरोध भेजा गया। चैट से पहले उन्हें स्वीकार करना होगा।")
                        }
                    } catch (error: Exception) {
                        notice = circleContactFailureMessage(error, language, socialLabel(language, "No one is using that handle.", "সেই হ্যান্ডেল কেউ ব্যবহার করছে না।", "कोई उस हैंडल का उपयोग नहीं कर रहा।"))
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && isValidCircleHandle(normalizeCircleHandle(lookupDraft))
        ) { Text(socialLabel(language, "Send request", "অনুরোধ পাঠান", "अनुरोध भेजें")) }

        Button(
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        val token = repository.createCircleInviteLink(uid, ageCohort)
                        inviteLink = circleInviteWebUrl(token)
                    } catch (error: Exception) {
                        notice = peopleFailureMessage(error, language, socialLabel(language, "Could not create an invite link.", "আমন্ত্রণ লিংক তৈরি করা যায়নি।", "आमंत्रण लिंक नहीं बन सका।"))
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy
        ) { Text(socialLabel(language, "Create QR and invite link", "QR ও আমন্ত্রণ লিংক তৈরি করুন", "QR और आमंत्रण लिंक बनाएँ")) }
        if (inviteLink.isNotBlank()) {
            Text(inviteLink)
            TextButton(
                enabled = !busy,
                onClick = {
                    val token = parseCircleInviteToken(inviteLink)
                    if (token == null) {
                        notice = socialLabel(language, "That invite link is invalid.", "আমন্ত্রণ লিংকটি অবৈধ।", "आमंत्रण लिंक अमान्य है।")
                    } else {
                        scope.launch {
                            busy = true
                            try {
                                repository.revokeCircleInviteLink(uid, token)
                                inviteLink = ""
                                notice = socialLabel(language, "Invite link revoked.", "আমন্ত্রণ লিংক বাতিল করা হয়েছে।", "आमंत्रण लिंक रद्द कर दिया गया।")
                            } catch (error: Exception) {
                                notice = peopleFailureMessage(
                                    error,
                                    language,
                                    socialLabel(language, "Could not revoke that invite link.", "আমন্ত্রণ লিংক বাতিল করা যায়নি।", "आमंत्रण लिंक रद्द नहीं हो सका।")
                                )
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            ) {
                Text(
                    socialLabel(language, "Revoke invite link", "আমন্ত্রণ লিংক বাতিল করুন", "आमंत्रण लिंक रद्द करें"),
                    color = MaterialTheme.colorScheme.error
                )
            }
            qr?.let {
                Image(bitmap = it, contentDescription = socialLabel(language, "Your Circle invite QR code", "আপনার Circle আমন্ত্রণ QR", "आपका Circle आमंत्रण QR"), modifier = Modifier.size(220.dp), contentScale = ContentScale.Fit)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { clipboard.setText(AnnotatedString(inviteLink)) }) {
                    Text(socialLabel(language, "Copy link", "লিংক কপি করুন", "लिंक कॉपी करें"))
                }
                Button(onClick = { photoPicker.launch("image/*") }) {
                    Text(socialLabel(language, "Scan a QR photo", "QR ছবি স্ক্যান করুন", "QR फ़ोटो स्कैन करें"))
                }
            }
        } else {
            Button(onClick = { photoPicker.launch("image/*") }, enabled = !busy) {
                Text(socialLabel(language, "Scan a QR photo", "QR ছবি স্ক্যান করুন", "QR फ़ोटो स्कैन करें"))
            }
        }
        var pasteToken by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = pasteToken,
            onValueChange = { pasteToken = it.take(200) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(socialLabel(language, "Paste an invite link", "আমন্ত্রণ লিংক পেস্ট করুন", "आमंत्रण लिंक पेस्ट करें")) }
        )
        Button(
            onClick = {
                val token = parseCircleInviteToken(pasteToken)
                if (token == null) {
                    notice = socialLabel(language, "That invite link is invalid.", "সেই আমন্ত্রণ লিংক অবৈধ।", "वह आमंत्रण लिंक अमान्य है।")
                } else {
                    scope.launch {
                        busy = true
                        try {
                            repository.redeemCircleInvite(uid, token, ageCohort, "invite")
                            pasteToken = ""
                            notice = socialLabel(language, "Contact added.", "পরিচিতি যোগ হয়েছে।", "संपर्क जोड़ दिया गया।")
                        } catch (error: Exception) {
                            notice = circleContactFailureMessage(error, language, socialLabel(language, "Could not add that contact.", "পরিচিতি যোগ করা যায়নি।", "संपर्क नहीं जोड़ा जा सका।"))
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            enabled = !busy && pasteToken.isNotBlank()
        ) { Text(socialLabel(language, "Add from link", "লিংক থেকে যোগ করুন", "लिंक से जोड़ें")) }

        val incoming = contacts.filter { it.status == "pending" && it.incoming }
        if (incoming.isNotEmpty()) {
            Text(socialLabel(language, "Requests", "অনুরোধ", "अनुरोध"))
            incoming.forEach { request ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(circlePeerLabel(peerCards[request.uid], circlePeerFallbackLabel(language)))
                    Button(onClick = {
                        scope.launch {
                            try {
                                repository.acceptCircleHandleRequest(uid, request.uid, ageCohort)
                            } catch (error: Exception) {
                                notice = circleContactFailureMessage(error, language, socialLabel(language, "Could not accept that request.", "অনুরোধ গ্রহণ করা যায়নি।", "अनुरोध स्वीकार नहीं हो सका।"))
                            }
                        }
                    }, enabled = !busy) { Text(socialLabel(language, "Accept", "গ্রহণ করুন", "स्वीकार करें")) }
                }
            }
        }
        val accepted = contacts.filter { it.status == "accepted" }
        if (accepted.isNotEmpty()) {
            Text(socialLabel(language, "Contacts", "পরিচিতি", "संपर्क"))
            accepted.forEach { contact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch {
                                try {
                                    onOpenChat(repository.openCircleDirectChat(uid, contact.uid))
                                } catch (error: Exception) {
                                    notice = peopleFailureMessage(error, language, socialLabel(language, "Could not open that chat.", "চ্যাট খোলা যায়নি।", "चैट नहीं खुल सकी।"))
                                }
                            }
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(circlePeerLabel(peerCards[contact.uid], circlePeerFallbackLabel(language)))
                    Text(socialLabel(language, "Message", "বার্তা", "संदेश"))
                }
            }
        }
        if (chats.isNotEmpty()) {
            Text(socialLabel(language, "Recent chats", "সাম্প্রতিক চ্যাট", "हाल की चैट"))
            chats.forEach { chat ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenChat(chat) }
                        .padding(vertical = 8.dp)
                ) {
                    Text(circlePeerLabel(peerCards[chat.peerUid], circlePeerFallbackLabel(language)))
                    if (chat.lastMessage.isNotBlank()) Text(chat.lastMessage.take(80))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CircleDirectChatScreen(
    language: AppLanguage,
    uid: String,
    chat: CircleDirectChat,
    store: DostStore,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { PeopleRepository(context) }
    val scope = rememberCoroutineScope()
    var messages by remember(chat.id) { mutableStateOf(emptyList<SocialChatMessage>()) }
    var draft by rememberSaveable(chat.id) { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var reportReason by rememberSaveable(chat.id) { mutableStateOf("") }
    var safetyAction by remember { mutableStateOf("") }
    var readReceiptsEnabled by remember(uid) { mutableStateOf(store.circleReadReceiptsEnabled()) }
    var typingIndicatorsEnabled by remember(uid) { mutableStateOf(store.circleTypingIndicatorsEnabled()) }
    var typingMembers by remember(chat.id) { mutableStateOf(emptyList<Pair<String, Long>>()) }

    DisposableEffect(uid, chat.id) {
        val messageReg = repository.listenCircleDirectMessages(uid, chat.id, {
            notice = peopleFailureMessage(
                it,
                language,
                socialLabel(language, "Could not load Circle messages.", "Circle বার্তা লোড করা যায়নি।", "Circle संदेश लोड नहीं हो सके।")
            )
        }) { messages = it }
        val typingReg = repository.listenCircleDirectTyping(uid, chat.id, { }) { typingMembers = it }
        onDispose {
            messageReg.remove()
            typingReg.remove()
            scope.launch { runCatching { repository.setCircleDirectTyping(uid, chat.id, false) } }
        }
    }

    val peerCards = rememberCirclePeerCards(uid, listOf(chat.peerUid))
    val peerCard = peerCards[chat.peerUid]
    val peerName = circlePeerLabel(peerCard, circlePeerFallbackLabel(language))
    val peerHandle = peerCard?.handle?.takeIf { it.isNotBlank() && peerCard.displayName.isNotBlank() }
    val messageTheme = messagingThemeTokens(LocalDostThemePreset.current)
    val listState = rememberLazyListState()
    val timeLocale = remember(language) { circleTimeLocale(language) }
    val zone = remember { java.time.ZoneId.systemDefault() }
    val clipboard = LocalClipboardManager.current
    // Keep the newest message in view, including when the keyboard opens.
    LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            kotlinx.coroutines.delay(CIRCLE_NOTICE_VISIBLE_MILLIS)
            notice = ""
        }
    }
    fun send() {
        val text = draft.trim()
        if (text.isEmpty()) return
        draft = ""
        scope.launch {
            try {
                repository.sendCircleDirectMessage(uid, chat.id, text, UUID.randomUUID().toString().replace("-", "").take(32))
                runCatching { repository.setCircleDirectTyping(uid, chat.id, false) }
            } catch (error: Exception) {
                if (draft.isBlank()) draft = text
                notice = peopleFailureMessage(error, language, socialLabel(language, "Could not send that message.", "বার্তা পাঠানো যায়নি।", "संदेश नहीं भेजा जा सका।"))
            }
        }
    }

    Scaffold(
        containerColor = messageTheme.conversationBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CirclePeerAvatar(peerName, 40.dp)
                        Column {
                            Text(peerName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            val subtitle = when {
                                typingIndicatorsEnabled && typingMembers.isNotEmpty() -> socialLabel(language, "Typing…", "টাইপ করছে…", "टाइप कर रहे हैं…")
                                peerHandle != null -> "@$peerHandle"
                                else -> null
                            }
                            subtitle?.let {
                                Text(it, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                },
                navigationIcon = { DostBackButton(language, onBack) },
                actions = {
                    // Voice and video call buttons, like WhatsApp, Messenger and Viber.
                    IconButton(onClick = { startCircleCall(context, uid, chat, peerName, "audio") }) {
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = socialLabel(language, "Voice call", "ভয়েস কল", "वॉइस कॉल"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { startCircleCall(context, uid, chat, peerName, "video") }) {
                        Icon(
                            Icons.Filled.Videocam,
                            contentDescription = socialLabel(language, "Video call", "ভিডিও কল", "वीडियो कॉल"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = socialLabel(language, "Chat settings", "চ্যাট সেটিংস", "चैट सेटिंग्स"))
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(socialLabel(language, if (readReceiptsEnabled) "Turn off read receipts" else "Turn on read receipts", if (readReceiptsEnabled) "পড়ার তথ্য বন্ধ করুন" else "পড়ার তথ্য চালু করুন", if (readReceiptsEnabled) "रीड रसीद बंद करें" else "रीड रसीद चालू करें")) },
                            onClick = {
                                readReceiptsEnabled = !readReceiptsEnabled
                                store.setCircleReadReceiptsEnabled(readReceiptsEnabled)
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(socialLabel(language, if (typingIndicatorsEnabled) "Turn off typing indicators" else "Turn on typing indicators", if (typingIndicatorsEnabled) "টাইপিং সূচক বন্ধ করুন" else "টাইপিং সূচক চালু করুন", if (typingIndicatorsEnabled) "टाइपिंग संकेत बंद करें" else "टाइपिंग संकेत चालू करें")) },
                            onClick = {
                                typingIndicatorsEnabled = !typingIndicatorsEnabled
                                store.setCircleTypingIndicatorsEnabled(typingIndicatorsEnabled)
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(socialLabel(language, "Report", "রিপোর্ট করুন", "रिपोर्ट करें")) },
                            onClick = { showMenu = false; safetyAction = "report" }
                        )
                        DropdownMenuItem(
                            text = { Text(socialLabel(language, "Block", "ব্লক করুন", "ब्लॉक करें")) },
                            onClick = { showMenu = false; safetyAction = "block" }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            if (notice.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(notice, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Text(
                            socialLabel(language, "Say hi to $peerName 👋", "$peerName-কে হাই বলুন 👋", "$peerName को हाय कहें 👋"),
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                items(messages, key = { it.id }) { message ->
                    val outgoing = message.senderUid == uid
                    val time = circleMessageTimeLabel(message.createdAtMillis, System.currentTimeMillis(), zone, timeLocale)
                    val seen = outgoing && readReceiptsEnabled && chat.peerUid in message.readBy
                    MessageBubbleView(
                        presentation = MessageBubblePresentation(
                            isOutgoing = outgoing,
                            senderLabel = null,
                            contextLabel = null,
                            content = message.text,
                            time = if (seen && time.isNotBlank()) "$time · ${socialLabel(language, "Seen", "দেখেছে", "देखा")}" else time,
                            image = null,
                            imageDescription = null,
                            inlineActionLabel = null
                        ),
                        actions = listOf(
                            MessageActionPresentation(socialLabel(language, "Copy", "কপি করুন", "कॉपी करें")) {
                                clipboard.setText(AnnotatedString(message.text))
                            }
                        ),
                        onInlineAction = null
                    )
                }
            }
            MessageComposerView(
                presentation = MessageComposerPresentation(
                    draft = draft,
                    enabled = true,
                    canSend = draft.isNotBlank(),
                    hasSelectedImage = false,
                    selectedImage = null,
                    placeholder = socialLabel(language, "Message", "বার্তা", "संदेश"),
                    attachImageLabel = "",
                    selectedImageLabel = "",
                    removeImageLabel = "",
                    sendLabel = socialLabel(language, "Send", "পাঠান", "भेजें")
                ),
                onDraftChange = {
                    draft = it.take(2000)
                    if (typingIndicatorsEnabled) {
                        scope.launch { runCatching { repository.setCircleDirectTyping(uid, chat.id, it.isNotBlank()) } }
                    }
                },
                onAttachImage = {},
                onRemoveImage = {},
                onSend = ::send,
                showAttachButton = false
            )
        }
    }
    if (safetyAction == "report") {
        AlertDialog(
            onDismissRequest = { safetyAction = "" },
            title = { Text(socialLabel(language, "Report this chat", "এই চ্যাট রিপোর্ট করুন", "इस चैट की रिपोर्ट करें")) },
            text = {
                OutlinedTextField(
                    value = reportReason,
                    onValueChange = { reportReason = it.take(500) },
                    label = { Text(socialLabel(language, "What should we review?", "কী পর্যালোচনা করা উচিত?", "हमें क्या समीक्षा करनी चाहिए?")) }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = reportReason.trim().length >= 3,
                    onClick = {
                        scope.launch {
                            try {
                                repository.reportCircleDirectContact(uid, chat.id, chat.peerUid, reportReason)
                                reportReason = ""
                                safetyAction = ""
                                Toast.makeText(context, socialLabel(language, "Report submitted for priority review.", "রিপোর্টটি অগ্রাধিকার পর্যালোচনার জন্য পাঠানো হয়েছে।", "रिपोर्ट प्राथमिकता समीक्षा के लिए भेजी गई।"), Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                notice = peopleFailureMessage(error, language, socialLabel(language, "Could not submit the report.", "রিপোর্ট পাঠানো যায়নি।", "रिपोर्ट नहीं भेजी जा सकी।"))
                            }
                        }
                    }
                ) { Text(socialLabel(language, "Submit", "জমা দিন", "जमा करें")) }
            },
            dismissButton = { TextButton(onClick = { safetyAction = "" }) { Text(socialLabel(language, "Cancel", "বাতিল", "रद्द करें")) } }
        )
    }
    if (safetyAction == "block") {
        AlertDialog(
            onDismissRequest = { safetyAction = "" },
            title = { Text(socialLabel(language, "Block this person?", "এই ব্যক্তিকে ব্লক করবেন?", "इस व्यक्ति को ब्लॉक करें?")) },
            text = { Text(socialLabel(language, "They will not be able to message you in Circle.", "তারা Circle-এ আপনাকে মেসেজ করতে পারবে না।", "वे Circle में आपको संदेश नहीं भेज सकेंगे।")) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            repository.blockCircleContact(uid, chat.peerUid)
                            safetyAction = ""
                            onBack()
                        } catch (error: Exception) {
                            notice = peopleFailureMessage(error, language, socialLabel(language, "Could not block this person.", "এই ব্যক্তিকে ব্লক করা যায়নি।", "इस व्यक्ति को ब्लॉक नहीं किया जा सका।"))
                        }
                    }
                }) { Text(socialLabel(language, "Block", "ব্লक করুন", "ब्लॉक करें")) }
            },
            dismissButton = { TextButton(onClick = { safetyAction = "" }) { Text(socialLabel(language, "Cancel", "বাতिल", "रद्द करें")) } }
        )
    }
}

@Composable
internal fun CirclePeerAvatar(name: String, size: androidx.compose.ui.unit.Dp) {
    Surface(modifier = Modifier.size(size), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                name.trim().removePrefix("@").take(1).uppercase().ifBlank { "?" },
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

internal fun circleTimeLocale(language: AppLanguage): java.util.Locale = when (language) {
    AppLanguage.BANGLA -> java.util.Locale.forLanguageTag("bn")
    AppLanguage.HINDI -> java.util.Locale.forLanguageTag("hi")
    AppLanguage.JAPANESE -> java.util.Locale.JAPANESE
    AppLanguage.URDU -> java.util.Locale.forLanguageTag("ur")
    AppLanguage.ENGLISH -> java.util.Locale.ENGLISH
}

/** Builds the full-screen call intent for a Friend Circle 1:1 chat. */
internal fun circleCallIntent(
    context: Context,
    uid: String,
    chat: CircleDirectChat,
    peerName: String,
    mediaType: String
): Intent = Intent(context, PeopleCallActivity::class.java).apply {
    action = PeopleCallActivity.ACTION_START_OUTGOING
    putExtra(PeopleCallActivity.EXTRA_CHAT_ID, chat.id)
    putExtra(PeopleCallActivity.EXTRA_CALLER_UID, uid)
    putExtra(PeopleCallActivity.EXTRA_CALLEE_UID, chat.peerUid)
    putExtra(PeopleCallActivity.EXTRA_PEER_NAME, peerName)
    putExtra(PeopleCallActivity.EXTRA_MEDIA_TYPE, mediaType)
    putExtra(PeopleCallActivity.EXTRA_CIRCLE, true)
}

private fun startCircleCall(
    context: Context,
    uid: String,
    chat: CircleDirectChat,
    peerName: String,
    mediaType: String
) {
    if (uid.isBlank() || chat.peerUid.isBlank() || chat.id != circleDirectChatId(uid, chat.peerUid)) return
    context.startActivity(circleCallIntent(context, uid, chat, peerName, mediaType))
}
