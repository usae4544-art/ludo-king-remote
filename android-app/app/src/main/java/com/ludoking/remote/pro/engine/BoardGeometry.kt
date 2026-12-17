package com.ludoking.remote.pro.engine

import com.ludoking.remote.pro.model.PlayerColor

data class GridCell(val row: Int, val col: Int)
data class BoardPoint(val x: Float, val y: Float)

object BoardGeometry {
    // 52 clockwise outer track cells (0..14 grid)
    val OUTER_TRACK: List<GridCell> = listOf(
        GridCell(6, 1), GridCell(6, 2), GridCell(6, 3), GridCell(6, 4), GridCell(6, 5),
        GridCell(5, 6), GridCell(4, 6), GridCell(3, 6), GridCell(2, 6), GridCell(1, 6), GridCell(0, 6),
        GridCell(0, 7), GridCell(0, 8),
        GridCell(1, 8), GridCell(2, 8), GridCell(3, 8), GridCell(4, 8), GridCell(5, 8),
        GridCell(6, 9), GridCell(6, 10), GridCell(6, 11), GridCell(6, 12), GridCell(6, 13), GridCell(6, 14),
        GridCell(7, 14), GridCell(8, 14),
        GridCell(8, 13), GridCell(8, 12), GridCell(8, 11), GridCell(8, 10), GridCell(8, 9),
        GridCell(9, 8), GridCell(10, 8), GridCell(11, 8), GridCell(12, 8), GridCell(13, 8), GridCell(14, 8),
        GridCell(14, 7), GridCell(14, 6),
        GridCell(13, 6), GridCell(12, 6), GridCell(11, 6), GridCell(10, 6), GridCell(9, 6),
        GridCell(8, 5), GridCell(8, 4), GridCell(8, 3), GridCell(8, 2), GridCell(8, 1), GridCell(8, 0),
        GridCell(7, 0), GridCell(6, 0)
    )

    val HOME_STRETCH: Map<PlayerColor, List<GridCell>> = mapOf(
        PlayerColor.RED to listOf(GridCell(7, 1), GridCell(7, 2), GridCell(7, 3), GridCell(7, 4), GridCell(7, 5)),
        PlayerColor.GREEN to listOf(GridCell(1, 7), GridCell(2, 7), GridCell(3, 7), GridCell(4, 7), GridCell(5, 7)),
        PlayerColor.YELLOW to listOf(GridCell(7, 13), GridCell(7, 12), GridCell(7, 11), GridCell(7, 10), GridCell(7, 9)),
        PlayerColor.BLUE to listOf(GridCell(13, 7), GridCell(12, 7), GridCell(11, 7), GridCell(10, 7), GridCell(9, 7))
    )

    val SAFE_OUTER_INDICES: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)
    val STAR_OUTER_INDICES: Set<Int> = setOf(8, 21, 34, 47)

    val YARD_SLOTS: Map<PlayerColor, List<BoardPoint>> = mapOf(
        PlayerColor.RED to listOf(
            BoardPoint(2.05f, 2.05f),
            BoardPoint(3.95f, 2.05f),
            BoardPoint(2.05f, 3.95f),
            BoardPoint(3.95f, 3.95f)
        ),
        PlayerColor.GREEN to listOf(
            BoardPoint(11.05f, 2.05f),
            BoardPoint(12.95f, 2.05f),
            BoardPoint(11.05f, 3.95f),
            BoardPoint(12.95f, 3.95f)
        ),
        PlayerColor.YELLOW to listOf(
            BoardPoint(11.05f, 11.05f),
            BoardPoint(12.95f, 11.05f),
            BoardPoint(11.05f, 12.95f),
            BoardPoint(12.95f, 12.95f)
        ),
        PlayerColor.BLUE to listOf(
            BoardPoint(2.05f, 11.05f),
            BoardPoint(3.95f, 11.05f),
            BoardPoint(2.05f, 12.95f),
            BoardPoint(3.95f, 12.95f)
        )
    )

    val HOME_FINISH_SLOTS: Map<PlayerColor, List<BoardPoint>> = mapOf(
        PlayerColor.RED to listOf(
            BoardPoint(6.42f, 7.15f),
            BoardPoint(6.42f, 7.85f),
            BoardPoint(6.78f, 7.50f),
            BoardPoint(6.22f, 7.50f)
        ),
        PlayerColor.GREEN to listOf(
            BoardPoint(7.15f, 6.42f),
            BoardPoint(7.85f, 6.42f),
            BoardPoint(7.50f, 6.78f),
            BoardPoint(7.50f, 6.22f)
        ),
        PlayerColor.YELLOW to listOf(
            BoardPoint(8.58f, 7.15f),
            BoardPoint(8.58f, 7.85f),
            BoardPoint(8.22f, 7.50f),
            BoardPoint(8.78f, 7.50f)
        ),
        PlayerColor.BLUE to listOf(
            BoardPoint(7.15f, 8.58f),
            BoardPoint(7.85f, 8.58f),
            BoardPoint(7.50f, 8.22f),
            BoardPoint(7.50f, 8.78f)
        )
    )

    fun getOuterIndex(color: PlayerColor, progress: Int): Int? {
        if (progress < 0 || progress > 50) return null
        return (color.startOuterIdx + progress) % 52
    }

    fun isSafeOuterIndex(outerIdx: Int?): Boolean {
        return outerIdx != null && SAFE_OUTER_INDICES.contains(outerIdx)
    }

    fun getTokenCoords(color: PlayerColor, tokenIdx: Int, progress: Int): BoardPoint {
        if (progress < 0) {
            return YARD_SLOTS[color]!![tokenIdx]
        }
        if (progress <= 50) {
            val outerIdx = getOuterIndex(color, progress)!!
            val cell = OUTER_TRACK[outerIdx]
            return BoardPoint(cell.col + 0.5f, cell.row + 0.5f)
        }
        if (progress <= 55) {
            val cell = HOME_STRETCH[color]!![progress - 51]
            return BoardPoint(cell.col + 0.5f, cell.row + 0.5f)
        }
        return HOME_FINISH_SLOTS[color]!![tokenIdx]
    }

    fun defaultActiveColors(playerCount: Int): List<PlayerColor> {
        return when (playerCount) {
            2 -> listOf(PlayerColor.BLUE, PlayerColor.GREEN)
            3 -> listOf(PlayerColor.BLUE, PlayerColor.RED, PlayerColor.GREEN)
            else -> listOf(PlayerColor.BLUE, PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW)
        }
    }
}
