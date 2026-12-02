package com.snigtus.dost

import android.util.Patterns
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun AuthScreen(
    language: AppLanguage,
    initialEmail: String,
    mode: AuthMode,
    onModeChange: (AuthMode) -> Unit,
    requestState: AuthRequestState,
    emailSignInEnabled: Boolean,
    googleSignInEnabled: Boolean,
    onSignIn: (String, String) -> Unit,
    onCreateAccount: (String, String) -> Unit,
    onPasswordReset: (String) -> Unit,
    onResendVerification: () -> Unit,
    onCheckVerification: () -> Unit,
    onGoogleSignIn: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var dismissRequestMessage by remember { mutableStateOf(false) }
    val passwordFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val loading = requestState is AuthRequestState.Loading
    val requestMessage = if (dismissRequestMessage) null else when (requestState) {
        is AuthRequestState.Error -> requestState.message
        is AuthRequestState.Success -> requestState.message.takeIf { mode == AuthMode.FORGOT_PASSWORD || mode == AuthMode.VERIFY_EMAIL }
        else -> null
    }
    LaunchedEffect(mode, initialEmail) {
        localError = null
        if (mode == AuthMode.VERIFY_EMAIL) {
            dismissRequestMessage = false
            if (initialEmail.isNotBlank()) email = initialEmail
        }
    }

    fun submit() {
        if (mode == AuthMode.VERIFY_EMAIL) {
            localError = null
            onCheckVerification()
            return
        }
        val validEmail = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
        localError = when {
            !emailSignInEnabled -> authLabel(
                language,
                "সাইন ইন চালু করতে অ্যাপ-মালিককে Firebase সেট আপ করতে হবে।",
                "साइन-इन चालू करने के लिए ऐप के मालिक को Firebase सेट अप करना होगा।",
                "The app owner needs to configure Firebase to enable sign-in."
            )
            !validEmail -> authLabel(language, "সঠিক ইমেইল লিখুন।", "मान्य ईमेल पता लिखें।", "Enter a valid email address.")
            mode != AuthMode.FORGOT_PASSWORD && password.isBlank() ->
                authLabel(language, "আপনার পাসওয়ার্ড লিখুন।", "अपना पासवर्ड लिखें।", "Enter your password.")
            mode == AuthMode.CREATE_ACCOUNT && password.length < 6 ->
                authLabel(language, "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।", "पासवर्ड कम से कम 6 अक्षरों का होना चाहिए।", "Use a password with at least 6 characters.")
            else -> null
        }
        if (localError != null) return
        dismissRequestMessage = false
        keyboard?.hide()
        focusManager.clearFocus()
        when (mode) {
            AuthMode.SIGN_IN -> onSignIn(email.trim(), password)
            AuthMode.CREATE_ACCOUNT -> onCreateAccount(email.trim(), password)
            AuthMode.FORGOT_PASSWORD -> onPasswordReset(email.trim())
            AuthMode.VERIFY_EMAIL -> onCheckVerification()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            androidx.compose.foundation.Image(
                painter = painterResource(R.drawable.logo1),
                contentDescription = authLabel(language, "দোস্তের লোগো", "दोस्त का लोगो", "Dost logo"),
                modifier = Modifier.size(56.dp).padding(bottom = 16.dp)
            )

            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (mode == AuthMode.FORGOT_PASSWORD) {
                        Text(
                            authLabel(language, "পাসওয়ার্ড রিসেট", "पासवर्ड रीसेट करें", "Reset your password"),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            authLabel(
                                language,
                                "ইমেইলে রিসেট লিংক পাঠাব।",
                                "ईमेल पर रीसेट लिंक भेजेंगे।",
                                "We’ll email a reset link."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (mode == AuthMode.VERIFY_EMAIL) {
                        Text(
                            authLabel(language, "ইমেইল যাচাই করুন", "ईमेल सत्यापित करें", "Verify your email"),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            AppLocalizations.getString(
                                language,
                                "Link sent to %s. Verify it, then return here.",
                                email
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            if (mode == AuthMode.SIGN_IN) {
                                authLabel(language, "আবার স্বাগতম", "वापस स्वागत है", "Welcome back")
                            } else {
                                authLabel(language, "অ্যাকাউন্ট তৈরি করুন", "खाता बनाएँ", "Create account")
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            authLabel(
                                language,
                                "এই ডিভাইসে প্রতিটি অ্যাকাউন্টের চ্যাট আলাদা থাকে।",
                                "इस डिवाइस पर हर खाते की चैट अलग रहती हैं।",
                                "Chats stay separate for each account on this device."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (mode != AuthMode.FORGOT_PASSWORD && mode != AuthMode.VERIFY_EMAIL) {
                        OutlinedButton(
                            onClick = {
                                localError = null
                                keyboard?.hide()
                                focusManager.clearFocus()
                                onGoogleSignIn()
                            },
                            enabled = googleSignInEnabled && !loading,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text("G", color = Color(0xFF4285F4), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                authLabel(language, "Google দিয়ে চালিয়ে যান", "Google से जारी रखें", "Continue with Google"),
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        }
                        if (!googleSignInEnabled) {
                            Text(
                                authLabel(
                                    language,
                                    "Google সাইন-ইন চালু নেই।",
                                    "Google साइन-इन उपलब्ध नहीं है।",
                                    "Google sign-in is unavailable."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (mode != AuthMode.FORGOT_PASSWORD && mode != AuthMode.VERIFY_EMAIL) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                            Text(authLabel(language, "অথবা ইমেইল", "या ईमेल", "or email"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; localError = null; dismissRequestMessage = true },
                        label = { Text(authLabel(language, "ইমেইল", "ईमेल", "Email address")) },
                        leadingIcon = { Text("@", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        enabled = !loading && mode != AuthMode.VERIFY_EMAIL,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = if (mode == AuthMode.FORGOT_PASSWORD || mode == AuthMode.VERIFY_EMAIL) ImeAction.Done else ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { passwordFocusRequester.requestFocus() },
                            onDone = { submit() }
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (mode != AuthMode.FORGOT_PASSWORD && mode != AuthMode.VERIFY_EMAIL) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; localError = null; dismissRequestMessage = true },
                            label = { Text(authLabel(language, "পাসওয়ার্ড", "पासवर्ड", "Password")) },
                            singleLine = true,
                            enabled = !loading,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showPassword = !showPassword }, enabled = !loading) {
                                    Text(if (showPassword) authLabel(language, "লুকান", "छिपाएँ", "Hide") else authLabel(language, "দেখুন", "दिखाएँ", "Show"))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().focusRequester(passwordFocusRequester)
                        )
                    }

                    (localError ?: requestMessage)?.let { message ->
                        Text(
                            message,
                            color = if (requestState is AuthRequestState.Success && localError == null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                    if (!emailSignInEnabled && mode != AuthMode.VERIFY_EMAIL) {
                        Text(
                            authLabel(
                                language,
                                "ইমেইল সাইন-ইন চালু নেই।",
                                "ईमेल साइन-इन उपलब्ध नहीं है।",
                                "Email sign-in is unavailable."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Button(
                        onClick = { submit() },
                        enabled = emailSignInEnabled && !loading,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(
                                when (mode) {
                                    AuthMode.SIGN_IN -> authLabel(language, "লগ ইন করুন", "लॉग इन करें", "Sign in")
                                    AuthMode.CREATE_ACCOUNT -> authLabel(language, "অ্যাকাউন্ট তৈরি করুন", "खाता बनाएँ", "Create account")
                                    AuthMode.FORGOT_PASSWORD -> authLabel(language, "রিসেট লিংক পাঠান", "रीसेट लिंक भेजें", "Send reset link")
                                    AuthMode.VERIFY_EMAIL -> authLabel(language, "আমি যাচাই করেছি", "मैंने सत्यापित किया", "I've verified my email")
                                }
                            )
                        }
                    }

                    if (mode == AuthMode.SIGN_IN) {
                        TextButton(
                            onClick = { onModeChange(AuthMode.FORGOT_PASSWORD); localError = null; password = ""; dismissRequestMessage = true },
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(authLabel(language, "পাসওয়ার্ড ভুলে গেছ?", "पासवर्ड भूल गए?", "Forgot password?"))
                        }
                        TextButton(
                            onClick = { onModeChange(AuthMode.CREATE_ACCOUNT); localError = null; dismissRequestMessage = true },
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(authLabel(language, "নতুন? অ্যাকাউন্ট তৈরি করুন", "नए हैं? खाता बनाएँ", "New here? Create an account"))
                        }
                    } else if (mode == AuthMode.FORGOT_PASSWORD) {
                        TextButton(onClick = { onModeChange(AuthMode.SIGN_IN); localError = null; dismissRequestMessage = true }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                            Text(authLabel(language, "লগ ইন-এ ফিরে যান", "लॉग इन पर वापस जाएँ", "Back to sign in"))
                        }
                    } else if (mode == AuthMode.VERIFY_EMAIL) {
                        TextButton(onClick = onResendVerification, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                            Text(authLabel(language, "যাচাইকরণ ইমেইল আবার পাঠান", "सत्यापन ईमेल फिर भेजें", "Resend verification email"))
                        }
                        TextButton(onClick = { onModeChange(AuthMode.SIGN_IN); localError = null; dismissRequestMessage = true }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                            Text(authLabel(language, "লগ ইন-এ ফিরে যান", "लॉग इन पर वापस जाएँ", "Back to sign in"))
                        }
                    } else if (mode == AuthMode.CREATE_ACCOUNT) {
                        TextButton(
                            onClick = { onModeChange(AuthMode.SIGN_IN); localError = null; dismissRequestMessage = true },
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(authLabel(language, "অ্যাকাউন্ট আছে? লগ ইন", "खाता है? साइन इन करें", "Already have an account? Sign in"))
                        }
                    }
                }
            }
        }
    }
}

private fun authLabel(language: AppLanguage, bangla: String, hindi: String, english: String): String =
    AppLocalizations.getString(language, english)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(language: AppLanguage, name: String, email: String, gender: String, onNameChange: (String) -> Unit, onEmailChange: (String) -> Unit, onGenderChange: (String) -> Unit, onFinish: () -> Unit, onBack: () -> Unit, emailEditable: Boolean = true, requestMessage: String? = null, loading: Boolean = false) {
    val hindi = language == AppLanguage.HINDI
    Scaffold(topBar = {
        TopAppBar(
            title = {
                Text(AppLocalizations.getString(language, "Create account"))
            },
            navigationIcon = { DostBackButton(language, onBack) }
        )
    }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                AppLocalizations.getString(language, "Create your profile"),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                AppLocalizations.getString(language, "Tell us a little about yourself.")
            )
            requestMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            OutlinedTextField(name, onNameChange, label = { Text(AppLocalizations.getString(language, "Name")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, onEmailChange, readOnly = !emailEditable, label = { Text(AppLocalizations.getString(language, "Email")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            GenderField(gender, onGenderChange, language)
            Button(
                onClick = onFinish,
                enabled = !loading && name.isNotBlank() && email.isNotBlank() && gender.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (loading) {
                    AppLocalizations.getString(language, "Please wait…")
                } else {
                    AppLocalizations.getString(language, "Finish")
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenderField(value: String, onValueChange: (String) -> Unit, language: AppLanguage = AppLanguage.ENGLISH) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf("Female", "Male", "Non-binary", "Prefer not to say")
        .map { AppLocalizations.getString(language, it) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(value, {}, readOnly = true, label = { Text(AppLocalizations.getString(language, "Gender")) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth())
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onValueChange(option); expanded = false }) }
        }
    }
}

fun audienceAgeNotice(language: AppLanguage): String =
    AppLocalizations.getString(language, "Dost is intended for people aged 13 and older.")

fun friendAgeError(age: String, language: AppLanguage): String? {
    if (age.isBlank() || friendAgeResult(age) == AccountAgeResult.VALID) return null
    return AppLocalizations.getString(language, "Enter the friend's age as a whole number from 18 to 120.")
}

fun friendUnder18RomanceNote(age: String, language: AppLanguage): String? {
    if (friendAgeResult(age) != AccountAgeResult.VALID || !isUnderRomanceAge(age)) return null
    return AppLocalizations.getString(language, "This friend is under 18, so the love meter stays off.")
}

fun userUnder18RomanceNote(language: AppLanguage): String =
    AppLocalizations.getString(language, "You are under 18, so the love meter stays off with every friend.")
