@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.snigtus.dost

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.*
import android.os.*
import android.provider.*
import java.io.*
import java.time.*
import java.time.format.*
import androidx.activity.compose.*
import androidx.activity.result.contract.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.*
import androidx.compose.ui.tooling.preview.*
import androidx.compose.ui.unit.*
import com.snigtus.dost.ui.theme.DostThemePreset
import com.snigtus.dost.ui.theme.LocalDostThemePreset
import com.snigtus.dost.ui.messaging.ConversationRowPresentation
import com.snigtus.dost.ui.messaging.ConversationRowView
import com.snigtus.dost.ui.messaging.MessagingThemePreview
import com.snigtus.dost.ui.theme.DostTheme
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal enum class MainTab { CHATS, DISCOVER, POSTS, PROFILE }

internal fun mainNavigationTabs(exploreEnabled: Boolean): List<MainTab> =
    MainTab.values().filter { exploreEnabled || it != MainTab.DISCOVER }

internal fun mainNavigationSelectedTab(selectedTab: MainTab, exploreEnabled: Boolean): MainTab =
    if (!exploreEnabled && selectedTab == MainTab.DISCOVER) MainTab.CHATS else selectedTab

internal fun shouldShowExploreDisabledState(exploreEnabled: Boolean, circleOnly: Boolean): Boolean =
    !exploreEnabled && !circleOnly

internal enum class HomeInboxFilter { ALL, AI_FRIENDS, PEOPLE, ARCHIVED }

internal fun shouldShowCircleContactsComingSoon(ageCohort: String): Boolean = false

internal fun circleInboxFilter(selectedFilter: HomeInboxFilter): HomeInboxFilter =
    if (selectedFilter == HomeInboxFilter.ARCHIVED) selectedFilter else HomeInboxFilter.PEOPLE
private enum class ConversationMenuAction { PIN, MUTE, ARCHIVE }

private fun conversationMenuLabel(
    language: AppLanguage,
    action: ConversationMenuAction,
    active: Boolean
): String = when (action) {
    ConversationMenuAction.PIN -> when (language) {
        AppLanguage.BANGLA -> if (active) "উপর থেকে আনপিন করুন" else "উপরে পিন করুন"
        AppLanguage.HINDI -> if (active) "ऊपर से अनपिन करें" else "ऊपर पिन करें"
        AppLanguage.ENGLISH -> if (active) "Unpin from top" else "Pin to top"

        AppLanguage.JAPANESE, AppLanguage.URDU -> if (active) JaUrCatalog.translate(language, "Unpin from top") else JaUrCatalog.translate(language, "Pin to top")}
    ConversationMenuAction.MUTE -> when (language) {
        AppLanguage.BANGLA -> if (active) "নোটিফিকেশন চালু করুন" else "নোটিফিকেশন বন্ধ করুন"
        AppLanguage.HINDI -> if (active) "सूचनाएँ अनम्यूट करें" else "सूचनाएँ म्यूट करें"
        AppLanguage.ENGLISH -> if (active) "Unmute notifications" else "Mute notifications"

        AppLanguage.JAPANESE, AppLanguage.URDU -> if (active) JaUrCatalog.translate(language, "Unmute notifications") else JaUrCatalog.translate(language, "Mute notifications")}
    ConversationMenuAction.ARCHIVE -> when (language) {
        AppLanguage.BANGLA -> if (active) "আর্কাইভ থেকে ফিরিয়ে আনুন" else "চ্যাট আর্কাইভ করুন"
        AppLanguage.HINDI -> if (active) "आर्काइव से वापस लाएँ" else "चैट आर्काइव करें"
        AppLanguage.ENGLISH -> if (active) "Restore from archive" else "Archive chat"

        AppLanguage.JAPANESE, AppLanguage.URDU -> if (active) JaUrCatalog.translate(language, "Restore from archive") else JaUrCatalog.translate(language, "Archive chat")}
}

internal sealed interface HomeInboxEntry {
    val key: String
    val title: String
    val lastActivityMillis: Long

    data class AiFriend(
        val friend: Friend,
        val latestMessage: ChatMessage?
    ) : HomeInboxEntry {
        override val key: String = "ai:${friend.id}"
        override val title: String = friend.name
        override val lastActivityMillis: Long = latestMessage?.timestampMillis ?: 0L
    }

    data class Person(val conversation: SocialConversation) : HomeInboxEntry {
        override val key: String = "people:${conversation.id}"
        override val title: String = conversation.peer.displayName
        override val lastActivityMillis: Long = conversation.lastMessageAtMillis
    }

    data class CircleGroupEntry(val group: CircleGroup) : HomeInboxEntry {
        override val key: String = "circle:${group.id}"
        override val title: String = group.name
        override val lastActivityMillis: Long = group.lastMessageAtMillis
    }

    /** A Circle 1:1 chat, or an accepted Circle contact with no chat yet. Same key space as pushes. */
    data class CircleDirectEntry(
        val item: CircleHomeDirectItem,
        override val title: String
    ) : HomeInboxEntry {
        override val key: String = "circle:${item.chatId}"
        override val lastActivityMillis: Long = item.lastMessageAtMillis
    }
}

internal fun buildHomeInboxEntries(
    friends: List<Friend>,
    messagesByFriend: Map<String, List<ChatMessage>>,
    peopleConversations: List<SocialConversation>,
    pinnedConversationIds: Set<String> = emptySet(),
    circleGroups: List<CircleGroup> = emptyList(),
    circleDirectItems: List<CircleHomeDirectItem> = emptyList(),
    circleDirectTitles: Map<String, String> = emptyMap(),
    circleDirectFallbackTitle: String = "Circle friend"
): List<HomeInboxEntry> {
    val entries = buildList {
        friends.forEach { friend ->
            val latestMessage = messagesByFriend[friend.id]
                .orEmpty()
                .filterNot(::isChatNotice)
                .maxByOrNull { it.timestampMillis }
            add(HomeInboxEntry.AiFriend(friend, latestMessage))
        }
        peopleConversations.forEach { conversation ->
            add(HomeInboxEntry.Person(conversation))
        }
        circleGroups.forEach { group ->
            add(HomeInboxEntry.CircleGroupEntry(group))
        }
        circleDirectItems.distinctBy { it.chatId }.forEach { item ->
            add(HomeInboxEntry.CircleDirectEntry(item, circleDirectTitles[item.peerUid] ?: circleDirectFallbackTitle))
        }
    }
    return entries.sortedWith(
        compareByDescending<HomeInboxEntry> { it.key in pinnedConversationIds }
            .thenByDescending { it.lastActivityMillis }
            .thenByDescending { (it as? HomeInboxEntry.AiFriend)?.friend?.favorite == true }
            .thenBy { it.title.lowercase(Locale.ROOT) }
    )
}

internal fun buildCircleInboxEntries(
    conversations: List<SocialConversation>,
    pinnedConversationIds: Set<String> = emptySet(),
    circleGroups: List<CircleGroup> = emptyList(),
    circleDirectItems: List<CircleHomeDirectItem> = emptyList(),
    circleDirectTitles: Map<String, String> = emptyMap(),
    circleDirectFallbackTitle: String = "Circle friend"
): List<HomeInboxEntry> =
    buildHomeInboxEntries(
        friends = emptyList(),
        messagesByFriend = emptyMap(),
        peopleConversations = conversations,
        pinnedConversationIds = pinnedConversationIds,
        circleGroups = circleGroups,
        circleDirectItems = circleDirectItems,
        circleDirectTitles = circleDirectTitles,
        circleDirectFallbackTitle = circleDirectFallbackTitle
    )

internal fun filterHomeInboxEntries(
    entries: List<HomeInboxEntry>,
    filter: HomeInboxFilter,
    query: String,
    archivedConversationIds: Set<String>,
    messagesByFriend: Map<String, List<ChatMessage>>
): List<HomeInboxEntry> {
    val normalizedQuery = query.trim()
    return entries.filter { entry ->
        val isArchived = entry.key in archivedConversationIds
        val matchesFilter = when (filter) {
            HomeInboxFilter.ALL -> !isArchived
            HomeInboxFilter.AI_FRIENDS -> !isArchived && entry is HomeInboxEntry.AiFriend
            HomeInboxFilter.PEOPLE -> !isArchived
                && (entry is HomeInboxEntry.Person || entry is HomeInboxEntry.CircleGroupEntry
                    || entry is HomeInboxEntry.CircleDirectEntry)
            HomeInboxFilter.ARCHIVED -> isArchived
        }
        val matchesQuery = normalizedQuery.isBlank() || when (entry) {
            is HomeInboxEntry.AiFriend -> entry.friend.name.contains(normalizedQuery, ignoreCase = true)
                || messagesByFriend[entry.friend.id].orEmpty()
                    .any { it.content.contains(normalizedQuery, ignoreCase = true) }
            is HomeInboxEntry.Person -> entry.title.contains(normalizedQuery, ignoreCase = true)
                || entry.conversation.lastMessage.contains(normalizedQuery, ignoreCase = true)
            is HomeInboxEntry.CircleGroupEntry -> entry.group.name.contains(normalizedQuery, ignoreCase = true)
                || entry.group.lastMessage.contains(normalizedQuery, ignoreCase = true)
            is HomeInboxEntry.CircleDirectEntry -> entry.title.contains(normalizedQuery, ignoreCase = true)
                || entry.item.lastMessage.contains(normalizedQuery, ignoreCase = true)
        }
        matchesFilter && matchesQuery
    }
}

