package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.engine.SafetySeverity
import com.example.core.model.DslCommandType
import com.example.data.local.CloudAiMode
import com.example.ui.theme.CoralFlare
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SolarAmber

@Composable
fun OfflineAiBanner(
    modifier: Modifier = Modifier,
    cloudAiMode: CloudAiMode = CloudAiMode.FIREBASE_AI_LOGIC,
    hasCustomKey: Boolean = false,
) {
    val (icon, tint, textRes) = when (cloudAiMode) {
        CloudAiMode.FIREBASE_AI_LOGIC -> Triple(
            Icons.Outlined.CloudDone,
            EmeraldPulse,
            R.string.ai_firebase_notice,
        )
        CloudAiMode.CUSTOM_API_KEY -> Triple(
            if (hasCustomKey) Icons.Outlined.Key else Icons.Outlined.WarningAmber,
            if (hasCustomKey) EmeraldPulse else SolarAmber,
            R.string.ai_custom_key_notice,
        )
        CloudAiMode.OFFLINE_ONLY -> Triple(
            Icons.Outlined.CloudOff,
            SolarAmber,
            R.string.ai_offline_notice,
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.12f))
            .border(
                width = 1.dp,
                color = tint.copy(alpha = 0.42f),
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun DslTokenChip(
    type: DslCommandType,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        type.isHighRisk -> CoralFlare
        type == DslCommandType.SAY -> MaterialTheme.colorScheme.primary
        type == DslCommandType.DRAW || type == DslCommandType.SHOW_NUMBERS -> MaterialTheme.colorScheme.secondary
        type == DslCommandType.DONE -> EmeraldPulse
        else -> MaterialTheme.colorScheme.tertiary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = if (isActive) 0.28f else 0.12f))
            .border(
                width = 1.dp,
                color = accent.copy(alpha = if (isActive) 0.9f else 0.35f),
                shape = RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = type.token,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
        )
    }
}

@Composable
fun SafetyStatusPill(
    severity: SafetySeverity,
    modifier: Modifier = Modifier,
) {
    val (color, label, icon) = when (severity) {
        SafetySeverity.SAFE -> Triple(EmeraldPulse, "Safe", Icons.Outlined.VerifiedUser)
        SafetySeverity.MASKED -> Triple(MaterialTheme.colorScheme.primary, "Masked", Icons.Outlined.Shield)
        SafetySeverity.CONFIRM_REQUIRED -> Triple(SolarAmber, "HITL Gate", Icons.Outlined.WarningAmber)
        SafetySeverity.BLOCKED_INJECTION -> Triple(CoralFlare, "Blocked", Icons.Outlined.WarningAmber)
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.5f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}
