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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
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
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.viewmodel.AnimatingPawn
import com.ludoking.remote.pro.viewmodel.BoardBurst
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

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

            // Walking motion trail dots
            if (animatingPawn != null) {
                trailPoints.forEachIndexed { idx, pt ->
                    val frac = (idx + 1f) / (trailPoints.size + 1f)
                    drawCircle(
                        color = Color(animatingPawn.color.lightHex).copy(alpha = 0.25f * frac),
                        radius = cell * 0.24f * frac,
                        center = Offset(pt.x * cell, pt.y * cell)
                    )
                }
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
                    liftPx = hoverLift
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
    liftPx: Float = 0f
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

    // 3D Base Pedestal Skirt Collar
    drawCircle(
        brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFCBD5E1))),
        radius = radius * 1.02f,
        center = Offset(center.x, center.y + radius * 0.08f)
    )
    drawCircle(
        color = Color(color.darkHex).copy(alpha = 0.72f),
        radius = radius * 1.02f,
        center = Offset(center.x, center.y + radius * 0.08f),
        style = Stroke(width = radius * 0.10f)
    )

    // White inner rim
    drawCircle(color = Color.White, radius = radius * 0.94f, center = center)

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
        drawCircle(
            color = Color.White.copy(alpha = 0.94f),
            radius = radius * 0.40f,
            center = center
        )
        drawCircle(
            color = Color(color.darkHex).copy(alpha = 0.65f),
            radius = radius * 0.40f,
            center = center,
            style = Stroke(width = 1.5f)
        )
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

private val DICE_PIPS = mapOf(
    1 to setOf(4),
    2 to setOf(0, 8),
    3 to setOf(0, 4, 8),
    4 to setOf(0, 2, 6, 8),
    5 to setOf(0, 2, 4, 6, 8),
    6 to setOf(0, 2, 3, 5, 6, 8)
)

@Composable
fun LudoDiceBox(
    color: PlayerColor,
    value: Int,
    rolling: Boolean,
    canRoll: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "dice_anim")
    val pulseScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = if (canRoll) 1.10f else 1f,
        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dice_pulse"
    )
    val spinAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = if (rolling) 720f else 0f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Restart),
        label = "dice_spin"
    )
    val tiltX by inf.animateFloat(
        initialValue = -34f,
        targetValue = 34f,
        animationSpec = infiniteRepeatable(tween(145, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dice_tilt_x"
    )
    val rollHop by inf.animateFloat(
        initialValue = 0f,
        targetValue = if (rolling) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(160, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dice_hop"
    )

    // Springy landing pop when dice stops tumbling
    var wasRolling by remember { mutableStateOf(false) }
    val landPop = remember { Animatable(1f) }
    LaunchedEffect(rolling, value) {
        if (wasRolling && !rolling) {
            landPop.snapTo(1.26f)
            landPop.animateTo(
                1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            )
        }
        wasRolling = rolling
    }

    val pips = DICE_PIPS[value.coerceIn(1, 6)] ?: DICE_PIPS[1]!!
    val pipColor = Color(color.darkHex)
    val isSixHit = !rolling && value == 6 && !canRoll
    val borderColor = when {
        rolling -> Color(0xFFFDE047)
        canRoll -> Color(0xFFFACC15)
        isSixHit -> Color(0xFFFBBF24)
        else -> Color(0xFF94A3B8)
    }
    val combinedScale = (if (rolling) 1.12f + 0.08f * rollHop else if (canRoll) pulseScale else 1f) * landPop.value

    // Outer glow pedestal + 3D extruded ivory cube
    Box(
        modifier = modifier
            .size(50.dp)
            .scale(combinedScale)
            .graphicsLayer {
                if (rolling) {
                    rotationZ = spinAngle
                    rotationX = tiltX
                    rotationY = -tiltX * 0.85f
                    translationY = -7.dp.toPx() * abs(sin(rollHop * PI)).toFloat()
                    cameraDistance = 14f * density
                }
            }
            .shadow(if (canRoll || rolling) 12.dp else 5.dp, RoundedCornerShape(13.dp))
            .clip(RoundedCornerShape(13.dp))
            .background(if (canRoll || rolling) Color(0xFFB45309) else Color(0xFF94A3B8))
            .padding(bottom = 3.5.dp) // 3D bottom lip extrusion!
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color.White, Color(0xFFF8FAFC), Color(0xFFE2E8F0)),
                    start = Offset(0f, 0f),
                    end = Offset(100f, 120f)
                )
            )
            .border(if (canRoll || rolling) 2.5.dp else 1.5.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = canRoll) { onClick() }
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            for (r in 0..2) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (c in 0..2) {
                        val idx = r * 3 + c
                        val active = pips.contains(idx)
                        Box(
                            modifier = Modifier
                                .size(7.5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) {
                                        Brush.radialGradient(listOf(Color(color.primaryHex), pipColor))
                                    } else {
                                        Brush.radialGradient(listOf(Color.Transparent, Color.Transparent))
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}
