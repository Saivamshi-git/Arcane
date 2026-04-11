package dev.mp.arcane.screens

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import dev.mp.arcane.R
import dev.mp.arcane.ui.appusage.AppUsageScreen
import dev.mp.arcane.ui.appusage.AppUsageStats
import dev.mp.arcane.ui.appusage.AppUsageViewModel
import dev.mp.arcane.ui.whitelist.BlockAppsViewModel
import dev.mp.arcane.ui.whitelist.WhitelistScreen
import dev.mp.arcane.ui.whitelist.WhitelistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreenWrapper(
    context: Context,
    usageStatsManager: UsageStatsManager,
    launcherApps: LauncherApps,
    packageManager: PackageManager,
    currentPackageName: String,
    onBackPressed: () -> Unit,
    onAppClick: (AppUsageStats) -> Unit
) {
    val viewModel: AppUsageViewModel = viewModel(
        key = "app_usage_viewmodel",
        factory = object: ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T: ViewModel> create(modelClass: Class<T>): T =
                AppUsageViewModel(
                    context,
                    usageStatsManager,
                    launcherApps,
                    packageManager,
                    currentPackageName
                ) as T
        }
    )

    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            MediumTopAppBar(
                title = { Text(stringResource(R.string.app_usage)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddingValues ->
        AppUsageScreen(
            viewModel = viewModel,
            contentPadding = paddingValues,
            onBackPressed = onBackPressed,
            onAppClick = onAppClick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhitelistScreenWrapper(
    navController: NavController,
    launcherApps: LauncherApps,
    packageManager: PackageManager,
    currentPackageName: String
) {
    val whitelistViewModel: WhitelistViewModel = viewModel(
        key = "whitelist_viewmodel",
        factory = object: ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T: ViewModel> create(modelClass: Class<T>): T =
                WhitelistViewModel(launcherApps, packageManager, currentPackageName) as T
        }
    )

    val blockAppsViewModel: BlockAppsViewModel = viewModel(
        key = "blockapps_viewmodel",
        factory = object: ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T: ViewModel> create(modelClass: Class<T>): T =
                BlockAppsViewModel(launcherApps, packageManager, currentPackageName) as T
        }
    )

    WhitelistScreen(
        onBackPress = { navController.popBackStack() },
        // Whitelist tab
        uiState = whitelistViewModel.uiState.value,
        searchQuery = whitelistViewModel.searchQuery.value,
        onSearchQueryChange = whitelistViewModel::onSearchQueryChange,
        onToggle = whitelistViewModel::toggleWhitelist,
        // Block tab
        blockUiState = blockAppsViewModel.uiState.value,
        blockSearchQuery = blockAppsViewModel.searchQuery.value,
        onBlockSearchQueryChange = blockAppsViewModel::onSearchQueryChange,
        onToggleBlock = blockAppsViewModel::toggleBlock,
    )
}
