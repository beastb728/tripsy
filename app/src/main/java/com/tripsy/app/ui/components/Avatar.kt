package com.tripsy.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.tripsy.app.model.Member
import kotlin.math.abs

private val avatarColors = listOf(
    Color(0xFF0F766E), Color(0xFFEA580C), Color(0xFF7C3AED), Color(0xFF2563EB),
    Color(0xFFDB2777), Color(0xFF65A30D), Color(0xFFCA8A04), Color(0xFF0891B2),
)

fun firstName(name: String) = name.trim().substringBefore(' ').ifBlank { "Friend" }

@Composable
fun Avatar(member: Member, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val initials = member.name.trim().split(Regex("\\s+")).take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "?" }
    val color = avatarColors[abs(member.uid.hashCode()) % avatarColors.size]
    val fallback = @Composable {
        Box(
            Modifier.size(size).clip(CircleShape).background(color),
            contentAlignment = Alignment.Center,
        ) {
            Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp)
        }
    }
    if (member.photoUrl.isNullOrBlank()) {
        Box(modifier) { fallback() }
    } else {
        SubcomposeAsyncImage(
            model = member.photoUrl,
            contentDescription = member.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape),
            loading = { fallback() },
            error = { fallback() },
        )
    }
}

/** Overlapping row of faces, e.g. on a trip card. */
@Composable
fun AvatarStack(members: List<Member>, size: Dp = 28.dp, max: Int = 5) {
    Row {
        members.take(max).forEachIndexed { i, m ->
            Avatar(
                m,
                size = size,
                modifier = Modifier
                    .offset(x = (-8 * i).dp)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
        if (members.size > max) {
            Text(
                "+${members.size - max}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.CenterVertically).offset(x = (-8 * max + 12).dp),
            )
        }
    }
}

/** The tappable face used in the split picker: selected = full colour with a tick, else faded. */
@Composable
fun FaceChip(member: Member, selected: Boolean, onClick: () -> Unit, label: String = firstName(member.name)) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .width(64.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Box {
            Avatar(
                member,
                size = 48.dp,
                modifier = Modifier
                    .alpha(if (selected) 1f else 0.35f)
                    .then(
                        if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        else Modifier,
                    ),
            )
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(2.dp),
                )
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
