package com.ludoking.remote.pro.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.engine.BoardPoint
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.LegalMove
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.PawnModel
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.viewmodel.AnimatingPawn
import com.ludoking.remote.pro.viewmodel.BoardBurst
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private data class RenderedPawn(
    val color: PlayerColor,
    val tokenIdx: Int,
    val prog: Int,
    val x: Float,
    val y: Float,
    val scale: Float,
    val movable: Boolean
)

@Composable
fun LudoBoardCanvas(
    match: MatchState,
    theme: BoardTheme,
    legalMoves: List<LegalMove>,
    animatingPawn: AnimatingPawn?,
    trailPoints: List<BoardPoint> = emptyList(),
    returningPawn: AnimatingPawn? = null,
    burst: BoardBurst?,
    avatarBitmap: ImageBitmap? = null,
    avatarColor: PlayerColor? = null,
    pawnModel: PawnModel = PawnModel.CLASSIC,
    onPawnTapped: (PlayerColor, Int) -> Unit,
    modifier: Modifier = Modifier,
    readOnlyMirror: Boolean = false
) {
    val infinite = rememberInfiniteTransition(label = "pawn_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val renderedPawns = computePlacedPawns(match, legalMoves, animatingPawn, returningPawn, readOnlyMirror)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(if (readOnlyMirror) 8.dp else 18.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .border(if (readOnlyMirror) 2.5.dp else 4.dp, Color(theme.boardBorder), RoundedCornerShape(16.dp))
            .background(Color(theme.trackFill))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(match.turnId, match.phase, legalMoves, readOnlyMirror) {
                    if (readOnlyMirror) return@pointerInput
                    detectTapGestures { tapOffset ->
                        if (match.phase != TurnPhase.SELECT) return@detectTapGestures
                        if (match.players[match.currentColor]?.isAi == true) return@detectTapGestures
                        val cellPx = size.width / 15f
                        val tapBoardX = tapOffset.x / cellPx
                        val tapBoardY = tapOffset.y / cellPx

                        val hit = renderedPawns
                            .filter { it.movable }
                            .minByOrNull { hypot(it.x - tapBoardX, it.y - tapBoardY) }
                        if (hit != null && hypot(hit.x - tapBoardX, hit.y - tapBoardY) <= 1.05f) {
                            onPawnTapped(hit.color, hit.tokenIdx)
                        }
                    }
                }
        ) {
            val cell = size.width / 15f
            drawLudoBoardGrid(cell, theme)

            // Walking or returning capture motion trail dots
            val activeTrailColor = animatingPawn?.color ?: returningPawn?.color
            if (activeTrailColor != null && trailPoints.isNotEmpty()) {
                trailPoints.forEachIndexed { idx, pt ->
                    val frac = (idx + 1f) / (trailPoints.size + 1f)
                    drawCircle(
                        color = Color(activeTrailColor.lightHex).copy(alpha = 0.28f * frac),
                        radius = cell * 0.26f * frac,
                        center = Offset(pt.x * cell, pt.y * cell)
                    )
                }
            }
            if (animatingPawn != null) {
                drawCircle(
                    color = Color(animatingPawn.color.lightHex).copy(alpha = 0.42f),
                    radius = cell * 0.56f,
                    center = Offset(animatingPawn.point.x * cell, animatingPawn.point.y * cell)
                )
            }

            // Draw non-movable pawns first, then movable/animating pawns on top
            val sorted = renderedPawns.sortedWith(
                compareBy<RenderedPawn> { it.movable }
                    .thenBy { animatingPawn?.color == it.color && animatingPawn.tokenIdx == it.tokenIdx }
                    .thenBy { returningPawn?.color == it.color && returningPawn.tokenIdx == it.tokenIdx }
            )
            for (pawn in sorted) {
                val isAnim = animatingPawn?.color == pawn.color && animatingPawn.tokenIdx == pawn.tokenIdx
                val isReturn = returningPawn?.color == pawn.color && returningPawn.tokenIdx == pawn.tokenIdx
                val hopFactor = when {
                    isAnim -> animatingPawn!!.hopScale
                    isReturn -> returningPawn!!.hopScale
                    else -> 1f
                }
                val hoverLift = if (pawn.movable && !isAnim) cell * 0.14f * ((pulse - 0.92f) / 0.26f) else 0f
                val bmp = if (!readOnlyMirror && avatarBitmap != null && avatarColor == pawn.color) avatarBitmap else null
                drawGlossyPawn(
                    center = Offset(pawn.x * cell, pawn.y * cell - hoverLift),
                    radius = cell * 0.37f * pawn.scale * hopFactor,
                    color = pawn.color,
                    movable = pawn.movable,
                    pulse = pulse,
                    photoBitmap = bmp,
                    liftPx = hoverLift,
                    pawnModel = pawnModel
                )
            }

            if (burst != null) {
                val c = Offset(burst.point.x * cell, burst.point.y * cell)
                val ringColor = when {
                    burst.isCapture -> Color(0xFFFF4D4D)
                    burst.label == "OUT!" -> Color(0xFF38BDF8)
                    else -> Color(0xFF4ADE80)
                }
                drawCircle(
                    color = Color(0xFFFACC15),
                    radius = cell * 0.92f * pulse,
                    center = c,
                    style = Stroke(width = cell * 0.14f)
                )
                drawCircle(
                    color = ringColor.copy(alpha = 0.75f),
                    radius = cell * 0.56f * pulse,
                    center = c,
                    style = Stroke(width = cell * 0.10f)
                )
                val count = if (burst.isCapture) 12 else 8
                for (i in 0 until count) {
                    val angle = i * (2.0 * PI / count)
                    val dist = cell * (0.55f + 0.65f * (pulse - 0.9f) * 3f)
                    drawCircle(
                        color = if (i % 2 == 0) Color(0xFFFACC15) else ringColor,
                        radius = cell * 0.11f,
                        center = Offset(c.x + (cos(angle) * dist).toFloat(), c.y + (sin(angle) * dist).toFloat())
                    )
                }
            }
        }

        // Animated Event Callout Pill ("CUT! 💥" / "HOME! 👑" / "OUT! ✨")
        AnimatedVisibility(
            visible = !readOnlyMirror && burst != null && burst.label.isNotEmpty(),
            enter = fadeIn() + scaleIn(initialScale = 0.6f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            if (burst != null) {
                Box(
                    modifier = Modifier
                        .shadow(10.dp, RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (burst.isCapture) Color(0xEBDC2626) else Color(0xEB0F172A)
                        )
                        .border(2.dp, Color(0xFFFACC15), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        burst.label,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawLudoBoardGrid(cell: Float, theme: BoardTheme) {
    val trackFill = Color(theme.trackFill)
    val trackStroke = Color(theme.trackStroke)
    val starFill = Color(theme.starFill)

    BoardGeometry.OUTER_TRACK.forEachIndexed { idx, gc ->
        val fill = when (idx) {
            0 -> Color(PlayerColor.RED.primaryHex)
            13 -> Color(PlayerColor.GREEN.primaryHex)
            26 -> Color(PlayerColor.YELLOW.primaryHex)
            39 -> Color(PlayerColor.BLUE.primaryHex)
            else -> trackFill
        }
        val tl = Offset(gc.col * cell, gc.row * cell)
        drawRect(color = fill, topLeft = tl, size = Size(cell, cell))
        drawRect(color = trackStroke, topLeft = tl, size = Size(cell, cell), style = Stroke(width = 1.6f))

        if (BoardGeometry.STAR_OUTER_INDICES.contains(idx)) {
            drawStar(
                center = Offset(tl.x + cell / 2f, tl.y + cell / 2f),
                outerRadius = cell * 0.34f,
                fillColor = starFill,
                strokeColor = trackStroke
            )
        }

        if (idx == 0 || idx == 13 || idx == 26 || idx == 39) {
            drawStartArrow(
                center = Offset(tl.x + cell / 2f, tl.y + cell / 2f),
                radius = cell * 0.28f,
                angleDeg = when (idx) {
                    0 -> 0f
                    13 -> 90f
                    26 -> 180f
                    else -> 270f
                }
            )
        }
    }

    for (color in PlayerColor.entries) {
        val fill = Color(color.primaryHex)
        for (gc in BoardGeometry.HOME_STRETCH[color].orEmpty()) {
            val tl = Offset(gc.col * cell, gc.row * cell)
            drawRect(color = fill, topLeft = tl, size = Size(cell, cell))
            drawRect(color = trackStroke, topLeft = tl, size = Size(cell, cell), style = Stroke(width = 1.6f))
        }
    }

    drawCornerYard(0f, 0f, cell, PlayerColor.RED, trackStroke)
    drawCornerYard(9f * cell, 0f, cell, PlayerColor.GREEN, trackStroke)
    drawCornerYard(9f * cell, 9f * cell, cell, PlayerColor.YELLOW, trackStroke)
    drawCornerYard(0f, 9f * cell, cell, PlayerColor.BLUE, trackStroke)

    val cx = 7.5f * cell
    val cy = 7.5f * cell
    val l = 6f * cell
    val r = 9f * cell
    val t = 6f * cell
    val b = 9f * cell

    drawTriangle(Offset(l, t), Offset(cx, cy), Offset(l, b), Color(PlayerColor.RED.primaryHex), trackStroke)
    drawTriangle(Offset(l, t), Offset(r, t), Offset(cx, cy), Color(PlayerColor.GREEN.primaryHex), trackStroke)
    drawTriangle(Offset(r, t), Offset(r, b), Offset(cx, cy), Color(PlayerColor.YELLOW.primaryHex), trackStroke)
    drawTriangle(Offset(l, b), Offset(r, b), Offset(cx, cy), Color(PlayerColor.BLUE.primaryHex), trackStroke)

    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFFFEF08A), Color(0xFFD97706))),
        radius = cell * 0.44f,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color(0xFF78350F),
        radius = cell * 0.44f,
        center = Offset(cx, cy),
        style = Stroke(width = 2.5f)
    )
    drawCrown(Offset(cx, cy), cell * 0.24f)
}

private fun DrawScope.drawCornerYard(
    x: Float,
    y: Float,
    cell: Float,
    color: PlayerColor,
    strokeColor: Color
) {
    val yardSize = cell * 6f
    drawRect(
        brush = Brush.linearGradient(
            listOf(Color(color.primaryHex), Color(color.darkHex)),
            start = Offset(x, y),
            end = Offset(x + yardSize, y + yardSize)
        ),
        topLeft = Offset(x, y),
        size = Size(yardSize, yardSize)
    )
    drawRect(color = strokeColor, topLeft = Offset(x, y), size = Size(yardSize, yardSize), style = Stroke(width = 2.5f))

    val innerPad = cell * 0.95f
    val innerSize = yardSize - innerPad * 2f
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(x + innerPad, y + innerPad),
        size = Size(innerSize, innerSize),
        cornerRadius = CornerRadius(cell * 0.42f, cell * 0.42f)
    )
    drawRoundRect(
        color = strokeColor,
        topLeft = Offset(x + innerPad, y + innerPad),
        size = Size(innerSize, innerSize),
        cornerRadius = CornerRadius(cell * 0.42f, cell * 0.42f),
        style = Stroke(width = 2f)
    )

    val sockets = listOf(
        Offset(x + 2.05f * cell, y + 2.05f * cell),
        Offset(x + 3.95f * cell, y + 2.05f * cell),
        Offset(x + 2.05f * cell, y + 3.95f * cell),
        Offset(x + 3.95f * cell, y + 3.95f * cell)
    )
    for (pt in sockets) {
        drawCircle(color = Color(color.primaryHex).copy(alpha = 0.24f), radius = cell * 0.56f, center = pt)
        drawCircle(color = Color.White.copy(alpha = 0.55f), radius = cell * 0.44f, center = Offset(pt.x - cell * 0.05f, pt.y - cell * 0.05f))
        drawCircle(color = Color(color.primaryHex), radius = cell * 0.56f, center = pt, style = Stroke(width = 3.2f))
    }
}

private fun DrawScope.drawTriangle(p1: Offset, p2: Offset, p3: Offset, fill: Color, stroke: Color) {
    val path = Path().apply {
        moveTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
        close()
    }
    drawPath(path, color = fill)
    drawPath(path, color = stroke, style = Stroke(width = 2f))
}

private fun DrawScope.drawStar(center: Offset, outerRadius: Float, fillColor: Color, strokeColor: Color) {
    val innerRadius = outerRadius * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = (-PI / 2.0) + (i * PI / 5.0)
        val px = center.x + (cos(angle) * r).toFloat()
        val py = center.y + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    drawPath(path, color = fillColor)
    drawPath(path, color = strokeColor, style = Stroke(width = 1.4f))
}

private fun DrawScope.drawStartArrow(center: Offset, radius: Float, angleDeg: Float) {
    val rad = angleDeg * (PI / 180.0)
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    fun rot(dx: Float, dy: Float) = Offset(
        center.x + dx * cosA - dy * sinA,
        center.y + dx * sinA + dy * cosA
    )
    val path = Path().apply {
        moveTo(rot(-radius * 0.7f, -radius * 0.35f).x, rot(-radius * 0.7f, -radius * 0.35f).y)
        lineTo(rot(radius * 0.1f, -radius * 0.35f).x, rot(radius * 0.1f, -radius * 0.35f).y)
        lineTo(rot(radius * 0.1f, -radius * 0.72f).x, rot(radius * 0.1f, -radius * 0.72f).y)
        lineTo(rot(radius * 0.85f, 0f).x, rot(radius * 0.85f, 0f).y)
        lineTo(rot(radius * 0.1f, radius * 0.72f).x, rot(radius * 0.1f, radius * 0.72f).y)
        lineTo(rot(radius * 0.1f, radius * 0.35f).x, rot(radius * 0.1f, radius * 0.35f).y)
        lineTo(rot(-radius * 0.7f, radius * 0.35f).x, rot(-radius * 0.7f, radius * 0.35f).y)
        close()
    }
    drawPath(path, color = Color.White.copy(alpha = 0.92f))
}

private fun DrawScope.drawCrown(center: Offset, r: Float) {
    val path = Path().apply {
        moveTo(center.x - r, center.y + r * 0.6f)
        lineTo(center.x - r * 1.05f, center.y - r * 0.4f)
        lineTo(center.x - r * 0.42f, center.y + r * 0.1f)
        lineTo(center.x, center.y - r * 0.75f)
        lineTo(center.x + r * 0.42f, center.y + r * 0.1f)
        lineTo(center.x + r * 1.05f, center.y - r * 0.4f)
        lineTo(center.x + r, center.y + r * 0.6f)
        close()
    }
    drawPath(path, color = Color(0xFF78350F))
}

private fun DrawScope.drawGlossyPawn(
    center: Offset,
    radius: Float,
    color: PlayerColor,
    movable: Boolean,
    pulse: Float,
    photoBitmap: ImageBitmap?,
    liftPx: Float = 0f,
    pawnModel: PawnModel = PawnModel.CLASSIC
) {
    // 3D Ground Drop Shadow (shifts slightly further away when lifted)
    drawCircle(
        color = Color.Black.copy(alpha = if (liftPx > 0f) 0.32f else 0.44f),
        radius = radius * (1.06f - liftPx * 0.01f),
        center = Offset(center.x + radius * 0.10f, center.y + radius * 0.28f + liftPx * 0.65f)
    )

    if (movable) {
        drawCircle(
            color = Color(0xFFFDE047),
            radius = radius * 1.38f * pulse,
            center = center,
            style = Stroke(width = radius * 0.24f)
        )
        drawCircle(
            color = Color(0x55FACC15),
            radius = radius * 1.56f * pulse,
            center = center,
            style = Stroke(width = radius * 0.10f)
        )
    }

    // 3D Base Pedestal Skirt Collar (gold rim accent for Royal Crown / Prism Gem)
    val baseRimLight = when (pawnModel) {
        PawnModel.CROWN -> Color(0xFFFEF08A)
        PawnModel.GEM -> Color(0xFFE0F2FE)
        else -> Color.White
    }
    val baseRimDark = when (pawnModel) {
        PawnModel.CROWN -> Color(0xFFD97706)
        PawnModel.GEM -> Color(0xFF38BDF8)
        else -> Color(0xFFCBD5E1)
    }
    drawCircle(
        brush = Brush.verticalGradient(listOf(baseRimLight, baseRimDark)),
        radius = radius * 1.02f,
        center = Offset(center.x, center.y + radius * 0.08f)
    )
    drawCircle(
        color = Color(color.darkHex).copy(alpha = 0.72f),
        radius = radius * 1.02f,
        center = Offset(center.x, center.y + radius * 0.08f),
        style = Stroke(width = radius * 0.10f)
    )

    // Inner rim
    drawCircle(
        color = if (pawnModel == PawnModel.CROWN) Color(0xFFFEF9C3) else Color.White,
        radius = radius * 0.94f,
        center = center
    )

    // 3D metallic shaded pawn dome
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(color.lightHex), Color(color.primaryHex), Color(color.darkHex)),
            center = Offset(center.x - radius * 0.28f, center.y - radius * 0.32f),
            radius = radius * 1.2f
        ),
        radius = radius * 0.84f,
        center = center
    )

    if (photoBitmap != null) {
        val capR = radius * 0.57f
        val clipCircle = Path().apply {
            addOval(Rect(center.x - capR, center.y - capR, center.x + capR, center.y + capR))
        }
        clipPath(clipCircle) {
            drawImage(
                image = photoBitmap,
                dstOffset = IntOffset((center.x - capR).toInt(), (center.y - capR).toInt()),
                dstSize = IntSize((capR * 2f).toInt().coerceAtLeast(1), (capR * 2f).toInt().coerceAtLeast(1))
            )
        }
        drawCircle(
            color = Color(0xFFFDE047),
            radius = capR,
            center = center,
            style = Stroke(width = 1.8f)
        )
    } else {
        drawPawnModelEmblem(center = center, radius = radius, color = color, pawnModel = pawnModel)
    }

    // Top-left specular 3D glass arc highlight
    drawArc(
        color = Color.White.copy(alpha = 0.55f),
        startAngle = 205f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(center.x - radius * 0.72f, center.y - radius * 0.74f),
        size = Size(radius * 1.44f, radius * 1.44f),
        style = Stroke(width = radius * 0.14f)
    )
}

