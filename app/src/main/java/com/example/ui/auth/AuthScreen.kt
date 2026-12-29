package com.example.ui.auth

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton; import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import androidx.credentials.CredentialManager
import androidx.compose.material3.OutlinedButton
import com.example.auth.mapPasswordResetErrorToHindi
import com.example.auth.onGoogleSignInClicked
import com.example.data.EzaanRepository
import com.example.device.BatteryReader
import com.example.ui.theme.SpaceGroteskFamily
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private fun mapAuthError(e: Exception): String {
    if (e is FirebaseAuthInvalidCredentialsException) {
        return "गलत पासवर्ड या ईमेल — सही पासवर्ड डालें या रीसेट लिंक मंगाएं।"
    }
    if (e is FirebaseAuthInvalidUserException) {
        return "यह खाता नहीं मिला। कृपया सही ईमेल या यूज़र आईडी डालें।"
    }
    if (e is FirebaseAuthUserCollisionException) {
        return "यह ईमेल पहले से पंजीकृत है।"
    }
    if (e is FirebaseAuthException) {
        return when (e.errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Firebase Console में Email/Password लॉगिन चालू करें।"
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
                "पासवर्ड गलत है — कृपया सही पासवर्ड डालें।"
            "ERROR_USER_NOT_FOUND" ->
                "यह ईमेल खाता नहीं मिला।"
            "ERROR_WEAK_PASSWORD" ->
                "पासवर्ड कम से कम 6 अक्षरों का होना चाहिए।"
            "ERROR_INVALID_EMAIL" ->
                "कृपया सही ईमेल पता डालें।"
            "ERROR_TOO_MANY_REQUESTS" ->
                "बहुत ज़्यादा कोशिशें हो गईं — थोड़ी देर बाद प्रयास करें।"
            else -> e.localizedMessage ?: "लॉगिन त्रुटि हुई।"
        }
    }
    return e.localizedMessage ?: "लॉगिन फेल हुआ।"
}

