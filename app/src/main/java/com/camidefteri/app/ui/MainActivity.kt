package com.camidefteri.app.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.camidefteri.app.R
import com.camidefteri.app.ui.achievements.AchievementsScreen
import com.camidefteri.app.ui.collection.CollectionScreen
import com.camidefteri.app.ui.collection.MosqueListScreen
import com.camidefteri.app.ui.detail.MosqueDetailScreen
import com.camidefteri.app.ui.friends.FriendsScreen
import com.camidefteri.app.ui.map.MapScreen
import com.camidefteri.app.ui.nearby.NearbyScreen
import com.camidefteri.app.ui.settings.SettingsScreen
import com.camidefteri.app.ui.theme.CamiDefteriTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CamiDefteriTheme { CamiDefteriNavHost() }
        }
    }
}

private enum class Tab(val route: String, @param:StringRes val label: Int, val icon: ImageVector) {
    MAP("map", R.string.nav_map, Icons.Filled.Map),
    COLLECTION("collection", R.string.nav_collection, Icons.Filled.Mosque),
    ACHIEVEMENTS("achievements", R.string.nav_badges, Icons.Filled.EmojiEvents),
    FRIENDS("friends", R.string.nav_friends, Icons.Filled.Groups),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings),
}

@Composable
private fun CamiDefteriNavHost() {
    val nav = rememberNavController()
    val vm: MainViewModel = viewModel()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val openMosque: (String) -> Unit = { id -> nav.navigate("mosque/${android.net.Uri.encode(id)}") }

    Scaffold(
        bottomBar = {
            if (Tab.entries.any { it.route == route }) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(stringResource(tab.label), maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Tab.MAP.route, modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            composable(Tab.MAP.route) { MapScreen(vm, onOpenMosque = openMosque, onOpenFind = { nav.navigate("nearby") }) }
            composable("nearby") { NearbyScreen(vm, onBack = { nav.popBackStack() }, onOpenMosque = openMosque) }
            composable(Tab.COLLECTION.route) {
                CollectionScreen(vm, onOpenList = { kind, value ->
                    nav.navigate("list/$kind/${android.net.Uri.encode(value)}")
                })
            }
            composable(Tab.ACHIEVEMENTS.route) { AchievementsScreen(vm) }
            composable(Tab.FRIENDS.route) { FriendsScreen(vm) }
            composable(Tab.SETTINGS.route) { SettingsScreen(vm) }
            composable(
                "list/{kind}/{value}",
                arguments = listOf(navArgument("kind") { type = NavType.StringType }, navArgument("value") { type = NavType.StringType }),
            ) { entry ->
                MosqueListScreen(
                    vm,
                    kind = entry.arguments?.getString("kind").orEmpty(),
                    value = entry.arguments?.getString("value").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onOpenMosque = openMosque,
                )
            }
            composable("mosque/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                MosqueDetailScreen(
                    mosqueId = entry.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}