private fun DrawScope.drawPawnModelEmblem(
    center: Offset,
    radius: Float,
    color: PlayerColor,
    pawnModel: PawnModel
) {
    val dark = Color(color.darkHex)
    when (pawnModel) {
        PawnModel.CLASSIC -> {
            drawCircle(
                color = Color.White.copy(alpha = 0.94f),
                radius = radius * 0.40f,
                center = center
            )
            drawCircle(
                color = dark.copy(alpha = 0.65f),
                radius = radius * 0.40f,
                center = center,
                style = Stroke(width = 1.5f)
            )
        }

        PawnModel.CROWN -> {
            drawCircle(
                color = Color(0xFFFACC15).copy(alpha = 0.95f),
                radius = radius * 0.52f,
                center = center
            )
            val cr = radius * 0.36f
            val crownPath = Path().apply {
                moveTo(center.x - cr, center.y + cr * 0.62f)
                lineTo(center.x - cr * 1.05f, center.y - cr * 0.38f)
                lineTo(center.x - cr * 0.42f, center.y + cr * 0.12f)
                lineTo(center.x, center.y - cr * 0.78f)
                lineTo(center.x + cr * 0.42f, center.y + cr * 0.12f)
                lineTo(center.x + cr * 1.05f, center.y - cr * 0.38f)
                lineTo(center.x + cr, center.y + cr * 0.62f)
                close()
            }
            drawPath(crownPath, color = Color(0xFF78350F))
        }

        PawnModel.STAR -> {
            val outer = radius * 0.52f
            val inner = radius * 0.22f
            val starPath = Path()
            for (i in 0 until 10) {
                val angle = -PI / 2.0 + i * PI / 5.0
                val rad = if (i % 2 == 0) outer else inner
                val px = center.x + (cos(angle) * rad).toFloat()
                val py = center.y + (sin(angle) * rad).toFloat()
                if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
            }
            starPath.close()
            drawPath(starPath, color = Color(0xFFFEF08A))
            drawPath(starPath, color = dark.copy(alpha = 0.65f), style = Stroke(width = 1.4f, join = StrokeJoin.Round))
        }

        PawnModel.SHIELD -> {
            val sr = radius * 0.46f
            val shieldPath = Path().apply {
                moveTo(center.x, center.y - sr)
                lineTo(center.x + sr * 0.88f, center.y - sr * 0.52f)
                lineTo(center.x + sr * 0.76f, center.y + sr * 0.26f)
                lineTo(center.x, center.y + sr * 0.96f)
                lineTo(center.x - sr * 0.76f, center.y + sr * 0.26f)
                lineTo(center.x - sr * 0.88f, center.y - sr * 0.52f)
                close()
            }
            drawPath(shieldPath, color = Color.White.copy(alpha = 0.94f))
            drawPath(shieldPath, color = dark.copy(alpha = 0.78f), style = Stroke(width = 1.5f, join = StrokeJoin.Round))
            drawCircle(color = Color(color.primaryHex), radius = radius * 0.14f, center = center)
        }

        PawnModel.GEM -> {
            val gr = radius * 0.50f
            val gemPath = Path().apply {
                moveTo(center.x, center.y - gr)
                lineTo(center.x + gr * 0.84f, center.y)
                lineTo(center.x, center.y + gr)
                lineTo(center.x - gr * 0.84f, center.y)
                close()
            }
            drawPath(
                gemPath,
                brush = Brush.linearGradient(
                    listOf(Color.White, Color(0xFFBAE6FD)),
                    start = Offset(center.x - gr, center.y - gr),
                    end = Offset(center.x + gr, center.y + gr)
                )
            )
            drawPath(gemPath, color = dark.copy(alpha = 0.68f), style = Stroke(width = 1.4f, join = StrokeJoin.Round))
            val innerGem = Path().apply {
                moveTo(center.x, center.y - gr * 0.45f)
                lineTo(center.x + gr * 0.38f, center.y)
                lineTo(center.x, center.y + gr * 0.45f)
                lineTo(center.x - gr * 0.38f, center.y)
                close()
            }
            drawPath(innerGem, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

private fun computePlacedPawns(
    match: MatchState,
    legalMoves: List<LegalMove>,
    animatingPawn: AnimatingPawn?,
    returningPawn: AnimatingPawn?,
    readOnlyMirror: Boolean
): List<RenderedPawn> {
    val movableIndices = if (
        !readOnlyMirror &&
        match.phase == TurnPhase.SELECT &&
        match.players[match.currentColor]?.isAi == false
    ) {
        legalMoves.map { it.tokenIdx }.toSet()
    } else {
        emptySet()
    }

    data class RawPawn(
        val color: PlayerColor,
        val tokenIdx: Int,
        val prog: Int,
        val pt: BoardPoint,
        val movable: Boolean,
        val isAnimating: Boolean
    )

    val list = mutableListOf<RawPawn>()
    for (c in match.activeColors) {
        val progs = match.tokens[c].orEmpty()
        progs.forEachIndexed { idx, p ->
            val isAnim = animatingPawn?.color == c && animatingPawn.tokenIdx == idx
            val isRet = returningPawn?.color == c && returningPawn.tokenIdx == idx
            val pt = when {
                isAnim -> animatingPawn!!.point
                isRet -> returningPawn!!.point
                else -> BoardGeometry.getTokenCoords(c, idx, p)
            }
            list.add(
                RawPawn(
                    color = c,
                    tokenIdx = idx,
                    prog = p,
                    pt = pt,
                    movable = c == match.currentColor && movableIndices.contains(idx),
                    isAnimating = isAnim || isRet
                )
            )
        }
    }

    val grouped = list.groupBy { item ->
        if (!item.isAnimating && item.prog in 0..55) {
            "${"%.2f".format(item.pt.x)},${"%.2f".format(item.pt.y)}"
        } else {
            "u_${item.color.name}_${item.tokenIdx}"
        }
    }

    val offsets = listOf(
        0f to 0f,
        -0.17f to -0.14f,
        0.17f to -0.14f,
        -0.17f to 0.16f,
        0.17f to 0.16f,
        0f to -0.2f,
        0f to 0.2f
    )

    val result = mutableListOf<RenderedPawn>()
    for (group in grouped.values) {
        val count = group.size
        val scale = when {
            count <= 1 -> 1f
            count == 2 -> 0.84f
            else -> 0.72f
        }
        group.forEachIndexed { idx, item ->
            val (dx, dy) = when {
                count <= 1 -> 0f to 0f
                count == 2 -> if (idx == 0) (-0.16f to -0.05f) else (0.16f to 0.05f)
                else -> offsets[(idx + 1) % offsets.size]
            }
            result.add(
                RenderedPawn(
                    color = item.color,
                    tokenIdx = item.tokenIdx,
                    prog = item.prog,
                    x = item.pt.x + dx,
                    y = item.pt.y + dy,
                    scale = scale,
                    movable = item.movable
                )
            )
        }
    }
    return result
}

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class CubeFaceSpec(
    val value: Int,
    val normal: Vec3,
    val uAxis: Vec3,
    val vAxis: Vec3
)

private val CUBE_FACES = listOf(
    CubeFaceSpec(1, Vec3(0f, 0f, 1f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f)),
    CubeFaceSpec(6, Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f)),
    CubeFaceSpec(3, Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f)),
    CubeFaceSpec(4, Vec3(-1f, 0f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 1f, 0f)),
    CubeFaceSpec(2, Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f)),
    CubeFaceSpec(5, Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f))
)

