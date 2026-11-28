package com.institution.idscanner.guardian.auth

import android.util.Patterns
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Firebase Email/Password Auth. One of the guardian app's TWO
 * sign-in methods (the other is Google sign-in in
 * [GoogleAuthManager], which shares this same FirebaseAuth instance
 * and the same guardian-link resolution in MainActivity).
 * There is no phone/OTP sign-in here.
 *
 * Flow: [signIn] with the email + password the madrasa gave the
 * guardian. If no Firebase Auth account exists for that email
 * ([FirebaseAuthInvalidUserException] / ERROR_USER_NOT_FOUND), the
 * account is created with [createUserWithEmailAndPassword] using the
 * SAME credentials, so the first login creates the account. With
 * email-enumeration protection ON, Firebase instead throws a generic
 * invalid-credential error for a missing account; that case is
 * handled the same way (see [handleSignInFailure]). The
 * email used for AUTHORIZATION is read afterwards from the signed-in
 * FirebaseUser ([signedInEmail], i.e. the email in the Auth token,
 * lowercased and trimmed) — never text the user typed.
 *
 * [resetPassword] sends a Firebase password-reset email to the
 * guardian's email, so a forgotten password can be set again without
 * the madrasa office. It never signs anyone in or out and never
 * creates an account.
 *
 * All user-facing errors are in Bengali. A wrong password has its own
 * message ("পাসওয়ার্ড ভুল হয়েছে").
 *
 * @param googleSignOut signs out of the Google account too, so
 * [signOut] ends BOTH the Firebase session and the Google session.
 * MainActivity passes `GoogleAuthManager.signOut` here; null when
 * Google sign-in is not wired up.
 */
