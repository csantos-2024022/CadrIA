package com.cadria.app.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun FloatingNavigationBar(
    selected: AppSection,
    onSelected: (AppSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(modifier = modifier, shape = CircleShape, elevation = 22.dp) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AppSection.entries.forEach { section ->
                NavigationItem(section, section == selected) { onSelected(section) }
            }
        }
    }
}

@Composable
private fun NavigationItem(section: AppSection, selected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(if (selected) Color(0xFFE0CAFF) else TextSecondary, tween(220), label = "navColor")
    val scale by animateFloatAsState(if (selected) 1.06f else 1f, tween(180), label = "navScale")
    Box(
        modifier = Modifier
            .size(50.dp)
            .scale(scale)
            .background(if (selected) AccentPurple.copy(alpha = .19f) else Color.Transparent, CircleShape)
            .semantics { contentDescription = section.title }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { SectionGlyph(section, color, Modifier.size(23.dp)) }
}

@Composable
fun SectionGlyph(section: AppSection, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val stroke = 1.8.dp.toPx()
    when (section) {
        AppSection.CHAT -> {
            drawRoundRect(color, Offset(size.width * .1f, size.height * .14f), androidx.compose.ui.geometry.Size(size.width * .8f, size.height * .62f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()), style = Stroke(stroke))
            drawLine(color, Offset(size.width * .28f, size.height * .76f), Offset(size.width * .2f, size.height * .9f), stroke, StrokeCap.Round)
        }
        AppSection.FUNCTIONS -> {
            drawLine(color, Offset(size.width * .5f, size.height * .08f), Offset(size.width * .5f, size.height * .92f), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * .08f, size.height * .5f), Offset(size.width * .92f, size.height * .5f), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * .22f, size.height * .22f), Offset(size.width * .78f, size.height * .78f), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * .78f, size.height * .22f), Offset(size.width * .22f, size.height * .78f), stroke, StrokeCap.Round)
        }
        AppSection.MEMORY -> {
            drawCircle(color, size.minDimension * .31f, center, style = Stroke(stroke))
            drawArc(color, 90f, 180f, false, Offset(size.width * .08f, size.height * .2f), androidx.compose.ui.geometry.Size(size.width * .42f, size.height * .6f), style = Stroke(stroke))
            drawArc(color, 270f, 180f, false, Offset(size.width * .5f, size.height * .2f), androidx.compose.ui.geometry.Size(size.width * .42f, size.height * .6f), style = Stroke(stroke))
            drawLine(color, Offset(size.width * .5f, size.height * .2f), Offset(size.width * .5f, size.height * .8f), stroke)
        }
        AppSection.SETTINGS -> {
            drawCircle(color, size.minDimension * .3f, center, style = Stroke(stroke))
            drawCircle(color, size.minDimension * .09f, center, style = Stroke(stroke))
            repeat(8) { index ->
                val angle = Math.toRadians((index * 45).toDouble())
                val inner = size.minDimension * .34f
                val outer = size.minDimension * .46f
                drawLine(color, Offset(center.x + kotlin.math.cos(angle).toFloat() * inner, center.y + kotlin.math.sin(angle).toFloat() * inner), Offset(center.x + kotlin.math.cos(angle).toFloat() * outer, center.y + kotlin.math.sin(angle).toFloat() * outer), stroke, StrokeCap.Round)
            }
        }
    }
}
