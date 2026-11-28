package com.institution.idscanner.guardian.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.institution.idscanner.guardian.auth.EmailAuthManager
import com.institution.idscanner.guardian.auth.EmailAuthState
import com.institution.idscanner.guardian.auth.GoogleAuthManager
import com.institution.idscanner.guardian.ui.theme.Gold
import com.institution.idscanner.guardian.ui.theme.GuardianGreen
import kotlinx.coroutines.launch

/**
 * The ONLY screen a signed-out user ever sees. Two ways in, Bengali
 * UI — easiest first: a Google sign-in button (the guardian picks
 * their Gmail account, no password to remember), then the email +
 * password form the madrasa gave them. There is no phone/OTP step
 * anywhere in this screen. Whichever way signs in, MainActivity
 * resolves the signed-in email (from the Auth token) against
 * guardianLinks the same way.
 *
 * A forgotten password can be reset from here: "পাসওয়ার্ড ভুলে
 * গেছি?" sends a password-reset email to the email typed above, so
 * the guardian can choose a new password without the madrasa office.
 *
 * The green header is the approved mockup's first page: institution
 * logo placeholder area + "গার্ডিয়ান অ্যাপ". The real institution
 * name is not known before login (it lives under the scanner owner's
 * profile), so the header shows a placeholder until the guardian is
 * authorized — it never invents a name.
 */
@Composable
fun LoginScreen(auth: EmailAuthManager, googleAuth: GoogleAuthManager) {
    val state by auth.state.collectAsState()
    val scope = rememberCoroutineScope()

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf("") }
    var googleBusy by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf("") }

    val googleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        googleBusy = true
        scope.launch {
            googleError = googleAuth.handleSignInResult(result.data).orEmpty()
            googleBusy = false
        }
    }

    val busy = state is EmailAuthState.SigningIn ||
        state is EmailAuthState.Resetting
    val isResetSent = state is EmailAuthState.ResetEmailSent
    val errorText = when (val s = state) {
        is EmailAuthState.Error -> s.message
        else -> localError
    }

    Column(Modifier.fillMaxSize()) {
        // ---- Green header: logo placeholder + app title ----
        Column(
            Modifier.fillMaxWidth()
                .background(GuardianGreen)
                .padding(vertical = 32.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(88.dp)
                    .clip(CircleShape)
                    .background(GuardianGreen)
                    .border(2.dp, Gold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.School,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "প্রতিষ্ঠানের লোগো",
                color = Gold,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "প্রতিষ্ঠানের নাম",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "গার্ডিয়ান অ্যাপ",
                color = Gold,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Text(
                "সন্তানের হাজিরা দেখুন",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }

        // ---- Login options: Google first (easiest), then email/password ----
        Column(
            Modifier.fillMaxWidth().padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                "সবচেয়ে সহজভাবে লগইন করুন",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "আপনার Gmail অ্যাকাউন্ট বেছে নিলেই লগইন হয়ে যাবে — পাসওয়ার্ড মনে রাখতে হবে না।",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            if (googleBusy) {
                CircularProgressIndicator()
            } else {
                OutlinedButton(
                    onClick = {
                        googleError = ""
                        val intent = googleAuth.signInIntent()
                        if (intent == null) {
                            googleError = "Google লগইন সেটআপ হয়নি। মাদ্রাসা অফিসে যোগাযোগ করুন।"
                        } else {
                            googleLauncher.launch(intent)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text("Google দিয়ে লগইন করুন") }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "অথবা",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "ইমেইল ও পাসওয়ার্ড দিয়ে লগইন করুন",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "মাদ্রাসা থেকে দেওয়া ইমেইল ও পাসওয়ার্ড লিখুন। প্রথমবার লগইন করলে এই ইমেইল ও পাসওয়ার্ড দিয়ে আপনার অ্যাকাউন্ট তৈরি হবে।",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = emailInput,
                onValueChange = {
                    emailInput = it
                    localError = ""
                    googleError = ""
                    auth.clearError()
                },
                label = { Text("ইমেইল") },
                placeholder = { Text("name@example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = passwordInput,
                onValueChange = {
                    passwordInput = it
                    localError = ""
                    googleError = ""
                    auth.clearError()
                },
                label = { Text("পাসওয়ার্ড") },
                singleLine = true,
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    TextButton(onClick = { passwordVisible = !passwordVisible }) {
                        Text(if (passwordVisible) "লুকান" else "দেখান")
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            if (busy) {
                CircularProgressIndicator()
            } else {
                Button(
                    onClick = {
                        val email = EmailAuthManager.normalizeEmail(emailInput)
                        if (!EmailAuthManager.isValidEmail(email)) {
                            localError = "সঠিক ইমেইল ঠিকানা লিখুন।"
                        } else if (passwordInput.isBlank()) {
                            localError = "পাসওয়ার্ড লিখুন।"
                        } else {
                            localError = ""
                            googleError = ""
                            auth.signIn(email, passwordInput)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
                ) { Text("লগইন করুন") }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = {
                    val email = EmailAuthManager.normalizeEmail(emailInput)
                    if (!EmailAuthManager.isValidEmail(email)) {
                        auth.clearError()
                        localError = "আগে সঠিক ইমেইল লিখুন"
                    } else {
                        localError = ""
                        auth.resetPassword(email)
                    }
                },
                enabled = !busy
            ) { Text("পাসওয়ার্ড ভুলে গেছি?") }

            if (isResetSent) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "পাসওয়ার্ড বদলানোর লিংক ইমেইলে পাঠানো হয়েছে। ইনবক্স (ও স্প্যাম) দেখুন।",
                    color = GuardianGreen,
                    textAlign = TextAlign.Center
                )
            } else if (errorText.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    errorText,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            } else if (googleError.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    googleError,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "ইমেইল বা পাসওয়ার্ড ভুলে গেলে বা না পেলে মাদ্রাসা অফিসে যোগাযোগ করুন।",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Shown after sign-in when no guardian link exists for
 * the signed-in email. The user has ALREADY been signed out by
 * MainActivity when this screen is shown; this screen only explains
 * and offers to try another email.
 */
@Composable
fun NotRegisteredScreen(email: String, onTryAnother: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "এই ইমেইলটি মাদ্রাসায় রেজিস্টার করা নেই",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "ইমেইল: $email",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "এই ইমেইলের সাথে কোনো ছাত্রের সংযোগ মাদ্রাসায় রেজিস্টার করা হয়নি। মাদ্রাসা অফিসে এই ইমেইলটি দিয়ে গার্ডিয়ান হিসেবে রেজিস্টার করতে বলুন, তারপর আবার লগইন করুন।",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onTryAnother,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
        ) { Text("অন্য ইমেইল দিয়ে চেষ্টা করুন") }
    }
}
