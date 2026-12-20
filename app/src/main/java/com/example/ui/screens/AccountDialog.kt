package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.download.DownloadManager
import com.example.data.firebase.AppUser
import com.example.data.firebase.AuthManager
import com.example.data.firebase.AuthState
import com.example.data.firebase.CloudHistoryRepository
import com.example.data.firebase.GoogleSignInHelper
import com.example.data.firebase.InstallationManager
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PlayableGreen
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AuthFlowStep {
    CREDENTIALS,
    MANUAL_OTP,
    LOGIN_2FA_OTP,
    GOOGLE_REG_PASSWORD,
    GOOGLE_REG_OTP,
    GOOGLE_LOGIN_PASSWORD
}

@Composable
fun AccountDialog(
    initialLoginMode: Boolean = true,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authManager = remember { AuthManager.getInstance(context) }
    val installationManager = remember { InstallationManager.getInstance(context) }
    val downloadManager = remember { DownloadManager.getInstance(context) }
    val authState by authManager.authState.collectAsState()
    val pendingDownload by authManager.pendingDownload.collectAsState()

    var isLoginMode by remember { mutableStateOf(initialLoginMode) }
    var flowStep by remember { mutableStateOf(AuthFlowStep.CREDENTIALS) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    var activeOtpChallenge by remember { mutableStateOf<AuthManager.OtpChallengeInfo?>(null) }
    var otpCode by remember { mutableStateOf("") }
    var resendCountdown by remember { mutableIntStateOf(0) }

    var googleStepLogin by remember { mutableStateOf<AuthManager.GoogleAuthStep.RequirePvPassword?>(null) }
    var googleStepReg by remember { mutableStateOf<AuthManager.GoogleAuthStep.RequireRegistrationPassword?>(null) }

    var isLoading by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    LaunchedEffect(resendCountdown) {
        if (resendCountdown > 0) {
            delay(1000L)
            resendCountdown -= 1
        }
    }

    suspend fun completeAuthenticationSuccess(toastMessage: String) {
        CloudHistoryRepository.getInstance(context).pullCloudHistoryAndWatchlist(force = true)
        isLoading = false
        val pending = authManager.pendingDownload.value
        if (pending != null) {
            downloadManager.startOrResumeDownload(
                animeId = pending.animeId,
                episodeId = pending.episodeId,
                seasonNumber = pending.seasonNumber,
                episodeNumber = pending.episodeNumber,
                episodeTitle = pending.episodeTitle,
                animeTitle = pending.animeTitle,
                posterUrl = pending.posterUrl,
                mediaType = pending.mediaType,
                preferredQuality = pending.preferredQuality,
                preferredLanguage = pending.preferredLanguage,
                preferredSourceId = pending.preferredSourceId
            )
            authManager.clearPendingDownload()
            Toast.makeText(context, "Account verified! Download started.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
        onDismissRequest()
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AccentCyan,
        unfocusedBorderColor = SurfaceHighlight,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = AccentCyan,
        unfocusedLabelColor = TextMuted
    )

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.testTag("account_dialog"),
        containerColor = SurfaceDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(AccentCyan.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = "https://prophecyverse.tech/logo.jpg",
                        contentDescription = "ProphecyVerse Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                    )
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = AccentCyan.copy(alpha = 0.35f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "ProphecyVerse Account",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = when (authState) {
                            is AuthState.Suspended -> "Account Suspended (Restricted)"
                            is AuthState.Authenticated -> "Cloud Synchronized • Downloads Enabled"
                            else -> "Guest Session • Local Only"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when (authState) {
                            is AuthState.Suspended -> ErrorRed
                            is AuthState.Authenticated -> PlayableGreen
                            else -> AccentCyan
                        }
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(vertical = 4.dp)
            ) {
                if (pendingDownload != null && authManager.isGuest) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        colors = CardDefaults.cardColors(containerColor = AccentCyan.copy(alpha = 0.12f)),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AccentCyan)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Download Pending Sign-In",
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "${pendingDownload?.animeTitle} — Ep ${pendingDownload?.episodeNumber}",
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                when (val state = authState) {
                    is AuthState.Suspended -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = ErrorRed.copy(alpha = 0.15f)),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ErrorRed)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = "Suspended", tint = ErrorRed, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Account Suspended", style = MaterialTheme.typography.titleSmall, color = ErrorRed, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(text = state.reason, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Downloads and account synchronization are blocked for suspended users.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = {
                                authManager.signOut()
                                Toast.makeText(context, "Logged out to guest session", Toast.LENGTH_SHORT).show()
                                onDismissRequest()
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Log Out (Continue as Guest)", color = TextPrimary)
                        }
                    }

                    is AuthState.Authenticated -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = SurfaceHighlight),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CloudDone, contentDescription = "Cloud Connected", tint = PlayableGreen, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Cloud Sync & Downloads Active", style = MaterialTheme.typography.labelMedium, color = PlayableGreen, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Email: ${state.email}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Status: ${state.profile.status.replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.bodySmall, color = PlayableGreen)
                                Text("User UID: ${state.user.uid.take(16)}...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                Text("Device ID: ${installationManager.installationId.take(16)}...", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                isSyncing = true
                                scope.launch {
                                    val synced = CloudHistoryRepository.getInstance(context).pullCloudHistoryAndWatchlist(force = true)
                                    isSyncing = false
                                    Toast.makeText(
                                        context,
                                        if (synced) "Cloud history & watchlist synchronized!" else "Cloud sync failed. Local data preserved.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !isSyncing,
                            modifier = Modifier.fillMaxWidth().height(46.dp).testTag("sync_cloud_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sync Cloud Watch History", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { showSecurityDialog = true },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Account Security & 2FA", color = AccentCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showForgotPasswordDialog = true },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Reset Password", fontSize = 12.sp, color = TextPrimary)
                            }
                            OutlinedButton(
                                onClick = {
                                    authManager.signOut()
                                    Toast.makeText(context, "Switched to Guest Session", Toast.LENGTH_SHORT).show()
                                    onDismissRequest()
                                },
                                modifier = Modifier.weight(1f).height(42.dp).testTag("sign_out_button"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Log Out", fontSize = 12.sp, color = ErrorRed)
                            }
                        }
                    }

                    else -> {
                        if (errorMessage != null) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                colors = CardDefaults.cardColors(containerColor = ErrorRed.copy(alpha = 0.15f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(errorMessage ?: "", color = ErrorRed, fontSize = 12.sp)
                                }
                            }
                        }

                        when (flowStep) {
                            AuthFlowStep.MANUAL_OTP,
                            AuthFlowStep.LOGIN_2FA_OTP,
                            AuthFlowStep.GOOGLE_REG_OTP -> {
                                val title = when (flowStep) {
                                    AuthFlowStep.MANUAL_OTP -> "Verify Your Email"
                                    AuthFlowStep.GOOGLE_REG_OTP -> "Complete Google Sign-Up"
                                    else -> "Two-Factor Verification"
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.MarkEmailRead, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Enter the 6-digit code sent to ${activeOtpChallenge?.email}. Code expires in 10 minutes.",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    color = Color(0xFF2B1F09),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = Color(0xFFFBBF24),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Check your Gmail Spam folder if you don't receive the verification code in your Inbox.",
                                            color = Color(0xFFFDE68A),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = otpCode,
                                    onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) { otpCode = it; errorMessage = null } },
                                    label = { Text("6-Digit Verification Code") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth().testTag("auth_otp_input"),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        val chId = activeOtpChallenge?.challengeId ?: return@Button
                                        if (otpCode.length != 6) {
                                            errorMessage = "Please enter the 6-digit code."
                                            return@Button
                                        }
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            val res: Result<AppUser> = when (flowStep) {
                                                AuthFlowStep.MANUAL_OTP -> authManager.verifyManualRegistration(chId, otpCode)
                                                AuthFlowStep.GOOGLE_REG_OTP -> authManager.verifyGoogleRegistration(chId, otpCode)
                                                else -> authManager.verify2faLogin(chId, otpCode)
                                            }
                                            if (res.isSuccess) {
                                                completeAuthenticationSuccess("Verified & signed in!")
                                            } else {
                                                isLoading = false
                                                errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Verification failed."
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                    else Text("Verify & Continue", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    TextButton(
                                        onClick = {
                                            flowStep = AuthFlowStep.CREDENTIALS
                                            otpCode = ""
                                            errorMessage = null
                                        }
                                    ) {
                                        Text("Back", color = TextSecondary, fontSize = 12.sp)
                                    }
                                    TextButton(
                                        onClick = {
                                            val chId = activeOtpChallenge?.challengeId ?: return@TextButton
                                            isLoading = true
                                            scope.launch {
                                                val res = authManager.resendOtp(chId)
                                                isLoading = false
                                                if (res.isSuccess) {
                                                    resendCountdown = 60
                                                    Toast.makeText(context, "New verification code sent.", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    errorMessage = res.exceptionOrNull()?.localizedMessage
                                                }
                                            }
                                        },
                                        enabled = !isLoading && resendCountdown == 0
                                    ) {
                                        Text(
                                            if (resendCountdown > 0) "Resend in ${resendCountdown}s" else "Resend Code",
                                            color = AccentCyan,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            AuthFlowStep.GOOGLE_REG_PASSWORD -> {
                                val step = googleStepReg
                                Text("Set ProphecyVerse Password", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Google account verified: ${step?.email ?: ""}. Create a separate ProphecyVerse password for extra security.",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it; errorMessage = null },
                                    label = { Text("ProphecyVerse Password (min 6 chars)") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentCyan) },
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, tint = TextMuted)
                                        }
                                    },
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; errorMessage = null },
                                    label = { Text("Confirm Password") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentCyan) },
                                    visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        val gToken = step?.googleToken ?: return@Button
                                        if (password.length < 6) {
                                            errorMessage = "Password must be at least 6 characters."
                                            return@Button
                                        }
                                        if (password != confirmPassword) {
                                            errorMessage = "Passwords do not match."
                                            return@Button
                                        }
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            val res = authManager.completeGoogleRegistration(gToken, password, confirmPassword, step.displayName)
                                            isLoading = false
                                            if (res.isSuccess) {
                                                when (val out = res.getOrNull()) {
                                                    is AuthManager.GoogleRegisterOutcome.Authenticated -> {
                                                        completeAuthenticationSuccess("Google account created & signed in!")
                                                    }
                                                    is AuthManager.GoogleRegisterOutcome.OtpRequired -> {
                                                        activeOtpChallenge = out.challenge
                                                        otpCode = ""
                                                        resendCountdown = 60
                                                        flowStep = AuthFlowStep.GOOGLE_REG_OTP
                                                    }
                                                    null -> errorMessage = "Unexpected sign-up response."
                                                }
                                            } else {
                                                errorMessage = res.exceptionOrNull()?.localizedMessage
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                    else Text("Create Account & Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { flowStep = AuthFlowStep.CREDENTIALS; errorMessage = null }) {
                                    Text("Back", color = TextSecondary, fontSize = 12.sp)
                                }
                            }

                            AuthFlowStep.GOOGLE_LOGIN_PASSWORD -> {
                                val step = googleStepLogin
                                Text(
                                    if (step?.isLinkingExistingEmail == true) "Link Google to Existing Account" else "Enter ProphecyVerse Password",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    if (step?.isLinkingExistingEmail == true)
                                        "An account already exists for ${step.email}. Enter your ProphecyVerse password to link Google securely."
                                    else
                                        "Google verified (${step?.email}). Enter your ProphecyVerse password to complete sign-in.",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it; errorMessage = null },
                                    label = { Text("ProphecyVerse Password") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentCyan) },
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, tint = TextMuted)
                                        }
                                    },
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        val gToken = step?.googleToken ?: return@Button
                                        if (password.isBlank()) {
                                            errorMessage = "Please enter your ProphecyVerse password."
                                            return@Button
                                        }
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            val res = authManager.loginWithGoogleAndPassword(gToken, password)
                                            if (res.isSuccess) {
                                                when (val outcome = res.getOrNull()) {
                                                    is AuthManager.LoginOutcome.Requires2fa -> {
                                                        isLoading = false
                                                        activeOtpChallenge = outcome.challenge
                                                        otpCode = ""
                                                        resendCountdown = 60
                                                        flowStep = AuthFlowStep.LOGIN_2FA_OTP
                                                    }
                                                    is AuthManager.LoginOutcome.Authenticated -> {
                                                        completeAuthenticationSuccess("Welcome back!")
                                                    }
                                                    null -> isLoading = false
                                                }
                                            } else {
                                                isLoading = false
                                                errorMessage = res.exceptionOrNull()?.localizedMessage
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                    else Text("Verify Password & Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { flowStep = AuthFlowStep.CREDENTIALS; errorMessage = null }) {
                                    Text("Back", color = TextSecondary, fontSize = 12.sp)
                                }
                            }

                            AuthFlowStep.CREDENTIALS -> {
                                TabRow(
                                    selectedTabIndex = if (isLoginMode) 0 else 1,
                                    containerColor = SurfaceVariantDark,
                                    contentColor = AccentCyan,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                                    indicator = { tabPositions ->
                                        TabRowDefaults.SecondaryIndicator(
                                            modifier = Modifier.tabIndicatorOffset(tabPositions[if (isLoginMode) 0 else 1]),
                                            color = AccentCyan
                                        )
                                    }
                                ) {
                                    Tab(
                                        selected = isLoginMode,
                                        onClick = { isLoginMode = true; errorMessage = null },
                                        text = { Text("Sign In", fontWeight = if (isLoginMode) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp) },
                                        modifier = Modifier.testTag("tab_login")
                                    )
                                    Tab(
                                        selected = !isLoginMode,
                                        onClick = { isLoginMode = false; errorMessage = null },
                                        text = { Text("Create Account", fontWeight = if (!isLoginMode) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp) },
                                        modifier = Modifier.testTag("tab_signup")
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Continue with Google
                                OutlinedButton(
                                    onClick = {
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            val webClientRes = authManager.fetchGoogleWebClientId()
                                            if (webClientRes.isFailure) {
                                                isLoading = false
                                                errorMessage = webClientRes.exceptionOrNull()?.localizedMessage
                                                return@launch
                                            }
                                            val idTokenRes = GoogleSignInHelper.requestGoogleIdToken(
                                                context,
                                                webClientRes.getOrThrow()
                                            )
                                            if (idTokenRes.isFailure) {
                                                isLoading = false
                                                errorMessage = idTokenRes.exceptionOrNull()?.localizedMessage
                                                return@launch
                                            }
                                            val verifyRes = authManager.verifyGoogleIdToken(idTokenRes.getOrThrow())
                                            isLoading = false
                                            if (verifyRes.isSuccess) {
                                                password = ""
                                                confirmPassword = ""
                                                when (val step = verifyRes.getOrThrow()) {
                                                    is AuthManager.GoogleAuthStep.RequirePvPassword -> {
                                                        googleStepLogin = step
                                                        flowStep = AuthFlowStep.GOOGLE_LOGIN_PASSWORD
                                                    }
                                                    is AuthManager.GoogleAuthStep.RequireRegistrationPassword -> {
                                                        googleStepReg = step
                                                        flowStep = AuthFlowStep.GOOGLE_REG_PASSWORD
                                                    }
                                                }
                                            } else {
                                                errorMessage = verifyRes.exceptionOrNull()?.localizedMessage
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(44.dp).testTag("google_signin_button"),
                                    border = BorderStroke(1.dp, SurfaceHighlight),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("G", color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Continue with Google", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(modifier = Modifier.weight(1f), color = SurfaceHighlight)
                                    Text("  OR  ", color = TextMuted, fontSize = 11.sp)
                                    HorizontalDivider(modifier = Modifier.weight(1f), color = SurfaceHighlight)
                                }
                                Spacer(modifier = Modifier.height(10.dp))

                                if (!isLoginMode) {
                                    OutlinedTextField(
                                        value = fullName,
                                        onValueChange = { fullName = it; errorMessage = null },
                                        label = { Text("Full Name") },
                                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = "Full Name", tint = AccentCyan) },
                                        singleLine = true,
                                        colors = textFieldColors,
                                        modifier = Modifier.fillMaxWidth().testTag("auth_name_input"),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it; errorMessage = null },
                                    label = { Text("Email Address") },
                                    leadingIcon = { Icon(Icons.Default.Mail, contentDescription = "Email", tint = AccentCyan) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth().testTag("auth_email_input"),
                                    shape = RoundedCornerShape(10.dp)
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it; errorMessage = null },
                                    label = { Text("Password (min 6 characters)") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = "Password", tint = AccentCyan) },
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(
                                                imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                contentDescription = "Toggle Password Visibility",
                                                tint = TextMuted
                                            )
                                        }
                                    },
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    colors = textFieldColors,
                                    modifier = Modifier.fillMaxWidth().testTag("auth_password_input"),
                                    shape = RoundedCornerShape(10.dp)
                                )

                                if (!isLoginMode) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = confirmPassword,
                                        onValueChange = { confirmPassword = it; errorMessage = null },
                                        label = { Text("Confirm Password") },
                                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = "Confirm Password", tint = AccentCyan) },
                                        trailingIcon = {
                                            IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                                                Icon(
                                                    imageVector = if (confirmPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                    contentDescription = "Toggle Confirm Password Visibility",
                                                    tint = TextMuted
                                                )
                                            }
                                        },
                                        visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        colors = textFieldColors,
                                        modifier = Modifier.fillMaxWidth().testTag("auth_confirm_password_input"),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                Button(
                                    onClick = {
                                        if (!isLoginMode && fullName.trim().length < 2) {
                                            errorMessage = "Please enter your name (at least 2 characters)."
                                            return@Button
                                        }
                                        if (email.isBlank() || password.length < 6) {
                                            errorMessage = "Please enter a valid email and 6+ character password."
                                            return@Button
                                        }
                                        if (!isLoginMode && password != confirmPassword) {
                                            errorMessage = "Passwords do not match."
                                            return@Button
                                        }
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            if (isLoginMode) {
                                                val res = authManager.loginWithEmailOutcome(email, password)
                                                if (res.isSuccess) {
                                                    when (val outcome = res.getOrNull()) {
                                                        is AuthManager.LoginOutcome.Requires2fa -> {
                                                            isLoading = false
                                                            activeOtpChallenge = outcome.challenge
                                                            otpCode = ""
                                                            resendCountdown = 60
                                                            flowStep = AuthFlowStep.LOGIN_2FA_OTP
                                                        }
                                                        is AuthManager.LoginOutcome.Authenticated -> {
                                                            completeAuthenticationSuccess("Welcome back!")
                                                        }
                                                        null -> isLoading = false
                                                    }
                                                } else {
                                                    isLoading = false
                                                    errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Login failed."
                                                }
                                            } else {
                                                val res = authManager.startManualRegistration(
                                                    email = email,
                                                    password = password,
                                                    confirmPassword = confirmPassword,
                                                    displayName = fullName.trim()
                                                )
                                                isLoading = false
                                                if (res.isSuccess) {
                                                    activeOtpChallenge = res.getOrNull()
                                                    otpCode = ""
                                                    resendCountdown = 60
                                                    flowStep = AuthFlowStep.MANUAL_OTP
                                                } else {
                                                    errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Registration failed."
                                                }
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_submit_button"),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                    } else {
                                        Text(
                                            text = if (isLoginMode) "Sign In" else "Send Verification OTP",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { isLoginMode = !isLoginMode; errorMessage = null },
                                        modifier = Modifier.testTag("switch_auth_mode_button")
                                    ) {
                                        Text(
                                            text = if (isLoginMode) "Need an account? Sign Up" else "Have an account? Sign In",
                                            color = AccentCyan,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (isLoginMode) {
                                        TextButton(onClick = { showForgotPasswordDialog = true }) {
                                            Text("Forgot password?", color = TextMuted, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest, modifier = Modifier.testTag("close_account_dialog_button")) {
                Text("Close", color = TextSecondary)
            }
        }
    )

    if (showSecurityDialog) {
        AccountSecurityDialog(onDismissRequest = { showSecurityDialog = false })
    }

    if (showForgotPasswordDialog) {
        var resetStep by remember { mutableIntStateOf(1) } // 1=Email, 2=OTP, 3=NewPassword
        var resetEmail by remember { mutableStateOf(email) }
        var resetChallengeId by remember { mutableStateOf("") }
        var resetOtp by remember { mutableStateOf("") }
        var resetToken by remember { mutableStateOf("") }
        var newPass by remember { mutableStateOf("") }
        var confirmNewPass by remember { mutableStateOf("") }
        var resetError by remember { mutableStateOf<String?>(null) }
        var resetLoading by remember { mutableStateOf(false) }
        var resetCooldown by remember { mutableIntStateOf(0) }

        LaunchedEffect(resetCooldown) {
            if (resetCooldown > 0) {
                delay(1000L)
                resetCooldown -= 1
            }
        }

        AlertDialog(
            onDismissRequest = { showForgotPasswordDialog = false },
            containerColor = SurfaceDark,
            title = { Text("Reset Password", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    resetError?.let {
                        Text(it, color = ErrorRed, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    when (resetStep) {
                        1 -> {
                            Text("Enter your registered email address to receive a 6-digit verification code:", color = TextSecondary, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = resetEmail,
                                onValueChange = { resetEmail = it; resetError = null },
                                label = { Text("Email Address") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = textFieldColors,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                        2 -> {
                            Text("Enter the 6-digit code sent to $resetEmail (expires in 10 minutes):", color = TextSecondary, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFF2B1F09),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Check your Gmail Spam folder if you don't receive the verification code in your Inbox.",
                                    color = Color(0xFFFDE68A),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = resetOtp,
                                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) { resetOtp = it; resetError = null } },
                                label = { Text("6-Digit OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = textFieldColors,
                                shape = RoundedCornerShape(8.dp)
                            )
                            TextButton(
                                onClick = {
                                    resetLoading = true
                                    scope.launch {
                                        val r = authManager.resendOtp(resetChallengeId)
                                        resetLoading = false
                                        if (r.isSuccess) resetCooldown = 60
                                        else resetError = r.exceptionOrNull()?.localizedMessage
                                    }
                                },
                                enabled = !resetLoading && resetCooldown == 0
                            ) {
                                Text(if (resetCooldown > 0) "Resend in ${resetCooldown}s" else "Resend Code", color = AccentCyan, fontSize = 12.sp)
                            }
                        }
                        else -> {
                            Text("Create a new password for $resetEmail:", color = TextSecondary, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = newPass,
                                onValueChange = { newPass = it; resetError = null },
                                label = { Text("New Password (min 6 chars)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = textFieldColors,
                                shape = RoundedCornerShape(8.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = confirmNewPass,
                                onValueChange = { confirmNewPass = it; resetError = null },
                                label = { Text("Confirm New Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = textFieldColors,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        resetError = null
                        when (resetStep) {
                            1 -> {
                                if (resetEmail.isBlank()) {
                                    resetError = "Please enter your email address."
                                    return@Button
                                }
                                resetLoading = true
                                scope.launch {
                                    val res = authManager.startForgotPassword(resetEmail)
                                    resetLoading = false
                                    if (res.isSuccess) {
                                        resetChallengeId = res.getOrThrow().challengeId
                                        resetCooldown = 60
                                        resetStep = 2
                                    } else {
                                        resetError = res.exceptionOrNull()?.localizedMessage
                                    }
                                }
                            }
                            2 -> {
                                if (resetOtp.length != 6) {
                                    resetError = "Please enter the 6-digit OTP."
                                    return@Button
                                }
                                resetLoading = true
                                scope.launch {
                                    val res = authManager.verifyForgotPasswordOtp(resetChallengeId, resetOtp)
                                    resetLoading = false
                                    if (res.isSuccess) {
                                        resetToken = res.getOrThrow()
                                        resetStep = 3
                                    } else {
                                        resetError = res.exceptionOrNull()?.localizedMessage
                                    }
                                }
                            }
                            else -> {
                                if (newPass.length < 6) {
                                    resetError = "Password must be at least 6 characters."
                                    return@Button
                                }
                                if (newPass != confirmNewPass) {
                                    resetError = "Passwords do not match."
                                    return@Button
                                }
                                resetLoading = true
                                scope.launch {
                                    val res = authManager.resetPassword(resetChallengeId, resetToken, newPass, confirmNewPass)
                                    resetLoading = false
                                    if (res.isSuccess) {
                                        Toast.makeText(context, res.getOrThrow(), Toast.LENGTH_LONG).show()
                                        showForgotPasswordDialog = false
                                    } else {
                                        resetError = res.exceptionOrNull()?.localizedMessage
                                    }
                                }
                            }
                        }
                    },
                    enabled = !resetLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
                ) {
                    if (resetLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White)
                    } else {
                        Text(
                            when (resetStep) {
                                1 -> "Send OTP"
                                2 -> "Verify OTP"
                                else -> "Update Password"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotPasswordDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