@Composable
fun AuthScreen(
    repository: EzaanRepository,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope(); val credentialManager = remember(context) { CredentialManager.create(context) }; var isGoogleLoading by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    var mode by remember { mutableIntStateOf(0) } // 0 = Login, 1 = Sign Up
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }

    // Login inputs
    var loginIdOrEmail by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var loginPassVisible by remember { mutableStateOf(false) }

    // Signup inputs
    var signupName by remember { mutableStateOf("") }
    var signupMobile by remember { mutableStateOf("") }
    var signupEmail by remember { mutableStateOf("") }
    var signupUserId by remember { mutableStateOf("") }
    var signupPassword by remember { mutableStateOf("") }
    var signupPassVisible by remember { mutableStateOf(false) }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_family_welcome)
    } else null

    suspend fun resolveEmail(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.contains("@")) return Result.success(trimmed.lowercase())
        return repository.lookupEmailByUserId(trimmed).mapCatching { email ->
            email ?: throw IllegalArgumentException("User ID not found / यूज़र आईडी नहीं मिली")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.background, colors.surfaceContainerLow, colors.background)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Compact Brand Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = "EZAAN Find logo",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "EZAAN Find",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colors.onSurface
                    )
                    Text(
                        text = "Consent-based Safety · सहमति सुरक्षा",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Compact Hero Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                AsyncImage(
                    model = R.drawable.img_family_welcome,
                    contentDescription = "EZAAN Find family safety illustration",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.35f)
                )
            }

            Spacer(Modifier.height(16.dp))

            // Mode Switcher
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = {
                        mode = 0
                        errorMsg = null
                        infoMsg = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("auth_tab_login")
                ) {
                    Text("Login · लॉगिन")
                }
                SegmentedButton(
                    selected = mode == 1,
                    onClick = {
                        mode = 1
                        errorMsg = null
                        infoMsg = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("auth_tab_signup")
                ) {
                    Text("Sign Up · नया खाता")
                }
            }

            Spacer(Modifier.height(14.dp))

            // Auth Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerLowest,
                tonalElevation = 2.dp,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedVisibility(visible = errorMsg != null) {
                        Surface(
                            color = colors.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    AnimatedVisibility(visible = infoMsg != null) {
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = infoMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    OutlinedButton(onClick = { if (!isGoogleLoading) { isGoogleLoading = true; errorMsg = null; infoMsg = null; onGoogleSignInClicked(context = context, credentialManager = credentialManager, scope = scope, onAuthSuccess = { isGoogleLoading = false; onAuthSuccess() }, onAuthError = { msg -> isGoogleLoading = false; errorMsg = msg }, onAuthCancelled = { isGoogleLoading = false }) } }, enabled = !isGoogleLoading && !isBusy, modifier = Modifier.fillMaxWidth().testTag("google_login_button")) { Text(if (isGoogleLoading) "Google login..." else "Google se login karo") }; if (mode == 0) {
                        if (mode == 0) { // LOGIN FORM: User ID OR Email + Password
                        OutlinedTextField(
                            value = loginIdOrEmail,
                            onValueChange = { loginIdOrEmail = it },
                            label = { Text("User ID or Email · यूज़र आईडी / ईमेल") },
                            leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_identifier_input")
                        )

                        OutlinedTextField(
                            value = loginPassword,
                            onValueChange = { loginPassword = it },
                            label = { Text("Password · पासवर्ड") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { loginPassVisible = !loginPassVisible }) {
                                    Icon(
                                        imageVector = if (loginPassVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (loginPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_password_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showForgotDialog = true },
                                modifier = Modifier.testTag("forgot_password_button")
                            ) {
                                Text("Password bhool gaye / naya password banao")
                            }
                        }

                        Button(
                            onClick = {
                                errorMsg = null
                                infoMsg = null
                                if (loginIdOrEmail.isBlank() || loginPassword.isBlank()) {
                                    errorMsg = "Enter User ID/Email and password / दोनों भरें"
                                    return@Button
                                }
                                scope.launch {
                                    isBusy = true
                                    try {
                                        val email = resolveEmail(loginIdOrEmail).getOrThrow()
                                        Firebase.auth.signInWithEmailAndPassword(email, loginPassword).await()
                                        onAuthSuccess()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w("Auth", "Login error", e)
                                        errorMsg = mapAuthError(e)
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("login_submit_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = colors.onPrimary,
                                    strokeWidth = 2.4.dp
                                )
                            } else {
                                Text("Login · लॉगिन करें", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    } else {
                        // SIGN UP FORM: Real name, mobile, email, unique User ID, password
                        OutlinedTextField(
                            value = signupName,
                            onValueChange = { if (it.length <= 60) signupName = it },
                            label = { Text("Real Name · असली नाम") },
                            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_name_input")
                        )
                        OutlinedTextField(
                            value = signupMobile,
                            onValueChange = {
                                signupMobile = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' }.take(20)
                            },
                            label = { Text("Mobile Number · मोबाइल नंबर") },
                            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_mobile_input")
                        )
                        OutlinedTextField(
                            value = signupEmail,
                            onValueChange = { signupEmail = it.trim() },
                            label = { Text("Email · ईमेल") },
                            leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_email_input")
                        )
                        OutlinedTextField(
                            value = signupUserId,
                            onValueChange = {
                                signupUserId = it.lowercase().filter { ch ->
                                    ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-'
                                }.take(30)
                            },
                            label = { Text("Unique User ID · यूज़र आईडी (a-z, 0-9)") },
                            leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_userid_input")
                        )
                        OutlinedTextField(
                            value = signupPassword,
                            onValueChange = { signupPassword = it },
                            label = { Text("Password (min 6) · पासवर्ड") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { signupPassVisible = !signupPassVisible }) {
                                    Icon(
                                        imageVector = if (signupPassVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (signupPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_password_input")
                        )

                        Button(
                            onClick = {
                                errorMsg = null
                                infoMsg = null
                                val cleanHandle = repository.normalizeHandle(signupUserId)
                                when {
                                    signupName.trim().isEmpty() -> {
                                        errorMsg = "Enter your real name / नाम भरें"
                                        return@Button
                                    }
                                    signupMobile.trim().length < 6 -> {
                                        errorMsg = "Enter a valid mobile number / सही मोबाइल नंबर डालें"
                                        return@Button
                                    }
                                    !signupEmail.contains("@") -> {
                                        errorMsg = "Enter a valid email / सही ईमेल डालें"
                                        return@Button
                                    }
                                    !repository.isValidHandle(cleanHandle) -> {
                                        errorMsg = "User ID must be 3-30 chars (a-z, 0-9, _, ., -)"
                                        return@Button
                                    }
                                    signupPassword.length < 6 -> {
                                        errorMsg = "Password must be at least 6 characters / कम से कम 6 अक्षर"
                                        return@Button
                                    }
                                }
                                scope.launch {
                                    isBusy = true
                                    try {
                                        // 1. Check User ID uniqueness before creating Auth user
                                        val available = repository.isUserIdAvailable(cleanHandle).getOrThrow()
                                        if (!available) {
                                            errorMsg = "User ID already taken / यह यूज़र आईडी पहले से है"
                                            return@launch
                                        }
                                        // 2. Create Firebase Auth account (password stays strictly in Firebase Auth)
                                        val result = Firebase.auth
                                            .createUserWithEmailAndPassword(signupEmail.lowercase(), signupPassword)
                                            .await()
                                        val newUser = result.user ?: error("Signup failed")
                                        // 3. Write userIds/{userId} and users/{uid} atomically (NO password!)
                                        val bat = BatteryReader.read(context)
                                        repository.createAccountDocs(
                                            uid = newUser.uid,
                                            name = signupName,
                                            rawUserId = cleanHandle,
                                            mobile = signupMobile,
                                            email = signupEmail,
                                            battery = bat.percent,
                                            charging = bat.charging
                                        ).getOrThrow()
                                        onAuthSuccess()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w("Auth", "Signup error", e)
                                        errorMsg = mapAuthError(e)
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("signup_submit_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = colors.onPrimary,
                                    strokeWidth = 2.4.dp
                                )
                            } else {
                                Text("Create Account · खाता बनाएं", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Passwords are never saved in Firestore. SMS OTP requires Firebase Blaze billing and is not faked.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    if (showForgotDialog) {
        var resetInput by remember { mutableStateOf(loginIdOrEmail) }
        var sending by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Password bhool gaye / naya password banao") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "अपना ईमेल या यूज़र आईडी डालें। Pehli baar hai to pehle Google se login karo, password wahi banega. Firebase की तरफ़ से नया पासवर्ड बनाने का लिंक आपके ईमेल पर भेजा जाएगा।",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = { if (!isGoogleLoading) { isGoogleLoading = true; dialogError = null; onGoogleSignInClicked(context = context, credentialManager = credentialManager, scope = scope, onAuthSuccess = { isGoogleLoading = false; showForgotDialog = false; onAuthSuccess() }, onAuthError = { msg -> isGoogleLoading = false; dialogError = msg }, onAuthCancelled = { isGoogleLoading = false }) } }, enabled = !isGoogleLoading, modifier = Modifier.fillMaxWidth().testTag("reset_google_login_button")) { Text(if (isGoogleLoading) "Google login..." else "Google se login karo") }; OutlinedTextField(
                        ; OutlinedTextField(value = resetInput,
                        onValueChange = {
                            resetInput = it
                            dialogError = null
                        },
                        singleLine = true,
                        label = { Text("ईमेल या यूज़र आईडी") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_email_input")
                    )
                    if (dialogError != null) {
                        Text(
                            text = dialogError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error
                        )
                    }
                
                        } },
            confirmButton = {
                Button(
                    enabled = resetInput.isNotBlank() && !sending,
                    onClick = {
                        sending = true
                        dialogError = null
                        scope.launch {
                            try {
                                val email = resolveEmail(resetInput).getOrThrow()
                                Firebase.auth.sendPasswordResetEmail(email).await()
                                infoMsg = "Agar is email ka account bana hai to reset link $email par bheja gaya hai — ईमेल (या Spam फ़ोल्डर) जांचें।"
                                errorMsg = null
                                showForgotDialog = false
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                dialogError = mapPasswordResetErrorToHindi(e)
                            } finally {
                                sending = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("send_reset_email_button")
                ) {
                    Text(if (sending) "भेजा जा रहा है..." else "रीसेट लिंक भेजें")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) { Text("रद्द करें") }
            }
        )
    }
}

} fun performLogout(context: Context, onDone: () -> Unit) {
    Firebase.auth.signOut()
    onDone()
}
