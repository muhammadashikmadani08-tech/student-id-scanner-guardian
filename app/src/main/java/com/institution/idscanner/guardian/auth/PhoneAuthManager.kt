package com.institution.idscanner.guardian.auth

import android.app.Activity
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Firebase Phone Auth (OTP) — the guardian app's ONLY sign-in method.
 * There is no Google sign-in and no email/password here.
 *
 * Flow: [startVerification] -> Firebase sends an SMS -> user types the
 * 6-digit code -> [verifyCode] signs in with the credential. The
 * verified phone number used for AUTHORIZATION is read afterwards
 * from the signed-in FirebaseUser ([verifiedPhoneNumber], i.e. the
 * number in the Auth token) — never the number the user typed.
 *
 * All user-facing errors are in Bengali. The two the user is most
 * likely to hit have their own messages: a wrong code, and a number
 * that Firebase cannot send a code to.
 */
class PhoneAuthManager {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _state = MutableStateFlow<PhoneAuthState>(PhoneAuthState.Idle)
    val state: StateFlow<PhoneAuthState> = _state.asStateFlow()

    /** Phone number from the Auth token, or null when signed out. */
    val verifiedPhoneNumber: String? get() = auth.currentUser?.phoneNumber

    /** The E.164 number the code was sent to (for display / resend). */
    var sentToNumber: String? = null
        private set

    private var verificationId: String? = null
    private var resendToken: PhoneAuthProvider.ForceResendingToken? = null

    init {
        auth.addAuthStateListener { _currentUser.value = it.currentUser }
    }

    /**
     * Sends the OTP to [e164Number]. [activity] is required by
     * verifyPhoneNumber for reCAPTCHA / auto-retrieval.
     */
    fun startVerification(activity: Activity, e164Number: String) {
        sentToNumber = e164Number
        _state.value = PhoneAuthState.Sending
        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(e164Number)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    /** Re-sends the OTP to the same number, reusing the resend token. */
    fun resendCode(activity: Activity) {
        val number = sentToNumber ?: return
        val token = resendToken
        _state.value = PhoneAuthState.Sending
        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(number)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        if (token != null) builder.setForceResendingToken(token)
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    private val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            // Auto-retrieval or instant verification: no code was typed.
            // Sign in with the credential exactly as with a typed code.
            _state.value = PhoneAuthState.Verifying
            signInWithCredential(credential)
        }

        override fun onVerificationFailed(e: FirebaseException) {
            _state.value = PhoneAuthState.Error(mapVerificationError(e))
        }

        override fun onCodeSent(
            newVerificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            verificationId = newVerificationId
            resendToken = token
            _state.value = PhoneAuthState.CodeSent
        }
    }

    /** Verifies the typed 6-digit [code]. Wrong code has its own message. */
    fun verifyCode(code: String) {
        val vid = verificationId
        if (vid == null) {
            _state.value = PhoneAuthState.Error(
                "কোডের মেয়াদ শেষ হয়ে গেছে। আবার কোড পাঠান।"
            )
            return
        }
        _state.value = PhoneAuthState.Verifying
        val credential = PhoneAuthProvider.getCredential(vid, code.trim())
        signInWithCredential(credential)
    }

