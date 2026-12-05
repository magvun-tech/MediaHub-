package ru.proektor.mediahub.ui.background

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

internal class PixelSprite private constructor(private val bitmap: Bitmap) {

    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    fun draw(canvas: Canvas, x: Int, y: Int) {
        canvas.drawBitmap(bitmap, x.toFloat(), y.toFloat(), null)
    }

    fun draw(canvas: Canvas, x: Int, y: Int, paint: Paint?) {
        canvas.drawBitmap(bitmap, x.toFloat(), y.toFloat(), paint)
    }

    companion object {

        fun build(rows: List<String>, colors: Map<Char, Int>): PixelSprite {
            val width = rows.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
            val height = rows.size.coerceAtLeast(1)
            val pixels = IntArray(width * height)

            rows.forEachIndexed { y, row ->
                row.forEachIndexed { x, ch ->
                    val color = colors[ch]
                    if (color != null) {
                        pixels[y * width + x] = color or 0xFF000000.toInt()
                    }
                }
            }

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            return PixelSprite(bitmap)
        }
    }
}

internal class SceneSprites(colors: SceneColors) {

    val cloudHuge = PixelSprite.build(
        HUGE_CLOUD,
        mapOf('#' to colors.cloud, '+' to colors.cloudShade)
    )

    val cloudBig = PixelSprite.build(
        BIG_CLOUD,
        mapOf('#' to colors.cloud, '+' to colors.cloudShade)
    )

    val cloudSmall = PixelSprite.build(
        SMALL_CLOUD,
        mapOf('#' to colors.cloud, '+' to colors.cloudShade)
    )

    val bird1 = PixelSprite.build(BIRD_UP, mapOf('#' to colors.silhouette))
    val bird2 = PixelSprite.build(BIRD_DOWN, mapOf('#' to colors.silhouette))
    val boat = PixelSprite.build(BOAT, mapOf('#' to colors.silhouette))

    val fire = arrayOf(
        PixelSprite.build(FIRE_1, fireColors(colors)),
        PixelSprite.build(FIRE_2, fireColors(colors)),
        PixelSprite.build(FIRE_3, fireColors(colors))
    )

    private fun fireColors(colors: SceneColors): Map<Char, Int> = mapOf(
        '#' to colors.fireHot,
        '+' to colors.fireWarm,
        '-' to colors.fireCool
    )

    private companion object {

        val HUGE_CLOUD = listOf(
            "..............######................",
            "........##################..........",
            "....############################....",
            "..################################..",
            ".##################################.",
            "####################################",
            "####################################",
            ".++++++++++++++++++++++++++++++++++.",
            "...++++++++++++++++++++++++++++++..."
        )

        val BIG_CLOUD = listOf(
            "..........####............",
            ".......###########........",
            "....#################.....",
            "..#####################...",
            ".#######################..",
            "#########################.",
            ".+++++++++++++++++++++++..",
            "..+++++++++++++++++++++..."
        )

        val SMALL_CLOUD = listOf(
            "......####......",
            "....##########..",
            "..##############",
            ".###############",
            "..++++++++++++.."
        )

        val BIRD_UP = listOf(
            ".............",
            "..##.....##..",
            "...##...##...",
            "....#####....",
            "......#......"
        )

        val BIRD_DOWN = listOf(
            ".............",
            "......#......",
            "....#####....",
            "...##...##...",
            "..##.....##.."
        )

        val BOAT = listOf(
            ".......##.......",
            ".......###......",
            ".......####.....",
            ".......#####....",
            ".......######...",
            ".......#...#....",
            ".......#..#.....",
            ".......#.#......",
            ".......##.......",
            "..############..",
            "....########....",
            "......####......"
        )

        val FIRE_1 = listOf(
            "....#....",
            "...#+....",
            "..#++#...",
            ".#++++#..",
            ".#++++#..",
            "..#++#...",
            "...--...."
        )

        val FIRE_2 = listOf(
            "....#....",
            "....+#...",
            "...#++#..",
            "..#++++#.",
            "..#++++#.",
            "...#++#..",
            "....--..."
        )

        val FIRE_3 = listOf(
            "...#.....",
            "..#+#....",
            ".#+++#...",
            ".#+++##..",
            "..#++#...",
            "...#+#...",
            "....#...."
        )
    }
}