class EmailAuthManager(
    private val googleSignOut: (suspend () -> Unit)? = null
) {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    private val scope = CoroutineScope(SupervisorJob())

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _state = MutableStateFlow<EmailAuthState>(EmailAuthState.Idle)
    val state: StateFlow<EmailAuthState> = _state.asStateFlow()

    /**
     * Email from the Auth token, lowercased and trimmed, or null when
     * signed out. This — and only this — is used to resolve the
     * guardian's links (see GuardianRepository.resolveLinks).
     */
    val signedInEmail: String?
        get() = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }

    init {
        auth.addAuthStateListener { _currentUser.value = it.currentUser }
    }

    /**
     * Signs in with [email] + [password]. If no account exists for
     * the email, creates it with the same credentials and proceeds.
     * A wrong password surfaces as "পাসওয়ার্ড ভুল হয়েছে".
     */
    fun signIn(email: String, password: String) {
        val normalizedEmail = normalizeEmail(email)
        if (normalizedEmail.isBlank() || !isValidEmail(normalizedEmail)) {
            _state.value = EmailAuthState.Error("সঠিক ইমেইল ঠিকানা লিখুন।")
            return
        }
        if (password.isBlank()) {
            _state.value = EmailAuthState.Error("পাসওয়ার্ড লিখুন।")
            return
        }
        _state.value = EmailAuthState.SigningIn
        scope.launch {
            try {
                auth.signInWithEmailAndPassword(normalizedEmail, password).await()
                _currentUser.value = auth.currentUser
                _state.value = EmailAuthState.SignedIn(
                    signedInEmail.orEmpty()
                )
            } catch (e: Exception) {
                handleSignInFailure(e, normalizedEmail, password)
            }
        }
    }

    /**
     * Sends a password-reset email to [email] via
     * [FirebaseAuth.sendPasswordResetEmail]. The guardian follows the
     * link in the email to choose a new password, then signs in with
     * it. Success surfaces as [EmailAuthState.ResetEmailSent];
     * failures surface as [EmailAuthState.Error] with a Bengali
     * message. Nothing is signed in or out, and no account is
     * created. With email-enumeration protection on, Firebase may
     * report success even for an email with no account; that is
     * Firebase's own behaviour and is left as-is.
     */
    fun resetPassword(email: String) {
        val normalizedEmail = normalizeEmail(email)
        if (normalizedEmail.isBlank() || !isValidEmail(normalizedEmail)) {
            _state.value = EmailAuthState.Error("সঠিক ইমেইল লিখুন")
            return
        }
        _state.value = EmailAuthState.Resetting
        scope.launch {
            try {
                auth.sendPasswordResetEmail(normalizedEmail).await()
                _state.value = EmailAuthState.ResetEmailSent
            } catch (e: Exception) {
                val errorCode = (e as? FirebaseAuthException)?.errorCode
                _state.value = EmailAuthState.Error(
                    when {
                        e is FirebaseAuthInvalidUserException ||
                            errorCode == "ERROR_USER_NOT_FOUND" ->
                            "এই ইমেইলে কোনো অ্যাকাউন্ট নেই"
                        errorCode == "ERROR_USER_DISABLED" ->
                            "এই অ্যাকাউন্টটি বন্ধ আছে। মাদ্রাসা অফিসে যোগাযোগ করুন।"
                        errorCode == "ERROR_INVALID_EMAIL" ||
                            e is FirebaseAuthInvalidCredentialsException ->
                            "সঠিক ইমেইল লিখুন"
                        e is FirebaseTooManyRequestsException ->
                            "অনেকবার চেষ্টা হয়েছে, কিছুক্ষণ পরে চেষ্টা করুন"
                        e is FirebaseNetworkException ->
                            "ইন্টারনেট সংযোগ দেখুন"
                        else ->
                            "পাসওয়ার্ড বদলানোর লিংক পাঠানো যায়নি। আবার চেষ্টা করুন।"
                    }
                )
            }
        }
    }

    private suspend fun handleSignInFailure(
        e: Exception,
        email: String,
        password: String
    ) {
        val errorCode = (e as? FirebaseAuthException)?.errorCode
        when {
            // Disabled account: creating an account cannot fix this.
            errorCode == "ERROR_USER_DISABLED" || errorCode == "ERROR_USER_TOKEN_EXPIRED" ->
                _state.value = EmailAuthState.Error(
                    "এই অ্যাকাউন্টটি বন্ধ আছে। মাদ্রাসা অফিসে যোগাযোগ করুন।"
                )
            // Malformed email: creating an account cannot fix this.
            errorCode == "ERROR_INVALID_EMAIL" ->
                _state.value = EmailAuthState.Error("সঠিক ইমেইল ঠিকানা লিখুন।")
            // No account for this email: first login creates it with
            // the same credentials.
            e is FirebaseAuthInvalidUserException || errorCode == "ERROR_USER_NOT_FOUND" ->
                createAccount(email, password)
            // Email-enumeration protection (newer projects) returns a
            // generic invalid-credential error for BOTH a missing
            // account and a wrong password: a
            // FirebaseAuthInvalidCredentialsException whose errorCode
            // is ERROR_INVALID_CREDENTIAL (singular). The plural
            // spelling ERROR_INVALID_CREDENTIALS never arrives, so a
            // check for only the plural meant createAccount was never
            // reached and every first login wrongly reported "wrong
            // password" while no account was ever created. Try
            // creating the account: success means the account did not
            // exist; a collision means it did exist, so the password
            // was wrong.
            errorCode == "ERROR_INVALID_CREDENTIAL" ||
                errorCode == "ERROR_INVALID_CREDENTIALS" ||
                errorCode == "INVALID_LOGIN_CREDENTIALS" ||
                e is FirebaseAuthInvalidCredentialsException ->
                createAccount(email, password, onCollisionIsWrongPassword = true)
            e is FirebaseTooManyRequestsException ->
                _state.value = EmailAuthState.Error(
                    "অনেকবার চেষ্টা করা হয়েছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
                )
            e is FirebaseNetworkException ->
                _state.value = EmailAuthState.Error(
                    "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। সংযোগ দেখে আবার চেষ্টা করুন।"
                )
            else ->
                _state.value = EmailAuthState.Error(
                    "লগইন করা যায়নি। আবার চেষ্টা করুন।"
                )
        }
    }

    /**
     * Creates the Firebase Auth account with the same email +
     * password used for the failed sign-in. When
     * [onCollisionIsWrongPassword] is true (enumeration-protection
     * fallback), an email-already-in-use failure means the account
     * existed and the password was wrong.
     */
    private suspend fun createAccount(
        email: String,
        password: String,
        onCollisionIsWrongPassword: Boolean = false
    ) {
        try {
            auth.createUserWithEmailAndPassword(email, password).await()
            _currentUser.value = auth.currentUser
            _state.value = EmailAuthState.SignedIn(signedInEmail.orEmpty())
        } catch (e: Exception) {
            val errorCode = (e as? FirebaseAuthException)?.errorCode
            _state.value = EmailAuthState.Error(
                when {
                    e is FirebaseAuthUserCollisionException ||
                        errorCode == "ERROR_EMAIL_ALREADY_IN_USE" ->
                        if (onCollisionIsWrongPassword) {
                            "পাসওয়ার্ড ভুল হয়েছে"
                        } else {
                            "এই ইমেইল দিয়ে লগইন করা যায়নি। পাসওয়ার্ড দেখে আবার চেষ্টা করুন।"
                        }
                    e is FirebaseAuthWeakPasswordException ->
                        "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।"
                    errorCode == "ERROR_INVALID_EMAIL" ->
                        "সঠিক ইমেইল ঠিকানা লিখুন।"
                    e is FirebaseTooManyRequestsException ->
                        "অনেকবার চেষ্টা করা হয়েছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
                    e is FirebaseNetworkException ->
                        "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। সংযোগ দেখে আবার চেষ্টা করুন।"
                    else ->
                        "লগইন করা যায়নি। আবার চেষ্টা করুন।"
                }
            )
        }
    }

    /**
     * Clears a shown error (or a shown reset-email confirmation) so
     * the user can try again (back to idle).
     */
    fun clearError() {
        if (_state.value is EmailAuthState.Error ||
            _state.value is EmailAuthState.ResetEmailSent
        ) {
            _state.value = EmailAuthState.Idle
        }
    }

    suspend fun signOut() {
        try {
            // End the Google session too when Google sign-in is wired
            // up, so the next login always shows the account chooser.
            // Best-effort: the Firebase sign-out below is what ends
            // the session.
            googleSignOut?.invoke()
        } catch (_: Exception) {
        }
        auth.signOut()
        _currentUser.value = null
        _state.value = EmailAuthState.Idle
    }

    companion object {

        /** Trims and lowercases an email for sign-in and link lookup. */
        fun normalizeEmail(raw: String): String =
            raw.trim().lowercase(Locale.ROOT)

        /** True when [email] looks like an email address. */
        fun isValidEmail(email: String): Boolean {
            return email.isNotBlank() && Patterns.EMAIL_ADDRESS.matcher(email).matches()
        }
    }
}

sealed class EmailAuthState {
    object Idle : EmailAuthState()
    object SigningIn : EmailAuthState()
    data class SignedIn(val email: String) : EmailAuthState()
    data class Error(val message: String) : EmailAuthState()

    /** A password-reset email is being sent. */
    object Resetting : EmailAuthState()

    /** A password-reset email was sent successfully. */
    object ResetEmailSent : EmailAuthState()
}
