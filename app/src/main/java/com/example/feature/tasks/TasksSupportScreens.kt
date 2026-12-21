package com.example.feature.tasks

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val BgDark = Color(0xFF0A0A0F)
private val CardDark = Color(0xFF141420)
private val AccentGreen = Color(0xFF10B981)
private val AccentBlue = Color(0xFF38BDF8)

data class PvTaskItem(
    val id: String,
    val title: String,
    val description: String,
    val instructions: String,
    val category: String,
    val taskType: String,
    val rewardPoints: Int,
    val verificationMethod: String,
    val canClaim: Boolean,
    val userStatus: String
)

data class PvSupportConfig(
    val supportEnabled: Boolean,
    val botUsername: String,
    val telegramUrl: String,
    val buttonTitle: String,
    val welcomeMessage: String,
    val availabilityText: String,
    val bugReportsEnabled: Boolean
)

data class PvSupportReport(
    val reportId: String,
    val reportType: String,
    val category: String,
    val subject: String,
    val status: String,
    val adminReply: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onBack: () -> Unit,
    onNavigateToLogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf<List<PvTaskItem>>(emptyList()) }
    var walletBalance by remember { mutableIntStateOf(0) }
    var isGuest by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var claimingId by remember { mutableStateOf<String?>(null) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadTasks() {
        scope.launch {
            isLoading = true
            errorMsg = null
            runCatching {
                val res = CloudflareApiClient.get(context, "/v1/tasks", authenticated = true)
                if (!res.optBoolean("ok", false)) {
                    throw IllegalStateException(res.optString("error", "Unable to load tasks."))
                }
                val w = res.optJSONObject("wallet")
                walletBalance = w?.optInt("availableBalance", 0) ?: 0
                isGuest = res.optBoolean("isGuest", false)
                val arr = res.optJSONArray("tasks") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            PvTaskItem(
                                id = o.optString("id"),
                                title = o.optString("title"),
                                description = o.optString("description"),
                                instructions = o.optString("instructions"),
                                category = o.optString("category", "Daily Tasks"),
                                taskType = o.optString("taskType", "DAILY"),
                                rewardPoints = o.optInt("rewardPoints", 0),
                                verificationMethod = o.optString("verificationMethod", "AUTO"),
                                canClaim = o.optBoolean("canClaim", false),
                                userStatus = o.optString("userStatus", "AVAILABLE")
                            )
                        )
                    }
                }
            }.onSuccess {
                tasks = it
                isLoading = false
            }.onFailure {
                errorMsg = it.message ?: "Unable to load tasks."
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadTasks() }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgDark),
                title = { Text("Tasks & Rewards", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { loadTasks() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardDark,
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Available Points", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                            Text("$walletBalance pts", color = AccentGreen, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        if (isGuest) {
                            Button(
                                onClick = onNavigateToLogin,
                                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
                            ) {
                                Text("Log In to Claim", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (!feedbackMsg.isNullOrBlank()) {
                item {
                    Surface(
                        color = AccentGreen.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = feedbackMsg!!,
                            color = AccentGreen,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AccentGreen)
                        }
                    }
                }
                errorMsg != null -> {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(errorMsg!!, color = Color.White, textAlign = TextAlign.Center)
                            Button(onClick = { loadTasks() }) { Text("Retry") }
                        }
                    }
                }
                tasks.isEmpty() -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CardDark,
                            border = BorderStroke(1.dp, Color(0xFF262638)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "No Active Tasks Right Now",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    "Only tasks published by Admin appear here. Check back later for new reward tasks!",
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                else -> {
                    items(tasks, key = { it.id }) { task ->
                        var proofInput by remember(task.id) { mutableStateOf("") }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CardDark,
                            border = BorderStroke(1.dp, Color(0xFF262638)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${task.category} · ${task.taskType}",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 11.sp
                                    )
                                    Surface(
                                        color = AccentGreen.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "+${task.rewardPoints} PV",
                                            color = AccentGreen,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(task.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                if (task.description.isNotBlank()) {
                                    Text(task.description, color = Color(0xFFD1D5DB), fontSize = 12.sp)
                                }
                                if (task.instructions.isNotBlank()) {
                                    Text(task.instructions, color = Color(0xFF9CA3AF), fontSize = 11.sp)
                                }
                                if (task.verificationMethod.equals("MANUAL", ignoreCase = true) && task.canClaim && !isGuest) {
                                    OutlinedTextField(
                                        value = proofInput,
                                        onValueChange = { proofInput = it },
                                        label = { Text("Proof / Note for Admin") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (isGuest) {
                                            onNavigateToLogin()
                                            return@Button
                                        }
                                        scope.launch {
                                            claimingId = task.id
                                            runCatching {
                                                CloudflareApiClient.post(
                                                    context,
                                                    "/v1/tasks/${Uri.encode(task.id)}/complete",
                                                    JSONObject().apply {
                                                        if (proofInput.isNotBlank()) put("proofText", proofInput.trim())
                                                    },
                                                    authenticated = true
                                                )
                                            }.onSuccess { res ->
                                                claimingId = null
                                                feedbackMsg = if (res.optBoolean("ok", false)) {
                                                    res.optString("message", "Completed!")
                                                } else {
                                                    res.optString("error", "Unable to claim task.")
                                                }
                                                loadTasks()
                                            }.onFailure { err ->
                                                claimingId = null
                                                feedbackMsg = err.message ?: "Unable to claim task."
                                            }
                                        }
                                    },
                                    enabled = task.canClaim && claimingId != task.id,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (task.canClaim) AccentGreen else Color(0xFF2B2B3C)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (task.userStatus == "COMPLETED") {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Completed")
                                    } else if (task.userStatus == "PENDING") {
                                        Text("Pending Admin Review")
                                    } else if (claimingId == task.id) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(
                                            when {
                                                isGuest -> "Login to Claim"
                                                task.verificationMethod.equals("MANUAL", ignoreCase = true) -> "Submit for Review (+${task.rewardPoints} PV)"
                                                else -> "Claim +${task.rewardPoints} PV"
                                            },
                                            color = if (task.canClaim) Color.Black else Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactSupportScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf<PvSupportConfig?>(null) }
    var reports by remember { mutableStateOf<List<PvSupportReport>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var subject by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Bug") }
    var submitting by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            isLoading = true
            runCatching {
                val cfgJson = CloudflareApiClient.get(context, "/v1/support/config", authenticated = false)
                val c = cfgJson.optJSONObject("config") ?: JSONObject()
                config = PvSupportConfig(
                    supportEnabled = c.optBoolean("supportEnabled", true),
                    botUsername = c.optString("botUsername", "prophecyverse_mod_bot"),
                    telegramUrl = c.optString("telegramUrl", "https://t.me/prophecyverse_mod_bot"),
                    buttonTitle = c.optString("buttonTitle", "Contact Support"),
                    welcomeMessage = c.optString("welcomeMessage", "Chat with our Telegram Support Bot or submit a bug report."),
                    availabilityText = c.optString("availabilityText", "24/7 AI + Admin Support"),
                    bugReportsEnabled = c.optBoolean("bugReportsEnabled", true)
                )
                val repJson = CloudflareApiClient.get(context, "/v1/support/reports", authenticated = true)
                val arr = repJson.optJSONArray("reports") ?: JSONArray()
                reports = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            PvSupportReport(
                                reportId = o.optString("reportId"),
                                reportType = o.optString("reportType"),
                                category = o.optString("category"),
                                subject = o.optString("subject"),
                                status = o.optString("status", "New"),
                                adminReply = o.optString("adminReply", "")
                            )
                        )
                    }
                }
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgDark),
                title = { Text("Contact Support", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentBlue)
                    }
                }
            } else {
                config?.let { cfg ->
                    if (cfg.supportEnabled) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CardDark,
                                border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.SupportAgent, contentDescription = null, tint = AccentBlue)
                                        Text(cfg.buttonTitle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(cfg.welcomeMessage, color = Color(0xFFD1D5DB), fontSize = 13.sp)
                                    Text(cfg.availabilityText, color = AccentBlue, fontSize = 11.sp)
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(cfg.telegramUrl))
                                                )
                                            }.onFailure {
                                                statusBanner = "Could not open Telegram. Bot: @${cfg.botUsername}"
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Open @${cfg.botUsername} on Telegram", color = Color.Black, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (cfg.bugReportsEnabled) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CardDark,
                                border = BorderStroke(1.dp, Color(0xFF262638)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Report a Problem / Bug", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("Bug", "Playback", "Account", "Other").forEach { cat ->
                                            FilterChip(
                                                selected = category == cat,
                                                onClick = { category = cat },
                                                label = { Text(cat, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = subject,
                                        onValueChange = { subject = it },
                                        label = { Text("Subject") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = description,
                                        onValueChange = { description = it },
                                        label = { Text("Describe the issue") },
                                        minLines = 3,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    statusBanner?.let {
                                        Text(it, color = AccentBlue, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            if (subject.isBlank() && description.isBlank()) {
                                                statusBanner = "Please enter a subject or description."
                                                return@Button
                                            }
                                            scope.launch {
                                                submitting = true
                                                runCatching {
                                                    CloudflareApiClient.post(
                                                        context,
                                                        "/v1/support/reports",
                                                        JSONObject()
                                                            .put("reportType", category.uppercase())
                                                            .put("category", category)
                                                            .put("subject", subject.trim())
                                                            .put("description", description.trim())
                                                            .put("apkVersion", "1.0.2")
                                                            .put("deviceInfo", "${Build.MANUFACTURER} ${Build.MODEL}"),
                                                        authenticated = true
                                                    )
                                                }.onSuccess { res ->
                                                    submitting = false
                                                    if (res.optBoolean("ok", false)) {
                                                        statusBanner = "Report submitted! ID: ${res.optString("reportId")}"
                                                        subject = ""
                                                        description = ""
                                                        load()
                                                    } else {
                                                        statusBanner = res.optString("error", "Failed to submit report.")
                                                    }
                                                }.onFailure {
                                                    submitting = false
                                                    statusBanner = it.message ?: "Failed to submit report."
                                                }
                                            }
                                        },
                                        enabled = !submitting,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (submitting) "Submitting..." else "Submit Report")
                                    }
                                }
                            }
                        }
                    }
                }

                if (reports.isNotEmpty()) {
                    item {
                        Text("Your Recent Reports", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    items(reports, key = { it.reportId }) { rep ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardDark,
                            border = BorderStroke(1.dp, Color(0xFF262638)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(rep.subject, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(rep.status, color = AccentBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("${rep.category} · ${rep.reportId}", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                                if (rep.adminReply.isNotBlank()) {
                                    Text("Admin Reply: ${rep.adminReply}", color = AccentGreen, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
