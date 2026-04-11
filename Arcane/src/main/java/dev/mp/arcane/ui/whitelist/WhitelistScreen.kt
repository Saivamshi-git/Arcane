package dev.mp.arcane.ui.whitelist

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.UserHandle
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import dev.mp.arcane.R
import kotlinx.coroutines.launch

@Stable
data class WhitelistedApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val isWhitelisted: Boolean,
    val user: UserHandle
)

sealed interface AllowedAppsState {
    data object Loading : AllowedAppsState
    data class Success(val apps: List<WhitelistedApp>) : AllowedAppsState
}

private val tabTitles = listOf("Notification Whitelist", "App Block")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WhitelistScreen(
    onBackPress: () -> Unit,
    // Whitelist tab
    uiState: AllowedAppsState,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onToggle: (WhitelistedApp) -> Unit,
    // Block tab
    blockUiState: BlockAppsState,
    blockSearchQuery: String,
    onBlockSearchQueryChange: (String) -> Unit,
    onToggleBlock: (BlockedApp) -> Unit,
) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    // Sync search query between current page's query state and the search bar
    val activeQuery = if (pagerState.currentPage == 0) searchQuery else blockSearchQuery
    val onActiveQueryChange: (String) -> Unit = if (pagerState.currentPage == 0)
        onSearchQueryChange else onBlockSearchQueryChange

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                MediumTopAppBar(
                    title = {
                        Text(stringResource(R.string.whitelist_apps_title))
                    },
                    navigationIcon = {
                        IconButton(onClick = { onBackPress() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    scrollBehavior = scrollBehavior
                )

                // Tab row
                PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                    tabTitles.forEachIndexed { index, title ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                coroutineScope.launch { pagerState.animateScrollToPage(index) }
                            },
                            text = { Text(title) }
                        )
                    }
                }

                OutlinedTextField(
                    value = activeQuery,
                    onValueChange = onActiveQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = {
                        Text(
                            "Search apps...",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (activeQuery.isNotEmpty()) {
                            IconButton(onClick = { onActiveQueryChange("") }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    )
                )
            }
        }
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { page ->
            when (page) {
                0 -> WhitelistPage(
                    uiState = uiState,
                    onToggle = onToggle
                )
                1 -> BlockAppsPage(
                    state = blockUiState,
                    onToggleBlock = onToggleBlock
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// PAGE 1 – Notification Whitelist
// ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WhitelistPage(
    uiState: AllowedAppsState,
    onToggle: (WhitelistedApp) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when (uiState) {
            is AllowedAppsState.Loading -> {
                ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }
            is AllowedAppsState.Success -> {
                if (uiState.apps.isEmpty()) {
                    Text(
                        text = "No apps found",
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.apps,
                            key = { _, app -> app.packageName + app.user.hashCode() }
                        ) { index, app ->
                            WhitelistItem(
                                app = app,
                                index = index,
                                listSize = uiState.apps.size,
                                onToggle = { onToggle(app) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// PAGE 2 – App Block
// ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BlockAppsPage(
    state: BlockAppsState,
    onToggleBlock: (BlockedApp) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when (state) {
            is BlockAppsState.Loading -> {
                ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }
            is BlockAppsState.Success -> {
                if (state.apps.isEmpty()) {
                    Text(
                        text = "No apps found",
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        itemsIndexed(
                            items = state.apps,
                            key = { _, app -> app.packageName + app.user.hashCode() }
                        ) { index, app ->
                            BlockAppItem(
                                app = app,
                                index = index,
                                listSize = state.apps.size,
                                onToggle = { onToggleBlock(app) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// ITEMS
// ────────────────────────────────────────────────────────

@Composable
fun WhitelistItem(
    app: WhitelistedApp,
    index: Int,
    listSize: Int,
    onToggle: () -> Unit
) {
    val shape = cardShape(index, listSize)

    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + scaleIn(
            initialScale = 0.95f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
        ),
        exit = fadeOut() + shrinkVertically()
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = shape
        ) {
            ListItem(
                modifier = Modifier
                    .clickable(onClick = onToggle)
                    .padding(4.dp),
                headlineContent = {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                },
                leadingContent = {
                    Image(
                        painter = BitmapPainter(app.icon),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                },
                trailingContent = {
                    Checkbox(
                        checked = app.isWhitelisted,
                        onCheckedChange = { onToggle() }
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

@Composable
fun BlockAppItem(
    app: BlockedApp,
    index: Int,
    listSize: Int,
    onToggle: () -> Unit
) {
    val shape = cardShape(index, listSize)

    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + scaleIn(
            initialScale = 0.95f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
        ),
        exit = fadeOut() + shrinkVertically()
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = shape
        ) {
            ListItem(
                modifier = Modifier
                    .clickable(onClick = onToggle)
                    .padding(4.dp),
                headlineContent = {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                },
                leadingContent = {
                    Image(
                        painter = BitmapPainter(app.icon),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                },
                trailingContent = {
                    Checkbox(
                        checked = app.isBlocked,
                        onCheckedChange = { onToggle() }
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

// ────────────────────────────────────────────────────────
// HELPERS
// ────────────────────────────────────────────────────────

private fun cardShape(index: Int, listSize: Int) = when {
    listSize == 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(
        topStart = 24.dp, topEnd = 24.dp,
        bottomStart = 6.dp, bottomEnd = 6.dp
    )
    index == listSize - 1 -> RoundedCornerShape(
        topStart = 6.dp, topEnd = 6.dp,
        bottomStart = 24.dp, bottomEnd = 24.dp
    )
    else -> RoundedCornerShape(6.dp)
}

fun Drawable.toBitmap(): Bitmap {
    if (this is BitmapDrawable) {
        return bitmap
    }
    val bitmap = createBitmap(
        intrinsicWidth.takeIf { it > 0 } ?: 1,
        intrinsicHeight.takeIf { it > 0 } ?: 1,
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bitmap
}
