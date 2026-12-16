package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleAuthScreen
import com.example.data.CloudSyncRepository
import com.example.ui.BrowserViewModel
import com.example.ui.components.GoogleSyncSheet
import com.example.ui.components.ShieldSettingsSheet
import com.example.ui.screens.FullscreenBrowserScreen
import com.example.ui.screens.HomeLauncherScreen
import com.example.ui.theme.EscudoWebTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {

    private var pendingIncomingUrl by mutableStateOf<String?>(null)
    private var activeBrowserViewModel: BrowserViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT
            )
        )
        handleIncomingIntent(intent)

        setContent {
            EscudoWebTheme {
                val prefs = remember { getPreferences(MODE_PRIVATE) }
                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                var isGuestMode by remember {
                    mutableStateOf(prefs.getBoolean("guest_mode_without_google", false))
                }

                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                        if (auth.currentUser != null) {
                            isGuestMode = false
                            prefs.edit().putBoolean("guest_mode_without_google", false).apply()
                        } else {
                            activeBrowserViewModel = null
                        }
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose { Firebase.auth.removeAuthStateListener(listener) }
                }

                if (currentUser == null && !isGuestMode) {
                    GoogleAuthScreen(
                        onAuthSuccess = {
                            isGuestMode = false
                            prefs.edit().putBoolean("guest_mode_without_google", false).apply()
                            currentUser = Firebase.auth.currentUser
                        },
                        onContinueWithoutAccount = {
                            isGuestMode = true
                            prefs.edit().putBoolean("guest_mode_without_google", true).apply()
                        }
                    )
                } else {
                    val uid = currentUser?.uid.orEmpty()
                    key(uid) {
                        AuthenticatedEscudoApp(
                            uid = uid,
                            pendingUrl = pendingIncomingUrl,
                            onPendingUrlConsumed = { pendingIncomingUrl = null },
                            onViewModelReady = { vm -> activeBrowserViewModel = vm },
                            onEnterPip = { enterFloatingPipMode() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        activeBrowserViewModel?.setInPipMode(isInPictureInPictureMode)
    }

    fun enterFloatingPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Não foi possível abrir janela flutuante neste dispositivo.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            Toast.makeText(
                this,
                "Janela flutuante requer Android 8.0 ou superior.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val dataUrl = intent?.dataString
        if (!dataUrl.isNullOrBlank() &&
            (dataUrl.startsWith("http://", ignoreCase = true) ||
                dataUrl.startsWith("https://", ignoreCase = true))
        ) {
            pendingIncomingUrl = dataUrl
        }
    }
}

@Composable
private fun AuthenticatedEscudoApp(
    uid: String,
    pendingUrl: String?,
    onPendingUrlConsumed: () -> Unit,
    onViewModelReady: (BrowserViewModel) -> Unit,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val application = context.applicationContext as android.app.Application
    val cloudSyncRepository = remember(uid) { CloudSyncRepository(context) }

    val viewModel: BrowserViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                BrowserViewModel(
                    application = application,
                    userId = uid,
                    cloudSyncRepository = cloudSyncRepository
                )
            }
        }
    )

    LaunchedEffect(viewModel) {
        onViewModelReady(viewModel)
    }

    LaunchedEffect(pendingUrl, viewModel) {
        if (!pendingUrl.isNullOrBlank()) {
            viewModel.openUrl(pendingUrl, openInNewTab = true)
            onPendingUrlConsumed()
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Crossfade(
        targetState = uiState.isBrowserActive,
        label = "browser_screen_transition"
    ) { browserActive ->
        if (browserActive) {
            FullscreenBrowserScreen(
                uiState = uiState,
                viewModel = viewModel,
                onEnterPip = onEnterPip
            )
        } else {
            HomeLauncherScreen(
                uiState = uiState,
                viewModel = viewModel
            )
        }
    }

    if (uiState.isShieldSheetOpen) {
        ShieldSettingsSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeShieldSheet() }
        )
    }

    if (uiState.isGoogleSyncSheetOpen) {
        GoogleSyncSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeGoogleSyncSheet() }
        )
    }
}
