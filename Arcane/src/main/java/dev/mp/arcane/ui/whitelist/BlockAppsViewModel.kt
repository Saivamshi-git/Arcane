package dev.mp.arcane.ui.whitelist

import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserHandle
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mp.arcane.util.BlockApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BlockedApp(
    val packageName: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.ImageBitmap,
    val isBlocked: Boolean,
    val user: UserHandle
)

sealed interface BlockAppsState {
    data object Loading : BlockAppsState
    data class Success(val apps: List<BlockedApp>) : BlockAppsState
}

class BlockAppsViewModel(
    private val launcherApps: LauncherApps,
    private val packageManager: PackageManager,
    private val currentPackageName: String
) : ViewModel() {

    private val _uiState = mutableStateOf<BlockAppsState>(BlockAppsState.Loading)
    private var allApps = listOf<BlockedApp>()

    private val _searchQuery = mutableStateOf("")
    val searchQuery: State<String> = _searchQuery
    val uiState: State<BlockAppsState> = _uiState

    init {
        loadApps()
    }

    private fun loadApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val profiles = launcherApps.profiles
                val allAppsList = mutableListOf<BlockedApp>()

                profiles.forEach { userHandle ->
                    val launcherActivities = launcherApps.getActivityList(null, userHandle)
                        .distinctBy { it.applicationInfo.packageName }

                    val profileSystemApps =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                            launcherApps.getPreInstalledSystemPackages(userHandle)
                                .mapNotNull { pkg ->
                                    runCatching {
                                        packageManager.getApplicationInfo(pkg, 0)
                                    }.getOrNull()
                                }
                        } else {
                            emptyList()
                        }

                    val combined =
                        (launcherActivities.map { it.applicationInfo } + profileSystemApps)
                            .distinctBy { it.packageName }
                            .filter { it.packageName != currentPackageName }
                            .map { appInfo ->
                                val originalIcon = appInfo.loadIcon(packageManager)
                                val badgedIcon =
                                    packageManager.getUserBadgedIcon(originalIcon, userHandle)
                                BlockedApp(
                                    packageName = appInfo.packageName,
                                    label = appInfo.loadLabel(packageManager).toString(),
                                    icon = badgedIcon.toBitmap().asImageBitmap(),
                                    isBlocked = BlockApps.isBlocked(appInfo.packageName),
                                    user = userHandle
                                )
                            }
                    allAppsList.addAll(combined)
                }
                allAppsList.sortedBy { it.label }
            }
            allApps = apps
            updateFilteredList()
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        updateFilteredList()
    }

    private fun updateFilteredList() {
        val query = _searchQuery.value
        val filtered = if (query.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.contains(query, ignoreCase = true) ||
                        it.packageName.contains(query, ignoreCase = true)
            }
        }
        _uiState.value = BlockAppsState.Success(filtered)
    }

    fun toggleBlock(app: BlockedApp) {
        if (app.isBlocked) BlockApps.unblock(app.packageName)
        else BlockApps.block(app.packageName)

        allApps = allApps.map {
            if (it.packageName == app.packageName && it.user == app.user) {
                it.copy(isBlocked = !it.isBlocked)
            } else {
                it
            }
        }
        updateFilteredList()
    }
}
