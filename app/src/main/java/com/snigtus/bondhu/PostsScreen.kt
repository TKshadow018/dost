@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.snigtus.dost

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.snigtus.dost.ui.theme.LocalDostThemePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

@Composable
internal fun PostsScreen(
    language: AppLanguage,
    uid: String,
    timeZoneId: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val repository = remember(context) { PostsRepository(context) }
    val theme = postsThemeTokens(LocalDostThemePreset.current)
    var filter by rememberSaveable { mutableStateOf(PostsFeedFilter.ALL) }
    var refreshKey by remember { mutableStateOf(0) }
    var posts by remember { mutableStateOf(emptyList<PostItem>()) }
    var eligibility by remember(uid) {
        mutableStateOf(PostsEligibility(canUsePosts = false, canUsePublic = false))
    }
    var cursors by remember(filter, refreshKey) { mutableStateOf(PostsFeedCursors()) }
    var hasMore by remember { mutableStateOf(false) }
    var paginationFailed by remember(filter, refreshKey) { mutableStateOf(false) }
    var mutedAuthors by remember { mutableStateOf(emptySet<String>()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var noticeMessage by remember { mutableStateOf<String?>(null) }
    var creatingPost by rememberSaveable { mutableStateOf(false) }
    var editingPost by remember { mutableStateOf<PostItem?>(null) }

    LaunchedEffect(uid, filter, refreshKey) {
        if (uid.isBlank()) {
            posts = emptyList()
            eligibility = PostsEligibility(canUsePosts = false, canUsePublic = false)
            hasMore = false
            errorMessage = postsText(language, "Sign in with Firebase to use Posts.")
            return@LaunchedEffect
        }
        loading = true
        hasMore = false
        cursors = PostsFeedCursors()
        errorMessage = null
        try {
            val currentEligibility = repository.eligibility(uid)
            eligibility = currentEligibility
            if (!currentEligibility.canUsePosts) {
                posts = emptyList()
                errorMessage = postsText(
                    language,
                    "Complete age setup before using Posts. Teens can post in Circle; Public is limited to eligible adults."
                )
                return@LaunchedEffect
            }
            if (filter == PostsFeedFilter.PUBLIC && !currentEligibility.canUsePublic) {
                filter = PostsFeedFilter.CIRCLE
                return@LaunchedEffect
            }
            val page = repository.feed(uid, filter)
            val loadedMutes = repository.mutedAuthors(uid)
            posts = page.posts
            cursors = page.cursors
            hasMore = page.hasMore
            mutedAuthors = loadedMutes
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("Posts", "Could not load the Posts feed.", error)
            errorMessage = postsFailure(language, error, "Could not load posts. Try again.")
        } finally {
            loading = false
        }
    }
    fun loadMore() {
        if (uid.isBlank() || !eligibility.canUsePosts || !hasMore || loading || loadingMore) return
        val requestUid = uid
        val requestFilter = filter
        val requestRefreshKey = refreshKey
        val requestCursors = cursors
        paginationFailed = false
        loadingMore = true
        scope.launch {
            try {
                val page = repository.feed(requestUid, requestFilter, requestCursors)
                if (uid != requestUid || filter != requestFilter || refreshKey != requestRefreshKey) return@launch
                posts = sortPostsNewestFirst((posts + page.posts).distinctBy { it.id })
                cursors = page.cursors
                hasMore = page.hasMore
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (uid != requestUid || filter != requestFilter || refreshKey != requestRefreshKey) return@launch
                Log.e("Posts", "Could not load older Posts.", error)
                paginationFailed = true
                noticeMessage = postsFailure(language, error, "Could not load older posts. Try again.")
            } finally {
                loadingMore = false
            }
        }
    }

    val visiblePosts = posts.filterNot { it.authorUid in mutedAuthors }

    LaunchedEffect(filter, refreshKey) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(listState, filter, posts.size, hasMore, loading, loadingMore, paginationFailed) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 5
        }.collect { nearEnd ->
            if (nearEnd && !paginationFailed) loadMore()
        }
    }
    LaunchedEffect(visiblePosts.isEmpty(), hasMore, loading, loadingMore, paginationFailed) {
        if (visiblePosts.isEmpty() && hasMore && !loading && !loadingMore && !paginationFailed) loadMore()
    }

    Column(Modifier.fillMaxSize().background(theme.pageBackground)) {
        Row(
            Modifier.fillMaxWidth().background(theme.headerBackground).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Article, contentDescription = null, tint = theme.headerContent)
            Spacer(Modifier.width(8.dp))
            Text(
                postsText(language, "Posts"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = theme.headerContent
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                enabled = uid.isNotBlank() && !loading,
                onClick = { refreshKey++ }
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = postsText(language, "Refresh posts"),
                    tint = theme.headerContent
                )
            }
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.actionBackground,
                    contentColor = theme.actionContent
                ),
                enabled = uid.isNotBlank() && eligibility.canUsePosts,
                onClick = { creatingPost = true }
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(postsText(language, "Add post"))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter == PostsFeedFilter.ALL,
                onClick = { filter = PostsFeedFilter.ALL },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = theme.selectedFilterBackground,
                    selectedLabelColor = theme.selectedFilterContent,
                    labelColor = theme.headerContent
                ),
                label = { Text(postsText(language, "All")) }
            )
            FilterChip(
                selected = filter == PostsFeedFilter.CIRCLE,
                onClick = { filter = PostsFeedFilter.CIRCLE },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = theme.selectedFilterBackground,
                    selectedLabelColor = theme.selectedFilterContent,
                    labelColor = theme.headerContent
                ),
                label = { Text(postsText(language, "Circle")) }
            )
            if (eligibility.canUsePublic) {
                FilterChip(
                    selected = filter == PostsFeedFilter.PUBLIC,
                    onClick = { filter = PostsFeedFilter.PUBLIC },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = theme.selectedFilterBackground,
                        selectedLabelColor = theme.selectedFilterContent,
                        labelColor = theme.headerContent
                    ),
                    label = { Text(postsText(language, "Public")) }
                )
            }
        }
        noticeMessage?.let { notice ->
            Text(
                notice,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.error
            )
        }
        errorMessage?.let { message ->
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(message, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { refreshKey++ }) { Text(postsText(language, "Retry")) }
            }
        } ?: if (loading && posts.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            if (visiblePosts.isEmpty()) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (hasMore) postsText(language, "No visible posts on this page.")
                        else if (filter == PostsFeedFilter.CIRCLE) postsText(language, "No Circle posts yet.")
                        else postsText(language, "No posts yet."),
                        color = theme.secondaryText
                    )
                    if (hasMore) {
                        TextButton(enabled = !loadingMore, onClick = ::loadMore) {
                            Text(
                                postsText(
                                    language,
                                    when {
                                        loadingMore -> "Loading…"
                                        paginationFailed -> "Retry"
                                        else -> "Load older posts"
                                    }
                                ),
                                color = theme.accent
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visiblePosts, key = { it.id }) { post ->
                        Box(Modifier.animateItem()) {
                            PostCard(
                                post = post,
                                uid = uid,
                                language = language,
                                timeZoneId = timeZoneId,
                                repository = repository,
                                onEdit = { editingPost = post },
                                onRemoved = { refreshKey++ },
                                onMuted = { authorUid, muted ->
                                    mutedAuthors = if (muted) mutedAuthors + authorUid
                                    else mutedAuthors - authorUid
                                },
                                onNotice = { noticeMessage = it }
                            )
                        }
                    }
                    item {
                        if (hasMore) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                TextButton(enabled = !loadingMore, onClick = ::loadMore) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        postsText(
                                            language,
                                            when {
                                                loadingMore -> "Loading…"
                                                paginationFailed -> "Retry"
                                                else -> "Load older posts"
                                            }
                                        ),
                                        color = theme.accent
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (creatingPost) {
        PostsComposerDialog(
            uid = uid,
            language = language,
            repository = repository,
            allowPublicAudience = eligibility.canUsePublic,
            onDismiss = { creatingPost = false },
            onPublished = {
                creatingPost = false
                refreshKey++
            }
        )
    }
    editingPost?.let { post ->
        PostsComposerDialog(
            uid = uid,
            language = language,
            repository = repository,
            allowPublicAudience = eligibility.canUsePublic,
            editingPost = post,
            onDismiss = { editingPost = null },
            onPublished = {
                editingPost = null
                refreshKey++
            }
        )
    }
}

@Composable
private fun PostCard(
    post: PostItem,
    uid: String,
    language: AppLanguage,
    timeZoneId: String,
    repository: PostsRepository,
    onEdit: () -> Unit,
    onRemoved: () -> Unit,
    onMuted: (String, Boolean) -> Unit,
    onNotice: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val theme = postsThemeTokens(LocalDostThemePreset.current)
    var authorDisplayName by remember(post.id, post.authorDisplayName) {
        mutableStateOf(post.authorDisplayName)
    }
    var liked by remember(post.id, uid) { mutableStateOf(false) }
    var bookmarked by remember(post.id, uid) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var loadingAction by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showBlock by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(post.id, uid) {
        if (uid.isBlank()) return@LaunchedEffect
        try {
            liked = repository.isLiked(uid, post.id)
            bookmarked = repository.isBookmarked(uid, post.id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            actionError = postsFailure(language, error, "Could not load post actions.")
        }
    }
    LaunchedEffect(uid, post.authorUid, post.audience) {
        if (uid.isBlank()) return@LaunchedEffect
        try {
            authorDisplayName = repository.currentAuthorDisplayName(post.authorUid, post.audience)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("Posts", "Could not refresh a post author's current profile name.", error)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(theme.cardCornerDp.dp),
        colors = CardDefaults.cardColors(containerColor = theme.cardBackground),
        elevation = CardDefaults.cardElevation(defaultElevation = theme.cardElevationDp.dp),
        border = theme.cardBorder?.let { androidx.compose.foundation.BorderStroke(1.dp, it) }
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(authorDisplayName, fontWeight = FontWeight.SemiBold, color = theme.headerContent)
                    Text(
                        "${postsText(language, if (post.audience == PostsAudience.CIRCLE) "Circle" else "Public")} · ${postTimeLabel(post.createdAtMillis, language, timeZoneId)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.secondaryText
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = postsText(language, "Post options"),
                            tint = theme.accent
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (post.authorUid == uid) {
                            DropdownMenuItem(
                                text = { Text(postsText(language, "Edit text")) },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEdit()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(postsText(language, "Delete post")) },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showDelete = true
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(postsText(language, "Report post")) },
                                leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showReport = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(postsText(language, "Mute author")) },
                                onClick = {
                                    menuExpanded = false
                                    loadingAction = true
                                    scope.launch {
                                        try {
                                            val muted = repository.toggleMute(uid, post.authorUid)
                                            onMuted(post.authorUid, muted)
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            actionError = postsFailure(language, error, "Could not mute this author.")
                                        } finally {
                                            loadingAction = false
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(postsText(language, "Block author")) },
                                onClick = {
                                    menuExpanded = false
                                    showBlock = true
                                }
                            )
                        }
                    }
                }
            }
            if (post.text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                LinkedPostText(post.text, language)
            }
            post.media.forEach { media ->
                Spacer(Modifier.height(8.dp))
                PostAttachment(post, media, uid, language, repository)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    enabled = !loadingAction,
                    onClick = {
                        loadingAction = true
                        actionError = null
                        scope.launch {
                            try {
                                liked = repository.toggleLike(uid, post.id)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                actionError = postsFailure(language, error, "Could not update your like.")
                            } finally {
                                loadingAction = false
                            }
                        }
                    }
                ) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(postsText(language, if (liked) "Liked" else "Like"))
                }
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    onClick = { showComments = true }
                ) {
                    Icon(Icons.Filled.Comment, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(postsText(language, "Comments"))
                }
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    enabled = !loadingAction,
                    onClick = {
                        loadingAction = true
                        scope.launch {
                            try {
                                bookmarked = repository.toggleBookmark(uid, post.id, post.authorUid)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                actionError = postsFailure(language, error, "Could not update your saved posts.")
                            } finally {
                                loadingAction = false
                            }
                        }
                    }
                ) {
                    Icon(
                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(postsText(language, if (bookmarked) "Saved" else "Save"))
                }
            }
            actionError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showComments) {
        PostCommentsDialog(
            uid = uid,
            post = post,
            language = language,
            repository = repository,
            onDismiss = { showComments = false },
            onNotice = onNotice
        )
    }
    if (showReport) {
        PostReportDialog(
            uid = uid,
            post = post,
            language = language,
            repository = repository,
            onDismiss = { showReport = false },
            onComplete = {
                showReport = false
                onNotice(postsText(language, "Thanks. Your report was submitted."))
            }
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            containerColor = theme.cardBackground,
            title = { Text(postsText(language, "Delete this post?")) },
            text = {
                Text(postsText(language, "This also removes its media and comments. This action cannot be undone."))
            },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    enabled = !loadingAction,
                    onClick = {
                        loadingAction = true
                        scope.launch {
                            try {
                                repository.deletePost(uid, post)
                                showDelete = false
                                onRemoved()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                actionError = postsFailure(language, error, "Could not delete the post.")
                            } finally {
                                loadingAction = false
                            }
                        }
                    }
                ) { Text(postsText(language, "Delete")) }
            },
            dismissButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    onClick = { showDelete = false }
                ) { Text(postsText(language, "Cancel")) }
            }
        )
    }
    if (showBlock) {
        AlertDialog(
            onDismissRequest = { showBlock = false },
            containerColor = theme.cardBackground,
            title = { Text(postsText(language, "Block this author?")) },
            text = {
                Text(postsText(language, "Their posts will be hidden from you, and they will no longer see your posts."))
            },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    enabled = !loadingAction,
                    onClick = {
                        loadingAction = true
                        scope.launch {
                            try {
                                repository.blockAuthor(uid, post.authorUid)
                                showBlock = false
                                onRemoved()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                actionError = postsFailure(language, error, "Could not block this author.")
                            } finally {
                                loadingAction = false
                            }
                        }
                    }
                ) { Text(postsText(language, "Block")) }
            },
            dismissButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    onClick = { showBlock = false }
                ) { Text(postsText(language, "Cancel")) }
            }
        )
    }
}