private val FACE_PIP_OFFSETS: Map<Int, List<Pair<Float, Float>>> = mapOf(
    1 to listOf(0f to 0f),
    2 to listOf(-0.46f to -0.46f, 0.46f to 0.46f),
    3 to listOf(-0.46f to -0.46f, 0f to 0f, 0.46f to 0.46f),
    4 to listOf(-0.46f to -0.46f, 0.46f to -0.46f, -0.46f to 0.46f, 0.46f to 0.46f),
    5 to listOf(-0.46f to -0.46f, 0.46f to -0.46f, 0f to 0f, -0.46f to 0.46f, 0.46f to 0.46f),
    6 to listOf(
        -0.46f to -0.52f, 0.46f to -0.52f,
        -0.46f to 0f, 0.46f to 0f,
        -0.46f to 0.52f, 0.46f to 0.52f
    )
)

private fun rotateVec(v: Vec3, rx: Float, ry: Float, rz: Float): Vec3 {
    val cx = cos(rx)
    val sx = sin(rx)
    val y1 = v.y * cx - v.z * sx
    val z1 = v.y * sx + v.z * cx

    val cy = cos(ry)
    val sy = sin(ry)
    val x2 = v.x * cy + z1 * sy
    val z2 = -v.x * sy + z1 * cy

    if (rz == 0f) return Vec3(x2, y1, z2)
    val cz = cos(rz)
    val sz = sin(rz)
    return Vec3(x2 * cz - y1 * sz, x2 * sz + y1 * cz, z2)
}

