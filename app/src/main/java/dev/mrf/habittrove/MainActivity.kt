package dev.mrf.habittrove

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.mrf.habittrove.ui.HabitTroveUiState
import dev.mrf.habittrove.ui.HabitTroveViewModel
import dev.mrf.habittrove.ui.screens.coins.CoinsScreen
import dev.mrf.habittrove.ui.screens.habits.HabitsScreen
import dev.mrf.habittrove.ui.screens.settings.SettingsScreen
import dev.mrf.habittrove.ui.screens.wishlist.WishlistScreen
import dev.mrf.habittrove.ui.theme.HabitTroveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: HabitTroveViewModel = viewModel(factory = HabitTroveViewModel.Factory)
            val ui by vm.uiState.collectAsStateWithLifecycle()
            val dark = when (ui.local.settings.darkMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            HabitTroveTheme(darkTheme = dark, dynamicColor = ui.local.settings.dynamicColor) {
                HabitTroveAppShell(vm = vm, ui = ui)
            }
        }
    }
}

private data class Dest(val route: String, val label: String, val icon: ImageVector)

private val destinations = listOf(
    Dest("habits", "Habits", Icons.Rounded.CheckCircle),
    Dest("wishlist", "Rewards", Icons.Rounded.Favorite),
    Dest("coins", "Coins", Icons.Rounded.Savings),
    Dest("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
fun HabitTroveAppShell(vm: HabitTroveViewModel, ui: HabitTroveUiState) {
    val navController = rememberNavController()

    Scaffold(
        bottomBar = {
            NavigationBar {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination
                destinations.forEach { dest ->
                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(dest.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "habits",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("habits") { HabitsScreen(ui = ui, vm = vm) }
            composable("wishlist") { WishlistScreen(ui = ui, vm = vm) }
            composable("coins") { CoinsScreen(ui = ui, vm = vm) }
            composable("settings") { SettingsScreen(ui = ui, vm = vm) }
        }
    }
}