    private fun signInWithCredential(credential: PhoneAuthCredential) {
        auth.signInWithCredential(credential)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    _currentUser.value = auth.currentUser
                    _state.value = PhoneAuthState.Verified(
                        auth.currentUser?.phoneNumber.orEmpty()
                    )
                } else {
                    _state.value = PhoneAuthState.Error(
                        mapSignInError(task.exception)
                    )
                }
            }
    }

    /** Back to the phone-number step (keeps the sent code usable). */
    fun backToPhoneEntry() {
        _state.value = PhoneAuthState.Idle
    }

    suspend fun signOut() {
        auth.signOut()
        _currentUser.value = null
        verificationId = null
        resendToken = null
        sentToNumber = null
        _state.value = PhoneAuthState.Idle
    }

    private fun mapVerificationError(e: FirebaseException): String = when (e) {
        is FirebaseAuthInvalidCredentialsException ->
            "এই নাম্বারে OTP পাঠানো যায়নি। নাম্বারটি ঠিক আছে কিনা দেখে আবার চেষ্টা করুন।"
        is FirebaseTooManyRequestsException ->
            "অনেকবার চেষ্টা করা হয়েছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
        is FirebaseNetworkException ->
            "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। সংযোগ দেখে আবার চেষ্টা করুন।"
        else ->
            "OTP পাঠানো যায়নি। আবার চেষ্টা করুন।"
    }

    private fun mapSignInError(e: Exception?): String = when (e) {
        is FirebaseAuthInvalidCredentialsException ->
            "ভুল কোড দেওয়া হয়েছে। SMS-এ আসা ৬ সংখ্যার কোডটি ঠিকভাবে লিখে আবার চেষ্টা করুন।"
        is FirebaseTooManyRequestsException ->
            "অনেকবার চেষ্টা করা হয়েছে। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
        is FirebaseNetworkException ->
            "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। সংযোগ দেখে আবার চেষ্টা করুন।"
        else ->
            "যাচাই করা যায়নি। আবার চেষ্টা করুন।"
    }

    companion object {

        private val BENGALI_DIGITS = mapOf(
            '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
            '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
        )

        /** Converts Bengali digits to ASCII digits and strips spaces/dashes. */
        fun digitsOnly(raw: String): String {
            val converted = raw.map { BENGALI_DIGITS[it] ?: it }.joinToString("")
            return converted.filter { it.isDigit() || it == '+' }
        }

        /**
         * Normalises a typed Bangladeshi number to E.164:
         *   "01XXXXXXXXX"   -> "+8801XXXXXXXXX"
         *   "1XXXXXXXXX"    -> "+8801XXXXXXXXX"
         *   "8801XXXXXXXXX" -> "+8801XXXXXXXXX"
         *   "+8801XXXXXXXXX"-> unchanged
         * Returns null when the input cannot be recognised as a
         * Bangladeshi mobile number.
         */
        fun normalizePhone(raw: String): String? {
            val cleaned = digitsOnly(raw)
            val withoutPlus = cleaned.removePrefix("+")
            return when {
                // Already E.164: +880 + 10 digits starting with 1.
                cleaned.startsWith("+880") && cleaned.length == 14 &&
                    cleaned.drop(4).startsWith("1") -> cleaned
                // 880... without the plus.
                withoutPlus.startsWith("880") && withoutPlus.length == 13 &&
                    withoutPlus.drop(3).startsWith("1") -> "+$withoutPlus"
                // Local 01... (11 digits).
                withoutPlus.startsWith("01") && withoutPlus.length == 11 ->
                    "+880" + withoutPlus.drop(1)
                // 1... without the leading 0 (10 digits).
                withoutPlus.startsWith("1") && withoutPlus.length == 10 ->
                    "+880$withoutPlus"
                else -> null
            }
        }

        /** True when [e164] looks like a Bangladeshi mobile in E.164. */
        fun isValidE164(e164: String): Boolean {
            // +8801 + operator digit 3-9 + 8 more digits = 14 chars.
            return Regex("^\\+8801[3-9][0-9]{8}$").matches(e164)
        }

        /** Normalises a typed OTP code (Bengali digits -> ASCII). */
        fun normalizeCode(raw: String): String = digitsOnly(raw).filter { it.isDigit() }
    }
}

sealed class PhoneAuthState {
    object Idle : PhoneAuthState()
    object Sending : PhoneAuthState()
    object CodeSent : PhoneAuthState()
    object Verifying : PhoneAuthState()
    data class Verified(val phone: String) : PhoneAuthState()
    data class Error(val message: String) : PhoneAuthState()
}
