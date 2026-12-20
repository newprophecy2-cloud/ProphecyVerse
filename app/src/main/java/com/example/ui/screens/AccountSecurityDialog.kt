package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.AuthManager
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PlayableGreen
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AccountSecurityDialog(
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authManager = remember { AuthManager.getInstance(context) }

    var loading by remember { mutableStateOf(true) }
    var meInfo by remember { mutableStateOf<AuthManager.AuthMeInfo?>(null) }
    var sessions by remember { mutableStateOf<List<AuthManager.UserSessionItem>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // 2FA Toggle Flow State
    var pendingToggleEnable by remember { mutableStateOf<Boolean?>(null) }
    var currentPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var otpChallenge by remember { mutableStateOf<AuthManager.OtpChallengeInfo?>(null) }
    var otpInput by remember { mutableStateOf("") }
    var resendCountdown by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(resendCountdown) {
        if (resendCountdown > 0) {
            delay(1000L)
            resendCountdown -= 1
        }
    }

    suspend fun reloadSecurityState() {
        loading = true
        errorMsg = null
        val meRes = authManager.fetchAuthMe()
        val sesRes = authManager.fetchActiveSessions()
        if (meRes.isSuccess) meInfo = meRes.getOrNull() else errorMsg = meRes.exceptionOrNull()?.localizedMessage
        if (sesRes.isSuccess) sessions = sesRes.getOrNull().orEmpty()
        loading = false
    }

    LaunchedEffect(Unit) {
        reloadSecurityState()
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        containerColor = SurfaceDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Account Security", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = AccentCyan, modifier = Modifier.size(28.dp))
                    }
                } else {
                    errorMsg?.let { msg ->
                        Text(msg, color = ErrorRed, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }

                    meInfo?.let { info ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceHighlight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("ProphecyVerse ID: ${info.accountCode}", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Sign-In Method: ${info.authProvider.uppercase()}", color = TextSecondary, fontSize = 12.sp)
                                Text(
                                    "Email Verified: ${if (info.emailVerified) "Verified" else "Legacy / Unverified"}",
                                    color = if (info.emailVerified) PlayableGreen else TextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceHighlight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Email Two-Factor Auth (2FA)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(
                                            if (info.twoFactorEnabled) "Enabled • Email OTP required on sign-in" else "Off • Optional extra protection",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Switch(
                                        checked = info.twoFactorEnabled,
                                        onCheckedChange = { wantEnable ->
                                            pendingToggleEnable = wantEnable
                                            otpChallenge = null
                                            currentPassword = ""
                                            otpInput = ""
                                            errorMsg = null
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentIndigo)
                                    )
                                }

                                val toggleTarget = pendingToggleEnable
                                if (toggleTarget != null) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    if (otpChallenge == null) {
                                        Text(
                                            "Enter your current ProphecyVerse password to ${if (toggleTarget) "enable" else "disable"} 2FA:",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = currentPassword,
                                            onValueChange = { currentPassword = it; errorMsg = null },
                                            label = { Text("Current Password") },
                                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentCyan) },
                                            trailingIcon = {
                                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                                    Icon(
                                                        if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                        contentDescription = null,
                                                        tint = TextMuted
                                                    )
                                                }
                                            },
                                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = AccentCyan,
                                                unfocusedBorderColor = Color.Gray,
                                                focusedTextColor = TextPrimary,
                                                unfocusedTextColor = TextPrimary
                                            )
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = {
                                                if (currentPassword.isBlank()) {
                                                    errorMsg = "Current password is required."
                                                    return@Button
                                                }
                                                busy = true
                                                scope.launch {
                                                    val res = authManager.startToggle2fa(toggleTarget, currentPassword)
                                                    busy = false
                                                    if (res.isSuccess) {
                                                        otpChallenge = res.getOrNull()
                                                        resendCountdown = 60
                                                    } else {
                                                        errorMsg = res.exceptionOrNull()?.localizedMessage
                                                    }
                                                }
                                            },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
                                        ) {
                                            Text(if (busy) "Sending OTP..." else "Send Verification OTP", color = Color.White)
                                        }
                                    } else {
                                        Text(
                                            "Enter the 6-digit OTP sent to ${otpChallenge?.email} (expires in 10 minutes):",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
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
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = otpInput,
                                            onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) otpInput = it },
                                            label = { Text("6-Digit OTP") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = AccentCyan,
                                                unfocusedBorderColor = Color.Gray,
                                                focusedTextColor = TextPrimary,
                                                unfocusedTextColor = TextPrimary
                                            )
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            Button(
                                                onClick = {
                                                    val chId = otpChallenge?.challengeId ?: return@Button
                                                    if (otpInput.length != 6) {
                                                        errorMsg = "Enter 6-digit OTP."
                                                        return@Button
                                                    }
                                                    busy = true
                                                    scope.launch {
                                                        val res = authManager.confirmToggle2fa(toggleTarget, chId, otpInput)
                                                        busy = false
                                                        if (res.isSuccess) {
                                                            Toast.makeText(
                                                                context,
                                                                if (toggleTarget) "2FA Enabled!" else "2FA Disabled!",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                            pendingToggleEnable = null
                                                            otpChallenge = null
                                                            reloadSecurityState()
                                                        } else {
                                                            errorMsg = res.exceptionOrNull()?.localizedMessage
                                                        }
                                                    }
                                                },
                                                enabled = !busy,
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
                                            ) {
                                                Text(if (busy) "Verifying..." else "Confirm", color = Color.White)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val chId = otpChallenge?.challengeId ?: return@OutlinedButton
                                                    busy = true
                                                    scope.launch {
                                                        val res = authManager.resendOtp(chId)
                                                        busy = false
                                                        if (res.isSuccess) resendCountdown = 60
                                                        else errorMsg = res.exceptionOrNull()?.localizedMessage
                                                    }
                                                },
                                                enabled = !busy && resendCountdown == 0
                                            ) {
                                                Text(
                                                    if (resendCountdown > 0) "${resendCountdown}s" else "Resend",
                                                    color = AccentCyan,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Active Sessions (${sessions.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        sessions.forEach { s ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .background(SurfaceHighlight, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (s.isCurrent) "${s.authKind} (Current Device)" else s.authKind,
                                        color = if (s.isCurrent) PlayableGreen else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text("IP: ${s.ip ?: "Unknown"}", color = TextMuted, fontSize = 11.sp)
                                }
                                if (!s.isCurrent) {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                authManager.revokeSession(s.sessionId)
                                                reloadSecurityState()
                                            }
                                        }
                                    ) {
                                        Text("Revoke", color = ErrorRed, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Done", color = AccentCyan)
            }
        }
    )
}
