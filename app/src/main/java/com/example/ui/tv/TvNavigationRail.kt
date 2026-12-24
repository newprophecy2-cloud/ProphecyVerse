package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.example.ui.navigation.Screen
import com.example.ui.theme.MovieBoxBrand
import com.example.ui.theme.MovieBoxBrandBright
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class TvNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun TvNavigationRail(
    navController: NavHostController,
    currentRoute: String?
) {
    val collabState by com.example.data.collab.PartnersCollabRepository.collabConfig.collectAsState()
    val items = buildList {
        add(TvNavItem(Screen.Home.route, "Home", Icons.Default.Explore))
        add(TvNavItem(Screen.Search.route, "Search", Icons.Default.Search))
        add(TvNavItem(Screen.Originals.route, "Originals", Icons.Default.Movie))
        add(TvNavItem(Screen.MusicSports.route, "Music & Sports", Icons.Default.MusicNote))
        if (collabState.isAuthorized && collabState.partnersSectionEnabled) {
            add(TvNavItem(Screen.Partners.route, "Partners", Icons.Default.Handshake))
        }
        add(TvNavItem(Screen.Downloads.route, "Downloads", Icons.Default.Download))
        add(TvNavItem(Screen.History.route, "History", Icons.Default.History))
        add(TvNavItem(Screen.Profile.route, "Profile", Icons.Default.Person))
        add(TvNavItem(Screen.Settings.route, "Settings", Icons.Default.Settings))
    }

    val palette = com.example.ui.theme.LocalAppThemePalette.current
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(palette.navBarBg)
            .padding(vertical = 16.dp, horizontal = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .width(132.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MovieBoxBrand.copy(alpha = 0.16f))
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "ProphecyVerse",
                    color = MovieBoxBrandBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            items.forEach { item ->
                val isSelected = currentRoute == item.route
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) MovieBoxBrand.copy(alpha = 0.24f)
                            else Color.Transparent
                        )
                        .tvFocusableClickable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = MovieBoxBrandBright,
                            focusedContainerColor = MovieBoxBrand.copy(alpha = 0.12f),
                            onClick = {
                                if (currentRoute != item.route) {
                                    navController.navigate(item.route) {
                                        popUpTo(Screen.Home.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        )
                        .padding(vertical = 11.dp, horizontal = 8.dp)
                        .testTag("tv_nav_item_${item.route}")
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (isSelected) MovieBoxBrandBright else TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = item.label,
                        color = if (isSelected) TextPrimary else TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        VerticalDivider(
            thickness = 1.dp,
            color = palette.border,
            modifier = Modifier.fillMaxHeight()
        )
    }
}
