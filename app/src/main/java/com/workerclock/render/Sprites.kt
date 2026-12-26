package com.workerclock.render

/**
 * Hand-crafted crisp indexed pixel-art sprites for:
 * - Redesigned industrial clock technician (hard-hat with brim + headlamp, high-vis jacket
 *   with reflective stripe, utility toolbelt, dark slate work trousers)
 * - Extended worker idle skits (coffee, bench sit, toolbox tinker, stretch)
 * - World ambient creatures (perching/flying bird & workshop tabby cat)
 *
 * Character legend:
 *   '.' = transparent
 *   'k' = dark outline
 *   'y' = construction hard-hat / reflective stripe / beak
 *   'w' = bright headlamp / specular highlight / white wing bar
 *   's' = skin / cream paws
 *   'v' = high-vis safety jacket
 *   'o' = dark slate utility pants / jumpsuit
 *   'b' = heavy work boots / toolbelt
 *   'm' = wood / tabby stripes / mug
 *   'd' = steel dark
 *   'l' = steel light / pigeon feathers
 *   'c' = steel mid / wing shadow
 *   'g' = bar core / warm glow
 *   'e' = bar edge / ginger cat fur
 */
object Sprites {
    private val LEGEND = mapOf(
        '.' to Palettes.TRANSPARENT,
        'k' to Palettes.WORKER_OUTLINE,
        'y' to Palettes.WORKER_HELMET,
        'w' to Palettes.SPARK_BRIGHT,
        's' to Palettes.WORKER_SKIN,
        'v' to Palettes.WORKER_VEST,
        'o' to Palettes.WORKER_OVERALLS,
        'b' to Palettes.WORKER_BOOTS,
        'm' to Palettes.PROP_WOOD,
        'd' to Palettes.STEEL_DARK,
        'c' to Palettes.STEEL_MID,
        'l' to Palettes.STEEL_LIGHT,
        'g' to Palettes.BAR_CORE,
        'e' to Palettes.BAR_EDGE,
        'u' to Palettes.ACCENT_WATER,
        'U' to Palettes.ACCENT_WATER_HI
    )

    // =========================================================================
    // REDESIGNED INDUSTRIAL TECHNICIAN WORKER (12x18, facing RIGHT by default)
    // Hard-hat with crisp front visor brim + bright headlamp, high-vis jacket
    // with yellow reflective band, dark utility toolbelt & dark work trousers.
    // =========================================================================

