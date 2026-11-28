package com.portfoliosense.ai.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.portfoliosense.ai.data.PortfolioApi
import com.portfoliosense.ai.ui.components.ProgressBanner
import com.portfoliosense.ai.ui.screens.AccountScreen
import com.portfoliosense.ai.ui.screens.DashboardScreen
import com.portfoliosense.ai.ui.screens.HoldingsScreen
import com.portfoliosense.ai.ui.screens.LearnScreen
import com.portfoliosense.ai.ui.screens.MarketsScreen
import com.portfoliosense.ai.ui.theme.PortfolioTheme

enum class Destination(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    HOLDINGS("Holdings", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
    MARKETS("Markets", Icons.AutoMirrored.Outlined.ShowChart, Icons.AutoMirrored.Filled.ShowChart),
    ACCOUNT("Account", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
    LEARN("Learn", Icons.Outlined.School, Icons.Filled.School),
}

@Composable
fun PortfolioSenseRoot(vm: PortfolioViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var destination by rememberSaveable { mutableStateOf(Destination.DASHBOARD) }
    val snackbarHost = remember { SnackbarHostState() }
    val tabStates = rememberSaveableStateHolder()
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(vm) { vm.messages.collect { snackbarHost.showSnackbar(it) } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.onFilesPicked(uris)
    }
    val pickFiles: () -> Unit = { picker.launch(PortfolioApi.PICKER_MIME_TYPES) }

    // Predictive back: secondary tabs return to the dashboard before leaving the app.
    BackHandler(enabled = destination != Destination.DASHBOARD) { destination = Destination.DASHBOARD }

    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = cs.onPrimaryContainer,
            selectedTextColor = cs.primary,
            indicatorColor = cs.primaryContainer,
            unselectedIconColor = cs.onSurfaceVariant,
            unselectedTextColor = cs.onSurfaceVariant,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = cs.onPrimaryContainer,
            selectedTextColor = cs.primary,
            indicatorColor = cs.primaryContainer,
            unselectedIconColor = cs.onSurfaceVariant,
            unselectedTextColor = cs.onSurfaceVariant,
        ),
    )

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Destination.entries.forEach { d ->
                val selected = d == destination
                item(
                    selected = selected,
                    onClick = { destination = d },
                    icon = { Icon(if (selected) d.selectedIcon else d.icon, contentDescription = null) },
                    label = { Text(d.label) },
                    colors = itemColors,
                )
            }
        },
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            navigationBarContainerColor = cs.surfaceContainerLow,
            navigationRailContainerColor = cs.surfaceContainerLow,
            navigationDrawerContainerColor = cs.surfaceContainerLow,
        ),
        containerColor = cs.background,
    ) {
        Scaffold(
            topBar = {
                PortfolioTopBar(
                    onGlobalSearch = { query ->
                        vm.setHoldingsSearch(query)
                        destination = Destination.HOLDINGS
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHost) },
            containerColor = cs.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                Crossfade(targetState = destination, animationSpec = tween(220), label = "destination") { d ->
                    tabStates.SaveableStateProvider(d.name) {
                        when (d) {
                            Destination.DASHBOARD -> DashboardScreen(
                                state = state,
                                onSelectFiles = pickFiles,
                                onAnalyze = vm::reanalyze,
                                onViewAllHoldings = { destination = Destination.HOLDINGS },
                            )
                            Destination.HOLDINGS -> HoldingsScreen(
                                holdings = state.dashboard.holdings,
                                isIllustrative = state.dashboard.isIllustrative,
                                query = state.holdingsQuery,
                                onFilterChange = vm::setHoldingsFilter,
                                onSortChange = vm::setHoldingsSort,
                                onSearchChange = vm::setHoldingsSearch,
                                onSelectFiles = pickFiles,
                            )
                            Destination.MARKETS -> MarketsScreen()
                            Destination.ACCOUNT -> AccountScreen(
                                state = state,
                                onSaveBaseUrl = vm::setBaseUrl,
                                onResetBaseUrl = vm::resetBaseUrl,
                            )
                            Destination.LEARN -> LearnScreen(state = state)
                        }
                    }
                }
                ProgressBanner(state.progressMessage, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortfolioTopBar(onGlobalSearch: (String) -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val cs = MaterialTheme.colorScheme

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = cs.background,
            scrolledContainerColor = cs.surfaceContainer,
            titleContentColor = cs.onSurface,
            actionIconContentColor = cs.onSurfaceVariant,
        ),
        title = {
            if (searching) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search holdings, ISIN, category…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        val q = query.trim()
                        if (q.isNotEmpty()) {
                            onGlobalSearch(q)
                            query = ""
                            searching = false
                            keyboard?.hide()
                        }
                    }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHigh,
                        unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(PortfolioTheme.finance.accentGradient),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Insights, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                    }
                    Text("PortfolioSense AI", style = MaterialTheme.typography.titleLarge)
                }
            }
        },
        actions = {
            if (searching) {
                IconButton(onClick = { searching = false; query = "" }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close search")
                }
            } else {
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search holdings")
                }
            }
        },
    )
}
