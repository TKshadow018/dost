@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.snigtus.dost

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.WorkManager
import com.snigtus.dost.ui.theme.DostTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class MainActivity : ComponentActivity() {
    private val openFriendRequests = MutableStateFlow<OpenFriendRequest?>(null)
    private val openCircleInvites = MutableStateFlow<OpenCircleInvite?>(null)
    private val openPostsRequests = MutableStateFlow<Long?>(null)
    private var appViewModel: DostAppViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reloadProfile = intent.getBooleanExtra(EXTRA_RELOAD_PROFILE, false)
        intent.removeExtra(EXTRA_RELOAD_PROFILE)
        if (savedInstanceState == null) {
            publishOpenFriend(intent)
            publishCircleInvite(intent)
            publishOpenPosts(intent)
        }
        enableEdgeToEdge()
        setContent {
            val viewModel = remember(this@MainActivity) {
                ViewModelProvider(this@MainActivity)[DostAppViewModel::class.java].also {
                    savedInstanceState?.takeUnless { reloadProfile }?.let { state ->
                        it.restoreNavigationState(
                            state.getString(KEY_SCREEN),
                            state.getString(KEY_SELECTED_FRIEND_ID)
                        )
                    }
                    appViewModel = it
                }
            }
            val language by viewModel.language
            DostTheme(preset = viewModel.themePreset.value) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirectionFor(language)
                ) {
                    DostApp(openFriendRequests, openCircleInvites, openPostsRequests, viewModel)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        appViewModel?.let {
            outState.putString(KEY_SCREEN, it.screen.value.name)
            outState.putString(KEY_SELECTED_FRIEND_ID, it.selectedFriend.value?.id)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        publishOpenFriend(intent)
        publishCircleInvite(intent)
        publishOpenPosts(intent)
    }

    override fun onStart() {
        super.onStart()
        stopService(Intent(this, FloatingChatService::class.java))
    }

    private fun publishOpenFriend(intent: Intent?) {
        val requestedProfile = intent?.getStringExtra(ChatLaunch.EXTRA_PROFILE_NAMESPACE)
            ?: LEGACY_PROFILE_NAMESPACE
        if (requestedProfile != activeProfileNamespace(this)) return
        val friendId = intent?.getStringExtra(ChatLaunch.EXTRA_FRIEND_ID)?.takeIf { it.isNotBlank() } ?: return
        openFriendRequests.value = OpenFriendRequest(friendId, System.nanoTime())
    }

    private fun publishCircleInvite(intent: Intent?) {
        val token = parseCircleInviteToken(intent?.data?.toString())
            ?: parseCircleInviteToken(intent?.data?.getQueryParameter("t"))
        if (token.isNullOrBlank()) return
        openCircleInvites.value = OpenCircleInvite(token, System.nanoTime())
    }

    private fun publishOpenPosts(intent: Intent?) {
        if (intent?.getBooleanExtra(PostsNotifications.EXTRA_OPEN_POSTS, false) != true) return
        intent.removeExtra(PostsNotifications.EXTRA_OPEN_POSTS)
        openPostsRequests.value = System.nanoTime()
    }
}

private const val KEY_SCREEN = "screen"
private const val KEY_SELECTED_FRIEND_ID = "selected_friend_id"
private const val EXTRA_RELOAD_PROFILE = "reload_profile"

private fun Context.activityOrNull(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        val wrapper = current as? ContextWrapper ?: return null
        val base = wrapper.baseContext
        if (base === current) return null
        current = base
    }
    return null
}

private fun restartForActiveProfile(context: Context): Boolean {
    val activity = context.activityOrNull() as? MainActivity ?: return false
    WorkManager.getInstance(context).cancelAllWork()
    NotificationManagerCompat.from(context).cancelAll()
    activity.viewModelStore.clear()
    activity.intent.putExtra(EXTRA_RELOAD_PROFILE, true)
    activity.recreate()
    return true
}

