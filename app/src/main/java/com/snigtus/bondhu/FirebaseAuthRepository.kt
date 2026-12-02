package com.snigtus.dost

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class FirebaseAuthRepository(context: Context) {
    private val appContext = context.applicationContext
    private val auth: FirebaseAuth? = initializeAuth(appContext)

    val emailSignInEnabled: Boolean
        get() = auth != null

    val googleSignInEnabled: Boolean
        get() = auth != null && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    val currentAccount: AuthAccount?
        get() = auth?.currentUser?.toAuthAccount()

    suspend fun currentCircleAgeCohort(forceRefresh: Boolean = false): String {
        val user = auth?.currentUser ?: return "unverified"
        val cohort = user.getIdToken(forceRefresh).awaitTask().claims["dostAgeCohort"] as? String
        return when (cohort) {
            "teen", "adult" -> cohort
            null, CIRCLE_COHORT_UNVERIFIED -> CIRCLE_COHORT_UNVERIFIED
            else -> throw IOException("Firebase returned an invalid Circle age cohort.")
        }
    }

    suspend fun currentIdToken(forceRefresh: Boolean = false): String {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("Sign in to manage Explore Plus.")
        return user.getIdToken(forceRefresh).awaitTask().token
            ?: throw IOException("Firebase did not return an ID token.")
    }

    suspend fun ensureAgeCohort(birthMonth: String, birthYear: String): String {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("Sign in to save your age cohort.")
        val idToken = user.getIdToken(false).awaitTask().token
            ?: throw IOException("Firebase did not return an ID token.")
        val cohort = AgeCohortClient().assign(user.uid, idToken, birthMonth, birthYear)
        val refreshedClaims = user.getIdToken(true).awaitTask().claims
        if (refreshedClaims["dostAgeCohort"] != cohort) {
            throw IOException("Firebase did not return the server-issued age cohort.")
        }
        return cohort
    }

    suspend fun hasPremiumEntitlement(forceRefresh: Boolean = false): Boolean {
        val user = requireAuth().currentUser ?: return false
        val claims = user.getIdToken(forceRefresh).awaitTask().claims
        return premiumClaimIsActive(claims, System.currentTimeMillis() / 1000)
    }

    internal suspend fun hasPlanEntitlement(productId: String, forceRefresh: Boolean = false): Boolean {
        val user = requireAuth().currentUser ?: return false
        val claims = user.getIdToken(forceRefresh).awaitTask().claims
        val now = System.currentTimeMillis() / 1000
        return when (productId) {
            "dost_cipher" -> planClaimIsActive(claims, "cipher", now)
            "dost_shield_team", "dost_shield_business" -> planClaimIsActive(claims, "shield", now)
            "dost_plus" -> premiumClaimIsActive(claims, now) && planClaimIsActive(claims, "cipher", now)
            "dost_explore_plus", "dost_explore_plus_lifetime" -> premiumClaimIsActive(claims, now)
            else -> false
        }
    }

    internal suspend fun hasAdultEligibility(): Boolean {
        val user = auth?.currentUser ?: return false
        val claims = user.getIdToken(false).awaitTask().claims
        val now = System.currentTimeMillis() / 1000
        val expiry = (claims[AGE_ELIGIBILITY_EXPIRY_CLAIM] as? Number)?.toLong() ?: return false
        return claims[AGE_ELIGIBILITY_CLAIM] == true
            && claims["dostAgeCohort"] != "teen"
            && expiry > now
    }

    internal suspend fun premiumEntitlement(forceRefresh: Boolean = false): PremiumEntitlement {
        val user = requireAuth().currentUser
            ?: return PremiumEntitlement(isActive = false, isLifetime = false, expiresAtEpochSeconds = null)
        val claims = user.getIdToken(forceRefresh).awaitTask().claims
        val isLifetime = premiumClaimIsLifetime(claims)
        val expiresAt = ((claims["dostExplorePlusUntil"] ?: claims["dostPremiumUntil"]) as? Number)?.toLong()
        return PremiumEntitlement(
            isActive = premiumClaimIsActive(claims, System.currentTimeMillis() / 1000),
            isLifetime = isLifetime,
            expiresAtEpochSeconds = expiresAt
        )
    }

    /** Returns true when a new 18+ claim was issued, false when the current one is still valid. */
    suspend fun ensureAdultEligibility(): Boolean {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("Sign in to Firebase before opening People.")
        val currentToken = user.getIdToken(false).awaitTask()
        val now = System.currentTimeMillis() / 1000
        val currentExpiry = (currentToken.claims[AGE_ELIGIBILITY_EXPIRY_CLAIM] as? Number)?.toLong() ?: 0L
        if (currentToken.claims[AGE_COHORT_CLAIM] == "adult"
            && currentToken.claims[AGE_ELIGIBILITY_CLAIM] == true
            && currentExpiry > now + ADULT_CLAIM_RENEWAL_MARGIN_SECONDS
        ) {
            return false
        }

        val idToken = currentToken.token
            ?: throw IOException("Firebase did not return an ID token.")
        PlayIntegrityAgeEligibilityClient(appContext)
            .attest(user.uid, idToken, eligible = true)

        val refreshedToken = user.getIdToken(true).awaitTask()
        val refreshedExpiry = (refreshedToken.claims[AGE_ELIGIBILITY_EXPIRY_CLAIM] as? Number)?.toLong() ?: 0L
        if (refreshedToken.claims[AGE_COHORT_CLAIM] != "adult"
            || refreshedToken.claims[AGE_ELIGIBILITY_CLAIM] != true
            || refreshedExpiry <= System.currentTimeMillis() / 1000
        ) {
            throw IOException("Firebase did not return the verified age-eligibility claim.")
        }
        return true
    }

    suspend fun createAccount(email: String, password: String): AuthAccount =
        requireAuth().createUserWithEmailAndPassword(email.trim(), password).awaitTask().toAccount()

    suspend fun signIn(email: String, password: String): AuthAccount =
        requireAuth().signInWithEmailAndPassword(email.trim(), password).awaitTask().toAccount()

    suspend fun sendPasswordReset(email: String) {
        requireAuth().sendPasswordResetEmail(email.trim()).awaitTask()
    }

    suspend fun sendEmailVerification() {
        val user = requireAuth().currentUser ?: throw IllegalStateException("No signed-in Firebase account.")
        user.sendEmailVerification().awaitTask()
    }

    suspend fun reloadCurrentAccount(): AuthAccount {
        val user = requireAuth().currentUser ?: throw IllegalStateException("No signed-in Firebase account.")
        user.reload().awaitTask()
        return user.toAuthAccount()
    }

    suspend fun signInWithGoogle(activity: Activity): AuthAccount {
        check(googleSignInEnabled) { "Google sign-in is not configured." }
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("Google did not return an ID token.")
        }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        return requireAuth()
            .signInWithCredential(GoogleAuthProvider.getCredential(token, null))
            .awaitTask()
            .toAccount()
    }

    fun signOut() {
        auth?.signOut()
    }

    private fun requireAuth(): FirebaseAuth =
        auth ?: throw IllegalStateException("Firebase Authentication is not configured.")

    private fun initializeAuth(context: Context): FirebaseAuth? {
        if (BuildConfig.FIREBASE_API_KEY.isBlank()
            || BuildConfig.FIREBASE_APP_ID.isBlank()
            || BuildConfig.FIREBASE_PROJECT_ID.isBlank()
            || BuildConfig.FIREBASE_SENDER_ID.isBlank()
        ) return null

        return runCatching {
            val options = FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build()
            val app = FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(context, options)
            FirebaseAuth.getInstance(app)
        }.getOrNull()
    }

    private fun com.google.firebase.auth.AuthResult.toAccount(): AuthAccount {
        val user = this.user ?: throw IllegalStateException("Authentication returned no user.")
        return user.toAuthAccount()
    }

    private fun FirebaseUser.toAuthAccount(): AuthAccount = AuthAccount(
        uid = uid,
        email = email.orEmpty(),
        displayName = displayName.orEmpty(),
        emailVerified = isEmailVerified,
        googleAccount = providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
    )

    private companion object {
        const val AGE_ELIGIBILITY_CLAIM = "dostAgeEligible"
        const val AGE_ELIGIBILITY_EXPIRY_CLAIM = "dostAgeEligibleUntil"
        const val ADULT_CLAIM_RENEWAL_MARGIN_SECONDS = 10 * 60L
        const val AGE_COHORT_CLAIM = "dostAgeCohort"
    }
}

