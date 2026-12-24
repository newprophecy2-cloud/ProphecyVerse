package com.example.ui.screens

import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.firebase.AuthManager
import com.example.data.firebase.AuthState
import com.example.data.firebase.CloudHistoryRepository
import com.example.data.local.PlaybackHistory
import com.example.ui.components.SectionHeader
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MovieBoxHeaderGradStart
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.ProfileViewModel
import kotlinx.coroutines.launch

data class AvatarOption(val id: String, val name: String, val emoji: String, val color: Color)

val AVATAR_OPTIONS = listOf(
    AvatarOption("avatar_pirate", "Pirate Captain", "🏴‍☠️", Color(0xFFFF5252)),
    AvatarOption("avatar_shinobi", "Shadow Shinobi", "🥷", Color(0xFF448AFF)),
    AvatarOption("avatar_sorcerer", "Arcane Mage", "🧿", Color(0xFF7C4DFF)),
    AvatarOption("avatar_saiyan", "Super Warrior", "⚡", Color(0xFFFFD700)),
    AvatarOption("avatar_slayer", "Blade Hunter", "⚔️", Color(0xFF00E676)),
    AvatarOption("avatar_alchemist", "Alchemist", "✨", Color(0xFFFF9100)),
    AvatarOption("avatar_titan", "Vanguard", "🛡️", Color(0xFF00B0FF)),
    AvatarOption("avatar_monarch", "Monarch", "👑", Color(0xFFE040FB))
)

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToHistory: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToPremiumCenter: () -> Unit = {},
    onNavigateToPvWallet: () -> Unit = {},
    onNavigateToRedeemCenter: () -> Unit = {},
    onNavigateToRedeemStore: () -> Unit = {},
    onNavigateToPartners: () -> Unit = {},
    onNavigateToDeviceManagement: () -> Unit = {},
    onNavigateToNpVipGallery: () -> Unit = {},
    onNavigateToTasks: () -> Unit = {},
    onNavigateToSupport: () -> Unit = {},
    onPlayHistoryItem: (animeId: String, episodeId: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authManager = remember { AuthManager.getInstance(context) }
    val authState by authManager.authState.collectAsState(initial = AuthState.Loading)
    val membershipRepo = remember { com.example.data.membership.MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()
    val pvWallet by membershipRepo.wallet.collectAsStateWithLifecycle()

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var isSyncingCloud by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var accountDialogInitialLogin by remember { mutableStateOf(true) }
    var lockedFeatureInfo by remember { mutableStateOf<com.example.ui.components.FeatureLockInfo?>(null) }
    var lockedFeatureOnUnlock by remember { mutableStateOf<(() -> Unit)?>(null) }
    val isGuestAccount = authState !is AuthState.Authenticated
    val canUsePremium = entitlement.canUsePremiumBenefits()

    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()

    val currentName = profile?.name?.takeIf { it.isNotBlank() } ?: "Guest Viewer"
    val currentAvatarId = profile?.avatarId ?: "avatar_pirate"
    val photoPrefs = remember { context.getSharedPreferences("pv_profile_photo_prefs", android.content.Context.MODE_PRIVATE) }
    var currentPhotoUrl by remember { mutableStateOf(photoPrefs.getString("photo_url", null)) }
    LaunchedEffect(authState) {
        val res = com.example.data.cloudflare.CloudflareApiClient.get(context, "/v1/bootstrap")
        val url = res.optJSONObject("user")?.optString("photo_url")?.trim()
        if (!url.isNullOrBlank() && url != "null") {
            currentPhotoUrl = url
            photoPrefs.edit().putString("photo_url", url).apply()
        }
    }
    val currentAvatar = AVATAR_OPTIONS.firstOrNull { it.id == currentAvatarId } ?: AVATAR_OPTIONS.first()
    val currentBio = profile?.bio?.takeIf { it.isNotBlank() } ?: "Streaming in HD"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("profile_screen"),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // MovieBox Header Ambient Gradient (#2B3645 -> #101114)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(MovieBoxHeaderGradStart, SpaceDark)
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val palette = com.example.ui.theme.LocalAppThemePalette.current
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(currentAvatar.color.copy(alpha = 0.2f))
                            .border(2.dp, palette.brand, CircleShape)
                            .clickable { showEditProfileDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!currentPhotoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = currentPhotoUrl,
                                contentDescription = "Profile Photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            Text(text = currentAvatar.emoji, fontSize = 26.sp)
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (authState is AuthState.Authenticated) {
                                (authState as AuthState.Authenticated).email.substringBefore("@")
                            } else {
                                currentName
                            },
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = currentBio,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { showEditProfileDialog = true },
                        modifier = Modifier.testTag("edit_profile_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Profile",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onNavigateToSettings,
                        modifier = Modifier.testTag("profile_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // MovieBox Full-Width Emerald Sign-In / Cloud Sync Card
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .testTag("profile_account_card")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    when (val state = authState) {
                        is AuthState.Authenticated -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDone,
                                        contentDescription = null,
                                        tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = state.email,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Cloud Sync Active",
                                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        accountDialogInitialLogin = true
                                        showAccountDialog = true
                                    },
                                    modifier = Modifier.testTag("profile_manage_account_button")
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Manage Account", tint = TextSecondary)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        isSyncingCloud = true
                                        scope.launch {
                                            val synced = CloudHistoryRepository.getInstance(context)
                                                .pullCloudHistoryAndWatchlist(force = true)
                                            isSyncingCloud = false
                                            Toast.makeText(
                                                context,
                                                if (synced) "Cloud watchlist & history synced!" else "Sync failed.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    enabled = !isSyncingCloud,
                                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("profile_sync_button")
                                ) {
                                    if (isSyncingCloud) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Sync Now", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        authManager.signOut()
                                        Toast.makeText(context, "Switched to guest session", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("profile_logout_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Log Out", color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        else -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright, modifier = Modifier.size(22.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Sign In to Sync Watchlist & Downloads",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Keep your progress across devices",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        accountDialogInitialLogin = true
                                        showAccountDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("profile_login_button")
                                ) {
                                    Text("Sign In", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        accountDialogInitialLogin = false
                                        showAccountDialog = true
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("profile_signup_button")
                                ) {
                                    Text("Create Account", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3-Tile Quick Stats Row
        item {
            Spacer(modifier = Modifier.height(14.dp))
            val freeGb = if (storageStats.freeBytes > 0L) {
                Formatter.formatShortFileSize(context, storageStats.freeBytes)
            } else "—"

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProfileStatTile(
                    label = "My List",
                    value = watchlist.size.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateToLibrary
                )
                ProfileStatTile(
                    label = "History",
                    value = history.size.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateToHistory
                )
                ProfileStatTile(
                    label = "Storage Free",
                    value = freeGb,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateToDownloads
                )
            }
        }

        item(key = "profile_ad_slot") {
            com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.PROFILE)
        }

        // Horizontal Watch History Rail
        if (history.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(14.dp))
                SectionHeader(
                    title = "Recently Watched",
                    onSeeAllClick = onNavigateToHistory
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(history.take(10), key = { it.id }) { hist ->
                        ProfileHistoryPosterCard(
                            item = hist,
                            onClick = { onPlayHistoryItem(hist.animeId, hist.episodeId) }
                        )
                    }
                }
            }
        }

        // REQ 01: Daily Claim Golden Highlight Card (Gold glow when Golden Theme ON; clean theme when OFF)
        item {
            val isGolden = com.example.ui.theme.LocalGoldenThemeActive.current
            val palette = com.example.ui.theme.LocalAppThemePalette.current
            val glowAlpha by rememberInfiniteTransition(label = "dailyClaimGlow").animateFloat(
                initialValue = 0.55f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dailyClaimAlpha"
            )
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                onClick = {
                    if (isGuestAccount) {
                        lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                            title = "Daily Claim Locked",
                            requirementBadge = "Requires: Registered Account",
                            message = "Guest accounts cannot claim Daily Bonus coins. Sign in or create a free account to unlock Daily Claim & Streak Rewards!",
                            primaryActionLabel = "Sign In / Register",
                            isGoldAccent = false
                        )
                        lockedFeatureOnUnlock = {
                            accountDialogInitialLogin = false
                            showAccountDialog = true
                        }
                    } else {
                        onNavigateToPvWallet()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    width = if (isGolden) 1.5.dp else 1.dp,
                    color = if (isGolden) Color(0xFFFFD54F).copy(alpha = glowAlpha) else palette.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .testTag("profile_daily_claim_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isGolden) {
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF332507),
                                        Color(0xFF1E1706),
                                        Color(0xFF2D2108)
                                    )
                                )
                            } else {
                                Brush.horizontalGradient(listOf(SurfaceDark, SurfaceDark))
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isGolden) Color(0xFFFFC107).copy(alpha = 0.2f)
                                    else palette.brand.copy(alpha = 0.18f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MonetizationOn,
                                contentDescription = null,
                                tint = if (isGolden) Color(0xFFFFD54F) else palette.brandBright,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Daily Claim & Watch Rewards",
                                color = if (isGolden) Color(0xFFFFE082) else TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Balance: ${pvWallet.currentBalance} PV Coins • Tap to claim",
                                color = if (isGolden) Color(0xFFFFECB3).copy(alpha = 0.85f) else TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isGuestAccount) Color(0xFF2B2F36) else if (isGolden) Color(0xFFFFC107) else palette.brand
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            if (isGuestAccount) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Locked",
                                    tint = Color(0xFFFFD54F),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = if (isGuestAccount) "LOCKED" else "CLAIM",
                                color = if (isGuestAccount) Color(0xFFFFD54F) else if (isGolden) Color(0xFF1A1200) else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        // SECTION 1: Rewards & Membership
        item {
            val effTier = entitlement.effectiveTier()
            val palette = com.example.ui.theme.LocalAppThemePalette.current
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "REWARDS & MEMBERSHIP",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .testTag("profile_membership_section")
            ) {
                Column {
                    ProfileMenuRow(
                        icon = Icons.Default.WorkspacePremium,
                        title = "Premium Center",
                        subtitle = "Tier: ${effTier.displayLabel} • Status: ${entitlement.effectiveStatus().displayLabel}",
                        badgeText = if (effTier.displayLabel == "Normal") "UPGRADE" else effTier.displayLabel,
                        isHighlighted = true,
                        onClick = onNavigateToPremiumCenter
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.MonetizationOn,
                        title = "PV Wallet & Daily Rewards",
                        subtitle = "Balance: ${pvWallet.currentBalance} PV Coins",
                        badgeText = "${pvWallet.currentBalance} PV",
                        isHighlighted = true,
                        onClick = onNavigateToPvWallet
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.Star,
                        title = "Tasks & Rewards",
                        subtitle = "Complete admin-published tasks to earn PV Coins",
                        isHighlighted = true,
                        onClick = onNavigateToTasks
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.ConfirmationNumber,
                        title = "Redeem Center",
                        subtitle = "Enter gift or NP-VIP giveaway codes",
                        onClick = onNavigateToRedeemCenter
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.Storefront,
                        title = "Redeem Store",
                        subtitle = "Spend PV Coins on rewards",
                        onClick = onNavigateToRedeemStore
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.Collections,
                        title = "NP-VIP Gallery",
                        subtitle = if (entitlement.canUseNpVipGallery()) "Exclusive artwork unlocked" else "NP-VIP exclusive collection",
                        onClick = onNavigateToNpVipGallery,
                        showDivider = false
                    )
                }
            }
        }

        // SECTION 2: Library & Offline
        item {
            val palette = com.example.ui.theme.LocalAppThemePalette.current
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "LIBRARY & OFFLINE",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column {
                    ProfileMenuRow(
                        icon = if (!canUsePremium) Icons.Default.Lock else Icons.Default.Download,
                        title = "Downloads",
                        subtitle = when {
                            isGuestAccount -> "Locked • Sign in & Premium required"
                            !canUsePremium -> "Locked • Premium / NP-VIP required"
                            else -> "Offline movies, episodes & music"
                        },
                        onClick = {
                            if (isGuestAccount) {
                                lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                                    title = "Downloads Locked",
                                    requirementBadge = "Requires: Premium / NP-VIP",
                                    message = "Guest accounts cannot download videos offline. Sign in and upgrade to Premium or NP-VIP to unlock downloads!",
                                    primaryActionLabel = "Sign In / Register",
                                    isGoldAccent = true
                                )
                                lockedFeatureOnUnlock = {
                                    accountDialogInitialLogin = false
                                    showAccountDialog = true
                                }
                            } else if (!canUsePremium) {
                                lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                                    title = "Downloads Locked",
                                    requirementBadge = "Requires: Premium / NP-VIP",
                                    message = "Offline video downloads (720p/1080p) are exclusive to Premium and NP-VIP members. Upgrade in Premium Center or redeem a code!",
                                    primaryActionLabel = "Open Premium Center",
                                    isGoldAccent = true
                                )
                                lockedFeatureOnUnlock = onNavigateToPremiumCenter
                            } else {
                                onNavigateToDownloads()
                            }
                        }
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.History,
                        title = "Watch History",
                        subtitle = "${history.size} watched titles",
                        onClick = onNavigateToHistory
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.Bookmark,
                        title = "My List & Favorites",
                        subtitle = "${watchlist.size} saved titles",
                        onClick = onNavigateToLibrary,
                        showDivider = false
                    )
                }
            }
        }

        // SECTION 3: Support, Partners & Account
        item {
            val palette = com.example.ui.theme.LocalAppThemePalette.current
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "SUPPORT, PARTNERS & SETTINGS",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column {
                    ProfileMenuRow(
                        icon = Icons.Default.Email,
                        title = "Contact Support",
                        subtitle = "Chat on Telegram Bot or report a bug",
                        onClick = onNavigateToSupport
                    )
                    val collabState by com.example.data.collab.PartnersCollabRepository.collabConfig.collectAsState()
                    if (collabState.isAuthorized && collabState.partnersSectionEnabled) {
                        ProfileMenuRow(
                            icon = Icons.Default.Person,
                            title = "Are You Need Redeem Code?",
                            subtitle = "Explore official partners to get redeem codes",
                            onClick = onNavigateToPartners
                        )
                    }
                    ProfileMenuRow(
                        icon = Icons.Default.Devices,
                        title = "Login & Devices",
                        subtitle = "Active sessions & login history",
                        onClick = onNavigateToDeviceManagement
                    )
                    ProfileMenuRow(
                        icon = Icons.Default.Settings,
                        title = "Settings & Audio Priority",
                        subtitle = "Playback, cache & updates",
                        onClick = onNavigateToSettings,
                        showDivider = false
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showEditProfileDialog) {
        var editedName by remember { mutableStateOf(currentName) }
        var editedBio by remember { mutableStateOf(currentBio) }
        var selectedAvatarId by remember { mutableStateOf(currentAvatarId) }
        var uploadingPhoto by remember { mutableStateOf(false) }
        var uploadStatus by remember { mutableStateOf<String?>(null) }
        val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) {
                uploadingPhoto = true
                uploadStatus = "Uploading photo..."
                scope.launch {
                    when (val res = com.example.data.media.R2MediaUploader.uploadProfilePhoto(
                        context = context,
                        imageUri = uri
                    )) {
                        is com.example.data.media.R2MediaUploader.UploadResult.Success -> {
                            currentPhotoUrl = res.url
                            photoPrefs.edit().putString("photo_url", res.url).apply()
                            uploadStatus = "Photo uploaded to R2!"
                        }
                        is com.example.data.media.R2MediaUploader.UploadResult.Error -> {
                            uploadStatus = res.message
                        }
                    }
                    uploadingPhoto = false
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text("Edit Profile", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            enabled = !uploadingPhoto,
                            onClick = { photoPickerLauncher.launch("image/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (uploadingPhoto) "Uploading..." else "Upload Photo (Gallery)",
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        }
                        if (!currentPhotoUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    currentPhotoUrl = null
                                    photoPrefs.edit().remove("photo_url").apply()
                                    uploadStatus = "Photo removed"
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Clear", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                    if (!uploadStatus.isNullOrBlank()) {
                        Text(uploadStatus!!, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = com.example.ui.theme.LocalAppThemePalette.current.brand,
                            unfocusedBorderColor = SurfaceHighlight,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editedBio,
                        onValueChange = { editedBio = it },
                        label = { Text("Tagline") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = com.example.ui.theme.LocalAppThemePalette.current.brand,
                            unfocusedBorderColor = SurfaceHighlight,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Avatar", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AVATAR_OPTIONS.take(4).forEach { av ->
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(av.color.copy(alpha = 0.2f))
                                    .border(
                                        width = if (av.id == selectedAvatarId) 2.dp else 1.dp,
                                        color = if (av.id == selectedAvatarId) com.example.ui.theme.LocalAppThemePalette.current.brandBright else com.example.ui.theme.LocalAppThemePalette.current.border,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedAvatarId = av.id },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(av.emoji, fontSize = 20.sp)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AVATAR_OPTIONS.takeLast(4).forEach { av ->
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(av.color.copy(alpha = 0.2f))
                                    .border(
                                        width = if (av.id == selectedAvatarId) 2.dp else 1.dp,
                                        color = if (av.id == selectedAvatarId) com.example.ui.theme.LocalAppThemePalette.current.brandBright else com.example.ui.theme.LocalAppThemePalette.current.border,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedAvatarId = av.id },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(av.emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateProfile(
                            name = editedName.trim().ifBlank { currentName },
                            avatarId = selectedAvatarId,
                            bio = editedBio.trim().ifBlank { currentBio }
                        )
                        showEditProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand)
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showAccountDialog) {
        AccountDialog(
            initialLoginMode = accountDialogInitialLogin,
            onDismissRequest = { showAccountDialog = false }
        )
    }

    val freePremiumPopupMsg by authManager.freePremiumRewardPopup.collectAsState(initial = null)
    LaunchedEffect(freePremiumPopupMsg) {
        if (!freePremiumPopupMsg.isNullOrBlank()) {
            membershipRepo.refreshAll(forceConfigRefresh = true)
        }
    }
    if (!freePremiumPopupMsg.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { authManager.clearFreePremiumRewardPopup() },
            containerColor = SurfaceDark,
            title = {
                Text(
                    text = "Congratulations! \uD83C\uDF89",
                    color = Color(0xFFFFD54F),
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = freePremiumPopupMsg ?: "You have received 15 days of FREE Premium on ProphecyVerse!",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { authManager.clearFreePremiumRewardPopup() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC107))
                ) {
                    Text("Awesome", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    com.example.ui.components.FeatureLockDialog(
        lockInfo = lockedFeatureInfo,
        onDismiss = { lockedFeatureInfo = null },
        onPrimaryAction = { lockedFeatureOnUnlock?.invoke() }
    )
}

@Composable
private fun ProfileStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ProfileHistoryPosterCard(
    item: PlaybackHistory,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceVariantDark)
        ) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.animeTitle ?: item.animeId,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
            ) {
                Text(
                    text = "Ep ${item.episodeNumber}",
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.animeTitle?.takeIf { it.isNotBlank() } ?: item.animeId,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDivider: Boolean = true,
    badgeText: String? = null,
    isHighlighted: Boolean = false
) {
    val palette = com.example.ui.theme.LocalAppThemePalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusableClickable(shape = RoundedCornerShape(8.dp), onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isHighlighted) palette.brand.copy(alpha = 0.2f)
                        else Color(0xFF1F222A)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.brandBright,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.brand.copy(alpha = 0.22f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = palette.brandBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 62.dp)
                    .height(0.5.dp)
                    .background(palette.border)
            )
        }
    }
}