@Composable
private fun PostAttachment(
    post: PostItem,
    media: PostMediaRef,
    uid: String,
    language: AppLanguage,
    repository: PostsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme = postsThemeTokens(LocalDostThemePreset.current)
    var file by remember(post.id, media.assetId) { mutableStateOf<File?>(null) }
    var loading by remember(post.id, media.assetId) { mutableStateOf(false) }
    var error by remember(post.id, media.assetId) { mutableStateOf<String?>(null) }
    var player by remember(post.id, media.assetId) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(post.id, media.assetId) { mutableStateOf(false) }
    var image by remember(post.id, media.assetId) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uid, post.id, media.assetId) {
        if (media.mediaType == "image" && uid.isNotBlank()) {
            loading = true
            try {
                file = repository.downloadMedia(uid, post, media)
                image = withContext(Dispatchers.IO) { sampledBitmap(file!!) }
                if (image == null) {
                    error = postsText(language, "This image format cannot be displayed on this device.")
                }
            } catch (errorValue: CancellationException) {
                throw errorValue
            } catch (errorValue: Exception) {
                error = postsFailure(language, errorValue, "Could not load this image.")
            } finally {
                loading = false
            }
        }
    }
    val currentPlayer by rememberUpdatedState(player)
    DisposableEffect(media.assetId) {
        onDispose {
            currentPlayer?.release()
        }
    }

    when (media.mediaType) {
        "image" -> when {
            loading -> Box(
                Modifier.fillMaxWidth().height(180.dp),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            image != null -> Image(
                bitmap = image!!.asImageBitmap(),
                contentDescription = postsText(language, "Post image"),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
            )
            else -> Text(
                error ?: postsText(language, "Image unavailable."),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        "audio", "video" -> {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    postsText(
                        language,
                        if (media.mediaType == "audio") "Audio clip · %1\$s" else "Video · %1\$s",
                        media.sizeBytes.asMegabytes(language)
                    ),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.actionBackground,
                        contentColor = theme.actionContent
                    ),
                    enabled = !loading,
                    onClick = {
                        if (file == null) {
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    file = repository.downloadMedia(uid, post, media)
                                    if (media.mediaType == "video") {
                                        player = null
                                    }
                                } catch (errorValue: CancellationException) {
                                    throw errorValue
                                } catch (errorValue: Exception) {
                                    error = postsFailure(language, errorValue, "Could not load this attachment.")
                                } finally {
                                    loading = false
                                }
                            }
                        } else if (media.mediaType == "audio") {
                            try {
                                val current = player
                                if (current == null) {
                                    player = MediaPlayer.create(context, Uri.fromFile(file)).also { created ->
                                        if (created == null) {
                                            error = postsText(language, "This audio format cannot be played on this device.")
                                        } else {
                                            created.setOnCompletionListener { playing = false }
                                            created.start()
                                            playing = true
                                        }
                                    }
                                } else if (playing) {
                                    current.pause()
                                    playing = false
                                } else {
                                    current.start()
                                    playing = true
                                }
                            } catch (errorValue: RuntimeException) {
                                error = postsText(language, "This audio format cannot be played on this device.")
                            }
                        }
                    }
                ) {
                    Icon(
                        if (media.mediaType == "audio" && playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when {
                            loading -> postsText(language, "Loading")
                            media.mediaType == "audio" && playing -> postsText(language, "Pause")
                            file == null -> postsText(language, "Play")
                            media.mediaType == "video" -> postsText(language, "Loaded")
                            else -> postsText(language, "Play")
                        }
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (file != null && media.mediaType == "video") {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                    factory = { viewContext ->
                        VideoView(viewContext).apply {
                            setMediaController(MediaController(viewContext).also { it.setAnchorView(this) })
                            setVideoPath(file!!.absolutePath)
                            setOnPreparedListener { it.isLooping = false; start() }
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LinkedPostText(text: String, language: AppLanguage) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val linkColor = postsThemeTokens(LocalDostThemePreset.current).link
    val annotated = remember(text, linkColor) { linkedPostText(text, linkColor) }
    ClickableText(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        onClick = { offset ->
            val link = annotated.getStringAnnotations("post-link", offset, offset).firstOrNull()?.item
                ?: return@ClickableText
            try {
                uriHandler.openUri(link)
            } catch (error: IllegalArgumentException) {
                Log.w("Posts", "Could not open the post link.", error)
                Toast.makeText(
                    context,
                    postsText(language, "Could not open this link."),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    )
}

private fun linkedPostText(text: String, linkColor: Color) = buildAnnotatedString {
    val pattern = Regex("https?://[^\\s<>]+|www\\.[^\\s<>]+", RegexOption.IGNORE_CASE)
    var cursor = 0
    for (match in pattern.findAll(text)) {
        val raw = match.value
        val clean = raw.trimEnd('.', ',', '!', '?', ')', ']', '}', '"', '\'')
        if (clean.isBlank()) continue
        append(text.substring(cursor, match.range.first))
        val url = if (clean.startsWith("www.", ignoreCase = true)) "https://$clean" else clean
        pushStringAnnotation("post-link", url)
        pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        append(clean)
        pop()
        pop()
        append(raw.substring(clean.length))
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}

@Composable
private fun PostCommentsDialog(
    uid: String,
    post: PostItem,
    language: AppLanguage,
    repository: PostsRepository,
    onDismiss: () -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme = postsThemeTokens(LocalDostThemePreset.current)
    var comments by remember(post.id) { mutableStateOf(emptyList<PostComment>()) }
    var text by rememberSaveable(post.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var commentsLoading by remember { mutableStateOf(true) }
    var blockedAuthorUids by remember(uid, post.id) { mutableStateOf<Set<String>?>(null) }

    LaunchedEffect(uid, post.id) {
        blockedAuthorUids = null
        commentsLoading = true
        error = null
        try {
            blockedAuthorUids = repository.blockedPostAuthors(uid)
        } catch (errorValue: CancellationException) {
            throw errorValue
        } catch (errorValue: Exception) {
            error = postsFailure(language, errorValue, "Could not load comments.")
            commentsLoading = false
        }
    }
    DisposableEffect(uid, post.id, blockedAuthorUids) {
        val registration = blockedAuthorUids?.let { hiddenAuthors ->
            repository.listenComments(
                uid,
                post.id,
                hiddenAuthors,
                onComments = {
                    comments = it
                    commentsLoading = false
                },
                onError = {
                    error = postsFailure(language, it, "Could not load comments.")
                    commentsLoading = false
                }
            )
        }
        onDispose { registration?.remove() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            color = theme.cardBackground
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        postsText(language, "Comments"),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = postsText(language, "Close comments"),
                            tint = theme.accent
                        )
                    }
                }
                if (commentsLoading) {
                    Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (comments.isEmpty()) {
                    Text(postsText(language, "No comments yet."), modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(comments, key = { it.id }) { comment ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(comment.authorDisplayName, fontWeight = FontWeight.SemiBold)
                                    LinkedPostText(comment.text, language)
                                }
                                if (comment.authorUid == uid) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.deleteComment(uid, post.id, comment.id)
                                            } catch (errorValue: CancellationException) {
                                                throw errorValue
                                            } catch (errorValue: Exception) {
                                                error = postsFailure(language, errorValue, "Could not delete your comment.")
                                            }
                                        }
                                    }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = postsText(language, "Delete your comment"),
                                            tint = theme.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= POSTS_COMMENT_MAX_CHARS) text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(postsText(language, "Write a comment")) },
                    supportingText = { Text(postsText(language, "Use @handle to mention a Circle contact.")) },
                    enabled = !sending,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.accent,
                        unfocusedBorderColor = theme.secondaryText,
                        focusedLabelColor = theme.accent,
                        unfocusedLabelColor = theme.secondaryText,
                        cursorColor = theme.accent
                    ),
                    maxLines = 4
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                        enabled = text.isNotBlank() && !sending,
                        onClick = {
                            sending = true
                            error = null
                            scope.launch {
                                var commentId: String? = null
                                try {
                                    val mentionedUids = resolveCircleMentions(context, uid, text)
                                    repository.validateMentionTargets(uid, mentionedUids)
                                    commentId = repository.addComment(uid, post, text, mentionedUids)
                                    text = ""
                                } catch (errorValue: CancellationException) {
                                    throw errorValue
                                } catch (errorValue: Exception) {
                                    error = postsFailure(language, errorValue, "Could not post your comment.")
                                }
                                if (commentId != null) {
                                    try {
                                        repository.notifyComment(uid, post.id, commentId)
                                    } catch (errorValue: CancellationException) {
                                        throw errorValue
                                    } catch (errorValue: Exception) {
                                        onNotice(
                                            buildString {
                                                append(postsText(language, "Comment posted, but its notification could not be sent."))
                                                errorValue.message?.takeIf(String::isNotBlank)?.let {
                                                    append('\n')
                                                    append(it)
                                                }
                                            }
                                        )
                                    }
                                }
                                sending = false
                            }
                        }
                    ) {
                        if (sending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Send, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(postsText(language, "Send"))
                    }
                }
            }
        }
    }
}

@Composable
private fun PostReportDialog(
    uid: String,
    post: PostItem,
    language: AppLanguage,
    repository: PostsRepository,
    onDismiss: () -> Unit,
    onComplete: () -> Unit
) {
    var reason by rememberSaveable(post.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val theme = postsThemeTokens(LocalDostThemePreset.current)

    // TODO(posts): Add a staffed admin review queue; reports are stored but do not trigger automatic action.
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.cardBackground,
        title = { Text(postsText(language, "Report post")) },
        text = {
            Column {
                Text(postsText(language, "Tell us why this post should be reviewed."))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= 500) reason = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(postsText(language, "Reason")) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.accent,
                        unfocusedBorderColor = theme.secondaryText,
                        focusedLabelColor = theme.accent,
                        unfocusedLabelColor = theme.secondaryText,
                        cursorColor = theme.accent
                    ),
                    maxLines = 4
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                enabled = reason.isNotBlank() && !submitting,
                onClick = {
                    submitting = true
                    scope.launch {
                        try {
                            repository.reportPost(uid, post, reason)
                            onComplete()
                        } catch (errorValue: CancellationException) {
                            throw errorValue
                        } catch (errorValue: Exception) {
                            error = postsFailure(language, errorValue, "Could not submit the report.")
                        } finally {
                            submitting = false
                        }
                    }
                }
            ) {
                Text(postsText(language, if (submitting) "Sending…" else "Submit"))
            }
        },
        dismissButton = {
            TextButton(
                colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                onClick = onDismiss
            ) { Text(postsText(language, "Cancel")) }
        }
    )
}

@Composable
private fun PostsComposerDialog(
    uid: String,
    language: AppLanguage,
    repository: PostsRepository,
    allowPublicAudience: Boolean,
    onDismiss: () -> Unit,
    onPublished: () -> Unit,
    editingPost: PostItem? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme = postsThemeTokens(LocalDostThemePreset.current)
    val draftStore = remember(uid) { uid.takeIf(String::isNotBlank)?.let { PostsDraftStore(context, it) } }
    var draft by remember(uid, editingPost?.id) {
        mutableStateOf(
            editingPost?.let {
                LocalPostsDraft(text = it.text, audience = it.audience)
            } ?: LocalPostsDraft()
        )
    }
    var draftLoaded by remember(uid, editingPost?.id) { mutableStateOf(editingPost != null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var showDiscardConfirmation by remember { mutableStateOf(false) }
    val latestDraft by rememberUpdatedState(draft)
    val latestDraftLoaded by rememberUpdatedState(draftLoaded)
    val latestBusy by rememberUpdatedState(busy)

    LaunchedEffect(uid, editingPost?.id, allowPublicAudience) {
        if (editingPost == null && draftStore != null) {
            try {
                val savedDraft = withContext(Dispatchers.IO) { draftStore.load() }
                draft = if (!allowPublicAudience
                    && savedDraft.audience == PostsAudience.PUBLIC
                    && savedDraft.serverPostId == null
                ) {
                    savedDraft.copy(audience = PostsAudience.CIRCLE)
                } else {
                    savedDraft
                }
                if (!allowPublicAudience
                    && savedDraft.audience == PostsAudience.PUBLIC
                    && savedDraft.serverPostId != null
                ) {
                    error = postsText(
                        language,
                        "A saved Public draft can only be continued by an adult-eligible account."
                    )
                }
            } catch (errorValue: CancellationException) {
                throw errorValue
            } catch (errorValue: IOException) {
                error = postsFailure(language, errorValue, "Could not load the post draft.")
            }
            draftLoaded = true
        }
    }
    LaunchedEffect(draft, draftLoaded, editingPost?.id) {
        if (draftLoaded && editingPost == null && draftStore != null && !busy) {
            delay(350)
            try {
                withContext(Dispatchers.IO) { draftStore.save(draft) }
            } catch (errorValue: CancellationException) {
                throw errorValue
            } catch (errorValue: IOException) {
                error = postsFailure(language, errorValue, "Could not save the post draft.")
            }
        }
    }
    DisposableEffect(draftStore, editingPost?.id) {
        onDispose {
            if (editingPost == null && latestDraftLoaded && !latestBusy) {
                try {
                    draftStore?.save(latestDraft)
                } catch (errorValue: IOException) {
                    Log.e("Posts", "Could not flush the post draft when its composer closed.", errorValue)
                }
            }
        }
    }

    fun stopAudioRecording() {
        val current = recorder ?: return
        val file = recordingFile
        var usable = false
        try {
            current.stop()
            usable = true
        } catch (errorValue: RuntimeException) {
            Log.w("Posts", "Audio recorder stopped without a playable sample.", errorValue)
        } finally {
            current.release()
            recorder = null
            recordingFile = null
            recording = false
        }
        if (!usable || file == null || !file.isFile || file.length() == 0L) {
            file?.delete()
            error = postsText(language, "The audio clip was too short or could not be recorded.")
            return
        }
        scope.launch {
            try {
                val imported = draftStore?.importAudioRecording(file, draft.media)
                    ?: throw IOException("The post draft is unavailable.")
                draft = draft.copy(media = draft.media + imported)
                error = null
            } catch (errorValue: CancellationException) {
                throw errorValue
            } catch (errorValue: Exception) {
                file.delete()
                error = postsFailure(language, errorValue, "Could not save the audio recording.")
            }
        }
    }

    fun startAudioRecording() {
        if (draftStore == null) {
            error = postsText(language, "Sign in with Firebase to create a post.")
            return
        }
        val file = try {
            draftStore.newAudioRecordingFile()
        } catch (errorValue: IOException) {
            error = postsFailure(language, errorValue, "Could not create an audio recording file.")
            return
        }
        val mediaRecorder = MediaRecorder()
        try {
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setMaxDuration(POSTS_AUDIO_MAX_DURATION_MS.toInt())
            mediaRecorder.setOutputFile(file.absolutePath)
            mediaRecorder.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    stopAudioRecording()
                }
            }
            mediaRecorder.prepare()
            mediaRecorder.start()
            recorder = mediaRecorder
            recordingFile = file
            recording = true
            error = null
        } catch (errorValue: RuntimeException) {
            mediaRecorder.release()
            file.delete()
            error = postsText(language, "Could not start audio recording. Check microphone permission and try again.")
        } catch (errorValue: IOException) {
            mediaRecorder.release()
            file.delete()
            error = postsFailure(language, errorValue, "Could not start audio recording.")
        }
    }

    val audioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startAudioRecording()
        else error = postsText(language, "Microphone permission is required to record audio.")
    }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                for (uri in uris) {
                    try {
                        val store = draftStore ?: throw IOException("Sign in with Firebase to create a post.")
                        val imported = store.importMedia(uri, draft.media)
                        draft = draft.copy(media = draft.media + imported)
                    } catch (errorValue: CancellationException) {
                        throw errorValue
                    } catch (errorValue: Exception) {
                        error = postsFailure(language, errorValue, "Could not attach the selected image.")
                        break
                    }
                }
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val store = draftStore ?: throw IOException("Sign in with Firebase to create a post.")
                    val imported = store.importMedia(uri, draft.media)
                    draft = draft.copy(media = draft.media + imported)
                    error = null
                } catch (errorValue: CancellationException) {
                    throw errorValue
                } catch (errorValue: Exception) {
                    error = postsFailure(language, errorValue, "Could not attach the audio file.")
                }
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val store = draftStore ?: throw IOException("Sign in with Firebase to create a post.")
                    val imported = store.importMedia(uri, draft.media)
                    draft = draft.copy(media = draft.media + imported)
                    error = null
                } catch (errorValue: CancellationException) {
                    throw errorValue
                } catch (errorValue: Exception) {
                    error = postsFailure(language, errorValue, "Could not attach the video file.")
                }
            }
        }
    }
    val videoCapture = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            scope.launch {
                try {
                    val store = draftStore ?: throw IOException("Sign in with Firebase to create a post.")
                    val imported = store.importMedia(uri, draft.media)
                    draft = draft.copy(media = draft.media + imported)
                    error = null
                } catch (errorValue: CancellationException) {
                    throw errorValue
                } catch (errorValue: Exception) {
                    error = postsFailure(language, errorValue, "Could not attach the recorded video.")
                }
            }
        }
    }

    BackHandler(enabled = recording) { stopAudioRecording() }
    val currentRecorder by rememberUpdatedState(recorder)
    val currentRecordingFile by rememberUpdatedState(recordingFile)
    DisposableEffect(Unit) {
        onDispose {
            currentRecorder?.let { active ->
                try {
                    active.stop()
                } catch (errorValue: RuntimeException) {
                    Log.w("Posts", "Audio recording was discarded when the composer closed.", errorValue)
                } finally {
                    active.release()
                    currentRecordingFile?.delete()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (!busy && !recording) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !busy && !recording,
            dismissOnClickOutside = false
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = theme.pageBackground) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(theme.headerBackground)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        enabled = !busy && !recording,
                        onClick = onDismiss
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = postsText(language, "Close composer"),
                            tint = theme.accent
                        )
                    }
                    Text(
                        if (editingPost == null) postsText(language, "New post")
                        else postsText(language, "Edit post"),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                        color = theme.headerContent
                    )
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                        enabled = !busy && draftLoaded && !recording,
                        onClick = {
                            if (draft.text.isBlank()
                                && draft.media.isEmpty()
                                && editingPost?.media.isNullOrEmpty()
                            ) {
                                error = postsText(language, "Add text or media before posting.")
                                return@TextButton
                            }
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    if (editingPost != null) {
                                        repository.updateText(uid, editingPost, draft.text)
                                    } else {
                                        val postDraft = draft.copy(
                                            serverPostId = draft.serverPostId ?: UUID.randomUUID().toString()
                                        )
                                        draft = postDraft
                                        withContext(Dispatchers.IO) { draftStore?.save(postDraft) }
                                        repository.publishDraft(uid, postDraft)
                                        withContext(Dispatchers.IO) {
                                            draftStore?.clear()
                                        }
                                    }
                                    onPublished()
                                } catch (errorValue: CancellationException) {
                                    throw errorValue
                                } catch (errorValue: Exception) {
                                    error = postsFailure(language, errorValue, "Could not publish the post. Retry.")
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(postsText(language, if (editingPost == null) "Post" else "Save"))
                    }
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = draft.text,
                        onValueChange = {
                            if (it.length <= POSTS_TEXT_MAX_CHARS) {
                                draft = draft.copy(text = it)
                                error = null
                            } else {
                                error = postsText(language, "Posts can contain up to %1\$d characters.", POSTS_TEXT_MAX_CHARS)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp),
                        label = { Text(postsText(language, "Write something…")) },
                        supportingText = {
                            Text(
                                postsText(
                                    language,
                                    "%1\$d/%2\$d characters · Emoji and links are supported.",
                                    draft.text.length,
                                    POSTS_TEXT_MAX_CHARS
                                )
                            )
                        },
                        enabled = !busy,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.accent,
                            unfocusedBorderColor = theme.secondaryText,
                            focusedLabelColor = theme.accent,
                            unfocusedLabelColor = theme.secondaryText,
                            cursorColor = theme.accent
                        ),
                        maxLines = 10
                    )
                    if (editingPost != null) {
                        // TODO(posts): Add media replacement on edit; this composer currently preserves attachments.
                        Text(
                            postsText(language, "Privacy is fixed after publishing. Attached media cannot be changed while editing."),
                            color = theme.secondaryText
                        )
                    } else {
                        Text(postsText(language, "Who can see this post?"), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = draft.audience == PostsAudience.CIRCLE,
                                enabled = draft.serverPostId == null && !busy,
                                onClick = { draft = draft.copy(audience = PostsAudience.CIRCLE) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = theme.selectedFilterBackground,
                                    selectedLabelColor = theme.selectedFilterContent,
                                    labelColor = theme.headerContent
                                ),
                                label = { Text(postsText(language, "Circle")) }
                            )
                            if (allowPublicAudience) {
                                FilterChip(
                                    selected = draft.audience == PostsAudience.PUBLIC,
                                    enabled = draft.serverPostId == null && !busy,
                                    onClick = { draft = draft.copy(audience = PostsAudience.PUBLIC) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = theme.selectedFilterBackground,
                                        selectedLabelColor = theme.selectedFilterContent,
                                        labelColor = theme.headerContent
                                    ),
                                    label = { Text(postsText(language, "Public")) }
                                )
                            }
                        }
                        Text(
                            if (draft.audience == PostsAudience.CIRCLE) {
                                if (allowPublicAudience) {
                                    postsText(language, "Visible to your accepted Circle contacts.")
                                } else {
                                    postsText(language, "Public posts require current adult eligibility.")
                                }
                            } else {
                                postsText(language, "Visible to eligible adults; only your public profile name is shown.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.secondaryText
                        )
                    }
                    if (editingPost == null) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                modifier = Modifier.clip(RoundedCornerShape((theme.cardCornerDp / 2).dp))
                                    .background(theme.actionBackground),
                                colors = ButtonDefaults.textButtonColors(contentColor = theme.actionContent),
                                enabled = draft.serverPostId == null && !busy,
                                onClick = { imagePicker.launch(arrayOf("image/*")) }
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(postsText(language, "Images"))
                            }
                            TextButton(
                                modifier = Modifier.clip(RoundedCornerShape((theme.cardCornerDp / 2).dp))
                                    .background(theme.actionBackground),
                                colors = ButtonDefaults.textButtonColors(contentColor = theme.actionContent),
                                enabled = draft.serverPostId == null && !busy,
                                onClick = { audioPicker.launch(arrayOf("audio/*")) }
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(postsText(language, "Audio"))
                            }
                            TextButton(
                                modifier = Modifier.clip(RoundedCornerShape((theme.cardCornerDp / 2).dp))
                                    .background(theme.actionBackground),
                                colors = ButtonDefaults.textButtonColors(contentColor = theme.actionContent),
                                enabled = draft.serverPostId == null && !busy,
                                onClick = { videoPicker.launch(arrayOf("video/*")) }
                            ) {
                                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(postsText(language, "Video"))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                                enabled = draft.serverPostId == null && !busy && !recording,
                                onClick = {
                                    if (ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    ) {
                                        startAudioRecording()
                                    } else {
                                        audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            ) {
                                Icon(
                                    if (recording) Icons.Filled.Stop else Icons.Filled.Mic,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(postsText(language, if (recording) "Stop audio" else "Record audio"))
                            }
                            TextButton(
                                colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                                enabled = draft.serverPostId == null && !busy && !recording,
                                onClick = {
                                    try {
                                        videoCapture.launch(
                                            Intent(MediaStore.ACTION_VIDEO_CAPTURE)
                                                .putExtra(MediaStore.EXTRA_DURATION_LIMIT, 15)
                                        )
                                    } catch (errorValue: ActivityNotFoundException) {
                                        error = postsText(language, "No camera app is available to record video.")
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(postsText(language, "Record video"))
                            }
                        }
                        if (draft.serverPostId != null) {
                            Text(
                                postsText(language, "Upload interrupted. Retry Post to resume, or discard this draft to change its attachments. Server uploads expire after 30 days of inactivity; your local draft remains."),
                                color = theme.accent
                            )
                        }
                        if (draft.media.isNotEmpty()) {
                            Text(postsText(language, "Attachments (%1\$d)", draft.media.size))
                            draft.media.forEach { media ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        postsText(
                                            language,
                                            if (media.mediaType == "image") "Images · %1\$s"
                                            else if (media.mediaType == "audio") "Audio · %1\$s"
                                            else "Video · %1\$s",
                                            media.sizeBytes.asMegabytes(language)
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(
                                            contentColor = theme.accent
                                        ),
                                        enabled = draft.serverPostId == null && !busy,
                                        onClick = {
                                            try {
                                                draftStore?.removeMedia(media.assetId)
                                                draft = draft.copy(media = draft.media - media)
                                            } catch (errorValue: IOException) {
                                                error = postsFailure(language, errorValue, "Could not remove this attachment.")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = postsText(language, "Remove attachment")
                                        )
                                    }
                                }
                            }
                        }
                    } else if (editingPost.media.isNotEmpty()) {
                        Text(postsText(language, "This edit keeps the attached media unchanged."))
                    }
                    if (recording) {
                        Text(postsText(language, "Recording audio · Maximum %1\$d seconds", 30))
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (editingPost == null) {
                        TextButton(
                            colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                            enabled = !busy && !recording,
                            onClick = { showDiscardConfirmation = true }
                        ) { Text(postsText(language, "Discard draft")) }
                    }
                }
            }
        }
    }

    if (showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmation = false },
            containerColor = theme.cardBackground,
            title = { Text(postsText(language, "Discard this draft?")) },
            text = { Text(postsText(language, "The saved text and attached files will be removed.")) },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                draft.serverPostId?.let { repository.deleteDraft(uid, it) }
                                withContext(Dispatchers.IO) { draftStore?.clear() }
                                showDiscardConfirmation = false
                                onDismiss()
                            } catch (errorValue: CancellationException) {
                                throw errorValue
                            } catch (errorValue: Exception) {
                                error = postsFailure(language, errorValue, "Could not discard the post draft.")
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(postsText(language, "Discard")) }
            },
            dismissButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = theme.accent),
                    onClick = { showDiscardConfirmation = false }
                ) {
                    Text(postsText(language, "Keep draft"))
                }
            }
        )
    }
}

private suspend fun resolveCircleMentions(
    context: Context,
    uid: String,
    text: String
): List<String> {
    val handles = Regex("(?<![A-Za-z0-9_])@([a-z][a-z0-9_]{2,19})")
        .findAll(text)
        .map { it.groupValues[1] }
        .distinct()
        .take(10)
        .toList()
    if (handles.isEmpty()) return emptyList()
    val app = FirebaseApp.getApps(context.applicationContext).firstOrNull()
    val api = PeopleCallApiClient(context, app)
    return handles.map { api.lookupCircleHandle(uid, it) }
        .distinct()
        .filterNot { it == uid }
}

private fun sampledBitmap(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 1440 || bounds.outHeight / sampleSize > 1440) {
        sampleSize *= 2
    }
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sampleSize }
    )
}

private fun Long.asMegabytes(language: AppLanguage): String =
    String.format(Locale.forLanguageTag(language.storageCode), "%.1f MB", this / 1024.0 / 1024.0)

