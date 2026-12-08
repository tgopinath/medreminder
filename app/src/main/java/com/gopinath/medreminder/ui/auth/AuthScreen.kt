package com.gopinath.medreminder.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gopinath.medreminder.R
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.sync.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import javax.inject.Inject

enum class AuthMode { WELCOME, SIGN_IN, CREATE, FORGOT, GUEST }

data class AuthUi(val mode: AuthMode = AuthMode.WELCOME, val loading: Boolean = false, val error: String? = null, val info: String? = null)

@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    val ui = MutableStateFlow(AuthUi())
    val cloud get() = auth.isCloudAvailable
    val google get() = auth.isGoogleAvailable

    fun mode(m: AuthMode) = ui.update { AuthUi(mode = m) }

    private fun run(onSuccess: () -> Unit, block: suspend () -> Unit) = viewModelScope.launch {
        ui.update { it.copy(loading = true, error = null, info = null) }
        try { block(); ui.update { it.copy(loading = false) }; onSuccess() }
        catch (e: Exception) { ui.update { it.copy(loading = false, error = e.message ?: "Something went wrong.") } }
    }

    fun guest(name: String, done: () -> Unit) = run(done) { auth.continueAsGuest(name) }
    fun signIn(email: String, pw: String, done: () -> Unit) {
        if (!email.contains('@')) { ui.update { it.copy(error = "Enter a valid email address.") }; return }
        if (pw.isEmpty()) { ui.update { it.copy(error = "Enter your password.") }; return }
        run(done) { auth.signInWithEmail(email, pw) }
    }
    fun create(name: String, email: String, pw: String, confirm: String, done: () -> Unit) {
        val err = when {
            name.isBlank() -> "Enter your name."
            !email.contains('@') -> "Enter a valid email address."
            pw.length < 8 -> "Use at least 8 characters for your password."
            pw != confirm -> "Passwords don't match."
            else -> null
        }
        if (err != null) { ui.update { it.copy(error = err) }; return }
        run(done) { auth.createAccount(name, email, pw) }
    }
    fun forgot(email: String) {
        if (!email.contains('@')) { ui.update { it.copy(error = "Enter the email you signed up with.") }; return }
        run({ ui.update { it.copy(info = "If an account exists for $email, a reset link is on its way.") } }) { auth.sendPasswordReset(email) }
    }
    fun google(activity: android.content.Context, done: () -> Unit) = run(done) { auth.signInWithGoogle(activity) }
}

@Composable
fun AuthScreen(onDone: () -> Unit, onLegal: (String) -> Unit, vm: AuthViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }
    val pwTransform = if (showPw) VisualTransformation.None else PasswordVisualTransformation()
    val eye: @Composable () -> Unit = {
        IconButton(onClick = { showPw = !showPw }) { Icon(if (showPw) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPw) "Hide password" else "Show password") }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = Space.screen),
    ) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui.mode != AuthMode.WELCOME) IconButton(onClick = { vm.mode(AuthMode.WELCOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        }
        if (ui.mode == AuthMode.WELCOME) {
            Spacer(Modifier.height(Space.l))
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_splash_logo), null, Modifier.size(72.dp))
            Spacer(Modifier.height(Space.l))
        }
        Text(
            when (ui.mode) {
                AuthMode.WELCOME -> "Welcome to MedReminder"
                AuthMode.SIGN_IN -> "Sign in"
                AuthMode.CREATE -> "Create your account"
                AuthMode.FORGOT -> "Reset your password"
                AuthMode.GUEST -> "Use on this device"
            }, style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(Space.s))
        Text(
            when (ui.mode) {
                AuthMode.WELCOME -> "Sign in to back up and share with family, or start right away — no account needed."
                AuthMode.SIGN_IN -> "Welcome back."
                AuthMode.CREATE -> "An account lets you back up your data and invite family members."
                AuthMode.FORGOT -> "We'll email you a link to choose a new password."
                AuthMode.GUEST -> "Your data stays only on this phone. You can create an account later from Profile."
            }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.l))
        ui.error?.let { InfoBanner(it, tone = BannerTone.DANGER); Spacer(Modifier.height(Space.m)) }
        ui.info?.let { InfoBanner(it); Spacer(Modifier.height(Space.m)) }

        when (ui.mode) {
            AuthMode.WELCOME -> {
                if (!vm.cloud) { InfoBanner("Accounts aren't set up in this build yet. Start as a guest — everything works on this device."); Spacer(Modifier.height(Space.m)) }
                Column(verticalArrangement = Arrangement.spacedBy(Space.s + Space.xs)) {
                    if (vm.google) SecondaryButton("Sign in with Google", { context.let { vm.google(it, onDone) } }, Modifier.fillMaxWidth())
                    SecondaryButton("Sign in with email", { vm.mode(AuthMode.SIGN_IN) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Email, enabled = vm.cloud)
                    SecondaryButton("Create account", { vm.mode(AuthMode.CREATE) }, Modifier.fillMaxWidth(), enabled = vm.cloud)
                    PrimaryButton("Continue as guest", { vm.mode(AuthMode.GUEST) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.PersonOutline)
                }
            }
            AuthMode.SIGN_IN -> {
                MedTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(Space.s))
                MedTextField(pw, { pw = it }, "Password", keyboardType = KeyboardType.Password, visualTransformation = pwTransform, trailing = eye)
                TextButton(onClick = { vm.mode(AuthMode.FORGOT) }) { Text("Forgot password?") }
                Spacer(Modifier.height(Space.s))
                PrimaryButton("Sign in", { vm.signIn(email, pw, onDone) }, Modifier.fillMaxWidth(), loading = ui.loading)
                TextButton(onClick = { vm.mode(AuthMode.CREATE) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("New here? Create an account") }
            }
            AuthMode.CREATE -> {
                MedTextField(name, { name = it }, "Your name")
                Spacer(Modifier.height(Space.s))
                MedTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(Space.s))
                MedTextField(pw, { pw = it }, "Password", keyboardType = KeyboardType.Password, visualTransformation = pwTransform, trailing = eye, supporting = "At least 8 characters")
                Spacer(Modifier.height(Space.s))
                MedTextField(pw2, { pw2 = it }, "Confirm password", keyboardType = KeyboardType.Password, visualTransformation = pwTransform)
                Spacer(Modifier.height(Space.m))
                PrimaryButton("Create account", { vm.create(name, email, pw, pw2, onDone) }, Modifier.fillMaxWidth(), loading = ui.loading)
            }
            AuthMode.FORGOT -> {
                MedTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(Space.m))
                PrimaryButton("Send reset link", { vm.forgot(email) }, Modifier.fillMaxWidth(), loading = ui.loading)
            }
            AuthMode.GUEST -> {
                MedTextField(name, { name = it }, "What should we call you? (optional)")
                Spacer(Modifier.height(Space.m))
                PrimaryButton("Start using MedReminder", { vm.guest(name, onDone) }, Modifier.fillMaxWidth(), loading = ui.loading)
            }
        }
        Spacer(Modifier.weight(1f, fill = false))
        Spacer(Modifier.height(Space.xl))
        Text("By continuing you agree to the", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onLegal("terms") }) { Text("Terms and Conditions") }
            Text("and", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onLegal("privacy") }) { Text("Privacy Policy") }
        }
        Spacer(Modifier.height(Space.m))
    }
}