@Composable
fun LudoDiceBox(
    color: PlayerColor,
    value: Int,
    rolling: Boolean,
    canRoll: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "dice_3d_anim")
    val pulseScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = if (canRoll) 1.09f else 1f,
        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dice_pulse"
    )
    val spinT by inf.animateFloat(
        initialValue = 0f,
        targetValue = if (rolling) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Restart),
        label = "dice_tumble_3d"
    )

    var wasRolling by remember { mutableStateOf(false) }
    val landBounce = remember { Animatable(1f) }
    LaunchedEffect(rolling, value) {
        if (wasRolling && !rolling) {
            landBounce.snapTo(1.28f)
            landBounce.animateTo(
                1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            )
        }
        wasRolling = rolling
    }

    val targetFace = value.coerceIn(1, 6)
    val (targetRx, targetRy) = when (targetFace) {
        1 -> 0f to 0f
        2 -> (PI / 2.0).toFloat() to 0f
        3 -> 0f to (-PI / 2.0).toFloat()
        4 -> 0f to (PI / 2.0).toFloat()
        5 -> (-PI / 2.0).toFloat() to 0f
        else -> 0f to PI.toFloat()
    }

    val isSixHit = !rolling && targetFace == 6 && !canRoll
    val edgeColor = when {
        rolling || canRoll || isSixHit -> Color(0xFFFACC15)
        else -> Color(0xFF94A3B8)
    }
    val pipPrimary = Color(color.primaryHex)
    val pipDark = Color(color.darkHex)
    val scaleAll = (if (canRoll) pulseScale else 1f) * landBounce.value

    Box(
        modifier = modifier
            .size(54.dp)
            .scale(scaleAll)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = canRoll) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val hopFrac = if (rolling) abs(sin(spinT * 2.0 * PI)).toFloat() else 0f
            val cy = h * 0.50f - h * 0.14f * hopFrac
            val cubeR = w * 0.25f * (if (rolling) 1.06f + 0.10f * hopFrac else 1f)
            val camDist = 5.0f

            // Ground shadow that shrinks when the 3D cube jumps upward
            drawOval(
                color = if (canRoll || rolling) Color(0x66FACC15) else Color(0x55000000),
                topLeft = Offset(cx - cubeR * (1.15f - 0.25f * hopFrac), h * 0.80f),
                size = Size(cubeR * 2f * (1.15f - 0.25f * hopFrac), h * 0.14f)
            )

            // Pre-rotation brings targetFace forward, then spin/rest tilt rotates whole 3D die
            val spinRx = if (rolling) (spinT * 4.0 * PI).toFloat() else 0.18f
            val spinRy = if (rolling) (spinT * 6.0 * PI).toFloat() else -0.18f
            val spinRz = if (rolling) (spinT * 2.0 * PI).toFloat() else 0f

            fun transformVec(v: Vec3): Vec3 {
                val aligned = rotateVec(v, targetRx, targetRy, 0f)
                return rotateVec(aligned, spinRx, spinRy, spinRz)
            }

            fun projectVec(p: Vec3): Pair<Offset, Float> {
                val persp = camDist / (camDist - p.z).coerceAtLeast(1.4f)
                return Offset(cx + p.x * cubeR * persp, cy + p.y * cubeR * persp) to persp
            }

            val visibleFaces = CUBE_FACES.mapNotNull { face ->
                val rn = transformVec(face.normal)
                if (rn.z <= 0.04f) return@mapNotNull null
                val ru = transformVec(face.uAxis)
                val rv = transformVec(face.vAxis)
                Triple(face, rn, ru to rv)
            }.sortedBy { (_, rn, _) -> rn.z }

            for ((face, rn, axes) in visibleFaces) {
                val (ru, rv) = axes
                val corners = listOf(
                    Vec3(rn.x - ru.x - rv.x, rn.y - ru.y - rv.y, rn.z - ru.z - rv.z),
                    Vec3(rn.x + ru.x - rv.x, rn.y + ru.y - rv.y, rn.z + ru.z - rv.z),
                    Vec3(rn.x + ru.x + rv.x, rn.y + ru.y + rv.y, rn.z + ru.z + rv.z),
                    Vec3(rn.x - ru.x + rv.x, rn.y - ru.y + rv.y, rn.z - ru.z + rv.z)
                ).map { projectVec(it).first }

                val path = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    lineTo(corners[1].x, corners[1].y)
                    lineTo(corners[2].x, corners[2].y)
                    lineTo(corners[3].x, corners[3].y)
                    close()
                }

                // Realistic directional Lambert shading on each 3D ivory face
                val shade = (0.76f + 0.24f * rn.z.coerceIn(0f, 1f))
                val faceFill = Color(red = shade, green = shade * 0.99f, blue = shade * 0.96f)
                drawPath(path, color = faceFill)
                drawPath(
                    path,
                    color = edgeColor,
                    style = Stroke(width = if (canRoll || rolling) 3.2f else 2.2f, join = StrokeJoin.Round)
                )

                val pipSpots = FACE_PIP_OFFSETS[face.value].orEmpty()
                val pipScale = sqrt(rn.z.coerceIn(0.15f, 1f))
                for ((pu, pv) in pipSpots) {
                    val worldPip = Vec3(
                        rn.x + ru.x * pu + rv.x * pv,
                        rn.y + ru.y * pu + rv.y * pv,
                        rn.z + ru.z * pu + rv.z * pv
                    )
                    val (pt2d, persp) = projectVec(worldPip)
                    val pipRad = cubeR * 0.175f * persp * pipScale
                    drawCircle(color = pipDark.copy(alpha = 0.88f), radius = pipRad, center = pt2d)
                    drawCircle(
                        color = pipPrimary,
                        radius = pipRad * 0.72f,
                        center = Offset(pt2d.x - pipRad * 0.1f, pt2d.y - pipRad * 0.1f)
                    )
                }
            }
        }
    }
}

@Composable
fun PawnPreviewBadge(
    color: PlayerColor,
    model: PawnModel,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.40f
        drawGlossyPawn(
            center = Offset(size.width / 2f, size.height / 2f - radius * 0.04f),
            radius = radius,
            color = color,
            movable = false,
            pulse = 1f,
            photoBitmap = null,
            liftPx = 0f,
            pawnModel = model
        )
    }
}