@Composable
fun DostApp(
    openFriendRequests: StateFlow<OpenFriendRequest?> = MutableStateFlow(null),
    openCircleInvites: StateFlow<OpenCircleInvite?> = MutableStateFlow(null),
    openPostsRequests: StateFlow<Long?> = MutableStateFlow(null),
    viewModel: DostAppViewModel? = null
) {
    val context = LocalContext.current
    val authRepository = remember(context) { FirebaseAuthRepository(context) }
    val appViewModel = viewModel ?: remember(context) {
        DostAppViewModel(context.applicationContext as Application)
    }
    val store = appViewModel.store
    var language by appViewModel.language
    var chatLanguage by appViewModel.chatLanguage
    val selectedTheme by appViewModel.themePreset
    var screen by appViewModel.screen
    var showFriendCount by remember { mutableStateOf(store.showFriendCount()) }
    var name by appViewModel.name
    var email by appViewModel.email
    var age by appViewModel.age
    var gender by appViewModel.gender
    var userTimeZoneId by appViewModel.userTimeZoneId
    var openRouterApiKey by appViewModel.openRouterApiKey
    var aiModel by appViewModel.aiModel
    var anonymousTelemetryEnabled by remember { mutableStateOf(store.anonymousTelemetryEnabled()) }
    var aiNotificationPreviewsEnabled by remember { mutableStateOf(store.aiNotificationPreviewsEnabled()) }
    var proactiveEnabled by remember { mutableStateOf(store.proactiveEnabled()) }
    var proactiveCadenceMinutes by remember { mutableIntStateOf(store.proactiveCadenceMinutes()) }
    var automaticFollowUpMinutes by remember { mutableIntStateOf(store.automaticFollowUpMinutes()) }
    var quietHoursStartMinute by remember { mutableIntStateOf(store.quietHoursStartMinute()) }
    var quietHoursEndMinute by remember { mutableIntStateOf(store.quietHoursEndMinute()) }
    val friends = appViewModel.friends
    var selectedFriend by appViewModel.selectedFriend
    LaunchedEffect(screen) {
        SuperSecureSession.active = screen == AppScreen.SUPER_SECURE
        if (screen == AppScreen.SUPER_SECURE) {
            context.stopService(Intent(context, FloatingChatService::class.java))
            friends.forEach { ReplyNotifier.cancelReply(context, it.id) }
        }
    }
    var selectedMainTab by rememberSaveable { mutableStateOf(MainTab.CHATS) }
    var pendingOpenPosts by remember { mutableStateOf(false) }
    val openPostsRequest by openPostsRequests.collectAsState()
    LaunchedEffect(openPostsRequest) {
        if (openPostsRequest != null) pendingOpenPosts = true
    }
    LaunchedEffect(screen, pendingOpenPosts) {
        if (screen == AppScreen.HOME && pendingOpenPosts) {
            selectedMainTab = MainTab.POSTS
            pendingOpenPosts = false
        }
    }
    var peopleReturnMainTab by rememberSaveable { mutableStateOf(MainTab.CHATS) }
    var peopleCircleMode by rememberSaveable { mutableStateOf(true) }
    var selectedCircleDirectChat by remember { mutableStateOf<CircleDirectChat?>(null) }
    var pendingCircleInviteToken by remember { mutableStateOf<String?>(null) }
    var circleDirectReturnScreen by rememberSaveable { mutableStateOf(AppScreen.PEOPLE) }
    var exploreEnabled by remember { mutableStateOf(store.exploreEnabled()) }
    LaunchedEffect(exploreEnabled) {
        if (!exploreEnabled && selectedMainTab == MainTab.DISCOVER) selectedMainTab = MainTab.CHATS
    }
    val canUseExplorePlus = exploreEnabled && BuildConfig.DOST_PREMIUM_ENABLED
    val canUsePeopleDiscovery = exploreEnabled && BuildConfig.DOST_PEOPLE_ENABLED
    var homeInboxFilter by remember { mutableStateOf(HomeInboxFilter.PEOPLE) }
    var homeInboxSearchQuery by remember { mutableStateOf("") }
    var pinnedConversationIds by remember { mutableStateOf(store.pinnedConversationIds()) }
    var mutedConversationIds by remember { mutableStateOf(store.mutedConversationIds()) }
    var archivedConversationIds by remember { mutableStateOf(store.archivedConversationIds()) }
    var closeAfterOverlayPermission by appViewModel.closeAfterOverlayPermission
    var bubbleFriendId by appViewModel.bubbleFriendId
    val scope = rememberCoroutineScope()
    var authMode by rememberSaveable { mutableStateOf(AuthMode.SIGN_IN) }
    var authRequestState by remember { mutableStateOf<AuthRequestState>(AuthRequestState.Idle) }
    var settingsNotice by remember { mutableStateOf("") }
    var checkingPeopleEligibility by remember { mutableStateOf(false) }
    var peopleEligibilityError by remember { mutableStateOf<String?>(null) }
    var showAdultAgePrompt by rememberSaveable { mutableStateOf(false) }
    var adultAgeMonth by rememberSaveable { mutableStateOf("") }
    var adultAgeYear by rememberSaveable { mutableStateOf("") }
    var adultAgeError by remember { mutableStateOf<String?>(null) }
    // Play Age Signals gave no age range (not shared / not available). That is not a positive
    // signal, so the user must explicitly self-attest before the self-declared 18+ check runs.
    var adultAgeSignalUnknown by remember { mutableStateOf(false) }
    var adultSelfAttested by remember { mutableStateOf(false) }
    var checkingAdultAge by remember { mutableStateOf(false) }
    var pendingAdultAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showCircleNotificationRationale by remember { mutableStateOf(false) }
    var pendingCircleNotificationPermission by remember { mutableStateOf(false) }
    var backupPasswordMode by rememberSaveable { mutableStateOf<String?>(null) }
    var backupPassword by rememberSaveable { mutableStateOf("") }
    var backupPasswordConfirmation by rememberSaveable { mutableStateOf("") }
    var pendingEncryptedBackup by remember { mutableStateOf<String?>(null) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var backupPasswordError by remember { mutableStateOf("") }
    var settingsReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var premiumReturnScreen by rememberSaveable { mutableStateOf(AppScreen.SETTINGS) }
    var friendProfileReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var knowledgeReturnScreen by rememberSaveable { mutableStateOf(AppScreen.SETTINGS) }
    var knowledgeFriendFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var chatReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var peopleChatReturnScreen by rememberSaveable { mutableStateOf(AppScreen.PEOPLE) }
    var circleGroupReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    var gameReturnScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }
    val homeListState = rememberLazyListState()
    val knowledgeListState = rememberLazyListState()
    var systemFriendCatalog by remember { mutableStateOf(emptyList<SystemFriendListing>()) }
    var systemFriendCatalogLoading by remember { mutableStateOf(false) }
    var systemFriendCatalogError by remember { mutableStateOf<String?>(null) }
    var systemFriendAddError by remember { mutableStateOf<String?>(null) }
    var addingSystemFriendId by remember { mutableStateOf<String?>(null) }
    var recentlyAddedSystemFriend by remember { mutableStateOf<Friend?>(null) }
    var selectedPeopleConversation by remember { mutableStateOf<SocialConversation?>(null) }
    var selectedCircleGroup by remember { mutableStateOf<CircleGroup?>(null) }
    var peopleInboxGroups by remember { mutableStateOf(emptyList<CircleGroup>()) }
    var homeCircleDirectChats by remember { mutableStateOf(emptyList<CircleDirectChat>()) }
    var homeCircleContacts by remember { mutableStateOf(emptyList<CircleContact>()) }
    var peopleInboxLoading by remember { mutableStateOf(false) }
    var peopleInboxError by remember { mutableStateOf<String?>(null) }
    var peopleInboxRefreshKey by remember { mutableIntStateOf(0) }
    val activeFirebaseUid = authRepository.currentAccount?.uid.orEmpty()
    var circleCohortRefreshKey by remember { mutableIntStateOf(0) }
    var circleCohort by remember(activeFirebaseUid) {
        mutableStateOf(CIRCLE_COHORT_UNVERIFIED)
    }
    var circleCohortReady by remember(activeFirebaseUid) {
        mutableStateOf(activeFirebaseUid.isBlank())
    }
    LaunchedEffect(activeFirebaseUid, circleCohortRefreshKey) {
        if (activeFirebaseUid.isBlank()) {
            circleCohort = CIRCLE_COHORT_UNVERIFIED
            circleCohortReady = true
            return@LaunchedEffect
        }
        circleCohortReady = false
        try {
            circleCohort = authRepository.currentCircleAgeCohort()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            circleCohort = CIRCLE_COHORT_UNVERIFIED
            settingsNotice = error.message?.take(160)
                ?: "Circle account access could not be prepared."
        } finally {
            circleCohortReady = true
        }
    }
    var isPremium by remember(activeFirebaseUid) { mutableStateOf(false) }
    var shieldEnabled by remember(activeFirebaseUid) { mutableStateOf(false) }
    var pendingModeDisclosure by remember { mutableStateOf<ModePrivacyDisclosure?>(null) }
    var pendingModeAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val disclosurePreferences = remember(context) {
        context.getSharedPreferences("dost_mode_disclosures", Context.MODE_PRIVATE)
    }

    LaunchedEffect(activeFirebaseUid, BuildConfig.DOST_SUPER_SECURE_ENABLED) {
        shieldEnabled = if (BuildConfig.DOST_SUPER_SECURE_ENABLED && activeFirebaseUid.isNotBlank()) {
            try {
                SuperSecureRepository(context).isShieldEnabled()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    LaunchedEffect(activeFirebaseUid, isPremium) {
        if (activeFirebaseUid.isBlank()) {
            isPremium = false
            return@LaunchedEffect
        }
        try {
            val entitlement = authRepository.premiumEntitlement()
            isPremium = BuildConfig.DOST_PREMIUM_ENABLED && entitlement.isActive
            if (entitlement.isActive && !entitlement.isLifetime) {
                val expiry = entitlement.expiresAtEpochSeconds ?: return@LaunchedEffect
                val remainingMillis = expiry * 1000 - System.currentTimeMillis()
                if (remainingMillis > 0) delay(remainingMillis.milliseconds)
                isPremium = BuildConfig.DOST_PREMIUM_ENABLED
                    && authRepository.hasPremiumEntitlement(forceRefresh = true)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            isPremium = false
            settingsNotice = "Premium status could not be refreshed: ${error.message?.take(120) ?: "try again"}"
        }
    }

    fun toggleConversationPinned(conversationKey: String) {
        store.setConversationPinned(conversationKey, conversationKey !in pinnedConversationIds)
        pinnedConversationIds = store.pinnedConversationIds()
    }

    fun toggleConversationMuted(conversationKey: String) {
        val muted = conversationKey !in mutedConversationIds
        store.setConversationMuted(conversationKey, muted)
        mutedConversationIds = store.mutedConversationIds()
        if (muted) {
            when {
                conversationKey.startsWith("ai:") ->
                    ReplyNotifier.cancelReply(context, conversationKey.removePrefix("ai:"))
                conversationKey.startsWith("people:") ->
                    PeopleMessageNotifications.cancel(context, conversationKey.removePrefix("people:"))
            }
        }
    }

    fun toggleConversationArchived(conversationKey: String) {
        store.setConversationArchived(conversationKey, conversationKey !in archivedConversationIds)
        archivedConversationIds = store.archivedConversationIds()
    }

    // The 18+ claim lasts 6 hours. While an adult-only screen is open, renew it shortly before it
    // expires so open People/Cipher screens don't start failing with PERMISSION_DENIED mid-session.
    val adultScreenOpen = !peopleCircleMode && screen in setOf(AppScreen.PEOPLE, AppScreen.PEOPLE_CHAT, AppScreen.CIPHER)
    LaunchedEffect(activeFirebaseUid, circleCohort, adultScreenOpen) {
        if (activeFirebaseUid.isBlank() || circleCohort != "adult" || !adultScreenOpen) return@LaunchedEffect
        while (true) {
            try {
                if (authRepository.ensureAdultEligibility()) circleCohortRefreshKey++
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The screens' own PERMISSION_DENIED handling prompts the user if renewal keeps failing.
            }
            delay(5 * 60_000L)
        }
    }

    fun withAdultEligibility(action: () -> Unit) {
        if (checkingPeopleEligibility || checkingAdultAge || showAdultAgePrompt) return
        if (activeFirebaseUid.isBlank()) {
            peopleEligibilityError = LocalizedText.SIGN_IN_FOR_ADULT_FEATURE.resolve(language)
            return
        }
        if (circleCohort != "adult" || store.birthMonth().isBlank() || store.birthYear().isBlank()) {
            pendingAdultAction = action
            adultAgeMonth = store.birthMonth()
            adultAgeYear = store.birthYear()
            adultAgeError = null
            adultAgeSignalUnknown = false
            adultSelfAttested = false
            showAdultAgePrompt = true
            return
        }
        scope.launch {
            checkingPeopleEligibility = true
            peopleEligibilityError = null
            try {
                authRepository.ensureAgeCohort(store.birthMonth(), store.birthYear())
                authRepository.ensureAdultEligibility()
                circleCohortRefreshKey++
                action()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val message = error.message?.take(160) ?: LocalizedText.AGE_ELIGIBILITY_FAILED.resolve(language)
                peopleEligibilityError = message
                settingsNotice = message
            } finally {
                checkingPeopleEligibility = false
            }
        }
    }

    fun confirmAdultAge() {
        if (checkingAdultAge || checkingPeopleEligibility) return
        val today = java.time.LocalDate.now()
        val enteredAge = birthMonthYearAge(
            adultAgeMonth,
            adultAgeYear,
            today.monthValue,
            today.year
        )
        if (enteredAge == null) {
            adultAgeError = LocalizedText.ENTER_VALID_BIRTH_MONTH_YEAR.resolve(language)
            return
        }
        if (enteredAge < ROMANCE_MINIMUM_AGE) {
            adultAgeError = LocalizedText.ADULT_FEATURE_MINIMUM_AGE.resolve(language)
            return
        }
        val activity = context.activityOrNull()
        if (activity == null) {
            adultAgeError = "Age verification isn't available from this screen."
            return
        }
        scope.launch {
            checkingAdultAge = true
            try {
                val ageAccess = try {
                    PlayAgeSignalsEligibility().check(activity)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    PlayAgeAccess.Unknown
                }
                when (ageAccess) {
                    PlayAgeAccess.Underage -> throw IllegalStateException(
                        "Age signals do not confirm eligibility for this 18+ feature."
                    )
                    PlayAgeAccess.Unknown -> {
                        // Unknown is treated as unverified: never as a pass on its own.
                        if (!adultSelfAttested) {
                            adultAgeSignalUnknown = true
                            adultAgeError = LocalizedText.AGE_SIGNAL_UNKNOWN_ATTEST.resolve(language)
                            return@launch
                        }
                    }
                    is PlayAgeAccess.SharedAgeRange -> {
                        if (ageSignalCohort(ageAccess.lower, ageAccess.upper) != DostAgeCohort.ADULT) {
                            throw IllegalStateException(
                                "Age signals do not confirm eligibility for this 18+ feature."
                            )
                        }
                    }
                }
                authRepository.ensureAgeCohort(adultAgeMonth, adultAgeYear)
                authRepository.ensureAdultEligibility()
                store.saveBirthMonthYear(adultAgeMonth, adultAgeYear)
                age = enteredAge.toString()
                circleCohortRefreshKey++
                val action = pendingAdultAction
                pendingAdultAction = null
                showAdultAgePrompt = false
                action?.invoke()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                adultAgeError = error.message?.take(160)
                    ?: "The age-eligibility check failed."
                settingsNotice = adultAgeError.orEmpty()
            } finally {
                checkingAdultAge = false
            }
        }
    }

    fun withModeDisclosure(mode: PrivacyMode, action: () -> Unit) {
        val disclosure = ModePrivacyDisclosures.forMode(mode)
        val key = modeDisclosurePreferenceKey(activeFirebaseUid, mode)
        if (disclosurePreferences.getBoolean(key, false)) {
            action()
        } else {
            pendingModeDisclosure = disclosure
            pendingModeAction = action
        }
    }

    fun openSuperSecure() {
        if (!BuildConfig.DOST_SUPER_SECURE_ENABLED || !shieldEnabled) return
        withModeDisclosure(PrivacyMode.SHIELD) {
            scope.launch {
                try {
                    authRepository.ensureAgeCohort(store.birthMonth(), store.birthYear())
                    circleCohortRefreshKey++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    settingsNotice = error.message?.take(160) ?: "Shield eligibility could not be checked."
                    return@launch
                }
                SuperSecureSession.active = true
                screen = AppScreen.SUPER_SECURE
            }
        }
    }

    fun openShieldPlans() {
        if (!BuildConfig.DOST_SUPER_SECURE_ENABLED || !shieldEnabled) return
        withAdultEligibility { screen = AppScreen.PREMIUM }
    }

    fun openExplorePlus() {
        if (!canUseExplorePlus) return
        withAdultEligibility { screen = AppScreen.PREMIUM }
    }

    fun closeSuperSecure() {
        SuperSecureSession.active = false
        ConversationManager.refreshProactiveWork()
        screen = AppScreen.HOME
    }

    LaunchedEffect(activeFirebaseUid) {
        showFriendCount = store.showFriendCount()
        aiNotificationPreviewsEnabled = store.aiNotificationPreviewsEnabled()
        homeInboxFilter = HomeInboxFilter.PEOPLE
        homeInboxSearchQuery = ""
        recentlyAddedSystemFriend = null
        pinnedConversationIds = store.pinnedConversationIds()
        mutedConversationIds = store.mutedConversationIds()
        archivedConversationIds = store.archivedConversationIds()
        peopleInboxGroups = emptyList()
        homeCircleDirectChats = emptyList()
        homeCircleContacts = emptyList()
        selectedCircleGroup = null
    }

    LaunchedEffect(recentlyAddedSystemFriend?.id) {
        val friendId = recentlyAddedSystemFriend?.id ?: return@LaunchedEffect
        delay(15.seconds)
        if (recentlyAddedSystemFriend?.id == friendId) recentlyAddedSystemFriend = null
    }

    DisposableEffect(screen, selectedMainTab, activeFirebaseUid, circleCohort, circleCohortReady, peopleInboxRefreshKey) {
        if (screen != AppScreen.HOME || selectedMainTab != MainTab.CHATS || !BuildConfig.DOST_PEOPLE_ENABLED) {
            onDispose { }
        } else if (activeFirebaseUid.isBlank()) {
            peopleInboxGroups = emptyList()
            peopleInboxLoading = false
            peopleInboxError = LocalizedText.CIRCLE_SIGN_IN_TO_SHOW_GROUPS.resolve(language)
            onDispose { }
        } else if (!circleCohortReady) {
            peopleInboxLoading = true
            peopleInboxError = null
            onDispose { }
        } else {
            peopleInboxLoading = true
            peopleInboxError = null
            val registration = try {
                PeopleRepository(context).listenCircleGroups(
                    activeFirebaseUid,
                    circleCohort,
                    onChange = {
                        peopleInboxGroups = it
                        peopleInboxError = null
                        peopleInboxLoading = false
                    },
                    onError = {
                        peopleInboxError = peopleFailureMessage(
                            it, language, it.message ?: "Could not load Circle groups."
                        )
                        peopleInboxLoading = false
                    }
                )
            } catch (error: Exception) {
                peopleInboxError = peopleFailureMessage(
                    error, language, error.message ?: "Could not load Circle groups."
                )
                peopleInboxLoading = false
                null
            }
            onDispose { registration?.remove() }
        }
    }

    // Friend Circle home: live 1:1 chats and accepted contacts, so the Chats tab is never empty while
    // you have a Circle friend. Errors here are quiet (the groups status row already reports access
    // problems); the list just stays as it was.
    DisposableEffect(screen, selectedMainTab, activeFirebaseUid, circleCohortReady, peopleInboxRefreshKey) {
        if (screen != AppScreen.HOME || selectedMainTab != MainTab.CHATS || !BuildConfig.DOST_PEOPLE_ENABLED
            || activeFirebaseUid.isBlank() || !circleCohortReady
        ) {
            onDispose { }
        } else {
            val repository = PeopleRepository(context)
            val registrations = try {
                listOf(
                    repository.listenCircleDirectChats(
                        activeFirebaseUid,
                        { Log.w("MainActivity", "Circle chats listener failed.", it) }
                    ) { homeCircleDirectChats = it },
                    repository.listenCircleContacts(
                        activeFirebaseUid,
                        { Log.w("MainActivity", "Circle contacts listener failed.", it) }
                    ) { homeCircleContacts = it }
                )
            } catch (error: Exception) {
                Log.w("MainActivity", "Could not listen for Circle chats.", error)
                emptyList()
            }
            onDispose { registrations.forEach { it.remove() } }
        }
    }
    LaunchedEffect(activeFirebaseUid, circleCohortReady) {
        if (activeFirebaseUid.isNotBlank() && circleCohortReady && BuildConfig.DOST_PEOPLE_ENABLED) {
            publishOwnCircleProfileCard(PeopleRepository(context), activeFirebaseUid, store)
        }
    }

    suspend fun importBackupText(backupText: String) {
        withContext(Dispatchers.IO) {
            ConversationManager.importLocalData(JSONObject(backupText))
        }
        language = store.language()
        chatLanguage = store.chatLanguage()
        showFriendCount = store.showFriendCount()
        name = store.userName()
        email = store.userEmail()
        age = store.userAge()
        gender = store.userGender()
        userTimeZoneId = store.userTimeZoneId()
        openRouterApiKey = store.openRouterApiKey()
        aiModel = store.aiModel()
        friends.clear()
        friends.addAll(store.loadFriends())
        selectedFriend = null
        recentlyAddedSystemFriend = null
        knowledgeFriendFilter = null
        screen = AppScreen.HOME
        settingsNotice = "Local data imported."
    }

    BackHandler(
        enabled = screen in setOf(
            AppScreen.CHAT,
            AppScreen.PEOPLE,
            AppScreen.PEOPLE_CHAT,
            AppScreen.CIRCLE_GROUP_CHAT,
            AppScreen.CIRCLE_DIRECT_CHAT,
            AppScreen.CIPHER,
            AppScreen.SUPER_SECURE,
            AppScreen.FRIEND_PROFILE,
            AppScreen.SYSTEM_FRIEND_PICKER,
            AppScreen.KNOWLEDGE,
            AppScreen.GAMES,
            AppScreen.SETTINGS,
            AppScreen.PRIVACY,
            AppScreen.PREMIUM,
            AppScreen.REGISTER
        ) || screen == AppScreen.AUTH && authMode != AuthMode.SIGN_IN
    ) {
        when (screen) {
            AppScreen.CHAT -> screen = chatReturnScreen
            AppScreen.PEOPLE_CHAT -> screen = peopleChatReturnScreen
            AppScreen.CIRCLE_GROUP_CHAT -> screen = circleGroupReturnScreen
            AppScreen.CIRCLE_DIRECT_CHAT -> screen = circleDirectReturnScreen
            AppScreen.CIPHER -> screen = AppScreen.PEOPLE_CHAT
            AppScreen.SUPER_SECURE -> {
                closeSuperSecure()
            }
            AppScreen.PEOPLE -> screen = AppScreen.HOME
            AppScreen.FRIEND_PROFILE -> screen = friendProfileReturnScreen
            AppScreen.SYSTEM_FRIEND_PICKER -> screen = AppScreen.HOME
            AppScreen.GAMES -> screen = gameReturnScreen
            AppScreen.KNOWLEDGE -> screen = knowledgeReturnScreen
            AppScreen.SETTINGS -> screen = settingsReturnScreen
            AppScreen.PREMIUM -> screen = premiumReturnScreen
            AppScreen.PRIVACY -> screen = AppScreen.SETTINGS
            AppScreen.REGISTER -> screen = AppScreen.AUTH
            AppScreen.AUTH -> authMode = AuthMode.SIGN_IN
            else -> Unit
        }
    }
    val systemFriendClient = remember(store, authRepository) {
        SystemFriendClient(
            requestAllowed = { store.exploreEnabled() },
            authTokenProvider = { authRepository.currentIdToken() }
        )
    }
    LaunchedEffect(exploreEnabled, friends.size, activeFirebaseUid) {
        if (!exploreRequestAllowed(exploreEnabled) || activeFirebaseUid.isBlank()) return@LaunchedEffect
        friends.forEach { friend ->
            runCatching {
                systemFriendClient.updateFriendRegistration(
                    if (friend.catalogId.isBlank()) friend.id else friend.catalogId,
                    if (friend.catalogId.isBlank()) "custom" else "catalog",
                    add = true
                )
            }
        }
    }
    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            settingsNotice = try {
                val exportPassword = pendingExportPassword ?: error("The backup passphrase was lost.")
                val password = exportPassword.toCharArray()
                val backup = withContext(Dispatchers.IO) {
                    try {
                        LocalBackupCrypto.encrypt(store.exportLocalData().toString(2), password)
                    } finally {
                        password.fill('\u0000')
                    }
                }
                require(backup.length <= MAX_LOCAL_BACKUP_CHARS) { "The backup is too large to export." }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(backup) }
                        ?: throw java.io.IOException("Could not open the selected file.")
                }
                "Encrypted backup exported. Keep the passphrase separate; it cannot be recovered."
            } catch (error: Exception) {
                "Export failed: ${error.message?.take(160) ?: "could not write the file"}"
            } finally {
                pendingExportPassword = null
                backupPassword = ""
                backupPasswordConfirmation = ""
            }
        }
        else {
            pendingExportPassword = null
            backupPassword = ""
            backupPasswordConfirmation = ""
        }
    }
    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            settingsNotice = "Importing local data…"
            try {
                val backupText = withContext(Dispatchers.IO) { readLocalBackup(context, uri) }
                if (LocalBackupCrypto.isEncryptedBackup(backupText)) {
                    pendingEncryptedBackup = backupText
                    backupPassword = ""
                    backupPasswordConfirmation = ""
                    backupPasswordError = ""
                    backupPasswordMode = "import"
                    settingsNotice = "Enter the passphrase used to encrypt this backup."
                } else {
                    importBackupText(backupText)
                }
            } catch (error: Exception) {
                settingsNotice = "Import failed: ${error.message?.take(160) ?: "the file is invalid"}"
            }
        }
    }
    var generatingProfileIds by appViewModel.generatingProfileIds
    var profileErrors by appViewModel.profileErrors
    val openFriendRequest by openFriendRequests.collectAsState()
    val openCircleInvite by openCircleInvites.collectAsState()
    LaunchedEffect(openCircleInvite?.nonce, activeFirebaseUid) {
        val token = openCircleInvite?.token ?: return@LaunchedEffect
        if (activeFirebaseUid.isBlank()) return@LaunchedEffect
        pendingCircleInviteToken = token
        peopleCircleMode = true
        peopleReturnMainTab = MainTab.CHATS
        screen = AppScreen.PEOPLE
    }

    fun storedAccountIds(): List<String> = listOf(
        store.authenticationAccountId(),
        store.firebaseAccountId()
    ).filter(String::isNotBlank).distinct()

    fun canBindLocalProfile(accountId: String): Boolean {
        val storedIds = storedAccountIds()
        return if (storedIds.isEmpty()) {
            !store.hasUserProfile() || !store.authenticationRequired()
        } else {
            storedIds.all { it == accountId }
        }
    }

    fun hasLocalAccountAccess(): Boolean {
        if (!store.hasLocalProfile()) return false
        val accountId = authRepository.currentAccount?.uid
        val storedIds = storedAccountIds()
        return if (accountId.isNullOrBlank()) {
            storedIds.isEmpty() && !store.authenticationRequired()
        } else {
            storedIds.isNotEmpty() && storedIds.all { it == accountId }
        }
    }

    fun openRequestedFriend(friendId: String?) {
        val resolved = ChatLaunch.friendToOpen(hasLocalAccountAccess(), friendId, friends.map { it.id }.toSet()) ?: return
        withModeDisclosure(PrivacyMode.EXPLORE) {
            selectedFriend = friends.first { it.id == resolved }
            chatReturnScreen = AppScreen.HOME
            screen = AppScreen.CHAT
        }
    }

    fun completeAuthentication(account: AuthAccount) {
        if (store.activateAccount(account.uid)) {
            if (!restartForActiveProfile(context)) {
                authRepository.signOut()
                authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
            }
            return
        }
        if (!canBindLocalProfile(account.uid)) {
            authRepository.signOut()
            authMode = AuthMode.SIGN_IN
            authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
            return
        }
        store.bindAuthenticationAccount(account.uid)
        store.linkFirebaseAccount(account.uid)
        store.markAuthenticationRequired()
        email = account.email.ifBlank { email }
        if (!store.hasLocalProfile()) name = account.displayName.ifBlank { name }
        authMode = AuthMode.SIGN_IN
        authRequestState = AuthRequestState.Idle
        screen = authenticationStartScreen(
            hasSignedInUser = true,
            hasEligibleLocalProfile = store.hasLocalProfile(),
            authenticationRequired = true,
            signedInUserId = account.uid,
            localAccountId = store.authenticationAccountId().ifBlank { store.firebaseAccountId() }
        )
    }

    fun authenticate(action: suspend () -> AuthAccount, sendVerificationEmail: Boolean = false) {
        if (authRequestState is AuthRequestState.Loading) return
        scope.launch {
            authRequestState = AuthRequestState.Loading
            try {
                val account = action()
                if (account.needsEmailVerification) {
                    email = account.email
                    authMode = AuthMode.VERIFY_EMAIL
                    if (sendVerificationEmail) authRepository.sendEmailVerification()
                    authRequestState = AuthRequestState.Success(
                        when {
                            sendVerificationEmail && language == AppLanguage.BANGLA -> "যাচাইকরণ ইমেইল পাঠানো হয়েছে। লিংক খুলে এখানে ফিরে আসুন।"
                            sendVerificationEmail && language == AppLanguage.HINDI -> "सत्यापन ईमेल भेजा गया। लिंक खोलें, फिर यहाँ लौटें।"
                            sendVerificationEmail -> "Verification email sent. Open the link, then return here."
                            language == AppLanguage.BANGLA -> "সাইন ইন শেষ করতে ইমেইল যাচাই করুন।"
                            language == AppLanguage.HINDI -> "साइन इन पूरा करने के लिए अपना ईमेल सत्यापित करें।"
                            else -> "Verify your email to finish signing in."
                        }
                    )
                    return@launch
                }
                completeAuthentication(account)
            } catch (error: CancellationException) {
                authRequestState = AuthRequestState.Idle
                throw error
            } catch (error: Exception) {
                authRequestState = AuthRequestState.Error(authenticationErrorText(language, error))
            }
        }
    }

    fun resendVerificationEmail() {
        if (authRequestState is AuthRequestState.Loading) return
        scope.launch {
            authRequestState = AuthRequestState.Loading
            try {
                authRepository.sendEmailVerification()
                authRequestState = AuthRequestState.Success(
                    LocalizedText.EMAIL_VERIFICATION_SENT_AGAIN.resolve(language)
                )
            } catch (error: CancellationException) {
                authRequestState = AuthRequestState.Idle
                throw error
            } catch (error: Exception) {
                authRequestState = AuthRequestState.Error(authenticationErrorText(language, error))
            }
        }
    }

    fun checkEmailVerification() {
        if (authRequestState is AuthRequestState.Loading) return
        scope.launch {
            authRequestState = AuthRequestState.Loading
            try {
                val account = authRepository.reloadCurrentAccount()
                if (account.needsEmailVerification) {
                    authRequestState = AuthRequestState.Error(
                        LocalizedText.EMAIL_NOT_VERIFIED.resolve(language)
                    )
                } else {
                    completeAuthentication(account)
                }
            } catch (error: CancellationException) {
                authRequestState = AuthRequestState.Idle
                throw error
            } catch (error: Exception) {
                authRequestState = AuthRequestState.Error(authenticationErrorText(language, error))
            }
        }
    }

    fun sendPasswordReset(resetEmail: String) {
        if (authRequestState is AuthRequestState.Loading) return
        scope.launch {
            authRequestState = AuthRequestState.Loading
            try {
                authRepository.sendPasswordReset(resetEmail)
                authRequestState = AuthRequestState.Success(
                    LocalizedText.PASSWORD_RESET_IF_EXISTS.resolve(language)
                )
            } catch (error: CancellationException) {
                authRequestState = AuthRequestState.Idle
                throw error
            } catch (error: Exception) {
                authRequestState = AuthRequestState.Error(authenticationErrorText(language, error))
            }
        }
    }

    LaunchedEffect(openFriendRequest?.nonce) {
        if (screen in setOf(AppScreen.SPLASH, AppScreen.LANGUAGE_SETUP)) return@LaunchedEffect
        openRequestedFriend(openFriendRequest?.friendId)
    }
    LaunchedEffect(screen, authRepository.currentAccount?.uid, authRepository.currentAccount?.emailVerified) {
        val currentAccount = authRepository.currentAccount
        if (currentAccount?.needsEmailVerification == true && screen !in setOf(AppScreen.SPLASH, AppScreen.LANGUAGE_SETUP)) {
            if (authMode != AuthMode.VERIFY_EMAIL) {
                email = currentAccount.email
                authMode = AuthMode.VERIFY_EMAIL
                authRequestState = AuthRequestState.Success(
                    LocalizedText.VERIFY_EMAIL_TO_FINISH_SIGN_IN.resolve(language)
                )
            }
            if (screen != AppScreen.AUTH) {
                selectedFriend = null
                screen = AppScreen.AUTH
            }
            return@LaunchedEffect
        }
        if (screen !in setOf(AppScreen.HOME, AppScreen.SYSTEM_FRIEND_PICKER, AppScreen.CHAT, AppScreen.PEOPLE, AppScreen.PEOPLE_CHAT, AppScreen.CIRCLE_GROUP_CHAT, AppScreen.CIRCLE_DIRECT_CHAT, AppScreen.CIRCLE_DIRECT_CHAT, AppScreen.GAMES, AppScreen.KNOWLEDGE) || hasLocalAccountAccess()) return@LaunchedEffect
        val currentAccountId = currentAccount?.uid
        if (!currentAccountId.isNullOrBlank() && storedAccountIds().any { it != currentAccountId }) {
            if (store.activateAccount(currentAccountId)) {
                if (!restartForActiveProfile(context)) {
                    authRepository.signOut()
                    authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
                }
            } else {
                authRepository.signOut()
                authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
            }
            return@LaunchedEffect
        }
        selectedFriend = null
        screen = AppScreen.AUTH
    }

    fun minimizeApp() {
        (context as? Activity)?.moveTaskToBack(true)
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val targetFriendId = bubbleFriendId
        if (Settings.canDrawOverlays(context)
            && exploreEnabled
            && superSecureSessionAllowsAi()
            && !targetFriendId.isNullOrBlank()
            && store.loadFriends().any { it.id == targetFriendId }
        ) {
            context.startForegroundService(
                Intent(context, FloatingChatService::class.java)
                    .putExtra(FloatingChatService.EXTRA_FRIEND_ID, targetFriendId)
            )
            if (closeAfterOverlayPermission) minimizeApp()
        } else if (targetFriendId.isNullOrBlank() || store.loadFriends().none { it.id == targetFriendId }) {
            settingsNotice = LocalizedText.ADD_FRIEND_FIRST.resolve(language)
        }
        closeAfterOverlayPermission = false
    }

    fun registerCircleMessageToken(uid: String) {
        scope.launch {
            try {
                PeopleRepository(context).peopleMessageMessagingToken(uid)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                settingsNotice = peopleFailureMessage(
                    error,
                    language,
                    "Could not enable Circle message notifications on this device."
                )
            }
        }
    }

    fun circleNotificationPermissionDeniedMessage(): String =
        LocalizedText.NOTIFICATION_PERMISSION_DENIED.resolve(language)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val wasCircleNotificationRequest = pendingCircleNotificationPermission
        if (wasCircleNotificationRequest) {
            pendingCircleNotificationPermission = false
            store.setPeopleMessageNotificationPrompted()
            if (granted && ReplyNotifier.canNotify(context) && activeFirebaseUid.isNotBlank()) {
                store.setPeopleMessageNotificationsEnabled(true)
                registerCircleMessageToken(activeFirebaseUid)
            } else {
                store.setPeopleMessageNotificationsEnabled(false)
                settingsNotice = circleNotificationPermissionDeniedMessage()
            }
        }
        if (!granted && !wasCircleNotificationRequest) {
            settingsNotice = LocalizedText.DOST_NOTIFICATIONS_DISABLED.resolve(language)
        }
    }
    val circleNotificationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        pendingCircleNotificationPermission = false
        store.setPeopleMessageNotificationPrompted()
        if (ReplyNotifier.canNotify(context) && activeFirebaseUid.isNotBlank()) {
            store.setPeopleMessageNotificationsEnabled(true)
            registerCircleMessageToken(activeFirebaseUid)
        } else {
            store.setPeopleMessageNotificationsEnabled(false)
            settingsNotice = circleNotificationPermissionDeniedMessage()
        }
    }
    fun requestCircleMessageNotifications() {
        showCircleNotificationRationale = false
        store.setPeopleMessageNotificationPrompted()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pendingCircleNotificationPermission = true
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else if (!ReplyNotifier.canNotify(context)) {
            pendingCircleNotificationPermission = true
            circleNotificationSettingsLauncher.launch(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        } else {
            store.setPeopleMessageNotificationsEnabled(true)
            if (activeFirebaseUid.isNotBlank()) registerCircleMessageToken(activeFirebaseUid)
        }
    }
    LaunchedEffect(activeFirebaseUid) {
        if (activeFirebaseUid.isBlank()
            || !store.peopleMessageNotificationsEnabled()
        ) {
            return@LaunchedEffect
        }
        if (ReplyNotifier.canNotify(context)) {
            store.setPeopleMessageNotificationPrompted()
            registerCircleMessageToken(activeFirebaseUid)
        } else if (!store.peopleMessageNotificationPrompted()) {
            showCircleNotificationRationale = true
        }
    }
    val relationshipUpdates = ConversationManager.relationshipUpdates.collectAsState().value
    LaunchedEffect(relationshipUpdates) {
        if (relationshipUpdates.isEmpty()) return@LaunchedEffect
        val storedFriends = store.loadFriends()
        relationshipUpdates.keys.forEach { friendId ->
            val stored = storedFriends.firstOrNull { it.id == friendId } ?: return@forEach
            val index = friends.indexOfFirst { it.id == friendId }
            if (index >= 0) friends[index] = stored
            if (selectedFriend?.id == friendId) selectedFriend = stored
        }
    }
    LaunchedEffect(screen) {
        if (screen == AppScreen.HOME && proactiveEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && (activeFirebaseUid.isBlank() || !store.peopleMessageNotificationsEnabled())
        ) {
            ReplyNotifier.ensureChannel(context)
            if (!ReplyNotifier.canNotify(context)) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    fun requestFloatingChat(friendId: String? = null, closeApp: Boolean = false) {
        val targetFriendId = friendId ?: selectedFriend?.id ?: friends.firstOrNull()?.id
        if (!exploreEnabled || !superSecureSessionAllowsAi()) return
        if (targetFriendId.isNullOrBlank() || friends.none { it.id == targetFriendId }) {
            settingsNotice = LocalizedText.ADD_FRIEND_FIRST.resolve(language)
            return
        }
        bubbleFriendId = targetFriendId
        if (!Settings.canDrawOverlays(context)) {
            closeAfterOverlayPermission = closeApp
            overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
        } else {
            val serviceIntent = Intent(context, FloatingChatService::class.java)
                .putExtra(FloatingChatService.EXTRA_FRIEND_ID, targetFriendId)
            context.startForegroundService(serviceIntent)
            if (closeApp) minimizeApp()
        }
    }



    fun startProfileGeneration(friendId: String) {
        if (!exploreRequestAllowed(exploreEnabled)) return
        val friend = friends.firstOrNull { it.id == friendId } ?: return
        if (!friend.profilePending || friendId in generatingProfileIds) return
        val requestLanguage = language
        profileErrors = profileErrors - friendId
        generatingProfileIds = generatingProfileIds + friendId
        scope.launch {
            try {
                val firebaseIdToken = try {
                    authRepository.currentIdToken()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    ""
                }
                val profile = OpenRouterClient(
                    requestAllowed = { store.exploreEnabled() },
                    authTokenProvider = { authRepository.currentIdToken() }
                ).generateFriendProfile(
                    store.openRouterApiKey(), store.aiModel(), friend.name, friend.age, friend.gender,
                    friend.personality, requestLanguage, firebaseIdToken,
                    friendId = friend.id,
                    installationId = store.installationId()
                )
                val index = friends.indexOfFirst { it.id == friendId }
                if (index >= 0 && friends[index].profilePending) {
                    val updated = store.updateFriend(friendId) { current ->
                        current.withGeneratedProfile(profile)
                    } ?: return@launch
                    friends[index] = updated
                    if (selectedFriend?.id == friendId) selectedFriend = updated
                    ConversationWorkScheduler.scheduleMorningGreeting(context, updated, requestLanguage)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                profileErrors = profileErrors + (friendId to profileFailureText(requestLanguage, error.message))
            } finally {
                generatingProfileIds = generatingProfileIds - friendId
            }
        }
    }

    fun continueWithBasicProfile(friendId: String) {
        val index = friends.indexOfFirst { it.id == friendId }
        if (!exploreRequestAllowed(exploreEnabled) || index < 0
            || !friends[index].profilePending || friendId in generatingProfileIds
        ) return
        generatingProfileIds = generatingProfileIds + friendId
        scope.launch {
            try {
                systemFriendClient.updateFriendRegistration(friendId, "custom", add = true)
                val currentIndex = friends.indexOfFirst { it.id == friendId }
                if (currentIndex < 0 || !friends[currentIndex].profilePending) return@launch
                val updated = store.updateFriend(friendId) { current ->
                    current.copy(profilePending = false)
                } ?: return@launch
                friends[currentIndex] = updated
                if (selectedFriend?.id == friendId) selectedFriend = updated
                profileErrors = profileErrors - friendId
                ConversationWorkScheduler.scheduleMorningGreeting(context, updated, language)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                profileErrors = profileErrors + (friendId to profileFailureText(language, error.message))
            } finally {
                generatingProfileIds = generatingProfileIds - friendId
            }
        }
    }

    fun addFriendWithProfile(friend: Friend) {
        if (!exploreRequestAllowed(exploreEnabled)) return
        val safeFriend = friend.withLoveMeterGated(store.userAge())
        if (!isPremium && friends.count { it.catalogId.isBlank() } >= MAX_CUSTOM_FRIENDS) return
        val pending = safeFriend.copy(profilePending = true)
        friends.add(pending)
        store.saveFriends(friends)
        startProfileGeneration(pending.id)
    }

    LaunchedEffect(exploreEnabled) {
        if (exploreRequestAllowed(exploreEnabled)) {
            friends.filter { it.profilePending }.forEach { startProfileGeneration(it.id) }
        }
    }

    fun removeFriendPermanently(friend: Friend) {
        if (!friends.remove(friend)) return
        if (exploreEnabled) {
            scope.launch {
                runCatching {
                    systemFriendClient.updateFriendRegistration(
                        if (friend.catalogId.isBlank()) friend.id else friend.catalogId,
                        if (friend.catalogId.isBlank()) "custom" else "catalog",
                        add = false
                    )
                }
            }
        }
        store.saveFriends(friends)
        ConversationWorkScheduler.cancelAllForFriend(context, friend.id)
        ReplyNotifier.cancelReply(context, friend.id)
        ConversationManager.removeFriend(friend.id)
        store.deleteFriendData(friend)
        pinnedConversationIds = store.pinnedConversationIds()
        mutedConversationIds = store.mutedConversationIds()
        archivedConversationIds = store.archivedConversationIds()
        generatingProfileIds = generatingProfileIds - friend.id
        profileErrors = profileErrors - friend.id
        if (recentlyAddedSystemFriend?.id == friend.id) recentlyAddedSystemFriend = null
    }

    suspend fun addSystemFriend(friend: Friend): Friend? {
        if (!exploreRequestAllowed(exploreEnabled) || friend.catalogId.isBlank()
            || (!isPremium && friends.count { it.catalogId.isNotBlank() } >= MAX_SYSTEM_FRIENDS)
            || friends.any { it.catalogId == friend.catalogId }
        ) return null
        val addedFriend = friend.copy(id = java.util.UUID.randomUUID().toString()).withLoveMeterGated(store.userAge())
        systemFriendClient.updateFriendRegistration(addedFriend.catalogId, "catalog", add = true)
        friends.add(addedFriend)
        store.saveFriends(friends)
        ConversationWorkScheduler.scheduleMorningGreeting(context, addedFriend, language)
        return addedFriend
    }

    fun loadSystemFriendCatalog() {
        if (!exploreRequestAllowed(exploreEnabled)) return
        systemFriendCatalogLoading = true
        systemFriendCatalogError = null
        systemFriendAddError = null
        scope.launch {
            try {
                systemFriendCatalog = systemFriendClient.getCatalog(chatLanguage)
            } catch (_: java.io.IOException) {
                systemFriendCatalogError = LocalizedText.LOAD_FRIENDS_FAILED.resolve(language)
            } catch (_: org.json.JSONException) {
                systemFriendCatalogError = LocalizedText.INVALID_FRIEND_CATALOG.resolve(language)
            } finally {
                systemFriendCatalogLoading = false
            }
        }
    }

    fun addCatalogFriend(listing: SystemFriendListing) {
        if (!exploreRequestAllowed(exploreEnabled)) return
        val addedCatalogIds = friends.mapNotNull { it.catalogId.takeIf(String::isNotBlank) }.toSet()
        if (addingSystemFriendId != null || listing.id in addedCatalogIds
            || (!isPremium && friends.count { it.catalogId.isNotBlank() } >= MAX_SYSTEM_FRIENDS)
        ) return
        addingSystemFriendId = listing.id
        systemFriendAddError = null
        scope.launch {
            try {
                val profile = systemFriendClient.getProfile(listing.id, chatLanguage)
                val friendWithCachedPhoto = systemFriendClient.savePhotoForOfflineUse(context, profile)
                val addedFriend = addSystemFriend(friendWithCachedPhoto)
                if (addedFriend != null) {
                    recentlyAddedSystemFriend = addedFriend
                    selectedMainTab = MainTab.CHATS
                    homeInboxFilter = HomeInboxFilter.ALL
                    homeInboxSearchQuery = ""
                    screen = AppScreen.HOME
                }
            } catch (_: java.io.IOException) {
                systemFriendAddError = LocalizedText.ADD_SYSTEM_FRIEND_FAILED.resolve(language)
            } catch (_: org.json.JSONException) {
                systemFriendAddError = LocalizedText.INVALID_SYSTEM_FRIEND.resolve(language)
            } finally {
                addingSystemFriendId = null
            }
        }
    }

    fun openFriendProfile(friend: Friend, returnTo: AppScreen) {
        selectedFriend = friend
        friendProfileReturnScreen = returnTo
        screen = AppScreen.FRIEND_PROFILE
    }

    fun updateFriendTimeZone(friend: Friend, timeZoneId: String) {
        val updated = store.updateFriend(friend.id) { current ->
            current.copy(timeZoneId = validZoneId(timeZoneId).id)
        } ?: return
        val index = friends.indexOfFirst { it.id == friend.id }
        if (index >= 0) friends[index] = updated
        selectedFriend = updated
        ConversationManager.refreshBusyReply(updated)
        ConversationWorkScheduler.scheduleMorningGreeting(context, updated, language)
    }

    fun updateFriendSchedule(friend: Friend, blocks: List<RoutineBlock>, behavior: BusyReplyBehavior, delayMinutes: Int) {
        val primaryBlock = blocks.firstOrNull() ?: return
        val updated = store.updateFriend(friend.id) { current ->
            current.copy(
                routineBlocks = blocks,
                busyReplyBehavior = behavior,
                busyReplyDelayMinutes = delayMinutes.coerceIn(0, 120),
                busyStartHour = primaryBlock.startMinute / 60,
                busyDurationHours = (primaryBlock.durationMinutes / 60).coerceIn(4, 8),
                busyReason = primaryBlock.reason
            )
        } ?: return
        val index = friends.indexOfFirst { it.id == friend.id }
        if (index >= 0) friends[index] = updated
        selectedFriend = updated
        ConversationManager.refreshBusyReply(updated)
        ConversationWorkScheduler.scheduleMorningGreeting(context, updated, language)
    }

    androidx.compose.animation.AnimatedContent(
        targetState = screen,
        label = "pageTransition",
        transitionSpec = {
            val order = listOf(AppScreen.LANGUAGE_SETUP, AppScreen.SPLASH, AppScreen.AUTH, AppScreen.REGISTER, AppScreen.HOME, AppScreen.FRIEND_PROFILE, AppScreen.SETTINGS, AppScreen.PREMIUM, AppScreen.SYSTEM_FRIEND_PICKER, AppScreen.CHAT, AppScreen.GAMES, AppScreen.KNOWLEDGE)
            val forward = order.indexOf(targetState) >= order.indexOf(initialState)
            val slideIn = slideInHorizontally(animationSpec = tween(300)) { if (forward) it else -it }
            val slideOut = slideOutHorizontally(animationSpec = tween(300)) { if (forward) -it else it }
            slideIn.togetherWith(slideOut)
        }
    ) { currentScreen ->
    when (currentScreen) {
        AppScreen.LANGUAGE_SETUP -> LanguageSetupScreen(
            appLanguage = language,
            chatLanguage = chatLanguage,
            onAppLanguageChange = { language = it },
            onChatLanguageChange = { chatLanguage = it },
            onContinue = {
                store.saveLanguage(language)
                store.saveChatLanguage(chatLanguage)
                store.completeLanguageSetup()
                screen = AppScreen.SPLASH
            }
        )
        AppScreen.SPLASH -> DostSplashScreen(language, chatLanguage, onFinished = finishSplash@{
            var currentAccount = authRepository.currentAccount
            if (currentAccount?.needsEmailVerification == true) {
                email = currentAccount.email
                authMode = AuthMode.VERIFY_EMAIL
                authRequestState = AuthRequestState.Success(
                    LocalizedText.VERIFY_EMAIL_TO_FINISH_SIGN_IN.resolve(language)
                )
                screen = AppScreen.AUTH
            } else {
                if (currentAccount != null) {
                    if (!canBindLocalProfile(currentAccount.uid)) {
                        if (store.activateAccount(currentAccount.uid)) {
                            if (!restartForActiveProfile(context)) {
                                store.markAuthenticationRequired()
                                authRepository.signOut()
                                currentAccount = null
                                authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
                            } else {
                                return@finishSplash
                            }
                        } else {
                            store.markAuthenticationRequired()
                            authRepository.signOut()
                            currentAccount = null
                            authRequestState = AuthRequestState.Error(authenticationAccountMismatchText(language))
                        }
                    } else {
                        store.bindAuthenticationAccount(currentAccount.uid)
                        store.linkFirebaseAccount(currentAccount.uid)
                        store.markAuthenticationRequired()
                        email = currentAccount.email.ifBlank { email }
                        if (!store.hasLocalProfile()) name = currentAccount.displayName.ifBlank { name }
                    }
                }
                val destination = authenticationStartScreen(
                    hasSignedInUser = currentAccount != null,
                    hasEligibleLocalProfile = store.hasLocalProfile(),
                    authenticationRequired = store.authenticationRequired(),
                    signedInUserId = currentAccount?.uid,
                    localAccountId = store.authenticationAccountId().ifBlank { store.firebaseAccountId() }
                )
                val requestedId = openFriendRequests.value?.friendId
                val resolved = ChatLaunch.friendToOpen(destination == AppScreen.HOME, requestedId, friends.map { it.id }.toSet())
                if (resolved != null) {
                    screen = destination
                    withModeDisclosure(PrivacyMode.EXPLORE) {
                        selectedFriend = friends.first { it.id == resolved }
                        chatReturnScreen = AppScreen.HOME
                        screen = AppScreen.CHAT
                    }
                } else {
                    screen = destination
                }
            }
        })
        AppScreen.AUTH -> AuthScreen(
            language = language,
            initialEmail = email,
            mode = authMode,
            onModeChange = { authMode = it },
            requestState = authRequestState,
            emailSignInEnabled = authRepository.emailSignInEnabled,
            googleSignInEnabled = authRepository.googleSignInEnabled,
            onSignIn = { authEmail, password ->
                authenticate({ authRepository.signIn(authEmail, password) })
            },
            onCreateAccount = { authEmail, password ->
                authenticate({ authRepository.createAccount(authEmail, password) }, sendVerificationEmail = true)
            },
            onPasswordReset = ::sendPasswordReset,
            onResendVerification = ::resendVerificationEmail,
            onCheckVerification = ::checkEmailVerification,
            onGoogleSignIn = {
                val activity = context.activityOrNull()
                if (activity == null) {
                    authRequestState = AuthRequestState.Error(
                        LocalizedText.GOOGLE_SIGN_IN_UNAVAILABLE.resolve(language)
                    )
                } else {
                    authenticate({ authRepository.signInWithGoogle(activity) })
                }
            }
        )
        AppScreen.REGISTER -> RegisterScreen(
            language = language,
            name = name,
            email = email,
            gender = gender,
            onNameChange = { name = it },
            onEmailChange = { email = it },
            onGenderChange = { gender = it },
            onFinish = finish@{
                val registrationAge = store.userAge().ifBlank { age }.trim()
                if (name.isBlank() || email.isBlank() || gender.isBlank()
                    || authRequestState == AuthRequestState.Loading) return@finish
                scope.launch {
                    authRequestState = AuthRequestState.Loading
                    try {
                        store.saveUserProfile(name, email, registrationAge, gender, authRepository.currentAccount?.uid)
                        authRequestState = AuthRequestState.Idle
                        screen = AppScreen.HOME
                    } catch (error: CancellationException) {
                        authRequestState = AuthRequestState.Idle
                        throw error
                    } catch (error: Exception) {
                        authRequestState = AuthRequestState.Error(
                            error.message?.take(160) ?: "Could not save your age cohort."
                        )
                    }
                }
            },
            onBack = { screen = AppScreen.AUTH },
            emailEditable = false,
            requestMessage = (authRequestState as? AuthRequestState.Error)?.message,
            loading = authRequestState == AuthRequestState.Loading
        )
        AppScreen.HOME -> if (hasLocalAccountAccess()) MainNavigationScaffold(
            language = language,
            selectedTab = mainNavigationSelectedTab(selectedMainTab, exploreEnabled),
            exploreEnabled = exploreEnabled,
            onSelectTab = { if (exploreEnabled || it != MainTab.DISCOVER) selectedMainTab = it }
        ) {
            when (selectedMainTab) {
                MainTab.CHATS -> {
                val circleDirectItems = remember(activeFirebaseUid, homeCircleDirectChats, homeCircleContacts) {
                    buildCircleHomeDirectItems(activeFirebaseUid, homeCircleDirectChats, homeCircleContacts)
                }
                val circlePeerCards = rememberCirclePeerCards(activeFirebaseUid, circleDirectItems.map { it.peerUid })
                val circleFallback = circlePeerFallbackLabel(language)
                HomeScreen(
                    language = language,
                    exploreEnabled = exploreEnabled,
                    onManageModes = {
                        settingsReturnScreen = AppScreen.HOME
                        screen = AppScreen.SETTINGS
                    },
                    showFriendCount = showFriendCount,
                    isPremium = isPremium,
                    userName = name.ifBlank { store.userName().ifBlank { "Friend" } },
                    friends = if (exploreEnabled) friends else emptyList(),
                    peopleConversations = emptyList(),
                    circleGroups = peopleInboxGroups,
                    pinnedConversationIds = pinnedConversationIds,
                    mutedConversationIds = mutedConversationIds,
                    archivedConversationIds = archivedConversationIds,
                    peopleInboxLoading = peopleInboxLoading,
                    peopleInboxError = peopleInboxError,
                    circleContactsComingSoon = false,
                    searchQuery = homeInboxSearchQuery,
                    onSearchQueryChange = { homeInboxSearchQuery = it },
                    selectedFilter = homeInboxFilter,
                    onSelectedFilterChange = { homeInboxFilter = it },
                    recentlyAddedSystemFriend = recentlyAddedSystemFriend,
                    onDismissRecentlyAddedSystemFriend = { recentlyAddedSystemFriend = null },
                    onUndoSystemFriend = ::removeFriendPermanently,
                    listState = homeListState,
                    onBrowseSystemFriends = {
                        if (exploreEnabled) selectedMainTab = MainTab.DISCOVER
                    },
                    onOpenPeople = {
                        if (BuildConfig.DOST_PEOPLE_ENABLED) {
                            peopleReturnMainTab = MainTab.CHATS
                            peopleCircleMode = true
                            screen = AppScreen.PEOPLE
                        }
                    },
                    onRetryPeopleInbox = {
                        scope.launch {
                            try {
                                circleCohort = authRepository.currentCircleAgeCohort(forceRefresh = true)
                                circleCohortRefreshKey++
                                peopleInboxRefreshKey++
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                peopleInboxError = peopleFailureMessage(
                                    error,
                                    language,
                                    "Could not refresh Circle access. Check your connection and try again."
                                )
                            }
                        }
                    },
                    onOpenPeopleConversation = { conversation ->
                        withAdultEligibility {
                            selectedPeopleConversation = conversation
                            peopleChatReturnScreen = AppScreen.HOME
                            screen = AppScreen.PEOPLE_CHAT
                        }
                    },
                    onOpenCircleGroup = { group ->
                        selectedCircleGroup = group
                        circleGroupReturnScreen = AppScreen.HOME
                        peopleCircleMode = true
                        screen = AppScreen.CIRCLE_GROUP_CHAT
                    },
                    onOpenGames = {
                        gameReturnScreen = AppScreen.HOME
                        screen = AppScreen.GAMES
                    },
                    onOpenDiscover = { if (exploreEnabled) selectedMainTab = MainTab.DISCOVER },
                    onOpenFriendProfile = { if (exploreEnabled) openFriendProfile(it, AppScreen.HOME) },
                    onDeleteFriend = ::removeFriendPermanently,
                    onToggleFavorite = { friend ->
                        val updated = store.updateFriend(friend.id) { it.copy(favorite = !it.favorite) }
                        val index = friends.indexOfFirst { it.id == friend.id }
                        if (updated != null && index >= 0) friends[index] = updated
                    },
                    onToggleConversationPinned = ::toggleConversationPinned,
                    onToggleConversationMuted = ::toggleConversationMuted,
                    onToggleConversationArchived = ::toggleConversationArchived,
                    onOpenChat = { friend ->
                        if (!exploreEnabled) return@HomeScreen
                        withModeDisclosure(PrivacyMode.EXPLORE) {
                            recentlyAddedSystemFriend = null
                            chatReturnScreen = AppScreen.HOME
                            selectedFriend = friend
                            screen = AppScreen.CHAT
                        }
                    },
                    generatingProfileIds = generatingProfileIds,
                    profileFailedIds = profileErrors.keys,
                    peopleEnabled = BuildConfig.DOST_PEOPLE_ENABLED && circleCohortReady,
                    showExplorePlus = canUseExplorePlus,
                    onOpenPremium = ::openExplorePlus,
                    circleOnly = true,
                    circleDirectItems = circleDirectItems,
                    circleDirectTitles = circleDirectItems.associate { it.peerUid to circlePeerLabel(circlePeerCards[it.peerUid], circleFallback) },
                    onOpenCircleDirect = { item ->
                        fun openDirect(chat: CircleDirectChat) {
                            selectedCircleDirectChat = chat
                            circleDirectReturnScreen = AppScreen.HOME
                            peopleCircleMode = true
                            screen = AppScreen.CIRCLE_DIRECT_CHAT
                        }
                        if (item.hasChat) {
                            openDirect(item.toDirectChat())
                        } else {
                            // A contact without a chat yet: create the chat first, like the Contacts screen does.
                            scope.launch {
                                try {
                                    openDirect(PeopleRepository(context).openCircleDirectChat(activeFirebaseUid, item.peerUid))
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    Toast.makeText(
                                        context,
                                        peopleFailureMessage(error, language, socialLabel(language, "Could not open that chat.", "চ্যাট খোলা যায়নি।", "चैट नहीं खुल सकी।")),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                )
                }
                MainTab.DISCOVER -> if (exploreEnabled) DiscoverHomeScreen(
                    language = language,
                    peopleEnabled = canUsePeopleDiscovery,
                    onOpenAiFriends = {
                        withModeDisclosure(PrivacyMode.EXPLORE) {
                            screen = AppScreen.SYSTEM_FRIEND_PICKER
                            loadSystemFriendCatalog()
                        }
                    },
                    onOpenPeople = {
                        if (canUsePeopleDiscovery) {
                            peopleReturnMainTab = MainTab.DISCOVER
                            peopleCircleMode = false
                            withModeDisclosure(PrivacyMode.EXPLORE) {
                                screen = AppScreen.PEOPLE
                            }
                        }
                    }
                ) else Unit
                MainTab.POSTS -> PostsScreen(
                    language = language,
                    uid = activeFirebaseUid,
                    timeZoneId = userTimeZoneId
                )
                MainTab.PROFILE -> ProfileHomeScreen(
                    language = language,
                    userName = name.ifBlank { store.userName().ifBlank { "Friend" } },
                    email = authRepository.currentAccount?.email.orEmpty(),
                    superSecureEnabled = BuildConfig.DOST_SUPER_SECURE_ENABLED && shieldEnabled,
                    onOpenSuperSecure = ::openSuperSecure,
                    onOpenSettings = {
                        settingsReturnScreen = AppScreen.HOME
                        screen = AppScreen.SETTINGS
                    }
                )
            }
        }
        AppScreen.SETTINGS -> if (hasLocalAccountAccess()) SettingsScreen(
            language = language,
            chatLanguage = chatLanguage,
            selectedTheme = selectedTheme,
            exploreAvailable = BuildConfig.DOST_EXPLORE_ENABLED,
            exploreEnabled = exploreEnabled,
            exploreDisclosureAccepted = store.exploreDisclosureAccepted(),
            showExplorePlus = canUseExplorePlus,
            showFriendCount = showFriendCount,
            friends = friends,
            userTimeZoneId = userTimeZoneId,
            signedInEmail = authRepository.currentAccount?.email,
            installationId = store.installationId(),
            openRouterApiKey = openRouterApiKey,
            aiModel = aiModel,
            anonymousTelemetryEnabled = anonymousTelemetryEnabled,
            aiNotificationPreviewsEnabled = aiNotificationPreviewsEnabled,
            proactiveEnabled = proactiveEnabled,
            proactiveCadenceMinutes = proactiveCadenceMinutes,
            automaticFollowUpMinutes = automaticFollowUpMinutes,
            quietHoursStartMinute = quietHoursStartMinute,
            quietHoursEndMinute = quietHoursEndMinute,
            settingsNotice = settingsNotice,
            shieldEnabled = BuildConfig.DOST_SUPER_SECURE_ENABLED && shieldEnabled,
            onBack = { screen = settingsReturnScreen },
            onOpenPremium = ::openExplorePlus,
            onExploreEnabledChange = {
                if (BuildConfig.DOST_EXPLORE_ENABLED) {
                    exploreEnabled = it
                    store.setExploreEnabled(it)
                    if (!it) {
                        selectedMainTab = MainTab.CHATS
                        if (screen in setOf(
                                AppScreen.CHAT, AppScreen.SYSTEM_FRIEND_PICKER, AppScreen.FRIEND_PROFILE
                            ) || (screen in setOf(
                                AppScreen.PEOPLE, AppScreen.PEOPLE_CHAT, AppScreen.CIRCLE_GROUP_CHAT
                            ) && !peopleCircleMode)
                        ) screen = AppScreen.HOME
                        friends.forEach { friend ->
                            ConversationWorkScheduler.cancelAllForFriend(context, friend.id)
                            ReplyNotifier.cancelReply(context, friend.id)
                        }
                    }
                    ConversationManager.refreshProactiveWork()
                }
            },
            onExploreDisclosureAccepted = store::setExploreDisclosureAccepted,
            onOpenShield = ::openSuperSecure,
            onOpenShieldPlans = ::openShieldPlans,
            onDeleteFriend = ::removeFriendPermanently,
            onLanguageChange = {
                language = it
                store.saveLanguage(it)
                if (!store.hasCustomChatLanguage()) chatLanguage = it
                ConversationManager.refreshProactiveWork()
            },
            onChatLanguageChange = {
                chatLanguage = it
                store.saveChatLanguage(it)
            },
            onThemeChange = appViewModel::setThemePreset,
            onShowFriendCountChange = {
                showFriendCount = it
                store.setShowFriendCount(it)
            },
            onUserTimeZoneChange = {
                userTimeZoneId = it
                store.saveUserTimeZoneId(it)
                ConversationManager.refreshProactiveWork()
            },
            onAnonymousTelemetryChange = {
                store.setAnonymousTelemetryEnabled(it)
                anonymousTelemetryEnabled = it
            },
            onAiNotificationPreviewsChange = {
                store.setAiNotificationPreviewsEnabled(it)
                aiNotificationPreviewsEnabled = it
                if (!it) friends.forEach { friend -> ReplyNotifier.cancelReply(context, friend.id) }
            },
            onProactiveEnabledChange = {
                store.setProactiveEnabled(it)
                proactiveEnabled = it
                ConversationManager.refreshProactiveWork()
                if (!it) {
                    scope.launch {
                        AnonymousTelemetry.record(
                            store.anonymousTelemetryEnabled(),
                            AnonymousTelemetryEvent.PROACTIVE_MESSAGES_DISABLED
                        )
                    }
                } else if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    ReplyNotifier.ensureChannel(context)
                    notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onOpenNotificationSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            },
            onProactiveCadenceChange = {
                store.setProactiveCadenceMinutes(it)
                proactiveCadenceMinutes = it
                ConversationManager.refreshProactiveWork()
            },
            onAutomaticFollowUpChange = {
                store.setAutomaticFollowUpMinutes(it)
                automaticFollowUpMinutes = it
            },
            onQuietHoursChange = { start, end ->
                store.setQuietHours(start, end)
                quietHoursStartMinute = start
                quietHoursEndMinute = end
                ConversationManager.refreshProactiveWork()
            },
            onAiSettingsSave = { apiKey, model ->
                openRouterApiKey = apiKey
                aiModel = model
                store.saveOpenRouterApiKey(apiKey)
                store.saveAiModel(model)
            },
            onKnowledge = { knowledgeReturnScreen = AppScreen.SETTINGS; knowledgeFriendFilter = null; screen = AppScreen.KNOWLEDGE },
            onDeleteAccount = {
                scope.launch {
                    val accountId = authRepository.currentAccount?.uid
                    if (accountId.isNullOrBlank()) {
                        settingsNotice = "Sign in again before deleting your account."
                        return@launch
                    }
                    settingsNotice = "Deleting account…"
                    var accountDeleted = false
                    try {
                        val idToken = authRepository.currentIdToken()
                        // Delete the account on the server first. The installation archive is removed only
                        // after the server confirms, so a failed or unavailable endpoint never leaves the
                        // user with an account but without their conversation history.
                        AccountDeletionClient().deleteAccount(idToken)
                        accountDeleted = true
                        runCatching {
                            OpenRouterClient().deleteServerArchiveForAccountDeletion(store.installationId())
                        }
                        store.deleteCurrentAccountData(accountId)
                        authRepository.signOut()
                        selectedFriend = null
                        authMode = AuthMode.SIGN_IN
                        authRequestState = AuthRequestState.Idle
                        screen = AppScreen.AUTH
                        restartForActiveProfile(context)
                    } catch (error: Exception) {
                        if (accountDeleted) {
                            authRepository.signOut()
                            store.markAuthenticationRequired()
                            WorkManager.getInstance(context).cancelAllWork()
                            NotificationManagerCompat.from(context).cancelAll()
                            selectedFriend = null
                            authMode = AuthMode.SIGN_IN
                            authRequestState = AuthRequestState.Error(
                                "Account deleted, but some local data could not be removed. Uninstall Dost to clear this device."
                            )
                            screen = AppScreen.AUTH
                        } else {
                            settingsNotice = "Account deletion failed: ${error.message?.take(160) ?: "please try again"}"
                        }
                    }
                }
            },
            onSignOut = {
                authRepository.signOut()
                store.markAuthenticationRequired()
                selectedFriend = null
                authMode = AuthMode.SIGN_IN
                authRequestState = AuthRequestState.Idle
                screen = AppScreen.AUTH
            },
            onCopyInstallationId = {
                val clipboard = checkNotNull(context.getSystemService(android.content.ClipboardManager::class.java)) {
                    "Clipboard is unavailable."
                }
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("Dost installation ID", store.installationId())
                )
                settingsNotice = "Installation ID copied."
            },
            onExportLocalData = {
                backupPassword = ""
                backupPasswordConfirmation = ""
                backupPasswordError = ""
                backupPasswordMode = "export"
            },
            onImportLocalData = { backupImportLauncher.launch(arrayOf("application/json")) },
            onDeleteServerArchive = {
                scope.launch {
                    settingsNotice = "Deleting server archive…"
                    settingsNotice = try {
                        val deleted = OpenRouterClient(
                            requestAllowed = { store.exploreEnabled() },
                            authTokenProvider = { authRepository.currentIdToken() }
                        ).deleteServerArchive(store.installationId())
                        "Server archive deleted ($deleted sessions)."
                    } catch (error: Exception) {
                        "Archive deletion failed: ${error.message?.take(160) ?: "please try again"}"
                    }
                }
            },
            onOpenPrivacy = {
                screen = AppScreen.PRIVACY
            }
        )
        AppScreen.PRIVACY -> if (hasLocalAccountAccess()) PrivacyScreen(
            onBack = { screen = AppScreen.SETTINGS },
            onOpenPrivacyPolicy = {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        "https://bisque-bear-900175.hostingersite.com/api/privacy-policy.txt".toUri()
                    )
                )
            }
        )
        AppScreen.PREMIUM -> if (hasLocalAccountAccess() && canUseExplorePlus) PremiumScreen(
            language = language,
            uid = activeFirebaseUid,
            isPremium = isPremium,
            authRepository = authRepository,
            onBack = { screen = premiumReturnScreen },
            onEntitlementChanged = { isPremium = it }
        )
        AppScreen.SYSTEM_FRIEND_PICKER -> if (hasLocalAccountAccess() && exploreEnabled) SystemFriendPickerScreen(
            language = language,
            catalog = systemFriendCatalog,
            isLoading = systemFriendCatalogLoading,
            catalogError = systemFriendCatalogError,
            addError = systemFriendAddError,
            addedCatalogIds = friends.mapNotNull { it.catalogId.takeIf(String::isNotBlank) }.toSet(),
            passedCatalogIds = store.passedSystemFriendIds(),
            addingCatalogId = addingSystemFriendId,
            systemLimitReached = !isPremium && friends.count { it.catalogId.isNotBlank() } >= MAX_SYSTEM_FRIENDS,
            customLimitReached = !isPremium && friends.count { it.catalogId.isBlank() } >= MAX_CUSTOM_FRIENDS,
            showExplorePlus = canUseExplorePlus,
            onRefresh = ::loadSystemFriendCatalog,
            onSelect = ::addCatalogFriend,
            onPassCatalogFriend = {
                systemFriendAddError = null
                store.markSystemFriendPassed(it)
            },
            onStartOver = {
                systemFriendAddError = null
                store.clearPassedSystemFriends()
            },
            onCreateCustomFriend = {
                addFriendWithProfile(it)
                screen = AppScreen.HOME
            },
            onOpenPremium = ::openExplorePlus,
            onManageFriends = {
                settingsReturnScreen = AppScreen.SYSTEM_FRIEND_PICKER
                screen = AppScreen.SETTINGS
            },
            onBack = { screen = AppScreen.HOME }
        )
        AppScreen.PEOPLE -> if ((peopleCircleMode || exploreEnabled) && BuildConfig.DOST_PEOPLE_ENABLED && hasLocalAccountAccess()) PeopleScreen(
            language = language,
            uid = authRepository.currentAccount?.uid.orEmpty(),
            userName = name.ifBlank { store.userName().ifBlank { "Friend" } },
            userAge = age.ifBlank { store.userAge() },
            userGender = gender.ifBlank { store.userGender() },
            store = store,
            circleMode = peopleCircleMode,
            circleCohort = circleCohort,
            onBack = { screen = AppScreen.HOME; selectedMainTab = peopleReturnMainTab },
            onOpenConversation = { conversation ->
                if (peopleCircleMode) {
                    selectedPeopleConversation = conversation
                    peopleChatReturnScreen = AppScreen.PEOPLE
                    screen = AppScreen.PEOPLE_CHAT
                } else withModeDisclosure(PrivacyMode.EXPLORE) {
                    withAdultEligibility {
                        selectedPeopleConversation = conversation
                        peopleChatReturnScreen = AppScreen.PEOPLE
                        screen = AppScreen.PEOPLE_CHAT
                    }
                }
            },
            onOpenGroup = { group ->
                selectedCircleGroup = group
                circleGroupReturnScreen = AppScreen.PEOPLE
                screen = AppScreen.CIRCLE_GROUP_CHAT
            },
            pendingInviteToken = pendingCircleInviteToken,
            onConsumedInviteToken = { pendingCircleInviteToken = null },
            onOpenDirectChat = { chat ->
                selectedCircleDirectChat = chat
                circleDirectReturnScreen = AppScreen.PEOPLE
                screen = AppScreen.CIRCLE_DIRECT_CHAT
            },
            onRequestAdultEligibility = { onEligible ->
                withAdultEligibility(onEligible)
            }
        ) else {
            selectedPeopleConversation = null
            screen = AppScreen.HOME
        }
        AppScreen.PEOPLE_CHAT -> if ((peopleCircleMode || exploreEnabled) && BuildConfig.DOST_PEOPLE_ENABLED && hasLocalAccountAccess()
            && (store.userAge().toIntOrNull() ?: 0) >= ROMANCE_MINIMUM_AGE
        ) selectedPeopleConversation?.let { conversation ->
            PeopleChatScreen(
                language = language,
                uid = authRepository.currentAccount?.uid.orEmpty(),
                conversation = conversation,
                onBack = { screen = peopleChatReturnScreen },
                onOpenCipher = {
                    if (BuildConfig.DOST_CIPHER_ENABLED) screen = AppScreen.CIPHER
                }
            )
        } ?: run { screen = AppScreen.PEOPLE } else {
            selectedPeopleConversation = null
            screen = AppScreen.HOME
        }
        AppScreen.CIRCLE_GROUP_CHAT -> if (peopleCircleMode && BuildConfig.DOST_PEOPLE_ENABLED
            && hasLocalAccountAccess()
        ) selectedCircleGroup?.let { group ->
            CircleGroupChatScreen(
                language = language,
                uid = activeFirebaseUid,
                group = group,
                store = store,
                readOnly = group.ageCohort != circleCohort,
                onBack = { screen = circleGroupReturnScreen }
            )
        } ?: run { screen = AppScreen.PEOPLE } else {
            selectedCircleGroup = null
            screen = AppScreen.HOME
        }
        AppScreen.CIRCLE_DIRECT_CHAT -> if (peopleCircleMode && BuildConfig.DOST_PEOPLE_ENABLED
            && hasLocalAccountAccess()
        ) selectedCircleDirectChat?.let { chat ->
            CircleDirectChatScreen(
                language = language,
                uid = activeFirebaseUid,
                chat = chat,
                store = store,
                onBack = { screen = circleDirectReturnScreen }
            )
        } ?: run { screen = AppScreen.PEOPLE } else {
            selectedCircleDirectChat = null
            screen = AppScreen.HOME
        }
        AppScreen.CIPHER -> if (BuildConfig.DOST_CIPHER_ENABLED && BuildConfig.DOST_PEOPLE_ENABLED
            && hasLocalAccountAccess()
        ) selectedPeopleConversation?.let { conversation ->
            CipherScreen(
                language = language,
                uid = activeFirebaseUid,
                conversation = conversation,
                onBack = { screen = AppScreen.PEOPLE_CHAT },
                onOpenPlans = {
                    premiumReturnScreen = AppScreen.CIPHER
                    screen = AppScreen.PREMIUM
                }
            )
        } ?: run { screen = AppScreen.PEOPLE } else {
            screen = AppScreen.HOME
        }
        AppScreen.SUPER_SECURE -> if (BuildConfig.DOST_SUPER_SECURE_ENABLED && shieldEnabled && hasLocalAccountAccess()) {
            SuperSecureScreen(
                context = context,
                language = language,
                uid = activeFirebaseUid,
                displayName = name.ifBlank { store.userName() },
                onBack = {
                    closeSuperSecure()
                }
            )
        } else {
            SuperSecureSession.active = false
            screen = AppScreen.HOME
        }
        AppScreen.FRIEND_PROFILE -> if (hasLocalAccountAccess()) selectedFriend?.let { friend ->
            FriendProfileScreen(
                friend = friend,
                language = language,
                userAge = store.userAge(),
                userTimeZoneId = store.userTimeZoneId(),
                memoryCount = store.loadUserMemories(friend.id).size,
                plannedEvents = store.loadPlannedEvents(friend.id),
                sharedMoments = store.loadSharedMoments(friend.id),
                anonymousTelemetryEnabled = anonymousTelemetryEnabled,
                proactivePausedUntil = store.proactivePausedUntil(friend.id),
                onBack = { screen = friendProfileReturnScreen },
                onOpenMemories = {
                    knowledgeReturnScreen = AppScreen.FRIEND_PROFILE
                    knowledgeFriendFilter = friend.id
                    screen = AppScreen.KNOWLEDGE
                },
                onTimeZoneChange = { updateFriendTimeZone(friend, it) },
                onSaveSchedule = { blocks, behavior, delayMinutes ->
                    updateFriendSchedule(friend, blocks, behavior, delayMinutes)
                },
                onSaveReminder = { event ->
                    if (event.state == PlannedEventState.COMPLETED) {
                        store.completePlannedEvent(friend.id, event.id)
                    } else {
                        store.savePlannedEvent(friend.id, event)
                    }
                    if (event.state == PlannedEventState.UPCOMING && event.followUpRequested) {
                        ConversationWorkScheduler.scheduleUserReminder(context, friend, event, language)
                    } else {
                        ConversationWorkScheduler.cancelUserReminder(context, event.id)
                    }
                },
                onSaveMoment = { store.saveSharedMoment(friend.id, it) },
                onDeleteMoment = { store.deleteSharedMoment(friend.id, it) },
                onPauseProactive = {
                    ConversationManager.pauseFriendProactive(friend.id, it)
                    scope.launch {
                        AnonymousTelemetry.record(
                            store.anonymousTelemetryEnabled(),
                            AnonymousTelemetryEvent.PROACTIVE_MESSAGES_PAUSED
                        )
                    }
                },
                onResumeProactive = { ConversationManager.resumeFriendProactive(friend.id) }
            )
        }
        AppScreen.CHAT -> if (exploreEnabled && hasLocalAccountAccess()) selectedFriend?.let { friend ->
            ChatScreen(
                friend = friend,
                store = store,
                onBack = { screen = chatReturnScreen },
                language = language,
                chatLanguage = chatLanguage,
                initialDraft = appViewModel.chatDrafts[friend.id].orEmpty(),
                initialImagePath = appViewModel.chatImageDrafts[friend.id].orEmpty(),
                onDraftChange = { appViewModel.chatDrafts[friend.id] = it },
                onImageDraftChange = { path ->
                    if (path.isBlank()) appViewModel.chatImageDrafts.remove(friend.id)
                    else appViewModel.chatImageDrafts[friend.id] = path
                },
                onFriendProfile = { openFriendProfile(friend, AppScreen.CHAT) },
                onOpenMemories = {
                    knowledgeReturnScreen = AppScreen.CHAT
                    knowledgeFriendFilter = friend.id
                    screen = AppScreen.KNOWLEDGE
                },
                onChatLanguageChange = {
                    chatLanguage = it
                    store.saveChatLanguage(it)
                },
                onOpenGames = {
                    gameReturnScreen = AppScreen.CHAT
                    screen = AppScreen.GAMES
                },
                profileGenerating = friend.id in generatingProfileIds,
                profileError = profileErrors[friend.id],
                onRetryProfile = { startProfileGeneration(friend.id) },
                onUseBasicProfile = { continueWithBasicProfile(friend.id) },
                onFloatingChat = { requestFloatingChat(friend.id, closeApp = true) },
                onFriendTimeZoneChange = { updateFriendTimeZone(friend, it) }
            )
        }
        AppScreen.GAMES -> if (hasLocalAccountAccess()) MiniGamesScreen(
            language = language,
            onBack = { screen = gameReturnScreen }
        )
        AppScreen.KNOWLEDGE -> if (hasLocalAccountAccess()) KnowledgeScreen(
            language = language,
            friends = friends,
            store = store,
            listState = knowledgeListState,
            friendIdFilter = knowledgeFriendFilter,
            onBack = { screen = knowledgeReturnScreen },
            onOpenChat = { friend ->
                withModeDisclosure(PrivacyMode.EXPLORE) {
                    chatReturnScreen = AppScreen.KNOWLEDGE
                    selectedFriend = friend
                    screen = AppScreen.CHAT
                }
            }
        )
    }
    }
    pendingModeDisclosure?.let { disclosure ->
        AlertDialog(
            onDismissRequest = {
                pendingModeDisclosure = null
                pendingModeAction = null
            },
            title = { Text("${disclosure.title} privacy") },
            text = { Text(disclosure.text) },
            confirmButton = {
                TextButton(onClick = {
                    disclosurePreferences.edit {
                        putBoolean(modeDisclosurePreferenceKey(activeFirebaseUid, disclosure.mode), true)
                    }
                    val action = pendingModeAction
                    pendingModeDisclosure = null
                    pendingModeAction = null
                    action?.invoke()
                }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingModeDisclosure = null
                    pendingModeAction = null
                }) {
                    Text("Not now")
                }
            }
        )
    }
    if (backupPasswordMode != null) {
        val exporting = backupPasswordMode == "export"
        BackupPassphraseDialog(
            exporting = exporting,
            password = backupPassword,
            confirmation = backupPasswordConfirmation,
            error = backupPasswordError,
            onPasswordChange = { backupPassword = it },
            onConfirmationChange = { backupPasswordConfirmation = it },
            onDismiss = {
                backupPasswordMode = null
                backupPassword = ""
                backupPasswordConfirmation = ""
                backupPasswordError = ""
                pendingEncryptedBackup = null
            },
            onConfirm = {
                backupPasswordError = ""
                if (exporting) {
                    pendingExportPassword = backupPassword
                    backupPasswordMode = null
                    backupExportLauncher.launch("dost-encrypted-backup.json")
                } else {
                    val backup = pendingEncryptedBackup
                    if (backup != null) {
                        val password = backupPassword.toCharArray()
                        scope.launch {
                            try {
                                val decrypted = withContext(Dispatchers.IO) {
                                    LocalBackupCrypto.decrypt(backup, password)
                                }
                                require(decrypted.length <= MAX_LOCAL_BACKUP_CHARS) { "The backup is too large to import." }
                                importBackupText(decrypted)
                                backupPasswordMode = null
                                pendingEncryptedBackup = null
                                backupPassword = ""
                                backupPasswordConfirmation = ""
                            } catch (error: Exception) {
                                backupPasswordError = error.message?.take(160) ?: "The encrypted backup could not be opened."
                            } finally {
                                password.fill('\u0000')
                            }
                        }
                    }
                }
            }
        )
    }
    if (checkingPeopleEligibility || peopleEligibilityError != null) {
        val error = peopleEligibilityError
        val title = (if (checkingPeopleEligibility) {
            LocalizedText.ACCESS_CHECKING_TITLE
        } else {
            LocalizedText.ACCESS_CHECK_FAILED_TITLE
        }).resolve(language)
        val message = when {
            checkingPeopleEligibility -> LocalizedText.ACCESS_CHECK_CONNECTING.resolve(language)
            else -> LocalizedText.ACCESS_CHECK_RETRY_GUIDANCE.resolve(language) +
                (error?.takeIf { it.isNotBlank() }?.let { "\n\n$it" } ?: "")
        }
        AlertDialog(
            onDismissRequest = {
                if (!checkingPeopleEligibility) peopleEligibilityError = null
            },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = {
                if (!checkingPeopleEligibility) {
                    TextButton(onClick = { peopleEligibilityError = null }) {
                        Text(
                            LocalizedText.OK.resolve(language)
                        )
                    }
                }
            }
        )
    }
    if (showAdultAgePrompt) {
        AlertDialog(
            onDismissRequest = {
                if (!checkingAdultAge) {
                    showAdultAgePrompt = false
                    pendingAdultAction = null
                    adultAgeError = null
                }
            },
            title = {
                Text(LocalizedText.ADULT_AGE_DIALOG_TITLE.resolve(language))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(LocalizedText.ADULT_AGE_DIALOG_DESCRIPTION.resolve(language))
                    if (circleCohort != "adult") {
                        Text(
                            LocalizedText.CIRCLE_COHORT_CHANGE_WARNING.resolve(language),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = adultAgeMonth,
                        onValueChange = {
                            adultAgeMonth = it.filter(Char::isDigit).take(2)
                            adultAgeError = null
                        },
                        enabled = !checkingAdultAge,
                        label = {
                            Text(LocalizedText.BIRTH_MONTH_LABEL.resolve(language))
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adultAgeYear,
                        onValueChange = {
                            adultAgeYear = it.filter(Char::isDigit).take(4)
                            adultAgeError = null
                        },
                        enabled = !checkingAdultAge,
                        label = {
                            Text(LocalizedText.BIRTH_YEAR_LABEL.resolve(language))
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (adultAgeSignalUnknown) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(
                                checked = adultSelfAttested,
                                onCheckedChange = {
                                    adultSelfAttested = it
                                    adultAgeError = null
                                },
                                enabled = !checkingAdultAge
                            )
                            Text(LocalizedText.AGE_SELF_ATTESTATION.resolve(language))
                        }
                    }
                    adultAgeError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::confirmAdultAge,
                    enabled = !checkingAdultAge
                ) {
                    Text(when {
                        checkingAdultAge && language == AppLanguage.BANGLA -> "যাচাই হচ্ছে…"
                        checkingAdultAge && language == AppLanguage.HINDI -> "जाँच हो रही है…"
                        checkingAdultAge -> "Checking…"
                        circleCohort != "adult" && language == AppLanguage.BANGLA -> "Circle গোষ্ঠী বদলে চালিয়ে যান"
                        circleCohort != "adult" && language == AppLanguage.HINDI -> "Circle समूह बदलकर आगे बढ़ें"
                        circleCohort != "adult" -> "Confirm cohort change"
                        language == AppLanguage.BANGLA -> "যাচাই করুন"
                        language == AppLanguage.HINDI -> "जाँचें"
                        else -> "Verify"
                    })
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAdultAgePrompt = false
                        pendingAdultAction = null
                        adultAgeError = null
                    },
                    enabled = !checkingAdultAge
                ) {
                    Text(LocalizedText.NOT_NOW.resolve(language))
                }
            }
        )
    }
    if (showCircleNotificationRationale) {
        AlertDialog(
            onDismissRequest = {
                showCircleNotificationRationale = false
                store.setPeopleMessageNotificationPrompted()
                store.setPeopleMessageNotificationsEnabled(false)
            },
            title = {
                Text(LocalizedText.CIRCLE_NOTIFICATION_TITLE.resolve(language))
            },
            text = {
                Text(LocalizedText.CIRCLE_NOTIFICATION_RATIONALE.resolve(language))
            },
            confirmButton = {
                TextButton(onClick = ::requestCircleMessageNotifications) {
                    Text(LocalizedText.ALLOW_NOTIFICATIONS.resolve(language))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCircleNotificationRationale = false
                    store.setPeopleMessageNotificationPrompted()
                    store.setPeopleMessageNotificationsEnabled(false)
                }) {
                    Text(LocalizedText.NOT_NOW.resolve(language))
                }
            }
        )
    }
}

@Composable
private fun BackupPassphraseDialog(
    exporting: Boolean,
    password: String,
    confirmation: String,
    error: String,
    onPasswordChange: (String) -> Unit,
    onConfirmationChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val validPassword = password.length in 12..256
    val validConfirmation = !exporting || password == confirmation
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exporting) "Protect your backup" else "Unlock your backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (exporting) {
                        "Choose a passphrase with at least 12 characters. You will need it to restore this file; Dost cannot recover it."
                    } else {
                        "Enter the passphrase used when this backup was created. Importing replaces the current local data."
                    }
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { onPasswordChange(it.take(256)) },
                    label = { Text(if (exporting) "Passphrase" else "Backup passphrase") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (exporting) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { onConfirmationChange(it.take(256)) },
                        label = { Text("Confirm passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                when {
                    error.isNotBlank() -> Text(error)
                    !validPassword -> Text("Use 12 to 256 characters.")
                    !validConfirmation -> Text("The passphrases do not match.")
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = validPassword && validConfirmation) {
                Text(if (exporting) "Create encrypted backup" else "Unlock and import")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun readLocalBackup(context: Context, uri: Uri): String {
    val input = context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Could not open the selected file.")
    return input.reader(Charsets.UTF_8).use { reader ->
        val text = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            require(text.length + count <= MAX_LOCAL_BACKUP_CHARS) { "The backup file is too large to import." }
            text.appendRange(buffer, 0, count)
        }
        text.toString()
    }
}

private const val MAX_LOCAL_BACKUP_CHARS = 35_000_000

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    DostTheme { DostApp() }
}