@Composable
internal fun HomeScreen(
    language: AppLanguage,
    exploreEnabled: Boolean,
    onManageModes: () -> Unit,
    showFriendCount: Boolean,
    isPremium: Boolean,
    userName: String,
    friends: List<Friend>,
    peopleConversations: List<SocialConversation>,
    circleGroups: List<CircleGroup>,
    pinnedConversationIds: Set<String>,
    mutedConversationIds: Set<String>,
    archivedConversationIds: Set<String>,
    peopleInboxLoading: Boolean,
    peopleInboxError: String?,
    circleContactsComingSoon: Boolean = false,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedFilter: HomeInboxFilter,
    onSelectedFilterChange: (HomeInboxFilter) -> Unit,
    recentlyAddedSystemFriend: Friend?,
    onDismissRecentlyAddedSystemFriend: () -> Unit,
    onUndoSystemFriend: (Friend) -> Unit,
    listState: LazyListState,
    onBrowseSystemFriends: () -> Unit,
    onOpenPeople: () -> Unit,
    onRetryPeopleInbox: () -> Unit,
    onOpenPeopleConversation: (SocialConversation) -> Unit,
    onOpenCircleGroup: (CircleGroup) -> Unit,
    onOpenGames: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenFriendProfile: (Friend) -> Unit,
    onDeleteFriend: (Friend) -> Unit,
    onToggleFavorite: (Friend) -> Unit,
    onToggleConversationPinned: (String) -> Unit,
    onToggleConversationMuted: (String) -> Unit,
    onToggleConversationArchived: (String) -> Unit,
    onOpenChat: (Friend) -> Unit,
    generatingProfileIds: Set<String>,
    profileFailedIds: Set<String>,
    peopleEnabled: Boolean = true,
    showExplorePlus: Boolean = false,
    onOpenPremium: () -> Unit,
    circleOnly: Boolean = false,
    circleDirectItems: List<CircleHomeDirectItem> = emptyList(),
    circleDirectTitles: Map<String, String> = emptyMap(),
    onOpenCircleDirect: (CircleHomeDirectItem) -> Unit = {}
) {
    if (shouldShowExploreDisabledState(exploreEnabled, circleOnly)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Explore is off", style = MaterialTheme.typography.titleLarge)
            Text("Your Explore data is kept on this device. Turn Explore on in Settings to use it.")
            TextButton(onClick = onManageModes) { Text("Open Settings") }
        }
        return
    }
    val unreadCounts = ConversationManager.unread.collectAsState().value
    val messageMap = ConversationManager.messages.collectAsState().value
    val bangla = language == AppLanguage.BANGLA
    val hindi = language == AppLanguage.HINDI
    val themePreset = LocalDostThemePreset.current
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val customFriendCount = friends.count { it.catalogId.isBlank() }
    val systemFriendCount = friends.size - customFriendCount
    val canAddCustomFriend = isPremium || customFriendCount < MAX_CUSTOM_FRIENDS
    val canAddAnyFriend = isPremium || canAddCustomFriend || systemFriendCount < MAX_SYSTEM_FRIENDS
    val allInboxEntries = if (circleOnly) {
        buildCircleInboxEntries(
            peopleConversations,
            pinnedConversationIds,
            circleGroups,
            circleDirectItems,
            circleDirectTitles,
            circlePeerFallbackLabel(language)
        )
    } else {
        buildHomeInboxEntries(friends, messageMap, peopleConversations, pinnedConversationIds, circleGroups)
    }
    val visibleFilter = if (circleOnly) circleInboxFilter(selectedFilter) else selectedFilter
    val inboxEntries = filterHomeInboxEntries(
        allInboxEntries,
        visibleFilter,
        if (showSearch) searchQuery else "",
        archivedConversationIds,
        messageMap
    )
    val visibleFriends = inboxEntries.filterIsInstance<HomeInboxEntry.AiFriend>().map { it.friend }
    val query = if (showSearch) searchQuery.trim() else ""

    LaunchedEffect(recentlyAddedSystemFriend?.id) {
        if (recentlyAddedSystemFriend != null) listState.animateScrollToItem(0)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            circleOnly && bangla -> "বন্ধুসার্কেল"
                            circleOnly && hindi -> "मित्र मंडली"
                            circleOnly -> "Friend Circle"
                            themePreset == DostThemePreset.APPLE_MESSAGES && bangla -> "বার্তা"
                            themePreset == DostThemePreset.APPLE_MESSAGES && hindi -> "संदेश"
                            themePreset == DostThemePreset.APPLE_MESSAGES -> "Messages"
                            bangla -> "চ্যাট"
                            hindi -> "चैट"
                            else -> "Chats"
                        },
                        style = when (themePreset) {
                            DostThemePreset.APPLE_MESSAGES -> MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            )
                            DostThemePreset.WHATSAPP -> MaterialTheme.typography.titleLarge.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                            else -> MaterialTheme.typography.headlineSmall
                        }
                    )
                },
                actions = {
                    if (!circleOnly) IconButton(
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) onSearchQueryChange("")
                        }
                    ) {
                        Icon(
                            imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = when {
                                showSearch && bangla -> "খোঁজা বন্ধ করুন"
                                showSearch && hindi -> "खोज बंद करें"
                                showSearch -> "Close search"
                                bangla -> "চ্যাট খুঁজুন"
                                hindi -> "चैट खोजें"
                                else -> "Search chats"
                            }
                        )
                    }
                    if (!circleOnly) IconButton(onClick = onOpenGames) {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = when { bangla -> "খেলা"; hindi -> "खेल"; else -> "Games" }
                        )
                    }
                    if (!circleContactsComingSoon && circleOnly && peopleEnabled) IconButton(onClick = onOpenPeople) {
                        Icon(
                            imageVector = Icons.Filled.PersonAdd,
                            contentDescription = when {
                                bangla -> "বন্ধু যোগ করুন"
                                hindi -> "संपर्क जोड़ें"
                                else -> "Add contact"
                            }
                        )
                    }
                    if (!circleContactsComingSoon && !circleOnly) TextButton(onClick = onOpenDiscover) {
                        Text(when {
                            bangla -> "নতুন চ্যাট"
                            hindi -> "नई चैट"
                            else -> "New chat"
                        })
                    }
                }
            )
        },
        floatingActionButton = {
            if (!circleContactsComingSoon && (if (circleOnly) peopleEnabled else canAddAnyFriend || peopleEnabled)) {
                FloatingActionButton(
                    onClick = if (circleOnly) onOpenPeople else onOpenDiscover,
                    modifier = Modifier.semantics {
                        contentDescription = when {
                            circleOnly && bangla -> "যোগাযোগ যোগ করুন"
                            circleOnly && hindi -> "संपर्क जोड़ें"
                            circleOnly -> "Add contact"
                            bangla -> "নতুন চ্যাট"
                            hindi -> "नई चैट"
                            else -> "New chat"
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = when {
                            circleOnly && bangla -> "যোগাযোগ যোগ করুন"
                            circleOnly && hindi -> "संपर्क जोड़ें"
                            circleOnly -> "Add contact"
                            bangla -> "নতুন চ্যাট"
                            hindi -> "नई चैट"
                            else -> "New chat"
                        }
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            if (!circleOnly) recentlyAddedSystemFriend?.let { friend ->
                item(key = "newly-added-ai:${friend.id}") {
                    NewlyAddedSystemFriendNotice(
                        language = language,
                        friend = friend,
                        onStartChat = {
                            onDismissRecentlyAddedSystemFriend()
                            onOpenChat(friend)
                        },
                        onUndo = { onUndoSystemFriend(friend) }
                    )
                }
            }
            if (!circleOnly) item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            when {
                                bangla -> "কথোপকথন"
                                hindi -> "बातचीत"
                                else -> "Conversations"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (!circleOnly && showFriendCount) {
                            Text(
                                if (isPremium) "${friends.size}" else "${friends.size}/$MAX_TOTAL_FRIENDS",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (!circleOnly && showFriendCount) {
                        Text(
                            if (isPremium) {
                                when {
                                    bangla -> "নিজস্ব $customFriendCount · ক্যাটালগ $systemFriendCount"
                                    hindi -> "कस्टम $customFriendCount · कैटलॉग $systemFriendCount"
                                    else -> "Your own $customFriendCount · Catalog $systemFriendCount"
                                }
                            } else when {
                                bangla -> "নিজস্ব $customFriendCount/$MAX_CUSTOM_FRIENDS · ক্যাটালগ $systemFriendCount/$MAX_SYSTEM_FRIENDS"
                                hindi -> "कस्टम $customFriendCount/$MAX_CUSTOM_FRIENDS · कैटलॉग $systemFriendCount/$MAX_SYSTEM_FRIENDS"
                                else -> "Your own $customFriendCount/$MAX_CUSTOM_FRIENDS · Catalog $systemFriendCount/$MAX_SYSTEM_FRIENDS"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showExplorePlus && !circleOnly && !isPremium
                        && (!canAddCustomFriend || systemFriendCount >= MAX_SYSTEM_FRIENDS)
                    ) {
                        TextButton(onClick = onOpenPremium) {
                            Text(when {
                                bangla -> "Explore Plus"
                                hindi -> "Explore Plus"
                                else -> "Explore Plus for more AI friends"
                            })
                        }
                    }
                    if (showSearch) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            label = {
                                Text(when {
                                    bangla -> "বন্ধু বা কথোপকথন খুঁজুন"
                                    hindi -> "दोस्त या बातचीत खोजें"
                                    else -> "Search chats"
                                })
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (!circleOnly) Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeInboxFilter.values()
                            .filter { peopleEnabled || it != HomeInboxFilter.PEOPLE }
                            .forEach { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { onSelectedFilterChange(filter) },
                                    label = {
                                        Text(when (filter) {
                                            HomeInboxFilter.ALL -> when { bangla -> "সব"; hindi -> "सभी"; else -> "All" }
                                            HomeInboxFilter.AI_FRIENDS -> when { bangla -> "AI বন্ধু"; hindi -> "AI दोस्त"; else -> "AI friends" }
                                            HomeInboxFilter.PEOPLE -> when { bangla -> "মানুষ"; hindi -> "लोग"; else -> "People" }
                                            HomeInboxFilter.ARCHIVED -> when { bangla -> "আর্কাইভ"; hindi -> "संग्रह"; else -> "Archived" }
                                        })
                                    }
                                )
                            }
                    }
                    if (!circleOnly && friends.any { it.profilePending }) {
                        val creating = friends.any { it.profilePending && it.id !in profileFailedIds }
                        Text(
                            when {
                                creating && bangla -> "প্রোফাইল তৈরি হচ্ছে…"
                                creating && hindi -> "प्रोफ़ाइल बनाई जा रही है…"
                                creating -> "Creating their profile…"
                                bangla -> "প্রোফাইল তৈরি হয়নি। চ্যাটে গিয়ে আবার চেষ্টা করুন।"
                                hindi -> "प्रोफ़ाइल नहीं बनी। चैट खोलकर फिर कोशिश करें।"
                                else -> "A profile wasn't created. Open the chat to retry."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (creating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            item { HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f)) }
            if (!circleContactsComingSoon && peopleEnabled && selectedFilter != HomeInboxFilter.AI_FRIENDS
                && (peopleInboxLoading || peopleInboxError != null)
            ) {
                item {
                    PeopleInboxStatus(
                        language = language,
                        loading = peopleInboxLoading,
                        error = peopleInboxError,
                        circleOnly = circleOnly,
                        onRetry = onRetryPeopleInbox,
                        onOpenPeople = onOpenPeople
                    )
                }
            }
            when (visibleFilter) {
                HomeInboxFilter.ALL -> {
                    if (inboxEntries.isEmpty() && query.isNotBlank()
                        && (friends.isNotEmpty() || peopleConversations.isNotEmpty() || circleGroups.isNotEmpty() || circleDirectItems.isNotEmpty())
                    ) {
                        item { NoChatsMatch(language) }
                    } else if (inboxEntries.isEmpty() && !peopleInboxLoading) {
                        if (allInboxEntries.any { it.key in archivedConversationIds }) {
                            item { ArchivedChatsShortcut(language) { onSelectedFilterChange(HomeInboxFilter.ARCHIVED) } }
                        } else {
                            item { EmptyFriendsState(onAdd = onBrowseSystemFriends, language = language) }
                        }
                    } else {
                        items(inboxEntries, key = { it.key }) { entry ->
                            when (entry) {
                                is HomeInboxEntry.AiFriend -> {
                                    val friend = entry.friend
                                    FriendRow(
                                        friend,
                                        unread = unreadCounts[friend.id] ?: 0,
                                        onOpenChat = { onOpenChat(friend) },
                                        onOpenFriendProfile = { onOpenFriendProfile(friend) },
                                        onDelete = { onDeleteFriend(friend) },
                                        onToggleFavorite = { onToggleFavorite(friend) },
                                        pinned = entry.key in pinnedConversationIds,
                                        muted = entry.key in mutedConversationIds,
                                        archived = entry.key in archivedConversationIds,
                                        onTogglePinned = { onToggleConversationPinned(entry.key) },
                                        onToggleMuted = { onToggleConversationMuted(entry.key) },
                                        onToggleArchived = { onToggleConversationArchived(entry.key) },
                                        language = language,
                                        profileGenerating = friend.id in generatingProfileIds || friend.id !in profileFailedIds,
                                        profileFailed = friend.id in profileFailedIds
                                    )
                                }
                                is HomeInboxEntry.Person -> PeopleInboxRow(
                                    entry.conversation,
                                    language,
                                    onClick = { onOpenPeopleConversation(entry.conversation) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleGroupEntry -> CircleGroupInboxRow(
                                    entry.group,
                                    language,
                                    onClick = { onOpenCircleGroup(entry.group) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleDirectEntry -> CircleDirectInboxRow(
                                    entry,
                                    language,
                                    onClick = { onOpenCircleDirect(entry.item) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                            }
                        }
                    }
                }
                HomeInboxFilter.AI_FRIENDS -> {
                    if (visibleFriends.isEmpty() && friends.isNotEmpty() && query.isBlank()
                        && allInboxEntries.any { it is HomeInboxEntry.AiFriend && it.key in archivedConversationIds }
                    ) {
                        item { ArchivedChatsShortcut(language) { onSelectedFilterChange(HomeInboxFilter.ARCHIVED) } }
                    } else if (friends.isEmpty()) {
                        item { EmptyFriendsState(onAdd = onBrowseSystemFriends, language = language) }
                    } else {
                        items(visibleFriends, key = { "ai:${it.id}" }) { friend ->
                            val key = "ai:${friend.id}"
                            FriendRow(
                                friend,
                                unread = unreadCounts[friend.id] ?: 0,
                                onOpenChat = { onOpenChat(friend) },
                                onOpenFriendProfile = { onOpenFriendProfile(friend) },
                                onDelete = { onDeleteFriend(friend) },
                                onToggleFavorite = { onToggleFavorite(friend) },
                                pinned = key in pinnedConversationIds,
                                muted = key in mutedConversationIds,
                                archived = key in archivedConversationIds,
                                onTogglePinned = { onToggleConversationPinned(key) },
                                onToggleMuted = { onToggleConversationMuted(key) },
                                onToggleArchived = { onToggleConversationArchived(key) },
                                language = language,
                                profileGenerating = friend.id in generatingProfileIds || friend.id !in profileFailedIds,
                                profileFailed = friend.id in profileFailedIds
                            )
                        }
                    }
                    if (visibleFriends.isEmpty() && friends.isNotEmpty() && query.isNotBlank()) {
                        item { NoChatsMatch(language) }
                    }
                }
                HomeInboxFilter.PEOPLE -> {
                    val visibleCircleEntries = inboxEntries.filter {
                        it is HomeInboxEntry.Person || it is HomeInboxEntry.CircleGroupEntry
                            || it is HomeInboxEntry.CircleDirectEntry
                    }
                    if (visibleCircleEntries.isNotEmpty()) {
                        items(visibleCircleEntries, key = { it.key }) { entry ->
                            when (entry) {
                                is HomeInboxEntry.Person -> PeopleInboxRow(
                                    entry.conversation,
                                    language,
                                    onClick = { onOpenPeopleConversation(entry.conversation) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleGroupEntry -> CircleGroupInboxRow(
                                    entry.group,
                                    language,
                                    onClick = { onOpenCircleGroup(entry.group) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleDirectEntry -> CircleDirectInboxRow(
                                    entry,
                                    language,
                                    onClick = { onOpenCircleDirect(entry.item) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = entry.key in archivedConversationIds,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.AiFriend -> Unit
                            }
                        }
                    } else if (query.isNotBlank() && (peopleConversations.isNotEmpty() || circleGroups.isNotEmpty() || circleDirectItems.isNotEmpty())) {
                        item { NoChatsMatch(language) }
                    } else if (!peopleInboxLoading && peopleInboxError == null) {
                        item {
                            if (allInboxEntries.any {
                                    (it.key.startsWith("people:") || it.key.startsWith("circle:"))
                                        && it.key in archivedConversationIds
                                }
                            ) {
                                ArchivedChatsShortcut(language) { onSelectedFilterChange(HomeInboxFilter.ARCHIVED) }
                            } else {
                                EmptyPeopleInboxState(
                                    language,
                                    onDiscover = onOpenPeople,
                                    circleOnly = circleOnly,
                                    contactsComingSoon = circleContactsComingSoon
                                )
                            }
                        }
                    }
                }
                HomeInboxFilter.ARCHIVED -> {
                    if (inboxEntries.isEmpty() && query.isNotBlank()) {
                        item { NoChatsMatch(language) }
                    } else if (inboxEntries.isEmpty()) {
                        item { EmptyArchivedChats(language) }
                    } else {
                        items(inboxEntries, key = { it.key }) { entry ->
                            when (entry) {
                                is HomeInboxEntry.AiFriend -> {
                                    val friend = entry.friend
                                    FriendRow(
                                        friend,
                                        unread = unreadCounts[friend.id] ?: 0,
                                        onOpenChat = { onOpenChat(friend) },
                                        onOpenFriendProfile = { onOpenFriendProfile(friend) },
                                        onDelete = { onDeleteFriend(friend) },
                                        onToggleFavorite = { onToggleFavorite(friend) },
                                        pinned = entry.key in pinnedConversationIds,
                                        muted = entry.key in mutedConversationIds,
                                        archived = true,
                                        onTogglePinned = { onToggleConversationPinned(entry.key) },
                                        onToggleMuted = { onToggleConversationMuted(entry.key) },
                                        onToggleArchived = { onToggleConversationArchived(entry.key) },
                                        language = language,
                                        profileGenerating = friend.id in generatingProfileIds || friend.id !in profileFailedIds,
                                        profileFailed = friend.id in profileFailedIds
                                    )
                                }
                                is HomeInboxEntry.Person -> PeopleInboxRow(
                                    entry.conversation,
                                    language,
                                    onClick = { onOpenPeopleConversation(entry.conversation) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = true,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleGroupEntry -> CircleGroupInboxRow(
                                    entry.group,
                                    language,
                                    onClick = { onOpenCircleGroup(entry.group) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = true,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                                is HomeInboxEntry.CircleDirectEntry -> CircleDirectInboxRow(
                                    entry,
                                    language,
                                    onClick = { onOpenCircleDirect(entry.item) },
                                    pinned = entry.key in pinnedConversationIds,
                                    muted = entry.key in mutedConversationIds,
                                    archived = true,
                                    onTogglePinned = { onToggleConversationPinned(entry.key) },
                                    onToggleMuted = { onToggleConversationMuted(entry.key) },
                                    onToggleArchived = { onToggleConversationArchived(entry.key) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeopleInboxStatus(
    language: AppLanguage,
    loading: Boolean,
    error: String?,
    circleOnly: Boolean,
    onRetry: () -> Unit,
    onOpenPeople: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                when {
                    loading -> when (language) {
                        AppLanguage.BANGLA -> if (circleOnly) "Circle গ্রুপ লোড হচ্ছে…" else "মানুষের চ্যাট লোড হচ্ছে…"
                        AppLanguage.HINDI -> if (circleOnly) "Circle समूह लोड हो रहे हैं…" else "लोगों की चैट लोड हो रही हैं…"
                        AppLanguage.ENGLISH -> if (circleOnly) "Loading Circle groups…" else "Loading People chats…"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> if (circleOnly) JaUrCatalog.translate(language, "Loading Circle groups…") else JaUrCatalog.translate(language, "Loading People chats…")}
                    error != null -> when (language) {
                        AppLanguage.BANGLA -> "${if (circleOnly) "Circle গ্রুপ" else "মানুষের চ্যাট"} লোড করা যায়নি: ${error.take(120)}"
                        AppLanguage.HINDI -> "${if (circleOnly) "Circle समूह" else "लोगों की चैट"} लोड नहीं हो सकीं: ${error.take(120)}"
                        AppLanguage.ENGLISH -> "${if (circleOnly) "Circle groups" else "People chats"} couldn't load: ${error.take(120)}"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "${if (circleOnly) "Circle groups" else "People chats"} couldn't load: ${error.take(120)}")}
                    else -> ""
                },
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodySmall
            )
            if (!loading && error != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onRetry) {
                        Text(when (language) {
                            AppLanguage.BANGLA -> "আবার চেষ্টা করুন"
                            AppLanguage.HINDI -> "फिर कोशिश करें"
                            AppLanguage.ENGLISH -> "Retry"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Retry")})
                    }
                    TextButton(onClick = onOpenPeople) {
                        Text(when (language) {
                            AppLanguage.BANGLA -> if (circleOnly) "Circle খুলুন" else "People খুলুন"
                            AppLanguage.HINDI -> if (circleOnly) "Circle खोलें" else "People खोलें"
                            AppLanguage.ENGLISH -> if (circleOnly) "Open Circle" else "Open People"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> if (circleOnly) JaUrCatalog.translate(language, "Open Circle") else JaUrCatalog.translate(language, "Open People")})
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleDirectInboxRow(
    entry: HomeInboxEntry.CircleDirectEntry,
    language: AppLanguage,
    onClick: () -> Unit,
    pinned: Boolean,
    muted: Boolean,
    archived: Boolean,
    onTogglePinned: () -> Unit,
    onToggleMuted: () -> Unit,
    onToggleArchived: () -> Unit
) {
    var menuExpanded by remember(entry.key) { mutableStateOf(false) }
    val preview = entry.item.lastMessage.ifBlank {
        socialLabel(language, "Say hi 👋", "হাই বলুন 👋", "हाय कहें 👋")
    }
    val time = remember(entry.item.lastMessageAtMillis, language) {
        if (entry.item.hasChat && entry.item.lastMessageAtMillis > 0L) {
            circleMessageTimeLabel(
                entry.item.lastMessageAtMillis,
                System.currentTimeMillis(),
                java.time.ZoneId.systemDefault(),
                circleTimeLocale(language)
            )
        } else ""
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CirclePeerAvatar(entry.title, 46.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                (if (pinned) "📌 " else "") + entry.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                (if (muted) "🔕 " else "") + preview,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (time.isNotBlank()) {
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = conversationMenuLabel(language, ConversationMenuAction.PIN, pinned))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                listOf(
                    ConversationMenuAction.PIN to onTogglePinned,
                    ConversationMenuAction.MUTE to onToggleMuted,
                    ConversationMenuAction.ARCHIVE to onToggleArchived
                ).forEach { (action, callback) ->
                    DropdownMenuItem(
                        text = { Text(conversationMenuLabel(language, action, when (action) {
                            ConversationMenuAction.PIN -> pinned
                            ConversationMenuAction.MUTE -> muted
                            ConversationMenuAction.ARCHIVE -> archived
                        })) },
                        onClick = {
                            menuExpanded = false
                            callback()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CircleGroupInboxRow(
    group: CircleGroup,
    language: AppLanguage,
    onClick: () -> Unit,
    pinned: Boolean,
    muted: Boolean,
    archived: Boolean,
    onTogglePinned: () -> Unit,
    onToggleMuted: () -> Unit,
    onToggleArchived: () -> Unit
) {
    var menuExpanded by remember(group.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.size(46.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    group.name.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(group.name, style = MaterialTheme.typography.titleMedium)
            Text(
                when (language) {
                    AppLanguage.BANGLA -> "গ্রুপ · ${group.lastMessage.ifBlank { "এখনো বার্তা নেই" }}"
                    AppLanguage.HINDI -> "समूह · ${group.lastMessage.ifBlank { "अभी संदेश नहीं हैं" }}"
                    AppLanguage.ENGLISH -> "Group · ${group.lastMessage.ifBlank { "No messages yet" }}"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Group · ${group.lastMessage.ifBlank { "No messages yet" }}")},
                maxLines = 1,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = conversationMenuLabel(language, ConversationMenuAction.PIN, pinned))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                listOf(
                    ConversationMenuAction.PIN to onTogglePinned,
                    ConversationMenuAction.MUTE to onToggleMuted,
                    ConversationMenuAction.ARCHIVE to onToggleArchived
                ).forEach { (action, callback) ->
                    DropdownMenuItem(
                        text = { Text(conversationMenuLabel(language, action, when (action) {
                            ConversationMenuAction.PIN -> pinned
                            ConversationMenuAction.MUTE -> muted
                            ConversationMenuAction.ARCHIVE -> archived
                        })) },
                        onClick = {
                            menuExpanded = false
                            callback()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleInboxRow(
    conversation: SocialConversation,
    language: AppLanguage,
    onClick: () -> Unit,
    pinned: Boolean = false,
    muted: Boolean = false,
    archived: Boolean = false,
    onTogglePinned: () -> Unit = {},
    onToggleMuted: () -> Unit = {},
    onToggleArchived: () -> Unit = {}
) {
    var menuExpanded by remember(conversation.id) { mutableStateOf(false) }
    val locale = when (language) {
        AppLanguage.BANGLA -> Locale.forLanguageTag("bn")
        AppLanguage.HINDI -> Locale.forLanguageTag("hi")
        AppLanguage.ENGLISH -> Locale.ENGLISH

        AppLanguage.JAPANESE, AppLanguage.URDU -> Locale.ENGLISH}
    val time = conversation.lastMessageAtMillis.takeIf { it > 0L }?.let {
        DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(it))
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.size(46.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    conversation.peer.displayName.take(1).uppercase(locale),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                conversation.peer.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (conversation.unreadCount > 0) androidx.compose.ui.text.font.FontWeight.Bold
                else MaterialTheme.typography.titleMedium.fontWeight
            )
            Text(
                when (language) {
                    AppLanguage.BANGLA -> "মানুষ · ${conversation.lastMessage.ifBlank { "হ্যালো বলুন" }}"
                    AppLanguage.HINDI -> "लोग · ${conversation.lastMessage.ifBlank { "नमस्ते कहें" }}"
                    AppLanguage.ENGLISH -> "People · ${conversation.lastMessage.ifBlank { "Say hello" }}"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "People · ${conversation.lastMessage.ifBlank { "Say hello" }}")},
                maxLines = 1,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (conversation.unreadCount > 0) androidx.compose.ui.text.font.FontWeight.Bold
                else androidx.compose.ui.text.font.FontWeight.Normal
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (time != null) {
                Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (conversation.unreadCount > 0) {
                Badge {
                    Text(if (conversation.unreadCount > 99) "99+" else conversation.unreadCount.toString())
                }
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = when (language) {
                        AppLanguage.BANGLA -> "কথোপকথনের বিকল্প"
                        AppLanguage.HINDI -> "बातचीत के विकल्प"
                        AppLanguage.ENGLISH -> "Conversation options"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Conversation options")}
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(conversationMenuLabel(language, ConversationMenuAction.PIN, pinned)) },
                    onClick = { menuExpanded = false; onTogglePinned() }
                )
                DropdownMenuItem(
                    text = { Text(conversationMenuLabel(language, ConversationMenuAction.MUTE, muted)) },
                    onClick = { menuExpanded = false; onToggleMuted() }
                )
                DropdownMenuItem(
                    text = { Text(conversationMenuLabel(language, ConversationMenuAction.ARCHIVE, archived)) },
                    onClick = { menuExpanded = false; onToggleArchived() }
                )
            }
        }
    }
}

@Composable
private fun ArchivedChatsShortcut(language: AppLanguage, onOpenArchived: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            when (language) {
                AppLanguage.BANGLA -> "আর্কাইভ করা চ্যাট সক্রিয় ইনবক্সে দেখানো হয় না।"
                AppLanguage.HINDI -> "आर्काइव की गई चैट सक्रिय इनबॉक्स में नहीं दिखतीं।"
                AppLanguage.ENGLISH -> "Archived chats are hidden from the active inbox."

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Archived chats are hidden from the active inbox.")},
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onOpenArchived) {
            Text(
                when (language) {
                    AppLanguage.BANGLA -> "আর্কাইভ করা চ্যাট দেখুন"
                    AppLanguage.HINDI -> "आर्काइव चैट देखें"
                    AppLanguage.ENGLISH -> "View archived chats"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "View archived chats")}
            )
        }
    }
}

@Composable
private fun NewlyAddedSystemFriendNotice(
    language: AppLanguage,
    friend: Friend,
    onStartChat: () -> Unit,
    onUndo: () -> Unit
) {
    val bangla = language == AppLanguage.BANGLA
    val hindi = language == AppLanguage.HINDI
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                when {
                    bangla -> "${friend.name} এখন আপনার চ্যাটে"
                    hindi -> "${friend.name} अब आपकी चैट में हैं"
                    else -> "${friend.name} is in your chats"
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                when {
                    bangla -> "এখন কথা শুরু করুন, অথবা যোগ করা বাতিল করুন।"
                    hindi -> "अभी बातचीत शुरू करें या जोड़ना वापस लें।"
                    else -> "Start a conversation now, or undo adding them."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStartChat) {
                    Text(when { bangla -> "চ্যাট শুরু"; hindi -> "चैट शुरू करें"; else -> "Start chat" })
                }
                TextButton(onClick = onUndo) {
                    Text(when { bangla -> "ফিরিয়ে নিন"; hindi -> "पूर्ववत करें"; else -> "Undo" })
                }
            }
        }
    }
}

@Composable
private fun EmptyArchivedChats(language: AppLanguage) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            when (language) {
                AppLanguage.BANGLA -> "আর্কাইভে কোনো চ্যাট নেই"
                AppLanguage.HINDI -> "कोई आर्काइव चैट नहीं"
                AppLanguage.ENGLISH -> "No archived chats"

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "No archived chats")},
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            when (language) {
                AppLanguage.BANGLA -> "চ্যাটের বিকল্প থেকে আর্কাইভ করা চ্যাট এখানে ফিরিয়ে আনতে পারবেন।"
                AppLanguage.HINDI -> "चैट विकल्पों से आर्काइव की गई बातचीत यहाँ वापस ला सकते हैं।"
                AppLanguage.ENGLISH -> "Archived chats appear here, where you can restore them from the conversation menu."

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Archived chats appear here, where you can restore them from the conversation menu.")},
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyPeopleInboxState(
    language: AppLanguage,
    onDiscover: () -> Unit,
    circleOnly: Boolean,
    contactsComingSoon: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            when (language) {
                AppLanguage.BANGLA -> when {
                    contactsComingSoon -> "কিশোরদের জন্য Circle যোগাযোগ শিগগিরই আসছে"
                    circleOnly -> "আপনার Circle এখনো খালি"
                    else -> "এখনো মানুষের সঙ্গে কোনো চ্যাট নেই"
                }
                AppLanguage.HINDI -> when {
                    contactsComingSoon -> "किशोरों के लिए Circle संपर्क जल्द आ रहे हैं"
                    circleOnly -> "आपका Circle अभी खाली है"
                    else -> "अभी लोगों के साथ कोई चैट नहीं है"
                }
                AppLanguage.ENGLISH -> when {
                    contactsComingSoon -> "Circle contacts are coming soon for teens."
                    circleOnly -> "Your Circle is empty"
                    else -> "No People chats yet"
                }
                AppLanguage.JAPANESE, AppLanguage.URDU -> when {
                    contactsComingSoon -> JaUrCatalog.translate(language, "Circle contacts are coming soon for teens.")
                    circleOnly -> JaUrCatalog.translate(language, "Your Circle is empty")
                    else -> JaUrCatalog.translate(language, "No People chats yet")
                }
            },
            style = MaterialTheme.typography.titleLarge
        )
        if (!contactsComingSoon) Button(onClick = onDiscover) {
            Text(when {
                circleOnly && language == AppLanguage.BANGLA -> "যোগাযোগ যোগ করুন"
                circleOnly && language == AppLanguage.HINDI -> "संपर्क जोड़ें"
                circleOnly -> "Add contact"
                language == AppLanguage.BANGLA -> "মানুষ খুঁজুন"
                language == AppLanguage.HINDI -> "लोग खोजें"
                else -> "Discover people"
            })
        }
    }
}

@Composable
private fun NoChatsMatch(language: AppLanguage) {
    Text(
        when (language) {
            AppLanguage.BANGLA -> "এই খোঁজে কোনো চ্যাট পাওয়া যায়নি।"
            AppLanguage.HINDI -> "इस खोज में कोई चैट नहीं मिली।"
            AppLanguage.ENGLISH -> "No chats match your search."

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "No chats match your search.")},
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun MainNavigationScaffold(
    language: AppLanguage,
    selectedTab: MainTab,
    exploreEnabled: Boolean,
    onSelectTab: (MainTab) -> Unit,
    content: @Composable (MainTab) -> Unit
) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                mainNavigationTabs(exploreEnabled).forEach { tab ->
                    val label = when (tab) {
                        MainTab.CHATS -> when (language) {
                            AppLanguage.BANGLA -> "চ্যাট"
                            AppLanguage.HINDI -> "चैट"
                            AppLanguage.ENGLISH -> "Chats"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Chats")}
                        MainTab.DISCOVER -> when (language) {
                            AppLanguage.BANGLA -> "খুঁজুন"
                            AppLanguage.HINDI -> "खोजें"
                            AppLanguage.ENGLISH -> "Discover"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Discover")}
                        MainTab.POSTS -> when (language) {
                            AppLanguage.BANGLA -> "পোস্ট"
                            AppLanguage.HINDI -> "पोस्ट"
                            AppLanguage.ENGLISH -> "Posts"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Posts")}
                        MainTab.PROFILE -> when (language) {
                            AppLanguage.BANGLA -> "প্রোফাইল"
                            AppLanguage.HINDI -> "प्रोफ़ाइल"
                            AppLanguage.ENGLISH -> "Profile"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Profile")}
                    }
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = when (tab) {
                                    MainTab.CHATS -> Icons.Filled.ChatBubbleOutline
                                    MainTab.DISCOVER -> Icons.Filled.Explore
                                    MainTab.POSTS -> Icons.Filled.Article
                                    MainTab.PROFILE -> Icons.Filled.AccountCircle
                                },
                                contentDescription = label
                            )
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { padding ->
        val tabs = mainNavigationTabs(exploreEnabled)
        val swipeThreshold = with(LocalDensity.current) { 80.dp.toPx() }
        Box(
            Modifier.fillMaxSize()
                .padding(padding)
                .pointerInput(selectedTab, exploreEnabled) {
                    var horizontalDrag = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, amount ->
                            horizontalDrag += amount
                            change.consume()
                        },
                        onDragEnd = {
                            val currentIndex = tabs.indexOf(selectedTab)
                            when {
                                horizontalDrag <= -swipeThreshold && currentIndex < tabs.lastIndex ->
                                    onSelectTab(tabs[currentIndex + 1])
                                horizontalDrag >= swipeThreshold && currentIndex > 0 ->
                                    onSelectTab(tabs[currentIndex - 1])
                            }
                            horizontalDrag = 0f
                        },
                        onDragCancel = { horizontalDrag = 0f }
                    )
                }
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val forward = tabs.indexOf(targetState) >= tabs.indexOf(initialState)
                    (slideInHorizontally(tween(240)) { if (forward) it / 3 else -it / 3 } +
                        fadeIn(tween(180)))
                        .togetherWith(
                            slideOutHorizontally(tween(240)) { if (forward) -it / 3 else it / 3 } +
                                fadeOut(tween(180))
                        )
                },
                label = "mainTabTransition"
            ) { tab ->
                content(tab)
            }
        }
    }
}

@Composable
internal fun DiscoverHomeScreen(
    language: AppLanguage,
    peopleEnabled: Boolean,
    onOpenAiFriends: () -> Unit,
    onOpenPeople: () -> Unit
) {
    var showDiscoverGuide by rememberSaveable { mutableStateOf(false) }
    val title = when (language) {
        AppLanguage.BANGLA -> "খুঁজুন"
        AppLanguage.HINDI -> "खोजें"
        AppLanguage.ENGLISH -> "Discover"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Discover")}
    val guideTitle = when (language) {
        AppLanguage.BANGLA -> "AI বন্ধু ও People"
        AppLanguage.HINDI -> "AI दोस्त और People"
        AppLanguage.ENGLISH -> "AI friends and People"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "AI friends and People")}
    val guideBody = when (language) {
        AppLanguage.BANGLA -> "AI বন্ধুরা কাল্পনিক চরিত্র; তাদের উত্তর AI তৈরি করে এবং ভুল হতে পারে।\n\nPeople হলো Dost-এর অন্য ব্যবহারকারী। প্রোফাইলের যোগাযোগ পছন্দ অনুযায়ী সরাসরি চ্যাট, অনুরোধ, অথবা নতুন যোগাযোগ বন্ধ থাকতে পারে।\n\nAI ও People কথোপকথন আলাদা ব্যবস্থায় চলে। People বার্তা AI-কে উত্তর তৈরির জন্য পাঠানো হয় না।"
        AppLanguage.HINDI -> "AI दोस्त काल्पनिक पात्र हैं; उनके जवाब AI बनाता है और उनमें गलतियाँ हो सकती हैं।\n\nPeople, Dost के अन्य उपयोगकर्ता हैं। उनकी प्रोफ़ाइल की संपर्क पसंद के अनुसार आप सीधे चैट कर सकते हैं, अनुरोध भेज सकते हैं, या नई बातचीत शुरू नहीं कर सकते।\n\nAI और People की बातचीत अलग प्रणालियों में चलती है। People के संदेश AI को जवाब बनाने के लिए नहीं भेजे जाते।"
        AppLanguage.ENGLISH -> "AI friends are fictional characters. Their replies are generated by AI and may be inaccurate.\n\nPeople are other Dost users. Their contact preference determines whether you can start a chat, send a request, or cannot start a new conversation.\n\nAI and People conversations use separate systems. People messages are not sent to AI to generate replies."

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "AI friends are fictional characters. Their replies are generated by AI and may be inaccurate.\n\nPeople are other Dost users. Their contact preference determines whether you can start a chat, send a request, or cannot start a new conversation.\n\nAI and People conversations use separate systems. People messages are not sent to AI to generate replies.")}
    val guideAction = when (language) {
        AppLanguage.BANGLA -> "বুঝেছি"
        AppLanguage.HINDI -> "ठीक है"
        AppLanguage.ENGLISH -> "Got it"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Got it")}
    val guideContentDescription = when (language) {
        AppLanguage.BANGLA -> "AI বন্ধু ও People সম্পর্কে জানুন"
        AppLanguage.HINDI -> "AI दोस्तों और People के बारे में जानें"
        AppLanguage.ENGLISH -> "About AI friends and People"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "About AI friends and People")}
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = {
                    if (peopleEnabled) {
                        IconButton(onClick = { showDiscoverGuide = true }) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = guideContentDescription
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(onClick = onOpenAiFriends, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            Icons.Filled.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                when (language) {
                                    AppLanguage.BANGLA -> "AI বন্ধু"
                                    AppLanguage.HINDI -> "AI दोस्त"
                                    AppLanguage.ENGLISH -> "AI friends"

                                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "AI friends")},
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                when (language) {
                                    AppLanguage.BANGLA -> "নিজস্ব ব্যক্তিত্বের কাল্পনিক বন্ধুকে খুঁজুন বা তৈরি করুন।"
                                    AppLanguage.HINDI -> "अलग व्यक्तित्व वाले काल्पनिक दोस्त खोजें या बनाएँ।"
                                    AppLanguage.ENGLISH -> "Find or create fictional friends with distinct personalities."

                                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Find or create fictional friends with distinct personalities.")},
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                if (showDiscoverGuide) {
                    AlertDialog(
                        onDismissRequest = { showDiscoverGuide = false },
                        title = { Text(guideTitle) },
                        text = {
                            Text(
                                text = guideBody,
                                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { showDiscoverGuide = false }) {
                                Text(guideAction)
                            }
                        }
                    )
                }
            }
            if (peopleEnabled) item {
                Card(onClick = onOpenPeople, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            Icons.Filled.People,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                when (language) {
                                    AppLanguage.BANGLA -> "বাস্তব মানুষ"
                                    AppLanguage.HINDI -> "वास्तविक लोग"
                                    AppLanguage.ENGLISH -> "People"

                                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "People")},
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                when (language) {
                                    AppLanguage.BANGLA -> "যোগ্য প্রাপ্তবয়স্কদের জন্য আলাদা প্রোফাইল ও চ্যাট।"
                                    AppLanguage.HINDI -> "योग्य वयस्कों के लिए अलग प्रोफ़ाइल और चैट।"
                                    AppLanguage.ENGLISH -> "A separate profile and chat experience for eligible adults."

                                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "A separate profile and chat experience for eligible adults.")},
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProfileHomeScreen(
    language: AppLanguage,
    userName: String,
    email: String,
    onOpenSettings: () -> Unit,
    superSecureEnabled: Boolean = false,
    onOpenSuperSecure: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(when (language) {
                        AppLanguage.BANGLA -> "প্রোফাইল"
                        AppLanguage.HINDI -> "प्रोफ़ाइल"
                        AppLanguage.ENGLISH -> "Profile"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Profile")})
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        Icons.Filled.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Column {
                        Text(userName, style = MaterialTheme.typography.titleLarge)
                        if (email.isNotBlank()) {
                            Text(email, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Settings, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(when (language) {
                    AppLanguage.BANGLA -> "সেটিংস ও গোপনীয়তা"
                    AppLanguage.HINDI -> "सेटिंग्स और गोपनीयता"
                    AppLanguage.ENGLISH -> "Settings and privacy"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Settings and privacy")})
            }
            if (superSecureEnabled) {
                OutlinedButton(onClick = onOpenSuperSecure, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Shield")
                }
            }
        }
    }
}

@Composable
private fun EmptyFriendsState(onAdd: () -> Unit, language: AppLanguage) {
    Column(modifier = Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DostBrand()
        Text(when (language) {
            AppLanguage.BANGLA -> "এখনও কোনো বন্ধু নেই"
            AppLanguage.HINDI -> "अभी कोई दोस्त नहीं"
            AppLanguage.ENGLISH -> "No friends yet"

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "No friends yet")}, style = MaterialTheme.typography.titleLarge)
        Text(when (language) {
            AppLanguage.BANGLA -> "একজন কাল্পনিক AI বন্ধু বেছে নিন—প্রত্যেকের নিজস্ব ব্যক্তিত্ব আছে। কথোপকথনে তারা আপনার সম্পর্কে প্রাসঙ্গিক তথ্য মনে রাখতে পারে; আপনি তা পর্যালোচনা বা মুছে ফেলতে পারবেন।"
            AppLanguage.HINDI -> "एक काल्पनिक AI दोस्त चुनें—हर एक का अपना व्यक्तित्व है। बातचीत से वे आपके बारे में उपयोगी बातें याद रख सकते हैं; आप उन्हें देख या हटा सकते हैं।"
            AppLanguage.ENGLISH -> "Choose a fictional AI friend with their own personality. They can remember useful details from your conversations, and you can review or remove those memories."

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Choose a fictional AI friend with their own personality. They can remember useful details from your conversations, and you can review or remove those memories.")}, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(when (language) {
            AppLanguage.BANGLA -> "বন্ধুরা নিজে থেকে বার্তা দিলে সেটি সেটিংসে চালু বা বন্ধ করতে পারবেন।"
            AppLanguage.HINDI -> "दोस्तों के अपने-आप संदेश भेजने को सेटिंग्स में चालू या बंद कर सकते हैं।"
            AppLanguage.ENGLISH -> "You can turn friend-initiated messages on or off in Settings."

            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "You can turn friend-initiated messages on or off in Settings.")}, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onAdd) {
            Text(when (language) {
                AppLanguage.BANGLA -> "বন্ধু যোগ করুন"
                AppLanguage.HINDI -> "दोस्त जोड़ें"
                AppLanguage.ENGLISH -> "Add a friend"

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Add a friend")})
        }
    }
}

@Composable
private fun FriendRow(
    friend: Friend,
    unread: Int,
    onOpenChat: () -> Unit,
    onOpenFriendProfile: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit,
    language: AppLanguage,
    profileGenerating: Boolean,
    profileFailed: Boolean,
    pinned: Boolean = false,
    muted: Boolean = false,
    archived: Boolean = false,
    onTogglePinned: () -> Unit = {},
    onToggleMuted: () -> Unit = {},
    onToggleArchived: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val lastMessage = ConversationManager.messages.collectAsState().value[friend.id]?.lastOrNull { !isChatNotice(it) }
    val bangla = language == AppLanguage.BANGLA
    val hindi = language == AppLanguage.HINDI
    val subtitle = when {
        friend.profilePending && (profileGenerating || !profileFailed) -> when {
            bangla -> "প্রোফাইল তৈরি হচ্ছে…"
            hindi -> "प्रोफ़ाइल बनाई जा रही है…"
            else -> "Creating their profile…"
        }
        friend.profilePending -> when {
            bangla -> "প্রোফাইল তৈরি হয়নি। আবার চেষ্টা করতে খুলুন।"
            hindi -> "प्रोफ़ाइल नहीं बनी। फिर कोशिश के लिए खोलें।"
            else -> "Profile wasn't created. Open to retry."
        }
        lastMessage == null -> when {
            bangla -> "কথা শুরু করতে ট্যাপ করুন"
            hindi -> "बात शुरू करने के लिए टैप करें"
            else -> "Tap to start chatting"
        }
        lastMessage.content.isBlank() && lastMessage.imagePath.isNotBlank() -> when {
            bangla -> "ছবি"
            hindi -> "फ़ोटो"
            else -> "Photo"
        }
        else -> lastMessage.content
    }
    val lastMessageTime = lastMessage?.timestampMillis?.takeIf { it > 0L }?.let {
        java.time.Instant.ofEpochMilli(it)
            .atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    }.orEmpty()
    androidx.compose.foundation.layout.Box {
        ConversationRowView(
            presentation = ConversationRowPresentation(
                title = friend.name + if (friend.mood.isNotBlank()) " ${friend.mood}" else "",
                preview = subtitle,
                time = lastMessageTime,
                photoUri = friend.photoUri,
                unreadCount = unread,
                isFavorite = friend.favorite,
                isPreviewError = (friend.profilePending && profileFailed && !profileGenerating) ||
                    lastMessage?.category == ERROR_MESSAGE_CATEGORY,
                optionsDescription = when {
                    bangla -> "বন্ধুর বিকল্প"
                    hindi -> "दोस्त के विकल्प"
                    else -> "Friend options"
                }
            ),
            onOpen = onOpenChat,
            onOptions = { menuExpanded = true }
        )
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(when {
                        bangla -> "বন্ধুর প্রোফাইল"
                        hindi -> "दोस्त की प्रोफ़ाइल"
                        else -> "Friend profile"
                    })
                },
                onClick = { menuExpanded = false; onOpenFriendProfile() }
            )
            DropdownMenuItem(
                text = { Text(conversationMenuLabel(language, ConversationMenuAction.PIN, pinned)) },
                onClick = { menuExpanded = false; onTogglePinned() }
            )
            DropdownMenuItem(
                text = { Text(conversationMenuLabel(language, ConversationMenuAction.MUTE, muted)) },
                onClick = { menuExpanded = false; onToggleMuted() }
            )
            DropdownMenuItem(
                text = { Text(conversationMenuLabel(language, ConversationMenuAction.ARCHIVE, archived)) },
                onClick = { menuExpanded = false; onToggleArchived() }
            )
            DropdownMenuItem(
                text = { Text(when {
                    bangla && friend.favorite -> "প্রিয় থেকে সরান"
                    bangla -> "প্রিয় হিসেবে চিহ্নিত করুন"
                    hindi && friend.favorite -> "पसंदीदा से हटाएँ"
                    hindi -> "पसंदीदा बनाएँ"
                    friend.favorite -> "Remove from favorites"
                    else -> "Add to favorites"
                }) },
                onClick = { menuExpanded = false; onToggleFavorite() }
            )
            DropdownMenuItem(text = { Text(when { language == AppLanguage.BANGLA -> "মুছুন"; language == AppLanguage.HINDI -> "हटाएं"; else -> "Delete" }, color = MaterialTheme.colorScheme.error) }, onClick = { menuExpanded = false; confirmDelete = true })
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(when { bangla -> "বন্ধুকে মুছবেন?"; hindi -> "दोस्त हटाएँ?"; else -> "Delete friend?" }) },
            text = { Text(when { bangla -> "${friend.name} এবং তার চ্যাট মুছে যাবে।"; hindi -> "${friend.name} और उसकी चैट हटा दी जाएगी।"; else -> "${friend.name} and this chat will be removed." }) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(when { bangla -> "মুছুন"; hindi -> "हटाएँ"; else -> "Delete" }, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(when { bangla -> "বাতিল"; hindi -> "रद्द करें"; else -> "Cancel" })
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddFriendDialog(language: AppLanguage, onDismiss: () -> Unit, onAdd: (Friend) -> Unit) {
    var name by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var personality by remember { mutableStateOf("") }
    var greeting by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf("") }
    var workSchedule by remember { mutableStateOf<Boolean?>(null) }
    var customStartHour by remember { mutableStateOf<Int?>(null) }
    var customDurationHours by remember { mutableStateOf<Int?>(null) }
    var durationMenuExpanded by remember { mutableStateOf(false) }
    var friendTimeZoneId by remember { mutableStateOf(ZoneId.systemDefault().id) }
    val context = LocalContext.current
    val isWorkSchedule = workSchedule ?: ((age.toIntOrNull() ?: 18) >= 18)
    val busyStartHour = customStartHour ?: if (isWorkSchedule) 9 else 8
    val busyDurationHours = customDurationHours ?: if (isWorkSchedule) 8 else 6
    val busyEndTime = LocalTime.of(busyStartHour, 0).plusHours(busyDurationHours.toLong())
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            photoUri = it.toString()
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(LocalizedText.ADD_FRIEND_TITLE.resolve(language)) }, text = { Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text(LocalizedText.FRIEND_NAME.resolve(language)) })
        OutlinedTextField(age, { age = it }, label = { Text(LocalizedText.FRIEND_AGE.resolve(language)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        friendAgeError(age, language)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        friendUnder18RomanceNote(age, language)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        GenderField(gender, onValueChange = { gender = it }, language = language)
        OutlinedTextField(
            value = personality,
            onValueChange = { personality = it },
            label = { Text(when (language) { AppLanguage.BANGLA -> "ব্যক্তিত্ব"; AppLanguage.HINDI -> "व्यक्तित्व"; AppLanguage.ENGLISH -> "Personality"
                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Personality")}) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
        OutlinedTextField(
            value = greeting,
            onValueChange = { greeting = it },
            label = { Text(when (language) { AppLanguage.BANGLA -> "প্রথম বার্তা"; AppLanguage.HINDI -> "पहला संदेश"; AppLanguage.ENGLISH -> "First message"
                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "First message")}) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
        TimeZonePicker(LocalizedText.FRIEND_TIMEZONE.resolve(language), friendTimeZoneId, onTimeZoneChange = { friendTimeZoneId = it })
        Text(LocalizedText.DAILY_BUSY_SCHEDULE.resolve(language), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isWorkSchedule) Button(onClick = { workSchedule = false; customStartHour = null; customDurationHours = null }) { Text(LocalizedText.SCHOOL.resolve(language)) }
            else OutlinedButton(onClick = { workSchedule = false; customStartHour = null; customDurationHours = null }) { Text(LocalizedText.SCHOOL.resolve(language)) }
            if (isWorkSchedule) Button(onClick = { workSchedule = true; customStartHour = null; customDurationHours = null }) { Text(LocalizedText.WORK.resolve(language)) }
            else OutlinedButton(onClick = { workSchedule = true; customStartHour = null; customDurationHours = null }) { Text(LocalizedText.WORK.resolve(language)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                android.app.TimePickerDialog(context, { _, hour, _ -> customStartHour = hour }, busyStartHour, 0, false).show()
            }) { Text(LocalizedText.SCHEDULE_STARTS.resolve(language, LocalTime.of(busyStartHour, 0).format(DateTimeFormatter.ofPattern("h:mm a")))) }
            androidx.compose.foundation.layout.Box {
                OutlinedButton(onClick = { durationMenuExpanded = true }) { Text(LocalizedText.SCHEDULE_DURATION.resolve(language, busyDurationHours)) }
                DropdownMenu(expanded = durationMenuExpanded, onDismissRequest = { durationMenuExpanded = false }) {
                    (4..8).forEach { hours ->
                        DropdownMenuItem(text = { Text(LocalizedText.SCHEDULE_HOURS.resolve(language, hours)) }, onClick = { customDurationHours = hours; durationMenuExpanded = false })
                    }
                }
            }
            Text(LocalizedText.SCHEDULE_UNTIL.resolve(language, busyEndTime.format(DateTimeFormatter.ofPattern("h:mm a"))))
        }
        Text(LocalizedText.BUSY_SCHEDULE_NOTE.resolve(language, friendTimeZoneId), style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FriendPhoto(photoUri, name.ifBlank { "?" }, Modifier.size(56.dp).clip(CircleShape))
            Column(modifier = Modifier.weight(1f)) {
                Text(if (photoUri.isBlank()) LocalizedText.NO_PHOTO_SELECTED.resolve(language) else LocalizedText.PHOTO_SELECTED.resolve(language))
                OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }) { Text(if (photoUri.isBlank()) LocalizedText.CHOOSE_PHOTO.resolve(language) else LocalizedText.CHANGE_PHOTO.resolve(language)) }
            }
            if (photoUri.isNotBlank()) TextButton(onClick = { photoUri = "" }) { Text(LocalizedText.REMOVE.resolve(language)) }
        }
    } }, confirmButton = { Button(onClick = { onAdd(Friend(id = java.util.UUID.randomUUID().toString(), name = name, age = age.trim(), gender = gender, personality = personality.trim(), photoUri = photoUri, busyStartHour = busyStartHour, busyDurationHours = busyDurationHours, busyReason = if (isWorkSchedule) "Work" else "School", timeZoneId = friendTimeZoneId, greeting = greeting.trim())) }, enabled = name.isNotBlank() && friendAgeResult(age) == AccountAgeResult.VALID && gender.isNotBlank() && personality.isNotBlank() && greeting.isNotBlank()) { Text(LocalizedText.ADD.resolve(language)) } }, dismissButton = { TextButton(onClick = onDismiss) { Text(LocalizedText.CANCEL.resolve(language)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeZonePicker(label: String, timeZoneId: String, onTimeZoneChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val availableZones = remember { ZoneId.getAvailableZoneIds().sorted() }
    val matchingZones = if (query.isBlank()) {
        listOf(timeZoneId, "UTC", "Asia/Dhaka", "America/New_York", "Europe/London").distinct()
    } else {
        availableZones.filter { it.contains(query.trim(), ignoreCase = true) }.take(50)
    }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = if (expanded) query else "$timeZoneId · ${ZonedDateTime.now(validZoneId(timeZoneId)).format(DateTimeFormatter.ofPattern("h:mm a"))}",
            onValueChange = { query = it; expanded = true },
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable).fillMaxWidth(),
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded && matchingZones.isNotEmpty(), onDismissRequest = { expanded = false }) {
            matchingZones.forEach { zone ->
                DropdownMenuItem(
                    text = { Text("$zone · ${ZonedDateTime.now(validZoneId(zone)).format(DateTimeFormatter.ofPattern("h:mm a"))}") },
                    onClick = { onTimeZoneChange(zone); query = ""; expanded = false }
                )
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    language: AppLanguage,
    chatLanguage: AppLanguage,
    selectedTheme: DostThemePreset,
    exploreAvailable: Boolean,
    exploreEnabled: Boolean,
    exploreDisclosureAccepted: Boolean,
    showExplorePlus: Boolean,
    showFriendCount: Boolean,
    friends: List<Friend>,
    userTimeZoneId: String,
    signedInEmail: String?,
    installationId: String,
    openRouterApiKey: String,
    aiModel: String,
    anonymousTelemetryEnabled: Boolean,
    aiNotificationPreviewsEnabled: Boolean,
    proactiveEnabled: Boolean,
    proactiveCadenceMinutes: Int,
    automaticFollowUpMinutes: Int,
    quietHoursStartMinute: Int,
    quietHoursEndMinute: Int,
    settingsNotice: String,
    shieldEnabled: Boolean = false,
    onBack: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenShield: () -> Unit = {},
    onOpenShieldPlans: () -> Unit = onOpenPremium,
    onExploreEnabledChange: (Boolean) -> Unit,
    onExploreDisclosureAccepted: () -> Unit,
    onDeleteFriend: (Friend) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onChatLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (DostThemePreset) -> Unit,
    onShowFriendCountChange: (Boolean) -> Unit,
    onUserTimeZoneChange: (String) -> Unit,
    onAnonymousTelemetryChange: (Boolean) -> Unit,
    onAiNotificationPreviewsChange: (Boolean) -> Unit,
    onProactiveEnabledChange: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onProactiveCadenceChange: (Int) -> Unit,
    onAutomaticFollowUpChange: (Int) -> Unit,
    onQuietHoursChange: (Int, Int) -> Unit,
    onAiSettingsSave: (String, String) -> Unit,
    onKnowledge: () -> Unit,
    onSignOut: () -> Unit,
    onCopyInstallationId: () -> Unit,
    onExportLocalData: () -> Unit,
    onImportLocalData: () -> Unit,
    onDeleteServerArchive: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    var showAiSettings by remember { mutableStateOf(false) }
    var showExploreDisclosure by remember { mutableStateOf(false) }
    var confirmArchiveDelete by remember { mutableStateOf(false) }
    var confirmAccountDelete by remember { mutableStateOf(false) }
    var accountDeleteConfirmation by remember { mutableStateOf("") }
    var friendToDelete by remember { mutableStateOf<Friend?>(null) }
    val context = LocalContext.current
    val title = when (language) {
        AppLanguage.BANGLA -> "সেটিংস"
        AppLanguage.HINDI -> "सेटिंग्स"
        AppLanguage.ENGLISH -> "Settings"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Settings")}
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { DostBackButton(language, onBack) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (exploreAvailable) item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Explore mode", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Turn on AI friends and People discovery.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Switch(
                            checked = exploreEnabled,
                            onCheckedChange = { enabled ->
                                if (exploreDisclosureRequired(enabled, exploreDisclosureAccepted)) {
                                    showExploreDisclosure = true
                                } else {
                                    onExploreEnabledChange(enabled)
                                }
                            }
                        )
                    }
                }
            }
            if (showExplorePlus) {
                item {
                    TextButton(onClick = onOpenPremium) {
                        Text("Explore Plus")
                    }
                }
            }
            if (shieldEnabled) item {
                SettingsSection("Modes") {
                    Text(
                        "Shield is closed, admin-controlled organisation messaging, isolated from AI and analytics.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onOpenShield, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Shield")
                    }
                    OutlinedButton(onClick = onOpenShieldPlans, modifier = Modifier.fillMaxWidth()) {
                        Text("View Shield plans")
                    }
                }
            }
            if (!signedInEmail.isNullOrBlank()) item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "অ্যাকাউন্ট"
                    AppLanguage.HINDI -> "खाता"
                    AppLanguage.ENGLISH -> "Account"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Account")}) {
                    Text(when (language) {
                        AppLanguage.BANGLA -> "সাইন ইন করা অ্যাকাউন্ট: $signedInEmail"
                        AppLanguage.HINDI -> "साइन इन खाता: $signedInEmail"
                        AppLanguage.ENGLISH -> "Signed in as $signedInEmail"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Signed in as $signedInEmail")}, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                        Text(when (language) {
                            AppLanguage.BANGLA -> "সাইন আউট"
                            AppLanguage.HINDI -> "साइन आउट"
                            AppLanguage.ENGLISH -> "Sign out"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Sign out")})
                    }
                    OutlinedButton(
                        onClick = {
                            accountDeleteConfirmation = ""
                            confirmAccountDelete = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when (language) {
                                AppLanguage.BANGLA -> "অ্যাকাউন্ট মুছুন"
                                AppLanguage.HINDI -> "खाता हटाएँ"
                                AppLanguage.ENGLISH -> "Delete account"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Delete account")},
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "অ্যাপ পছন্দ"
                    AppLanguage.HINDI -> "ऐप प्राथमिकताएँ"
                    AppLanguage.ENGLISH -> "App preferences"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "App preferences")}) {
                    Text(LocalizedText.MESSAGING_STYLE.resolve(language), style = MaterialTheme.typography.titleSmall)
                    DostThemePreset.entries.forEach { preset ->
                        ThemeOptionButton(
                            preset = preset,
                            selected = selectedTheme == preset,
                            language = language,
                            onClick = { onThemeChange(preset) }
                        )
                    }
                    Text(LocalizedText.APP_LANGUAGE_LABEL.resolve(language), style = MaterialTheme.typography.titleSmall)
                    AppLanguageSelector(
                        selected = language,
                        onSelect = onLanguageChange,
                        compact = true
                    )
                    Text(LocalizedText.CHAT_LANGUAGE_LABEL.resolve(language), style = MaterialTheme.typography.titleSmall)
                    AppLanguageSelector(
                        selected = chatLanguage,
                        onSelect = onChatLanguageChange,
                        compact = true
                    )
                    Text(LocalizedText.CHAT_LANGUAGE_HELP.resolve(language), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            LocalizedText.SHOW_FRIEND_COUNT.resolve(language),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Switch(
                            checked = showFriendCount,
                            onCheckedChange = onShowFriendCountChange
                        )
                    }
                    TimeZonePicker(LocalizedText.YOUR_TIMEZONE.resolve(language), userTimeZoneId, onTimeZoneChange = onUserTimeZoneChange)
                }
            }
            item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "ঐচ্ছিক ব্যবহার বিশ্লেষণ"
                    AppLanguage.HINDI -> "वैकल्पिक उपयोग विश्लेषण"
                    AppLanguage.ENGLISH -> "Optional usage analytics"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Optional usage analytics")}) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (language) {
                                AppLanguage.BANGLA -> "বেনামী ইভেন্ট কাউন্টার শেয়ার করুন"
                                AppLanguage.HINDI -> "गुमनाम इवेंट काउंटर साझा करें"
                                AppLanguage.ENGLISH -> "Share anonymous event counts"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Share anonymous event counts")},
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Switch(
                            checked = anonymousTelemetryEnabled,
                            onCheckedChange = onAnonymousTelemetryChange
                        )
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "ঐচ্ছিক। বার্তা, প্রোফাইলের তথ্য, অ্যাকাউন্ট বা ইনস্টলেশন আইডি পাঠানো হয় না। সার্ভার শুধু ইভেন্টের দৈনিক মোট সংখ্যা ৯০ দিন রাখে; নেটওয়ার্ক অনুরোধে সার্ভার আপনার IP ঠিকানা দেখতে পারে।"
                            AppLanguage.HINDI -> "वैकल्पिक। संदेश, प्रोफ़ाइल जानकारी, खाता या इंस्टॉलेशन ID नहीं भेजी जाती। सर्वर केवल इवेंट की दैनिक कुल संख्या 90 दिनों तक रखता है; नेटवर्क अनुरोध में सर्वर आपका IP पता देख सकता है।"
                            AppLanguage.ENGLISH -> "Optional. Messages, profile details, account data, and installation IDs are not sent. The server keeps only daily event totals for 90 days; it may see your IP address as part of the network request."

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Optional. Messages, profile details, account data, and installation IDs are not sent. The server keeps only daily event totals for 90 days; it may see your IP address as part of the network request.")},
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (exploreEnabled) item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "বন্ধুর বার্তা"
                    AppLanguage.HINDI -> "दोस्तों के संदेश"
                    AppLanguage.ENGLISH -> "Friend messages"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Friend messages")}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (language) {
                                AppLanguage.BANGLA -> "AI উত্তরের প্রিভিউ দেখান"
                                AppLanguage.HINDI -> "AI जवाबों का पूर्वावलोकन दिखाएँ"
                                AppLanguage.ENGLISH -> "Show AI reply previews"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Show AI reply previews")},
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Switch(
                            checked = aiNotificationPreviewsEnabled,
                            onCheckedChange = onAiNotificationPreviewsChange
                        )
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "ডিফল্টভাবে বন্ধ। চালু করলে নোটিফিকেশনে AI-এর উত্তর দেখা যাবে; বন্ধ থাকলে শুধু নতুন AI উত্তরের কথা জানানো হবে। লক স্ক্রিনে উত্তর দেখানো হয় না।"
                            AppLanguage.HINDI -> "डिफ़ॉल्ट रूप से बंद। चालू करने पर सूचना में AI का जवाब दिखेगा; बंद रहने पर केवल नए AI जवाब की सूचना मिलेगी। लॉक स्क्रीन पर जवाब नहीं दिखता।"
                            AppLanguage.ENGLISH -> "Off by default. When enabled, notifications can show the AI reply; otherwise they only say you have a new AI reply. Replies stay hidden on the lock screen."

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Off by default. When enabled, notifications can show the AI reply; otherwise they only say you have a new AI reply. Replies stay hidden on the lock screen.")},
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (language) {
                                AppLanguage.BANGLA -> "বন্ধুদের নিজে থেকে বার্তা দিতে দিন"
                                AppLanguage.HINDI -> "दोस्तों को बातचीत शुरू करने दें"
                                AppLanguage.ENGLISH -> "Let friends start conversations"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Let friends start conversations")},
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Switch(checked = proactiveEnabled, onCheckedChange = onProactiveEnabledChange)
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "এটি ডিফল্টভাবে বন্ধ। চালু করলে রুটিন শুভেচ্ছা ও স্বয়ংক্রিয় ফলো-আপ নিয়ন্ত্রিত হবে; আপনার নির্ধারিত অনুস্মারক চালু থাকবে। Android 13 বা নতুন সংস্করণে চালু করার পর নোটিফিকেশনের অনুমতি চাওয়া হবে।"
                            AppLanguage.HINDI -> "यह डिफ़ॉल्ट रूप से बंद है। चालू करने पर नियमित अभिवादन और स्वचालित फ़ॉलो-अप नियंत्रित होंगे; आपके सेट किए रिमाइंडर चलते रहेंगे। Android 13 या नए संस्करण पर चालू करने के बाद नोटिफ़िकेशन अनुमति माँगी जाएगी।"
                            AppLanguage.ENGLISH -> "Off by default. When enabled, this controls routine greetings and automatic check-ins; reminders you set yourself still run. On Android 13+, notification permission is requested after you turn this on."

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Off by default. When enabled, this controls routine greetings and automatic check-ins; reminders you set yourself still run. On Android 13+, notification permission is requested after you turn this on.")},
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (proactiveEnabled) {
                        TextButton(onClick = onOpenNotificationSettings) {
                            Text(when (language) {
                                AppLanguage.BANGLA -> "Android নোটিফিকেশন সেটিংস"
                                AppLanguage.HINDI -> "Android सूचना सेटिंग"
                                AppLanguage.ENGLISH -> "Android notification settings"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Android notification settings")})
                        }
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "শান্ত সময়"
                            AppLanguage.HINDI -> "शांत समय"
                            AppLanguage.ENGLISH -> "Quiet hours"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Quiet hours")},
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            when (language) { AppLanguage.BANGLA -> "শুরু"; AppLanguage.HINDI -> "शुरू"; else -> "Start" } to quietHoursStartMinute,
                            when (language) { AppLanguage.BANGLA -> "শেষ"; AppLanguage.HINDI -> "समाप्त"; else -> "End" } to quietHoursEndMinute
                        ).forEachIndexed { index, (label, minute) ->
                            OutlinedButton(
                                enabled = proactiveEnabled,
                                onClick = {
                                    android.app.TimePickerDialog(
                                        context,
                                        { _, hour, selectedMinute ->
                                            val selected = hour * 60 + selectedMinute
                                            val start = if (index == 0) selected else quietHoursStartMinute
                                            val end = if (index == 1) selected else quietHoursEndMinute
                                            if (start != end) onQuietHoursChange(start, end)
                                        },
                                        minute / 60,
                                        minute % 60,
                                        false
                                    ).show()
                                }
                            ) {
                                Text("$label ${LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("h:mm a"))}")
                            }
                        }
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "বন্ধুদের বার্তার মধ্যে ন্যূনতম ব্যবধান: $proactiveCadenceMinutes মিনিট"
                            AppLanguage.HINDI -> "दोस्तों के संदेशों के बीच न्यूनतम अंतर: $proactiveCadenceMinutes मिनट"
                            AppLanguage.ENGLISH -> "Minimum interval between proactive messages: $proactiveCadenceMinutes minutes"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Minimum interval between proactive messages: $proactiveCadenceMinutes minutes")},
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(60, 180, 360, 720).forEach { minutes ->
                        TextButton(
                            enabled = proactiveEnabled && minutes != proactiveCadenceMinutes,
                            onClick = { onProactiveCadenceChange(minutes) }
                        ) {
                            Text(when (language) {
                                AppLanguage.BANGLA -> "$minutes মিনিট"
                                AppLanguage.HINDI -> "$minutes मिनट"
                                AppLanguage.ENGLISH -> "$minutes min"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "$minutes min")})
                        }
                    }
                    Text(
                        when (language) {
                            AppLanguage.BANGLA -> "স্বয়ংক্রিয় কথোপকথন ফলো-আপ: $automaticFollowUpMinutes মিনিট"
                            AppLanguage.HINDI -> "स्वचालित बातचीत फ़ॉलो-अप: $automaticFollowUpMinutes मिनट"
                            AppLanguage.ENGLISH -> "Automatic conversation follow-up: $automaticFollowUpMinutes minutes"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Automatic conversation follow-up: $automaticFollowUpMinutes minutes")},
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(5, 15, 30, 60, 120).forEach { minutes ->
                        TextButton(
                            enabled = proactiveEnabled && minutes != automaticFollowUpMinutes,
                            onClick = { onAutomaticFollowUpChange(minutes) }
                        ) {
                            Text(when (language) {
                                AppLanguage.BANGLA -> "$minutes মিনিট"
                                AppLanguage.HINDI -> "$minutes मिनट"
                                AppLanguage.ENGLISH -> "$minutes min"

                                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "$minutes min")})
                        }
                    }
                }
            }
            if (exploreEnabled) item {
                SettingsSection(LocalizedText.AI_PROVIDER_MODEL.resolve(language)) {
                    Button(onClick = { showAiSettings = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(LocalizedText.AI_PROVIDER_MODEL.resolve(language))
                    }
                    Text(LocalizedText.CHAT_ARCHIVE_NOTICE.resolve(language), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                SettingsSection("Privacy") {
                    Text(
                        "Dost is intended for ages 13 and older. General app access does not require age verification. Public People discovery and Explore Plus use a server-issued 18+ age-assurance check when opened; this is not independent proof of age.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onOpenPrivacy, modifier = Modifier.fillMaxWidth()) {
                        Text("Privacy & mode disclosures")
                    }
                }
            }
            item {
                SettingsSection("Local data") {
                    Text("Move your profile, friends, routines, reminders, memories, summaries, and chat history with a passphrase-encrypted backup. Your API key and installation id are not included. Keep the passphrase separate; it cannot be recovered.", style = MaterialTheme.typography.bodySmall)
                    Text("Installation ID for deletion and support requests: $installationId", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onCopyInstallationId, modifier = Modifier.fillMaxWidth()) {
                        Text("Copy installation ID")
                    }
                    Text("The installation id is not transferred. Delete the old phone's server archive from that phone before moving to a new one.", style = MaterialTheme.typography.bodySmall)
                    Text("Importing replaces the current profile, friends, memories, summaries, and chat history. Older unencrypted JSON backups can still be imported.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onExportLocalData, modifier = Modifier.fillMaxWidth()) { Text("Export encrypted backup") }
                    OutlinedButton(onClick = onImportLocalData, modifier = Modifier.fillMaxWidth()) { Text("Import backup") }
                    if (settingsNotice.isNotBlank()) {
                        Text(
                            settingsNotice,
                            color = if (settingsNotice.contains("failed", ignoreCase = true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            item {
                SettingsSection("Server archive") {
                    Text("Delete this installation's indexed chat archive and attached images from Dost's server. Older records without an installation id cannot be matched.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { confirmArchiveDelete = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete server archive")
                    }
                }
            }
            if (exploreEnabled) item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "আপনার তথ্য"
                    AppLanguage.HINDI -> "आपकी जानकारी"
                    AppLanguage.ENGLISH -> "Your information"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Your information")}) {
                    Button(onClick = onKnowledge, modifier = Modifier.fillMaxWidth()) {
                        Text(when (language) {
                            AppLanguage.BANGLA -> "আমার সম্পর্কে জানা তথ্য"
                            AppLanguage.HINDI -> "मेरे बारे में जानकारी"
                            AppLanguage.ENGLISH -> "Knowledge about me"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Knowledge about me")})
                    }
                }
            }
            if (exploreEnabled) item {
                SettingsSection(when (language) {
                    AppLanguage.BANGLA -> "বন্ধু পরিচালনা"
                    AppLanguage.HINDI -> "दोस्त प्रबंधित करें"
                    AppLanguage.ENGLISH -> "Manage friends"

                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Manage friends")}) {
                    if (friends.isEmpty()) {
                        Text(when (language) {
                            AppLanguage.BANGLA -> "এখনও কোনো বন্ধু নেই"
                            AppLanguage.HINDI -> "अभी कोई दोस्त नहीं"
                            AppLanguage.ENGLISH -> "No friends yet"

                            AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "No friends yet")}, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    friends.forEach { friend ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(friend.name, modifier = Modifier.weight(1f))
                            TextButton(onClick = { friendToDelete = friend }) {
                                Text(when (language) {
                                    AppLanguage.BANGLA -> "মুছুন"
                                    AppLanguage.HINDI -> "हटाएँ"
                                    AppLanguage.ENGLISH -> "Delete"

                                    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Delete")}, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showExploreDisclosure) {
        AlertDialog(
            onDismissRequest = { showExploreDisclosure = false },
            title = { Text("About Explore") },
            text = {
                Text(
                    "AI friends are fictional. AI chats are sent to a third-party model provider. " +
                        "When you use People discovery, your profile is shown to strangers."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onExploreDisclosureAccepted()
                    onExploreEnabledChange(true)
                    showExploreDisclosure = false
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showExploreDisclosure = false }) { Text("Cancel") }
            }
        )
    }
    if (showAiSettings) AiSettingsDialog(
        language = language,
        apiKey = openRouterApiKey,
        initialModel = aiModel,
        onDismiss = { showAiSettings = false },
        onSave = { apiKey, model -> onAiSettingsSave(apiKey, model); showAiSettings = false }
    )
    if (confirmArchiveDelete) {
        AlertDialog(
            onDismissRequest = { confirmArchiveDelete = false },
            title = { Text("Delete server archive?") },
            text = { Text("This permanently removes the indexed chat sessions and images for this installation from Dost's server. It does not delete copies held by OpenRouter or model providers.") },
            confirmButton = {
                TextButton(onClick = { confirmArchiveDelete = false; onDeleteServerArchive() }) {
                    Text("Delete archive", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmArchiveDelete = false }) { Text("Cancel") } }
        )
    }
    if (confirmAccountDelete) {
        AlertDialog(
            onDismissRequest = {
                confirmAccountDelete = false
                accountDeleteConfirmation = ""
            },
            title = { Text("Delete account permanently?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This permanently deletes your Firebase account, account-owned profiles, Circle contacts, device tokens, and account-linked Dost archives. Shared chat messages and copies held by OpenRouter or model providers may remain."
                    )
                    OutlinedTextField(
                        value = accountDeleteConfirmation,
                        onValueChange = { accountDeleteConfirmation = it },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = accountDeleteConfirmation == "DELETE",
                    onClick = {
                        confirmAccountDelete = false
                        accountDeleteConfirmation = ""
                        onDeleteAccount()
                    }
                ) {
                    Text("Delete account", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmAccountDelete = false
                    accountDeleteConfirmation = ""
                }) { Text("Cancel") }
            }
        )
    }
    friendToDelete?.let { friend ->
        AlertDialog(
            onDismissRequest = { friendToDelete = null },
            title = { Text(when (language) {
                AppLanguage.BANGLA -> "বন্ধুকে মুছবেন?"
                AppLanguage.HINDI -> "दोस्त हटाएँ?"
                AppLanguage.ENGLISH -> "Delete friend?"

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Delete friend?")}) },
            text = { Text(when (language) {
                AppLanguage.BANGLA -> "${friend.name} এবং তার চ্যাট মুছে যাবে।"
                AppLanguage.HINDI -> "${friend.name} और उसकी चैट हटा दी जाएगी।"
                AppLanguage.ENGLISH -> "${friend.name} and this chat will be removed."

                AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "${friend.name} and this chat will be removed.")}) },
            confirmButton = {
                TextButton(onClick = { friendToDelete = null; onDeleteFriend(friend) }) {
                    Text(when (language) {
                        AppLanguage.BANGLA -> "মুছুন"
                        AppLanguage.HINDI -> "हटाएँ"
                        AppLanguage.ENGLISH -> "Delete"

                        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Delete")}, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { friendToDelete = null }) {
                    Text(LocalizedText.CANCEL.resolve(language))
                }
            }
        )
    }
}

@Composable
internal fun PrivacyScreen(onBack: () -> Unit, onOpenPrivacyPolicy: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy") },
                navigationIcon = { DostBackButton(AppLanguage.ENGLISH, onBack) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsSection("Age and audience") {
                    Text(
                        "Dost is intended for ages 13 and older; general setup does not verify age. Public People discovery and Explore Plus use a server-issued 18+ age-assurance check when opened."
                    )
                }
            }
            items(ModePrivacyDisclosures.all) { disclosure ->
                SettingsSection(disclosure.title) {
                    Text(disclosure.text)
                }
            }
            item {
                SettingsSection("Full policy") {
                    Text("The full policy explains purposes, retention, deletion, and service-provider sharing.")
                    OutlinedButton(onClick = onOpenPrivacyPolicy, modifier = Modifier.fillMaxWidth()) {
                        Text("Read the full Privacy Policy")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = {
                Text(title, style = MaterialTheme.typography.titleMedium)
                content()
            }
        )
    }
}

@Composable
private fun ThemeOptionButton(
    preset: DostThemePreset,
    selected: Boolean,
    language: AppLanguage,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MessagingThemePreview(preset)
            Column(
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(themePresetName(preset), style = MaterialTheme.typography.titleSmall)
                Text(
                    themePresetDescription(preset, language),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}

private fun themePresetName(preset: DostThemePreset): String = when (preset) {
    DostThemePreset.MESSENGER -> "Facebook Messenger"
    DostThemePreset.VIBER -> "Viber"
    DostThemePreset.WHATSAPP -> "WhatsApp"
    DostThemePreset.PURE_BLACK -> "Pure Black"
    DostThemePreset.APPLE_MESSAGES -> "Apple Messages"
}

private fun themePresetDescription(preset: DostThemePreset, language: AppLanguage): String = when (preset) {
    DostThemePreset.MESSENGER -> when (language) {
        AppLanguage.BANGLA -> "মেসেঞ্জার তালিকা • নীল বার্তা"
        AppLanguage.HINDI -> "मैसेंजर सूची • नीले संदेश"
        AppLanguage.ENGLISH -> "Messenger-style list and blue bubbles"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Messenger-style list and blue bubbles")} +
        " · " + postsText(language, "Messenger-inspired blue feed and spacious cards")
    DostThemePreset.VIBER -> when (language) {
        AppLanguage.BANGLA -> "ভাইবারের বেগুনি • গোলাকার বার্তা"
        AppLanguage.HINDI -> "वाइबर बैंगनी • गोल संदेश"
        AppLanguage.ENGLISH -> "Viber-style violet and rounded bubbles"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Viber-style violet and rounded bubbles")} +
        " · " + postsText(language, "Viber-inspired violet feed with outlined cards")
    DostThemePreset.WHATSAPP -> when (language) {
        AppLanguage.BANGLA -> "হোয়াটসঅ্যাপ সবুজ • হালকা চ্যাট"
        AppLanguage.HINDI -> "व्हाट्सऐप हरा • हल्की चैट"
        AppLanguage.ENGLISH -> "WhatsApp-style green and light chat"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "WhatsApp-style green and light chat")} +
        " · " + postsText(language, "WhatsApp-inspired green header and compact cards")
    DostThemePreset.PURE_BLACK -> when (language) {
        AppLanguage.BANGLA -> "বিশুদ্ধ কালো • সাদাকালো"
        AppLanguage.HINDI -> "शुद्ध काला • मोनोक्रोम"
        AppLanguage.ENGLISH -> "True black • monochrome"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "True black • monochrome")} +
        " · " + postsText(language, "Pure black feed with quiet monochrome cards")
    DostThemePreset.APPLE_MESSAGES -> when (language) {
        AppLanguage.BANGLA -> "মেসেজেস নীল • iMessage বার্তা"
        AppLanguage.HINDI -> "मैसेजेस नीला • iMessage संदेश"
        AppLanguage.ENGLISH -> "Messages-style list and iMessage bubbles"

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "Messages-style list and iMessage bubbles")} +
        " · " + postsText(language, "Apple Messages-inspired grouped cards and blue actions")
}

@Composable
private fun AiSettingsDialog(language: AppLanguage, apiKey: String, initialModel: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var editedApiKey by remember { mutableStateOf(apiKey) }
    var model by remember { mutableStateOf(initialModel) }
    var modelSearch by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    val matchingModels = OpenRouterClient.modelCatalog.filter { modelSearch.isBlank() || it.contains(modelSearch, ignoreCase = true) }
    val modelIsValid = model.matches(Regex("[A-Za-z0-9._-]+/[A-Za-z0-9._-]+(?::[A-Za-z0-9._-]+)?"))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(LocalizedText.AI_PROVIDER_MODEL.resolve(language)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = editedApiKey,
                    onValueChange = { editedApiKey = it },
                    label = { Text(LocalizedText.OPENROUTER_API_KEY.resolve(language)) },
                    placeholder = { Text(LocalizedText.SERVER_KEY_PLACEHOLDER.resolve(language)) },
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showApiKey = !showApiKey }) { Text(if (showApiKey) LocalizedText.HIDE.resolve(language) else LocalizedText.SHOW.resolve(language)) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(LocalizedText.API_KEY_GUIDANCE.resolve(language), style = MaterialTheme.typography.bodySmall)
                ExposedDropdownMenuBox(expanded = modelMenuExpanded, onExpandedChange = {
                    modelMenuExpanded = it
                    if (it) modelSearch = ""
                }) {
                    OutlinedTextField(
                        value = if (modelMenuExpanded) modelSearch else model,
                        onValueChange = { modelSearch = it; model = it; modelMenuExpanded = true },
                        label = { Text(LocalizedText.PREFERRED_MODEL.resolve(language)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelMenuExpanded) },
                        singleLine = true,
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = modelMenuExpanded && matchingModels.isNotEmpty(), onDismissRequest = { modelMenuExpanded = false }) {
                        matchingModels.forEach { option ->
                            DropdownMenuItem(text = { Text(if (OpenRouterClient.isUnstableFreeModel(option)) "$option ${LocalizedText.MODEL_MAY_BE_SLOW.resolve(language)}" else option) }, onClick = { model = option; modelSearch = ""; modelMenuExpanded = false })
                        }
                    }
                }
                Text(LocalizedText.MODEL_GUIDANCE.resolve(language), style = MaterialTheme.typography.bodySmall)
                if (!modelIsValid) Text(LocalizedText.MODEL_FORMAT_ERROR.resolve(language), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(onClick = { onSave(editedApiKey.trim(), model.trim()) }, enabled = modelIsValid) { Text(LocalizedText.SAVE.resolve(language)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(LocalizedText.CANCEL.resolve(language)) } }
    )
}
