package io.owyr7.pokescanner.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.owyr7.pokescanner.data.local.CardEntity
import io.owyr7.pokescanner.data.repository.CardRepository
import io.owyr7.pokescanner.domain.model.CardInfo
import io.owyr7.pokescanner.domain.model.ScanOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ScannerUiState(
    val isScanning: Boolean = false,
    val latestCard: CardInfo? = null,
    val recognizedText: String = "",
    val languageGuess: String = "",
    val errorMessage: String? = null
)

class MainViewModel(
    application: Application,
    private val repository: CardRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    val indexCards: StateFlow<List<CardEntity>> = repository.observeIndex()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun scanCard(imageUris: List<Uri>) {
        if (_uiState.value.isScanning) return
        if (imageUris.isEmpty()) return

        _uiState.update { state ->
            state.copy(
                isScanning = true,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            var finalResult: ScanOutcome? = null

            for (imageUri in imageUris.take(2)) {
                val result = repository.analyzeCard(getApplication(), imageUri)
                finalResult = result
                if (result.card != null) break
            }

            val result = finalResult ?: ScanOutcome(
                card = null,
                recognizedText = "",
                languageGuess = "Unbekannt",
                errorMessage = "Kein gueltiges Scanbild verfuegbar."
            )

            cleanupCapturedFiles(imageUris)

            _uiState.update { state ->
                state.copy(
                    isScanning = false,
                    latestCard = result.card,
                    recognizedText = result.recognizedText,
                    languageGuess = result.languageGuess,
                    errorMessage = result.errorMessage
                )
            }
        }
    }

    private fun cleanupCapturedFiles(imageUris: List<Uri>) {
        imageUris.forEach { uri ->
            if (uri.scheme == "file") {
                val path = uri.path.orEmpty()
                if (path.isNotBlank()) {
                    runCatching { File(path).delete() }
                }
            }
        }
    }

    fun removeCard(localId: Long) {
        viewModelScope.launch {
            repository.removeFromIndex(localId)
        }
    }

    fun dismissError() {
        _uiState.update { state -> state.copy(errorMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val repository: CardRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(application, repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