fun authenticationAccountMismatchText(language: AppLanguage): String = when (language) {
    AppLanguage.BANGLA -> "এই ডিভাইসের তথ্য অন্য একটি অ্যাকাউন্টের। আগের অ্যাকাউন্টে লগ ইন করুন—তোমার চ্যাট এখানেই আছে।"
    AppLanguage.HINDI -> "इस डिवाइस का डेटा दूसरे खाते से जुड़ा है। उसी खाते से लॉग इन करें—आपकी चैट यहीं सुरक्षित है।"
    AppLanguage.ENGLISH -> "This device’s data belongs to another account. Sign in with that account; your local chats are still here."

    AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, "This device’s data belongs to another account. Sign in with that account; your local chats are still here.")}

fun authenticationErrorText(language: AppLanguage, error: Throwable): String {
    val code = (error as? FirebaseAuthException)?.errorCode.orEmpty()
    val bangla: String
    val hindi: String
    val english: String
    when {
        error is GetCredentialCancellationException -> {
            bangla = "Google সাইন-ইন বাতিল করা হয়েছে।"
            hindi = "Google साइन-इन रद्द कर दिया गया।"
            english = "Google sign-in was cancelled."
        }
        error is NoCredentialException -> {
            bangla = "এই ডিভাইসে Google অ্যাকাউন্ট নেই। সেটিংস থেকে একটি যোগ করে আবার চেষ্টা করুন।"
            hindi = "इस डिवाइस पर Google खाता नहीं है। सेटिंग्स में खाता जोड़कर फिर कोशिश करें।"
            english = "No Google account is available on this device. Add one in Android settings, then try again."
        }
        code == "ERROR_INVALID_EMAIL" -> {
            bangla = "একটি সঠিক ইমেইল ঠিকানা লিখুন।"
            hindi = "कृपया मान्य ईमेल पता लिखें।"
            english = "Enter a valid email address."
        }
        code == "ERROR_EMAIL_ALREADY_IN_USE" -> {
            bangla = "এই ইমেইলে অ্যাকাউন্ট আছে। লগ ইন করুন।"
            hindi = "इस ईमेल से खाता पहले से है। लॉग इन करें।"
            english = "An account already uses this email. Try signing in."
        }
        code == "ERROR_WEAK_PASSWORD" -> {
            bangla = "আরও শক্তিশালী পাসওয়ার্ড বেছে নিন।"
            hindi = "कृपया थोड़ा मज़बूत पासवर्ड चुनें।"
            english = "Choose a stronger password."
        }
        code in setOf("ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS") -> {
            bangla = "ইমেইল বা পাসওয়ার্ড মিলছে না। আবার চেষ্টা করুন।"
            hindi = "ईमेल या पासवर्ड मेल नहीं खाता। फिर कोशिश करें।"
            english = "That email and password don't match. Try again."
        }
        code == "ERROR_NETWORK_REQUEST_FAILED" -> {
            bangla = "ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
            hindi = "इंटरनेट कनेक्शन जाँचकर फिर कोशिश करें।"
            english = "Check your internet connection and try again."
        }
        else -> {
            bangla = "এখন সাইন ইন করা যাচ্ছে না। আবার চেষ্টা করুন।"
            hindi = "अभी साइन इन नहीं हो पा रहा है। फिर कोशिश करें।"
            english = "We couldn't sign you in just now. Please try again."
        }
    }
    return when (language) {
        AppLanguage.BANGLA -> bangla
        AppLanguage.HINDI -> hindi
        AppLanguage.ENGLISH -> english

        AppLanguage.JAPANESE, AppLanguage.URDU -> JaUrCatalog.translate(language, english)}
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        if (task.isSuccessful) continuation.resume(task.result)
        else continuation.resumeWithException(task.exception ?: IllegalStateException("Authentication failed."))
    }
}
