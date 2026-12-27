package com.infinitealarm.app.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.infinitealarm.app.AppContainer

sealed class Screen(val route: String) {
    data object Alarms : Screen("alarms")
    data object ExceptDates : Screen("except_dates")
    data object Setup : Screen("setup")
    data object BulkGenerator : Screen("bulk_generator")
    data object AlarmEditor : Screen("alarm_editor/{alarmId}") {
        const val ARG_ALARM_ID = "alarmId"
        fun createRoute(alarmId: Long = -1L): String = "alarm_editor/$alarmId"
    }
}

private data class BottomNavTab(
    val screen: Screen,
    val label: String,
    val icon: ImageVector
)

private val BOTTOM_NAV_TABS = listOf(
    BottomNavTab(Screen.Alarms, "Alarms", Icons.Default.Alarm),
    BottomNavTab(Screen.ExceptDates, "Except Dates", Icons.Default.EventBusy),
    BottomNavTab(Screen.Setup, "Settings", Icons.Default.Tune)
)

private val TOP_LEVEL_ROUTES = setOf(
    Screen.Alarms.route,
    Screen.ExceptDates.route,
    Screen.Setup.route
)

@Composable
fun InfiniteAlarmNavHost(
    appContainer: AppContainer,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = currentDestination?.route in TOP_LEVEL_ROUTES

    val alarmListViewModel: AlarmListViewModel = viewModel(
        factory = AlarmListViewModel.provideFactory(
            repository = appContainer.alarmRepository,
            alarmPreferences = appContainer.alarmPreferences
        )
    )

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    BOTTOM_NAV_TABS.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any { it.route == tab.screen.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTopLevel(tab.screen.route) },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Alarms.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(Screen.Alarms.route) {
                AlarmListScreen(
                    viewModel = alarmListViewModel,
                    onNavigateToBulkGenerator = {
                        navController.navigate(Screen.BulkGenerator.route)
                    },
                    onNavigateToSingleEditor = { alarmId ->
                        navController.navigate(Screen.AlarmEditor.createRoute(alarmId))
                    },
                    onNavigateToSetup = {
                        navigateToTopLevel(Screen.Setup.route)
                    }
                )
            }

            composable(Screen.ExceptDates.route) {
                ExceptDatesScreen(
                    repository = appContainer.alarmRepository
                )
            }

            composable(Screen.Setup.route) {
                PermissionsScreen(
                    alarmPreferences = appContainer.alarmPreferences
                )
            }

            composable(Screen.BulkGenerator.route) {
                BulkGeneratorSheet(
                    repository = appContainer.alarmRepository,
                    alarmPreferences = appContainer.alarmPreferences,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Screen.AlarmEditor.route,
                arguments = listOf(
                    navArgument(Screen.AlarmEditor.ARG_ALARM_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) { entry ->
                val alarmId = entry.arguments?.getLong(Screen.AlarmEditor.ARG_ALARM_ID) ?: -1L
                AlarmEditorScreen(
                    alarmId = alarmId,
                    repository = appContainer.alarmRepository,
                    alarmPreferences = appContainer.alarmPreferences,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }

    FirstLaunchPermissionsModal()
}