    val WORKER_IDLE_0 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvok.",
            ".ksovvvvosk.",
            "..kkbylbkk..",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_IDLE_1 = PixelSprite.fromAscii(
        listOf(
            "............",
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvok.",
            ".ksovvvvosk.",
            "..kkbylbkk..",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_COFFEE_0 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvsk.",
            ".ksovvvvsmk.",
            "..kkbylbsmm.",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_COFFEE_1 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwkm..",
            "....kssksmk.",
            "..kkvvvvsk..",
            ".kovvyyvk...",
            ".ksovvvok...",
            "..kkbylbkk..",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    // Water reminder skit: technician holding & sipping from glowing water canteen (12x18)
    val WORKER_WATER_0 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk.kk.",
            "..kkvvvvkwk.",
            ".kovvyyvkUuk",
            ".ksovvvvsuuk",
            "..kkbylbkUuk",
            "...koooookk.",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_WATER_1 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...ksssskk..",
            "...ksskwUuk.",
            "....kssksuuk",
            "..kkvvvvsuk.",
            ".kovvyyvkk..",
            ".ksovvvok...",
            "..kkbylbkk..",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_WATCH_CHECK = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...kssskk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvssk.",
            "..kkvvvvwwk.",
            "...kbylbkk..",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    // Sitting on the wooden bench dangling boots (2 frames: boots swing gently)
    val WORKER_SIT_0 = PixelSprite.fromAscii(
        listOf(
            "............",
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvok.",
            ".ksovvvvosk.",
            "..kkbylbkk..",
            "...koooook..",
            "...koooooook",
            ".......kbbk.",
            ".......kbbk.",
            ".......kkkk.",
            "............"
        ),
        LEGEND
    )

    val WORKER_SIT_1 = PixelSprite.fromAscii(
        listOf(
            "............",
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvok.",
            ".ksovvvvosk.",
            "..kkbylbkk..",
            "...koooook..",
            "...koooook..",
            ".....kookk..",
            "......kbbk..",
            "......kkkk..",
            "............"
        ),
        LEGEND
    )

    // Arms-up stretch & yawn after a shift (2 frames)
    val WORKER_STRETCH_0 = PixelSprite.fromAscii(
        listOf(
            ".sk.kkkk.ks.",
            ".kskyyywksk.",
            "..kkyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...kskksk...",
            "....kssk....",
            "..kkvvvvkk..",
            "..kvvyyvvk..",
            "..kvvvvvvk..",
            "...kbylbk...",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_STRETCH_1 = PixelSprite.fromAscii(
        listOf(
            "ks..kkkk..sk",
            "kskkyyywksk.",
            ".kkkyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            "..kvvyyvvk..",
            "..kvvvvvvk..",
            "...kbylbk...",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    // Crouching by the toolbox tinkering with a wrench (2 frames)
    val WORKER_TINKER_0 = PixelSprite.fromAscii(
        listOf(
            "............",
            "............",
            "............",
            "....kkkkk...",
            "...kyyyywk..",
            "...kyyyyykk.",
            "...kkkkkkkkk",
            "....kssssk..",
            "....ksskwk..",
            "...kkvvvvkk.",
            "..kovvyyvssk",
            "..kovvvvvslk",
            "...kbylbkkll",
            "..kooooook..",
            "..kookkook..",
            "..kbbkkbbk..",
            ".kbbbkkbbbk.",
            ".kkkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_TINKER_1 = PixelSprite.fromAscii(
        listOf(
            "............",
            "............",
            "............",
            "....kkkkk...",
            "...kyyyywk..",
            "...kyyyyykk.",
            "...kkkkkkkkk",
            "....kssssk..",
            "....ksskwk..",
            "...kkvvvvkk.",
            "..kovvyyvsk.",
            "..kovvvvsllk",
            "...kbylbkk.l",
            "..kooooook..",
            "..kookkook..",
            "..kbbkkbbk..",
            ".kbbbkkbbbk.",
            ".kkkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_WALK_0 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvvok.",
            "ksokvvvvkosk",
            "..kkbylbkk..",
            "...koooook..",
            "..kook.kook.",
            ".kook...kook",
            ".kbbk...kbbk",
            "kbbbk...kbbb",
            "kkkkk...kkkk",
            "............"
        ),
        LEGEND
    )

    val WORKER_WALK_1 = WORKER_IDLE_0

    val WORKER_WALK_2 = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            "..kvvyyvvok.",
            "..kovvvvsk..",
            "...kbylbkk..",
            "...koooook..",
            "...kookook..",
            "..kook.kook.",
            "..kbbk.kbbk.",
            "..kbbbk.kbbk",
            "..kkkkk.kkkk",
            "............"
        ),
        LEGEND
    )

    val WORKER_WALK_3 = WORKER_IDLE_1

    val WORKER_CARRY_0 = PixelSprite.fromAscii(
        listOf(
            ".ks.kkkk.sk.",
            ".kskyyywksk.",
            ".kskyyyyksk.",
            ".kkkkkkkkkk.",
            "..kksssskk..",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            "..kvvyyvvk..",
            "..kvvvvvvk..",
            "...kbylbk...",
            "...koooook..",
            "..kook.kook.",
            ".kook...kook",
            ".kbbk...kbbk",
            "kbbbk...kbbb",
            "kkkkk...kkkk",
            "............"
        ),
        LEGEND
    )

    val WORKER_CARRY_1 = PixelSprite.fromAscii(
        listOf(
            ".ks.kkkk.sk.",
            ".kskyyywksk.",
            ".kskyyyyksk.",
            ".kkkkkkkkkk.",
            "..kksssskk..",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            "..kvvyyvvk..",
            "..kvvvvvvk..",
            "...kbylbk...",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_CLIMB_0 = PixelSprite.fromAscii(
        listOf(
            ".ks.kkkk....",
            ".kskyyyyk...",
            "..kkyyyyyk..",
            "..kkkkkkkk..",
            "...kyyyyk...",
            "..kkvvvvkk..",
            ".kovvyyvvsk.",
            ".kskvvvvvsk.",
            "...kbylbk...",
            "...koooook..",
            "..kook.kook.",
            "..kook.kbbk.",
            "..kbbk.kkkk.",
            "..kbbk......",
            "..kkkk......",
            "............",
            "............",
            "............"
        ),
        LEGEND
    )

    val WORKER_CLIMB_1 = PixelSprite.fromAscii(
        listOf(
            "....kkkk.sk.",
            "...kyyyyksk.",
            "..kyyyyykk..",
            "..kkkkkkkk..",
            "...kyyyyk...",
            "..kkvvvvkk..",
            ".ksvvyyvvok.",
            ".ksvvvvvksk.",
            "...kbylbk...",
            "...koooook..",
            ".kook.kook..",
            ".kbbk.kook..",
            ".kkkk.kbbk..",
            "......kbbk..",
            "......kkkk..",
            "............",
            "............",
            "............"
        ),
        LEGEND
    )

    // Holding a crisp metallic wrench while mounting/unmounting a bar
    val WORKER_WORK = PixelSprite.fromAscii(
        listOf(
            "...kkkkk....",
            "..kyyyywk...",
            "..kyyyyykk..",
            "..kkkkkkkkk.",
            "...kssssk...",
            "...ksskwk...",
            "....kssk....",
            "..kkvvvvkk..",
            ".kovvyyvssk.",
            "..kkvvvvslkl",
            "...kbylbkkll",
            "...koooook..",
            "...kookook..",
            "...kookook..",
            "...kookook..",
            "...kbbkbbk..",
            "..kbbbkbbbk.",
            "..kkkkkkkkk."
        ),
        LEGEND
    )

    val WORKER_WALK_FRAMES = listOf(WORKER_WALK_0, WORKER_WALK_1, WORKER_WALK_2, WORKER_WALK_3)
    val WORKER_CARRY_FRAMES = listOf(WORKER_CARRY_0, WORKER_CARRY_1)
    val WORKER_CLIMB_FRAMES = listOf(WORKER_CLIMB_0, WORKER_CLIMB_1)

    // =========================================================================
    // PROPS
    // =========================================================================

    val TOOLBOX = PixelSprite.fromAscii(
        listOf(
            "..kkkkkk..",
            ".kddddddk.",
            "kkkkkkkkkk",
            "kvvvvvvvvk",
            "kvvvllvvvk",
            "kvvvvvvvvk",
            "kkkkkkkkkk"
        ),
        LEGEND
    )

    // =========================================================================
    // AMBIENT CREATURE 1: WORKSHOP BIRD (10x8, facing RIGHT by default)
    // =========================================================================

    val BIRD_FLY_UP = PixelSprite.fromAscii(
        listOf(
            "..kk......",
            ".kllk.....",
            ".klwlk.kk.",
            "..kllkklwk",
            "kkclllllky",
            ".kkclllkk.",
            "...kkkk...",
            ".........."
        ),
        LEGEND
    )

    val BIRD_FLY_DOWN = PixelSprite.fromAscii(
        listOf(
            "..........",
            "......kk..",
            "kk...klwk.",
            ".kclllllky",
            "..kllwllk.",
            "..kllkkk..",
            "...kk.....",
            ".........."
        ),
        LEGEND
    )

    val BIRD_PERCH_0 = PixelSprite.fromAscii(
        listOf(
            ".....kkk..",
            "....klkwk.",
            "....klllky",
            "..kkclllk.",
            ".kllwlllk.",
            "..kkcllk..",
            "....k.k...",
            "...yy.yy.."
        ),
        LEGEND
    )

    val BIRD_PERCH_PECK = PixelSprite.fromAscii(
        listOf(
            "..........",
            "......kkk.",
            "..kk.klkwk",
            ".kllcllllk",
            ".kllwlllky",
            "..kkcllk..",
            "....k.k...",
            "...yy.yy.."
        ),
        LEGEND
    )

    // =========================================================================
    // AMBIENT CREATURE 2: WORKSHOP TABBY CAT (16x11, facing RIGHT by default)
    // =========================================================================

    val CAT_WALK_0 = PixelSprite.fromAscii(
        listOf(
            ".kk.............",
            "k.ek......k..k..",
            "k.ek.....keekek.",
            ".k.k.kkkkkewkek.",
            ".k.kkmekemeeeesk",
            "..kkeeeeeeeeskk.",
            "...keeeeeeesk...",
            "...kekk..kekk...",
            "..keek....keek..",
            "..kssk....kssk..",
            "..kkkk....kkkk.."
        ),
        LEGEND
    )

    val CAT_WALK_1 = PixelSprite.fromAscii(
        listOf(
            "..kk............",
            ".k.ek.....k..k..",
            ".k.ek....keekek.",
            "..kk.kkkkkewkek.",
            "..kkkmekemeeeesk",
            "...keeeeeeeeskk.",
            "...keeeeeeesk...",
            "....kekk.kekk...",
            "....keek.keek...",
            "....kssk.kssk...",
            "....kkkk.kkkk..."
        ),
        LEGEND
    )

    val CAT_SIT_0 = PixelSprite.fromAscii(
        listOf(
            ".........k..k...",
            "........keekek..",
            "........kewkek..",
            ".......keeeeesk.",
            "..kk...keeeek...",
            ".k.ek.kkemeeek..",
            ".k.ekkeemeeeeek.",
            "..kk.keeeeeessk.",
            "....kkeeeeeessk.",
            ".....kkkkkkkkkk.",
            "................"
        ),
        LEGEND
    )

    val CAT_SIT_1 = PixelSprite.fromAscii(
        listOf(
            ".........k..k...",
            "........keekek..",
            "........kewkek..",
            ".......keeeeesk.",
            "........keeeek..",
            "k.....kkemeeek..",
            "kek..keemeeeeek.",
            ".kkk.keeeeeessk.",
            "....kkeeeeeessk.",
            ".....kkkkkkkkkk.",
            "................"
        ),
        LEGEND
    )

    // Curled up sleeping on top of the warm spare bars (or beside the rack), 2 breathing frames!
    val CAT_CURL_0 = PixelSprite.fromAscii(
        listOf(
            "................",
            "................",
            "................",
            "....kkkkkkkk....",
            "..kkeemeeeekkk..",
            ".keemeeeeekekek.",
            ".keeeeeeeemkekek",
            ".kesskeeeemeeek.",
            ".kksskkeeeeeeek.",
            "..kkkkkkkkkkkk..",
            "................"
        ),
        LEGEND
    )

    val CAT_CURL_1 = PixelSprite.fromAscii(
        listOf(
            "................",
            "................",
            "................",
            "................",
            "...kkkkkkkkkk...",
            ".kkeemeeeeekkk..",
            ".keemeeeeekekek.",
            ".kesskeeeemeeek.",
            ".kksskkeeeeeeek.",
            "..kkkkkkkkkkkk..",
            "................"
        ),
        LEGEND
    )

    // Mid-air hop up onto / down off the spare bar rack!
    val CAT_JUMP = PixelSprite.fromAscii(
        listOf(
            "..........k..k..",
            ".........keekek.",
            "......kkkkewkek.",
            "kk..kkemeeeeeesk",
            ".kkkeemeeeeeskk.",
            "...keeeeeeesk...",
            "..kekk....keek..",
            ".kssk......kssk.",
            ".kkkk......kkkk.",
            "................",
            "................"
        ),
        LEGEND
    )

    // Classic cat back-arch stretch before strolling away
    val CAT_STRETCH = PixelSprite.fromAscii(
        listOf(
            "..kk............",
            ".k.ek...........",
            ".k.ek.kkkk......",
            "..kk.kememkk....",
            "...k.keemeeek...",
            "...kkeeeeeeek.k.",
            "...kekk..keeekek",
            "...keek...kewkek",
            "...kssk...keessk",
            "...kkkk....kkkk.",
            "................"
        ),
        LEGEND
    )
}
