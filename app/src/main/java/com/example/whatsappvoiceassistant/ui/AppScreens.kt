package com.example.whatsappvoiceassistant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.whatsappvoiceassistant.MessageType
import com.example.whatsappvoiceassistant.WhatsAppMessage
import com.example.whatsappvoiceassistant.ui.theme.WaAmber
import com.example.whatsappvoiceassistant.ui.theme.WaBlue
import com.example.whatsappvoiceassistant.ui.theme.WaGreen
import com.example.whatsappvoiceassistant.ui.theme.WaGreenDark
import com.example.whatsappvoiceassistant.ui.theme.WaTeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BrandGradient = Brush.verticalGradient(
    listOf(WaGreenDark, WaTeal)
)

private val OkColor = WaGreen
private val WarnColor = WaAmber

// ---------------------------------------------------------------------------
// Drawing helpers
// ---------------------------------------------------------------------------

/** A microphone drawn with Canvas, so no icon library is needed. */
@Composable
fun MicGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.White
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.06f

        // Capsule
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.37f, h * 0.16f),
            size = Size(w * 0.26f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.13f, w * 0.13f)
        )

        // Cradle
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.27f, h * 0.30f),
            size = Size(w * 0.46f, h * 0.40f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // Stem and base
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.70f),
            end = Offset(w * 0.5f, h * 0.82f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.39f, h * 0.82f),
            end = Offset(w * 0.61f, h * 0.82f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

/** Five animated bars, like an audio equalizer. */
@Composable
private fun EqualizerBars(
    modifier: Modifier = Modifier,
    color: Color = Color.White
) {
    val transition = rememberInfiniteTransition(label = "equalizer")
    val durations = listOf(520, 700, 440, 640, 560)
    val lows = listOf(0.25f, 0.35f, 0.2f, 0.3f, 0.25f)

    Row(
        modifier = modifier.height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in durations.indices) {
            val fraction by transition.animateFloat(
                initialValue = lows[i],
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durations[i], easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar$i"
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(36.dp * fraction)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color.copy(alpha = 0.9f))
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Splash / starting animation
// ---------------------------------------------------------------------------

@Composable
fun SplashScreen(onFinished: () -> Unit) {

    val logoScale = remember { Animatable(0.5f) }
    val logoAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffset = remember { Animatable(28f) }
    val tagAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, tween(500))
        }
        launch {
            logoScale.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        delay(450)
        launch {
            titleAlpha.animateTo(1f, tween(700))
        }
        launch {
            titleOffset.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        }
        delay(450)
        tagAlpha.animateTo(1f, tween(600))
        delay(1100)
        onFinished()
    }

    val transition = rememberInfiniteTransition(label = "splash")
    val wave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(WaGreenDark, WaTeal, Color(0xFF0E7A6D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            // Logo with expanding sound-wave rings.
            Box(
                modifier = Modifier.size(260.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val base = size.minDimension * 0.24f
                    val extra = size.minDimension * 0.26f

                    for (i in 0 until 3) {
                        val progress = (wave + i / 3f) % 1f
                        drawCircle(
                            color = Color.White.copy(alpha = (1f - progress) * 0.35f),
                            radius = base + extra * progress,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(108.dp)
                        .scale(logoScale.value)
                        .alpha(logoAlpha.value)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    MicGlyph(
                        modifier = Modifier.size(64.dp),
                        color = WaTeal
                    )
                }
            }

            Text(
                text = "WhatsApp Voice Assistant",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .alpha(titleAlpha.value)
                    .graphicsLayer { translationY = titleOffset.value }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Listen. Reply. Hands-free.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 15.sp,
                modifier = Modifier.alpha(tagAlpha.value)
            )

            Spacer(modifier = Modifier.height(32.dp))

            EqualizerBars(modifier = Modifier.alpha(tagAlpha.value))
        }
    }
}

// ---------------------------------------------------------------------------
// Main screen
// ---------------------------------------------------------------------------

@Composable
fun AssistantScreen(
    messages: List<WhatsAppMessage>,
    assistantEnabled: Boolean,
    onToggleAssistant: (Boolean) -> Unit,
    accessGranted: Boolean,
    listenerConnected: Boolean,
    batteryExempt: Boolean,
    onFixListener: () -> Unit,
    onDisableBatteryOptimization: () -> Unit,
    onTestSpeech: () -> Unit,
    onAskToReadMessage: () -> Unit,
    onRequestMicrophonePermission: () -> Unit,
    onStartSpeechRecognition: () -> Unit,
    recognizedText: String,
    recognitionError: String,
    modifier: Modifier = Modifier
) {
    val healthy = accessGranted && listenerConnected

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            bottom = 24.dp + WindowInsets.navigationBars
                .asPaddingValues()
                .calculateBottomPadding()
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        item {
            Header(
                assistantEnabled = assistantEnabled,
                onToggleAssistant = onToggleAssistant,
                healthy = healthy,
                accessGranted = accessGranted
            )
        }

        item {
            SectionCard(title = "System health", dimmed = !assistantEnabled) {
                HealthRow(
                    label = "Notification listener",
                    ok = healthy,
                    okText = "Connected",
                    badText = if (!accessGranted) "Access off" else "Reconnecting",
                    actionLabel = "Fix",
                    enabled = assistantEnabled,
                    onAction = onFixListener
                )

                Spacer(modifier = Modifier.height(10.dp))

                HealthRow(
                    label = "Battery optimization",
                    ok = batteryExempt,
                    okText = "Unrestricted",
                    badText = "May stop the app",
                    actionLabel = "Allow",
                    enabled = assistantEnabled,
                    onAction = onDisableBatteryOptimization
                )
            }
        }

        item {
            SectionCard(title = "Quick actions", dimmed = !assistantEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionButton(
                        text = "Test speech",
                        onClick = onTestSpeech,
                        enabled = assistantEnabled,
                        primary = true,
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        text = "Read question",
                        onClick = onAskToReadMessage,
                        enabled = assistantEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionButton(
                        text = "Enable mic",
                        onClick = onRequestMicrophonePermission,
                        enabled = assistantEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        text = "Test listening",
                        onClick = onStartSpeechRecognition,
                        enabled = assistantEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SectionCard(title = "Last recognized speech", dimmed = !assistantEnabled) {
                Text(
                    text = recognizedText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (recognitionError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = recognitionError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Messages",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    text = "${messages.size} detected",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (messages.isEmpty()) {
            item { EmptyState() }
        } else {
            items(
                items = messages,
                key = { it.id }
            ) { message ->
                MessageCard(
                    message = message,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun Header(
    assistantEnabled: Boolean,
    onToggleAssistant: (Boolean) -> Unit,
    healthy: Boolean,
    accessGranted: Boolean
) {
    val statusColor = when {
        !assistantEnabled -> Color(0xFF9AA5A0)
        healthy -> OkColor
        else -> WarnColor
    }
    val statusText = when {
        !assistantEnabled -> "Assistant is OFF - nothing is monitored"
        healthy -> "Listening for WhatsApp messages"
        !accessGranted -> "Notification access is off"
        else -> "Reconnecting to notifications..."
    }

    // Pulsing status dot.
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(BrandGradient)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    MicGlyph(modifier = Modifier.size(34.dp))
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Assistant",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Hear and reply to WhatsApp by voice",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = assistantEnabled,
                        onCheckedChange = onToggleAssistant,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = WaGreen,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.3f),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                    Text(
                        text = if (assistantEnabled) "ON" else "OFF",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.22f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .alpha(if (assistantEnabled && healthy) pulse else 1f)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = statusText,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    dimmed: Boolean = false,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .alpha(if (dimmed) 0.45f else 1f),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun HealthRow(
    label: String,
    ok: Boolean,
    okText: String,
    badText: String,
    actionLabel: String,
    enabled: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (ok) OkColor else WarnColor)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (ok) okText else badText,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }

        if (!ok) {
            FilledTonalButton(
                onClick = onAction,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false
) {
    if (primary) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.height(48.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Pill(
    text: String,
    color: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            MicGlyph(
                modifier = Modifier.size(44.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "No messages yet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "New WhatsApp messages will appear here and be read out loud.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ---------------------------------------------------------------------------
// Message card
// ---------------------------------------------------------------------------

private val AvatarColors = listOf(
    Color(0xFF128C7E),
    Color(0xFF34B7F1),
    Color(0xFF8E6CEF),
    Color(0xFFE5733F),
    Color(0xFFD6477E),
    Color(0xFF4C9A2A)
)

private fun typeColor(type: MessageType): Color = when (type) {
    MessageType.NORMAL_MESSAGE -> WaTeal
    MessageType.GROUP_ACTIVITY -> WaBlue
    MessageType.STICKER -> WaAmber
    MessageType.MEDIA -> Color(0xFF8E6CEF)
    MessageType.OTHER -> Color(0xFF7A8A85)
}

private fun typeLabel(type: MessageType): String =
    type.name
        .lowercase(Locale.getDefault())
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

@Composable
fun MessageCard(
    message: WhatsAppMessage,
    modifier: Modifier = Modifier
) {
    val initial = message.conversation
        .trim()
        .firstOrNull { it.isLetterOrDigit() }
        ?.uppercase()
        ?: "?"

    val avatarColor = AvatarColors[
        Math.abs(message.conversation.hashCode()) % AvatarColors.size
    ]

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(modifier = Modifier.padding(14.dp)) {

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(avatarColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message.conversation,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatTimestamp(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (message.sender != message.conversation) {
                    Text(
                        text = message.sender,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(8.dp))

                Pill(
                    text = typeLabel(message.type),
                    color = typeColor(message.type)
                )
            }
        }
    }
}

fun formatTimestamp(timestamp: Long): String {
    val formatter = SimpleDateFormat(
        "dd MMM, hh:mm a",
        Locale.getDefault()
    )
    return formatter.format(Date(timestamp))
}
