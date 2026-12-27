package com.keneni.finance.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keneni.finance.ui.util.LocalV123Strings

/**
 * Variants for Compose-drawn mini phone-mock illustrations inside the v1.2.4 Permission Guide.
 */
enum class PermissionMockType {
    SMS_DIALOG,
    RESTRICTED_SETTINGS,
    NOTIFICATIONS_DIALOG,
    OVERLAY_TOGGLE,
    FULL_SCREEN_TOGGLE
}

/**
 * Clean, lightweight Compose-drawn phone-frame illustration showing the exact Android tap target
 * (highlighted ring / toggle ON / three dots / Allow button) using MaterialTheme colors only.
 */
@Composable
fun PermissionPhoneMock(
    type: PermissionMockType,
    modifier: Modifier = Modifier
) {
    val v123 = LocalV123Strings.current
    when (type) {
        PermissionMockType.SMS_DIALOG -> SinglePhoneDialogMock(
            icon = Icons.Rounded.Sms,
            question = v123.setupMockAllowSmsQuestion,
            allowLabel = v123.setupMockAllowButtonLabel,
            denyLabel = v123.setupMockDenyButtonLabel,
            description = v123.setupSmsTitle,
            modifier = modifier
        )

        PermissionMockType.NOTIFICATIONS_DIALOG -> SinglePhoneDialogMock(
            icon = Icons.Rounded.NotificationsActive,
            question = v123.setupMockAllowNotifQuestion,
            allowLabel = v123.setupMockAllowButtonLabel,
            denyLabel = v123.setupMockDenyButtonLabel,
            description = v123.setupNotifTitle,
            modifier = modifier
        )

        PermissionMockType.OVERLAY_TOGGLE -> SinglePhoneToggleMock(
            icon = Icons.Rounded.Layers,
            screenTitle = v123.setupMockOverlayTitle,
            toggleOnLabel = v123.setupMockToggleOnLabel,
            description = v123.setupOverlayTitle,
            modifier = modifier
        )

        PermissionMockType.FULL_SCREEN_TOGGLE -> SinglePhoneToggleMock(
            icon = Icons.Rounded.Smartphone,
            screenTitle = v123.setupMockFullScreenTitle,
            toggleOnLabel = v123.setupMockToggleOnLabel,
            description = v123.setupFullScreenTitle,
            modifier = modifier
        )

        PermissionMockType.RESTRICTED_SETTINGS -> RestrictedSettingsThreeStepMock(modifier = modifier)
    }
}

@Composable
private fun MiniPhoneFrame(
    modifier: Modifier = Modifier,
    frameWidth: Dp = 188.dp,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, borderColor.copy(alpha = 0.85f)),
        shadowElevation = 2.dp,
        modifier = modifier.width(frameWidth)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle speaker notch bar
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SinglePhoneDialogMock(
    icon: ImageVector,
    question: String,
    allowLabel: String,
    denyLabel: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        MiniPhoneFrame(frameWidth = 216.dp) {
            // Faded app bar lines behind dialog
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f))
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = question,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 14.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Highlighted Allow tap target
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(2.dp, primary, RoundedCornerShape(10.dp))
                            .background(primary.copy(alpha = 0.16f))
                            .padding(vertical = 6.dp, horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TapBadge(number = "2", color = primary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = allowLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = denyLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SinglePhoneToggleMock(
    icon: ImageVector,
    screenTitle: String,
    toggleOnLabel: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        MiniPhoneFrame(frameWidth = 228.dp) {
            // Mock Settings header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = screenTitle,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            // PocketNest row with highlighted ON switch
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = primary.copy(alpha = 0.12f),
                border = BorderStroke(1.8.dp, primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 9.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TapBadge(number = "2", color = primary)
                        Text(
                            text = "PocketNest",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Drawn toggle ON pill
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(50))
                            .background(primary)
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = toggleOnLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 3.dp),
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onPrimary)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            // Decorative muted neighbor row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                )
                Box(
                    modifier = Modifier
                        .width(30.dp)
                        .height(12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                )
            }
        }
    }
}

/**
 * 3-step visual mini phone flow for Android 13+ Restricted Settings:
 * (1) App info -> tap top-right three dots (⋮)
 * (2) Tap "Allow restricted settings"
 * (3) Back -> Permissions · SMS -> tap "Allow"
 */
@Composable
private fun RestrictedSettingsThreeStepMock(
    modifier: Modifier = Modifier
) {
    val v123 = LocalV123Strings.current
    val accent = MaterialTheme.colorScheme.tertiary
    val primary = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = v123.setupRestrictedTitle },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Panel 1: App info + highlighted three dots (top right)
        MiniRestrictedPanel(
            stepNumber = "1",
            badgeColor = accent,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = v123.setupMockAppInfoLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .border(1.8.dp, accent, CircleShape)
                        .background(accent.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = v123.setupMockThreeDotsHint,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f))
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = v123.setupMockThreeDotsHint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = accent,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(14.dp)
        )

        // Panel 2: Menu -> Allow restricted settings
        MiniRestrictedPanel(
            stepNumber = "2",
            badgeColor = accent,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.2.dp, accent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = v123.setupMockAllowRestrictedLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 7.8.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 10.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(14.dp)
        )

        // Panel 3: Back -> SMS -> Allow
        MiniRestrictedPanel(
            stepNumber = "3",
            badgeColor = primary,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = v123.setupMockPermissionsLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 7.8.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(5.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = primary.copy(alpha = 0.18f),
                border = BorderStroke(1.2.dp, primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = v123.setupMockAllowButtonLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.2.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniRestrictedPanel(
    stepNumber: String,
    badgeColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TapBadge(number = stepNumber, color = badgeColor)
            Spacer(modifier = Modifier.height(5.dp))
            content()
        }
    }
}

@Composable
fun TapBadge(
    number: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White,
            maxLines = 1
        )
    }
}
