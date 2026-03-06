package io.owyr7.pokescanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.owyr7.pokescanner.ui.screens.IndexScreen
import io.owyr7.pokescanner.ui.screens.ScannerScreen

private enum class AppTab(val title: String) {
    Scanner("Scanner"),
    Index("Index")
}

@Composable
fun PokeScannerApp(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val indexCards by viewModel.indexCards.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.Scanner) }

    val appGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0F172A),
            Color(0xFF111827),
            Color(0xFF1E293B)
        )
    )

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xB3182436)
            ) {
                NavigationBarItem(
                    selected = selectedTab == AppTab.Scanner,
                    onClick = { selectedTab = AppTab.Scanner },
                    icon = { androidx.compose.material3.Icon(Icons.Default.CameraAlt, contentDescription = null) },
                    label = { Text(AppTab.Scanner.title) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.Index,
                    onClick = { selectedTab = AppTab.Index },
                    icon = {
                        androidx.compose.material3.Icon(
                            Icons.Default.CollectionsBookmark,
                            contentDescription = null
                        )
                    },
                    label = { Text(AppTab.Index.title) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(appGradient)
        ) {
            when (selectedTab) {
                AppTab.Scanner -> ScannerScreen(
                    uiState = uiState,
                    innerPadding = innerPadding,
                    onCapture = viewModel::scanCard,
                    onDismissError = viewModel::dismissError
                )

                AppTab.Index -> IndexScreen(
                    cards = indexCards,
                    innerPadding = innerPadding,
                    onDeleteCard = viewModel::removeCard
                )
            }
        }
    }
}

