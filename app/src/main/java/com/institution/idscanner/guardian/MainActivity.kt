package com.institution.idscanner.guardian

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.institution.idscanner.guardian.auth.EmailAuthManager
import com.institution.idscanner.guardian.auth.GoogleAuthManager
import com.institution.idscanner.guardian.data.GuardianRepository
import com.institution.idscanner.guardian.data.ResolvedLink
import com.institution.idscanner.guardian.messaging.GuardianMessagingService
import com.institution.idscanner.guardian.ui.GuardianNav
import com.institution.idscanner.guardian.ui.GuardianViewModel
import com.institution.idscanner.guardian.ui.LoginScreen
import com.institution.idscanner.guardian.ui.NotRegisteredScreen
import com.institution.idscanner.guardian.ui.theme.Gold
import com.institution.idscanner.guardian.ui.theme.GuardianGreen
import com.institution.idscanner.guardian.ui.theme.GuardianTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Gatekeeper: signed-out users see ONLY the login page. After sign-in
 * (Google or email/password) the signed-in email (from the Auth token,
 * lowercased and trimmed) is resolved against guardianLinks; only a
 * guardian with at least one link reaches the read-only home
 * screens. With no link the user is signed out and shown the
 * not-registered message. With a resolution error (network /
 * missing index / rules) the user is NOT signed out and a retry
 * screen is shown instead, so the same session can be retried.
 */
class MainActivity : ComponentActivity() {

    private lateinit var auth: EmailAuthManager
    private lateinit var googleAuth: GoogleAuthManager

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        googleAuth = GoogleAuthManager(this)
        // EmailAuthManager signs out of Google too, so one sign-out
        // ends both sessions.
        auth = EmailAuthManager(googleSignOut = { googleAuth.signOut() })
        configureFirestore()
        GuardianMessagingService.createChannel(this)
        setContent {
            GuardianTheme {
                var showSplash by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    delay(2000)
                    showSplash = false
                }

                val user by auth.currentUser.collectAsState()
                var gate by remember { mutableStateOf<Gate>(Gate.Login) }
                var retryCounter by remember { mutableStateOf(0) }
                val scope = rememberCoroutineScope()

                // Notification permission (Android 13+): requested once
                // the guardian is authorized. Without it, FCM messages
                // still land in the in-app history list.
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* Result is best-effort; history still works. */ }

                LaunchedEffect(user, retryCounter) {
                    val current = user
                    if (current == null) {
                        // Signed out (fresh start, logout, or
                        // not-registered sign-out): back to login only.
                        // NotRegistered is the one exception: it is
                        // reached BY signing out, so it must survive
                        // the null user.
                        if (gate !is Gate.NotRegistered) {
                            gate = Gate.Login
                        }
                    } else {
                        gate = Gate.Resolving
                        val email = auth.signedInEmail
                        if (email.isNullOrBlank()) {
                            // Sign-in must always set an
                            // email; if it is missing, this session
                            // cannot be authorized — sign out and start
                            // over.
                            auth.signOut()
                            gate = Gate.Login
                        } else {
                            when (val result = GuardianRepository.resolveLinks(email)) {
                                is GuardianRepository.ResolveResult.Authorized -> {
                                    gate = Gate.Authorized(result.links, email)
                                }
                                GuardianRepository.ResolveResult.NotRegistered -> {
                                    auth.signOut()
                                    gate = Gate.NotRegistered(email)
                                }
                                is GuardianRepository.ResolveResult.Error -> {
                                    gate = Gate.ResolveError(result.message)
                                }
                                else -> {
                                    gate = Gate.ResolveError("রেজিস্টার তথ্য খুঁজতে সমস্যা হয়েছে। ইন্টারনেট দেখে আবার চেষ্টা করুন।")
                                }
                            }
                        }
                    }
                }

                if (showSplash) {
                    GuardianSplash()
                } else {
                    when (val currentGate = gate) {
                        Gate.Login -> LoginScreen(auth, googleAuth)
                        Gate.Resolving -> ResolvingScreen()
                        is Gate.Authorized -> {
                            // Ask for notification permission once authorized.
                            LaunchedEffect(Unit) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            val factory = remember(currentGate.links) {
                                object : ViewModelProvider.Factory {
                                    @Suppress("UNCHECKED_CAST")
                                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                        return GuardianViewModel(currentGate.links, auth) as T
                                    }
                                }
                            }
                            val vm: GuardianViewModel = viewModel(factory = factory)
                            GuardianNav(vm)
                        }
                        is Gate.NotRegistered -> NotRegisteredScreen(
                            email = currentGate.email,
                            onTryAnother = { gate = Gate.Login }
                        )
                        is Gate.ResolveError -> ResolveErrorScreen(
                            message = currentGate.message,
                            onRetry = { retryCounter += 1 },
                            onLogout = { scope.launch { auth.signOut() } }
                        )
                    }
                }
            }
        }
    }

    /**
     * Enables Firestore's offline persistence (cached reads) before any
     * Firestore instance is used — same as the cloud app. Settings can
     * only be applied once per process, so failures are ignored.
     */
    private fun configureFirestore() {
        try {
            val settings = FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(true)
                .build()
            FirebaseFirestore.getInstance().firestoreSettings = settings
        } catch (_: Exception) {
            // Settings were already applied. Persistence stays on.
        }
    }

    private sealed class Gate {
        object Login : Gate()
        object Resolving : Gate()
        data class Authorized(val links: List<ResolvedLink>, val email: String) : Gate()
        data class NotRegistered(val email: String) : Gate()
        data class ResolveError(val message: String) : Gate()
    }
}

@Composable
private fun GuardianSplash() {
    Box(
        Modifier.fillMaxSize().background(GuardianGreen),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "গার্ডিয়ান অ্যাপ",
                color = Gold,
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "সন্তানের হাজিরা দেখুন",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun ResolvingScreen() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(
            "রেজিস্টার তথ্য যাচাই করা হচ্ছে…",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ResolveErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "তথ্য লোড করা যায়নি",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "লগইন ঠিক আছে — শুধু রেজিস্টার তথ্য খুঁজে পাওয়া যাচ্ছে না। আবার চেষ্টা করুন; প্রয়োজনে মাদ্রাসা অফিসে জানান।",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
        ) { Text("আবার চেষ্টা করুন") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
        ) { Text("লগআউট করুন") }
    }
}
