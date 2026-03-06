package io.owyr7.pokescanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import io.owyr7.pokescanner.ui.MainViewModel
import io.owyr7.pokescanner.ui.PokeScannerApp
import io.owyr7.pokescanner.ui.theme.PokeScannerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(applicationContext)

        setContent {
            PokeScannerTheme {
                val mainViewModel: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(application, AppContainer.repository)
                )
                PokeScannerApp(viewModel = mainViewModel)
            }
        }
    }
}


