package ru.proektor.mediahub.ui.background

internal class CoupleProps {

    private val baseColors = mapOf(
        '#' to DARK,
        '+' to CREAM,
        '-' to BROWN,
        'c' to CORAL,
        'w' to WHITE,
        'g' to GREEN,
        'o' to GOLD,
        'x' to GRAY
    )

    val kite = PixelSprite.build(KITE, baseColors)
    val basket = PixelSprite.build(BASKET, baseColors)
    val blanket = PixelSprite.build(BLANKET, baseColors)
    val blanketLong = PixelSprite.build(longBlanket(), baseColors)
    val log = PixelSprite.build(LOG, baseColors)
    val flower = PixelSprite.build(FLOWER, baseColors)
    val heart = PixelSprite.build(HEART, baseColors)
    val marshmallow = PixelSprite.build(MARSHMALLOW, baseColors)
    val burntMarshmallow = PixelSprite.build(BURNT_MARSHMALLOW, baseColors)
    val lantern = PixelSprite.build(LANTERN, baseColors)
    val sandwich = PixelSprite.build(SANDWICH, baseColors)
    val strawberry = PixelSprite.build(STRAWBERRY, baseColors)
    val bottle = PixelSprite.build(BOTTLE, baseColors)
    val footprint = PixelSprite.build(FOOTPRINT, baseColors)
    val spark = PixelSprite.build(SPARK, baseColors)
    val smoke = PixelSprite.build(SMOKE, baseColors)
    val skewer = PixelSprite.build(SKEWER, baseColors)
    val cup = PixelSprite.build(CUP, baseColors)
    val flag = PixelSprite.build(FLAG, baseColors)
    val bucket = PixelSprite.build(BUCKET, baseColors)
    val disc = PixelSprite.build(DISC, baseColors)
    val fish = PixelSprite.build(FISH, baseColors)
    val paperBoat = PixelSprite.build(PAPER_BOAT, baseColors)
    val ring = PixelSprite.build(RING, baseColors)

    private fun longBlanket(): List<String> {
        val width = 52
        return List(11) { row ->
            when (row) {
                0 -> "#".repeat(width)
                10 -> "." + "-".repeat(width - 2) + "."
                else -> buildString {
                    append('#')
                    for (x in 1 until width - 1) append(if (x % 8 <= 1) 'c' else '+')
                    append('#')
                }
            }
        }
    }

    companion object {
        const val DARK = 0xFF140E0C.toInt()
        const val BROWN = 0xFF6A3A1A.toInt()
        const val CREAM = 0xFFFCE0A8.toInt()
        const val CORAL = 0xFFFF8A6A.toInt()
        const val WHITE = 0xFFF8F8F8.toInt()
        const val GREEN = 0xFF58D854.toInt()
        const val GOLD = 0xFFF8B800.toInt()
        const val GRAY = 0xFF8A7A6A.toInt()

        val KITE = listOf(
            "....c....",
            "...ccc...",
            "..cc+cc..",
            ".cc+++cc.",
            "ccc+++ccc",
            ".cc+++cc.",
            "..cc+cc..",
            "...ccc...",
            "....c....",
            "....-....",
            ".....--..",
            "......-.."
        )

        val BASKET = listOf(
            "..########..",
            ".#++++++++#.",
            "#++++++++++#",
            "#++++++++++#",
            "#++#++#++#+#",
            ".##########.",
            "..########.."
        )

        val BLANKET = listOf(
            "##############################",
            "#++++#++++#++++#++++#++++#++++#",
            "#++++#++++#++++#++++#++++#++++#",
            "##############################",
            "#++++#++++#++++#++++#++++#++++#",
            "#++++#++++#++++#++++#++++#++++#",
            "##############################",
            ".----------------------------."
        )

        val LOG = listOf(
            "..########################..",
            ".##########################.",
            "############################",
            ".++++++++++++++++++++++++++.",
            "..------------------------.."
        )

        val FLOWER = listOf(
            ".c.",
            "ccc",
            ".c.",
            ".g.",
            ".g."
        )

        val HEART = listOf(
            ".c.c.",
            "ccccc",
            ".ccc.",
            "..c.."
        )

        val MARSHMALLOW = listOf(
            ".+.",
            "+++",
            ".+."
        )

        val BURNT_MARSHMALLOW = listOf(
            ".-.",
            "---",
            ".-."
        )

        val LANTERN = listOf(
            "..o..",
            ".ooo.",
            "oo+oo",
            "oo+oo",
            ".ooo.",
            "..o..",
            "..-.."
        )

        val SANDWICH = listOf(
            ".++.",
            "++++",
            ".++."
        )

        val STRAWBERRY = listOf(
            ".g.",
            "ccc",
            "c+c",
            ".c."
        )

        val BOTTLE = listOf(
            ".+.",
            ".+.",
            "+++",
            "+g+",
            "+++"
        )

        val FOOTPRINT = listOf(
            "++",
            "++"
        )

        val SPARK = listOf(
            "o"
        )

        val SMOKE = listOf(
            "xx",
            "xx"
        )

        val SKEWER = listOf(
            "+++++++++++++"
        )

        val CUP = listOf(
            ".+.",
            "+c+",
            ".+."
        )

        val FLAG = listOf(
            "cccccc",
            "cccccc",
            "cccc..",
            "ccc..."
        )

        val BUCKET = listOf(
            ".--.",
            "#++#",
            "#++#",
            ".##."
        )

        val DISC = listOf(
            ".cc.",
            "c++c",
            ".cc."
        )

        val FISH = listOf(
            "..###..",
            ".##+##.",
            "###+###",
            ".#####.",
            "..###.."
        )

        val PAPER_BOAT = listOf(
            "....+....",
            "...+++...",
            "..+++++..",
            ".+++++++.",
            "#########",
            ".#######."
        )

        val RING = listOf(
            ".ccccc.",
            "c+++++c",
            ".ccccc."
        )
    }
}
