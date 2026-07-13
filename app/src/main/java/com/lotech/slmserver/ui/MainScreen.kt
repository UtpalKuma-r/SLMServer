package com.lotech.slmserver.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.window.core.layout.WindowWidthSizeClass

sealed interface ActiveTab {
    object Dashboard : ActiveTab
    object Chat : ActiveTab
}

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val isExpanded = adaptiveInfo.windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.EXPANDED

    var activeTab by remember { mutableStateOf<ActiveTab>(ActiveTab.Dashboard) }

    if (isExpanded) {
        // Dual-pane layout for wide screens (tablets, foldables, landscape)
        Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                DashboardScreen(
                    viewModel = viewModel,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                
                VerticalDivider(
                    modifier = Modifier.fillMaxHeight(),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                ChatScreen(
                    viewModel = viewModel,
                    modifier = Modifier
                        .weight(1.2f)
                        .fillMaxHeight()
                )
            }
        }
    } else {
        // Standard phone layout with bottom navigation bar
        Scaffold(
            modifier = modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    NavigationBarItem(
                        selected = activeTab is ActiveTab.Dashboard,
                        onClick = { activeTab = ActiveTab.Dashboard },
                        icon = {
                            Icon(
                                Icons.Default.Dashboard,
                                contentDescription = "Dashboard"
                            )
                        },
                        label = { Text("Dashboard") }
                    )

                    NavigationBarItem(
                        selected = activeTab is ActiveTab.Chat,
                        onClick = { activeTab = ActiveTab.Chat },
                        icon = {
                            Icon(
                                Icons.Default.Chat,
                                contentDescription = "Chat Playground"
                            )
                        },
                        label = { Text("Chat Playground") }
                    )
                }
            }
        ) { innerPadding ->
            Crossfade(
                targetState = activeTab,
                modifier = Modifier.padding(innerPadding),
                label = "tabTransition"
            ) { tab ->
                when (tab) {
                    is ActiveTab.Dashboard -> {
                        DashboardScreen(
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    is ActiveTab.Chat -> {
                        ChatScreen(
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}
