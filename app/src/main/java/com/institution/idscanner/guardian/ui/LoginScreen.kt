package com.institution.idscanner.guardian.ui

import android.app.Activity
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.institution.idscanner.guardian.auth.PhoneAuthManager
import com.institution.idscanner.guardian.auth.PhoneAuthState
import com.institution.idscanner.guardian.ui.theme.Gold
import com.institution.idscanner.guardian.ui.theme.GuardianGreen

/**
 * The ONLY screen a signed-out user ever sees. Two steps, Bengali UI:
 *  1. phone number entry -> OTP is sent (verifyPhoneNumber)
 *  2. 6-digit OTP entry -> verify, resend, or change number
 *
 * The green header is the approved mockup's first page: institution
 * logo placeholder area + "গার্ডিয়ান অ্যাপ". The real institution
 * name is not known before login (it lives under the scanner owner's
 * profile), so the header shows a placeholder until the guardian is
 * authorized — it never invents a name.
 */
@Composable
fun LoginScreen(auth: PhoneAuthManager) {
    val state by auth.state.collectAsState()
    val context = LocalContext.current
    val activity = context as? Activity

    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        when (state) {
            is PhoneAuthState.CodeSent -> codeSent = true
            is PhoneAuthState.Idle -> {
                codeSent = false
                codeInput = ""
            }
            else -> Unit
        }
    }

    val busy = state is PhoneAuthState.Sending || state is PhoneAuthState.Verifying
    val errorText = when (val s = state) {
        is PhoneAuthState.Error -> s.message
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

        // ---- Phone / OTP form ----
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            if (!codeSent) {
                Text(
                    "মোবাইল নাম্বার দিয়ে লগইন করুন",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "যে নাম্বারটি মাদ্রাসায় গার্ডিয়ান হিসেবে রেজিস্টার করা আছে, সেই নাম্বারে OTP যাবে।",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it; localError = "" },
                    label = { Text("মোবাইল নাম্বার") },
                    placeholder = { Text("01XXXXXXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                if (busy) {
                    CircularProgressIndicator()
                } else {
                    Button(
                        onClick = {
                            val e164 = PhoneAuthManager.normalizePhone(phoneInput)
                            if (e164 == null || !PhoneAuthManager.isValidE164(e164)) {
                                localError =
                                    "সঠিক ১১ সংখ্যার নাম্বার লিখুন (01 দিয়ে শুরু)।"
                            } else if (activity == null) {
                                localError = "আবার চেষ্টা করুন।"
                            } else {
                                localError = ""
                                auth.startVerification(activity, e164)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
                    ) { Text("OTP পাঠান") }
                }
            } else {
                Text(
                    "OTP কোড লিখুন",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "${auth.sentToNumber ?: ""} নাম্বারে পাঠানো ৬ সংখ্যার কোডটি লিখুন।",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = {
                        codeInput = PhoneAuthManager.normalizeCode(it).take(6)
                        localError = ""
                    },
                    label = { Text("৬ সংখ্যার কোড") },
                    placeholder = { Text("••••••") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                if (busy) {
                    CircularProgressIndicator()
                } else {
                    Button(
                        onClick = {
                            if (codeInput.length != 6) {
                                localError = "৬ সংখ্যার কোডটি ঠিকভাবে লিখুন।"
                            } else {
                                localError = ""
                                auth.verifyCode(codeInput)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
                    ) { Text("যাচাই করুন") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (activity != null) auth.resendCode(activity)
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("কোড আবার পাঠান") }
                    TextButton(onClick = { auth.backToPhoneEntry() }) {
                        Text("নাম্বার বদলান")
                    }
                }
            }

            if (errorText.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    errorText,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "OTP SMS-এর মাধ্যমে আসবে। দিনে নির্দিষ্ট সংখ্যক OTP পাঠানো যায় (Firebase-এর সীমা) — সীমা ছাড়িয়ে গেলে পরে আবার চেষ্টা করুন।",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Shown after OTP verification when no guardian link exists for the
 * verified number. The user has ALREADY been signed out by
 * MainActivity when this screen is shown; this screen only explains
 * and offers to try another number.
 */
@Composable
fun NotRegisteredScreen(phone: String, onTryAnother: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "এই নাম্বারটি মাদ্রাসায় রেজিস্টার করা নেই",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "নাম্বার: $phone",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "এই নাম্বারের সাথে কোনো ছাত্রের সংযোগ মাদ্রাসায় রেজিস্টার করা হয়নি। মাদ্রাসা অফিসে এই নাম্বারটি দিয়ে গার্ডিয়ান হিসেবে রেজিস্টার করতে বলুন, তারপর আবার লগইন করুন।",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onTryAnother,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GuardianGreen)
        ) { Text("অন্য নাম্বার দিয়ে চেষ্টা করুন") }
    }
}
