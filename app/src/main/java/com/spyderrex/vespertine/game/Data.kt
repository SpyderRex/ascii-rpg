package com.spyderrex.vespertine.game

import com.spyderrex.vespertine.engine.Floors
import com.spyderrex.vespertine.engine.Walls

/*
 * VESPERTINE
 *
 * Three hundred years ago the city of Mourncairn could no longer bear its
 * grief. The Bellwrights melted the bones of the mourned into a bell and hung
 * it in the Belfry of Saint Vesper. Every dusk it tolls once, and the world
 * forgets something: a name, a colour, a city, a lullaby. People call it mercy.
 *
 * But nothing forgotten truly goes. It curdles into Hollows, monsters shaped
 * like the absence of what was lost. Five mourners refused the Bell. They held
 * on to their dead so hard that grief remade them, and each now guards a
 * Tongue, a shard of the Bell's clapper.
 *
 * You are the Unrung: a revenant stitched together by the last Bellwright out
 * of the grief the Bell could not swallow. You cannot speak. Your memories
 * return as ink tattoos written on your skin by Grandmother Tallow, the
 * inkwife of Lowmere. Gather the five Tongues, climb the Belfry, and decide
 * what the world should remember.
 */

enum class Region(
    val title: String, val tier: Int, val floorA: Int, val floorB: Int, val wall: Int,
    val species: IntArray, val boss: Int, val blurb: String,
) {
    SALTGRAVE("Saltgrave Marsh", 1, Floors.MARSH, Floors.SALT, Walls.SALT, intArrayOf(0, 1), 0,
        "Brine flats where the drowned were laid in salt so they would keep."),
    CANDLEWOOD("The Candlewood", 2, Floors.GRASS, Floors.WAX, Walls.WAX, intArrayOf(2, 3), 1,
        "A forest of trees that became candles, burning down for three centuries."),
    OSSUARY("Ossuary Fields", 3, Floors.BONE, Floors.GRASS, Walls.BONE, intArrayOf(4, 5), 2,
        "Plains of rib-arches where an army was buried standing up."),
    ASHEN("The Ashen Steppe", 4, Floors.ASH, Floors.ASH, Walls.CLIFF, intArrayOf(6, 7), 3,
        "The city that was forgotten first. Its ash still falls."),
    CATHEDRAL("Cathedral Shelf", 5, Floors.STONE, Floors.GRASS, Walls.CATHEDRAL, intArrayOf(8, 9), 4,
        "Broken naves of the faith that blessed the Bell."),
    BELFRY("The Belfry of Saint Vesper", 6, Floors.STONE, Floors.STONE, Walls.TOWER, intArrayOf(8, 9), 5,
        "Where the Bell hangs."),
}

// ------------------------------------------------------------------ status effects
enum class Status(val label: String) { BLEED("Bleeding"), BURN("Burning"), ROT("Rotting"), STUN("Stunned"), WARD("Warded"), WEAK("Weakened") }

// ------------------------------------------------------------------ monster moves
enum class MoveKind { HIT, HEAVY, BLEED, BURN, ROT, STUN, DRAIN, GUARD, HEAL, WEAKEN }

class Move(val name: String, val kind: MoveKind, val power: Float, val verb: String)

class Species(
    val name: String, val model: Int, val hp: Int, val atk: Int, val def: Int, val xp: Int, val silver: Int,
    val moves: List<Move>, val lore: String,
)

val SPECIES = listOf(
    Species("Drowned Wretch", 0, 26, 6, 1, 9, 5, listOf(
        Move("Claw", MoveKind.HIT, 1f, "rakes you with soft claws"),
        Move("Brine Retch", MoveKind.ROT, 0.7f, "vomits black brine over you"),
        Move("Drag Under", MoveKind.HEAVY, 1.6f, "drags you down into the mud"),
    ), "A fisherman who forgot he had drowned. He is still looking for the shore."),
    Species("Bell Moth", 1, 20, 7, 0, 10, 6, listOf(
        Move("Dust", MoveKind.WEAKEN, 0.5f, "beats choking dust from its wings"),
        Move("Proboscis", MoveKind.DRAIN, 0.9f, "drinks from the hollow of your throat"),
        Move("Flutter", MoveKind.HIT, 1f, "batters you with wings like wet paper"),
    ), "Moths gather where something was forgotten. These grew fat on a whole village."),
    Species("Tallow Thing", 2, 42, 10, 3, 18, 10, listOf(
        Move("Scald", MoveKind.BURN, 0.8f, "flings molten wax across you"),
        Move("Embrace", MoveKind.HEAVY, 1.5f, "folds you into its melting arms"),
        Move("Gutter", MoveKind.HIT, 1f, "swings a sagging fist"),
    ), "Candle-makers who poured themselves into their work, literally and at last."),
    Species("Lantern Rot", 3, 34, 11, 2, 19, 12, listOf(
        Move("Lure", MoveKind.STUN, 0.4f, "pulses with a light you cannot look away from"),
        Move("Tendril Lash", MoveKind.BLEED, 0.9f, "lashes you with dangling tendrils"),
        Move("Spore Bloom", MoveKind.ROT, 0.8f, "bursts a cloud of grave-spores"),
    ), "The light a widow kept in her window. The window is gone. The light is hungry."),
    Species("Grave Hound", 4, 55, 14, 4, 28, 14, listOf(
        Move("Bite", MoveKind.BLEED, 1f, "sinks its teeth into you"),
        Move("Pounce", MoveKind.HEAVY, 1.5f, "slams you to the ground"),
        Move("Howl", MoveKind.GUARD, 0f, "howls, and its bones knit tighter"),
    ), "Hounds of the burial army, still guarding a grave no one can find."),
    Species("Ossuary Crawler", 5, 62, 15, 6, 32, 18, listOf(
        Move("Pierce", MoveKind.HIT, 1.1f, "stabs with a leg made of a femur"),
        Move("Marrow Sting", MoveKind.ROT, 1f, "injects you with yellow marrow"),
        Move("Skitter", MoveKind.GUARD, 0f, "skitters back into a bristling crouch"),
    ), "Assembled from the bones of the unclaimed. It wears a face it took from someone."),
    Species("Ash Serpent", 6, 75, 19, 6, 44, 22, listOf(
        Move("Constrict", MoveKind.HEAVY, 1.4f, "coils around you and squeezes"),
        Move("Cinder Breath", MoveKind.BURN, 1f, "breathes a stream of live embers"),
        Move("Fang", MoveKind.HIT, 1f, "strikes"),
    ), "When a city is forgotten, its streets do not lie still."),
    Species("Cinder Pilgrim", 7, 70, 20, 8, 46, 26, listOf(
        Move("Censer", MoveKind.BURN, 1.1f, "swings its burning censer"),
        Move("Litany", MoveKind.WEAKEN, 0.6f, "chants a litany that empties your limbs"),
        Move("Absolution", MoveKind.HEAL, 0.25f, "absolves itself in fire"),
    ), "Pilgrims still walking to a shrine in a city that no longer exists."),
    Species("Weeping Saint", 8, 95, 23, 12, 60, 32, listOf(
        Move("Stone Palm", MoveKind.HEAVY, 1.5f, "brings its stone palms together on you"),
        Move("Weep", MoveKind.STUN, 0.5f, "weeps, and you forget what you were doing"),
        Move("Rebuke", MoveKind.HIT, 1f, "rebukes you"),
    ), "Statues of saints who blessed the Bell. They remember everything. They cannot stop crying."),
    Species("Choir Wraith", 9, 85, 25, 7, 64, 34, listOf(
        Move("Dirge", MoveKind.DRAIN, 1f, "sings a dirge that pulls the warmth from you"),
        Move("Keening", MoveKind.BLEED, 1.1f, "keens until your ears bleed"),
        Move("Embrace of Hair", MoveKind.STUN, 0.4f, "wraps you in its endless hair"),
    ), "The choir sang at the Bell's first tolling. Their song never stopped. Neither did they."),
)

class Boss(
    val name: String, val title: String, val model: Int, val hp: Int, val atk: Int, val def: Int, val xp: Int,
    val silver: Int, val tongue: String, val moves: List<Move>, val intro: String, val death: String,
)

val BOSSES = listOf(
    Boss("The Salt Bishop", "Mourner of the Drowned", 0, 170, 10, 4, 120, 80, "Brine Tongue", listOf(
        Move("Crozier", MoveKind.HEAVY, 1.4f, "brings down his salt-crusted crozier"),
        Move("Salt the Wound", MoveKind.BLEED, 1f, "grinds salt into your wounds"),
        Move("Preserve", MoveKind.HEAL, 0.15f, "packs his own wounds with salt"),
        Move("Sermon of Brine", MoveKind.ROT, 1f, "intones a sermon, and the air turns to brine"),
    ), "\"I salted them so they would keep. Every one. My parish of the drowned. You will not let the Bell take them.\"",
        "The Bishop crumbles into a drift of salt. In it, a Tongue of black iron, cold as a seabed."),
    Boss("The Wax Widow", "Mourner of the Burning", 1, 260, 18, 7, 200, 120, "Tallow Tongue", listOf(
        Move("Candle Rain", MoveKind.BURN, 1.1f, "rains burning candles down upon you"),
        Move("Many Arms", MoveKind.HEAVY, 1.5f, "seizes you with six soft arms"),
        Move("Remember Him", MoveKind.STUN, 0.4f, "shows you her husband's face in the flame"),
        Move("Pour", MoveKind.GUARD, 0f, "pours fresh wax over her cracks"),
    ), "\"He burned with the city. I kept the candle lit so he could find the way home. Three hundred years. He is almost here.\"",
        "Her flame gutters out. Under the veil there was no face, only a wick. In the wax, a Tongue still warm."),
    Boss("The Antlered Grief", "Mourner of the Army", 2, 360, 23, 10, 300, 160, "Marrow Tongue", listOf(
        Move("Gore", MoveKind.HEAVY, 1.6f, "lowers its antlers and charges"),
        Move("Rending Hands", MoveKind.BLEED, 1.1f, "rakes you with fingers like dry roots"),
        Move("Bellow", MoveKind.WEAKEN, 0.7f, "bellows a name no one remembers"),
        Move("Rise, Soldiers", MoveKind.GUARD, 0f, "calls the buried to shield it"),
    ), "It does not speak. It was a general, once. It buried ten thousand of its soldiers standing, so they would still be at attention when the world remembered them.",
        "The great skull splits along an old seam. Inside, curled like a sleeping child, a Tongue of yellow bone."),
    Boss("The Ash Choir", "Mourners of the Forgotten City", 3, 460, 27, 11, 420, 220, "Cinder Tongue", listOf(
        Move("Hymn of Embers", MoveKind.BURN, 1.2f, "sings, and your skin begins to smoulder"),
        Move("Seven Voices", MoveKind.HEAVY, 1.5f, "screams with seven mouths at once"),
        Move("Lament", MoveKind.DRAIN, 1f, "laments, and drinks your breath"),
        Move("Rekindle", MoveKind.HEAL, 0.12f, "feeds its core with its own ash"),
    ), "\"WE WERE A CITY. WE HAD A NAME. SAY IT. SAY IT. YOU CANNOT. NO ONE CAN.\"",
        "The heads go quiet one by one, until only the burning core is left, and it gutters into a Tongue of glowing slag."),
    Boss("The Veiled Mother", "Mourner of the Unborn", 4, 560, 30, 12, 560, 300, "Veil Tongue", listOf(
        Move("Lullaby", MoveKind.STUN, 0.5f, "sings a lullaby that drags at your eyelids"),
        Move("Strangling Veil", MoveKind.HEAVY, 1.5f, "coils her endless veil around your throat"),
        Move("Weep for Them", MoveKind.ROT, 1.1f, "weeps tears that rot what they touch"),
        Move("Cradle", MoveKind.HEAL, 0.12f, "cradles the light close and grows strong"),
    ), "\"Hush. Hush. The Bell took the memory of her before she was ever born. I am all that remembers she was coming.\"",
        "The light in her arms flickers and goes out, and she goes with it, gently. Her veil settles over a Tongue as pale as milk."),
    Boss("Saint Vesper", "The Last Bellringer", 5, 800, 34, 14, 1000, 0, "", listOf(
        Move("Toll", MoveKind.HEAVY, 1.7f, "swings, and the Bell tolls through your body"),
        Move("Forget", MoveKind.WEAKEN, 0.8f, "rings softly, and you forget your own strength"),
        Move("Hollowing", MoveKind.DRAIN, 1.1f, "draws the memories out of you through the mouth of the Bell"),
        Move("Silence", MoveKind.STUN, 0.5f, "goes utterly silent, and so do you"),
        Move("Absolve", MoveKind.HEAL, 0.08f, "absolves itself of three hundred years"),
    ), "The Bell turns toward you. Inside it, hanged by the neck as its clapper, the saint who rang it first opens her eyes. \"Child of the unrung. I gave them mercy. What will you give them?\"",
        "The Bell cracks from crown to lip. The saint inside it is smiling."),
)

// ------------------------------------------------------------------ items
enum class ItemType { CONSUMABLE, WEAPON, ARMOR, CHARM, KEY }

class Item(
    val id: String, val name: String, val type: ItemType, val tier: Int, val price: Int, val desc: String,
    val power: Int = 0, val might: Int = 0, val grace: Int = 0, val vigor: Int = 0, val will: Int = 0,
)

val ITEMS: Map<String, Item> = listOf(
    Item("tallow", "Tallow Draught", ItemType.CONSUMABLE, 1, 15, "Restores 40 HP. Tastes of smoke.", power = 40),
    Item("tallow2", "Rendered Tallow", ItemType.CONSUMABLE, 3, 45, "Restores 120 HP.", power = 120),
    Item("wine", "Grave Wine", ItemType.CONSUMABLE, 1, 20, "Restores 15 Will.", power = 15),
    Item("salt", "Ash Salt", ItemType.CONSUMABLE, 1, 18, "Cures Bleeding, Burning, Rot and Weakness."),
    Item("shard", "Bell Shard", ItemType.CONSUMABLE, 2, 40, "Hurl it: deals 45 damage that ignores defence.", power = 45),
    Item("oil", "Lamp Oil", ItemType.CONSUMABLE, 1, 25, "Your lantern flares: Dread -30.", power = 30),

    Item("bellhook", "Rusted Bellhook", ItemType.WEAPON, 1, 0, "A Bellwright's tool, sharpened.", power = 3),
    Item("spade", "Gravedigger's Spade", ItemType.WEAPON, 1, 60, "Heavy, honest, and well used.", power = 6),
    Item("sabre", "Wax-Iron Sabre", ItemType.WEAPON, 2, 160, "Forged in the Candlewood. Strikes may burn.", power = 10),
    Item("glaive", "Ossuary Glaive", ItemType.WEAPON, 3, 320, "A long blade set on a soldier's femur.", power = 15),
    Item("flail", "Cinder Flail", ItemType.WEAPON, 4, 560, "A censer on a chain, still burning.", power = 20),
    Item("edge", "Saint's Edge", ItemType.WEAPON, 5, 900, "Cut from a weeping saint's sword arm.", power = 26),

    Item("shroud", "Burial Shroud", ItemType.ARMOR, 1, 0, "The cloth you woke in.", power = 1),
    Item("gambeson", "Salted Gambeson", ItemType.ARMOR, 1, 70, "Quilted and stiff with salt.", power = 3),
    Item("waxplate", "Wax-Plate", ItemType.ARMOR, 2, 180, "Armour of hardened tallow.", power = 6),
    Item("bonemail", "Bone Mail", ItemType.ARMOR, 3, 340, "Knuckle-bones laced on cord.", power = 9),
    Item("cowl", "Ashen Cowl", ItemType.ARMOR, 4, 600, "A pilgrim's cowl, fireproofed by centuries.", power = 12),
    Item("veil", "Veil of Hours", ItemType.ARMOR, 5, 950, "Woven from the Veiled Mother's hair.", power = 16),

    Item("thimble", "Drowned Thimble", ItemType.CHARM, 1, 90, "+2 Will.", will = 2),
    Item("locket", "Moth Locket", ItemType.CHARM, 2, 150, "+2 Grace.", grace = 2),
    Item("tooth", "Hound's Tooth", ItemType.CHARM, 3, 260, "+3 Might.", might = 3),
    Item("rosary", "Ember Rosary", ItemType.CHARM, 4, 420, "+2 Might, +2 Will.", might = 2, will = 2),
    Item("lock", "A Mother's Lock", ItemType.CHARM, 5, 700, "+2 to every attribute.", might = 2, grace = 2, vigor = 2, will = 2),
    Item("ring", "The Drowned Ring", ItemType.CHARM, 2, 0, "+3 Vigor. It is still cold.", vigor = 3),
    Item("wickname", "Wick of a Name", ItemType.CHARM, 3, 0, "+2 Will, +2 Grace.", will = 2, grace = 2),
    Item("reeve", "Reeve's Badge", ItemType.CHARM, 4, 0, "+3 Might, +2 Vigor.", might = 3, vigor = 2),
    Item("vestment", "Cantor's Vestment", ItemType.ARMOR, 5, 0, "Still hums with the last note of the choir.", power = 20, will = 2),
    Item("bellbreaker", "Bellbreaker", ItemType.WEAPON, 5, 0, "Forged from Ash Hearts. It wants to ring.", power = 34),
    Item("odoblessing", "Odo's Candle", ItemType.CHARM, 3, 0, "+3 Will. A ghost's thanks.", will = 3),
    Item("heart", "Ash Heart", ItemType.KEY, 4, 0, "Still warm. Ember the Hermit wants these."),
    Item("tallow3", "Saint's Tallow", ItemType.CONSUMABLE, 5, 110, "Restores 300 HP.", power = 300),
    Item("wine2", "Old Grave Wine", ItemType.CONSUMABLE, 4, 60, "Restores 40 Will.", power = 40),
).associateBy { it.id }

// ------------------------------------------------------------------ skills (Inks)
enum class SkillId(
    val title: String, val cost: Int, val level: Int, val desc: String,
) {
    REND("Rend", 3, 1, "A tearing strike: 90% damage and Bleeding for 3 turns."),
    HYMN("Grave Hymn", 4, 1, "Hum the song they sang at your burial: heal 30% of your HP."),
    CINDER("Cinder Psalm", 5, 3, "Speak fire without a mouth: Will-based damage and Burning."),
    WARD("Mourning Ward", 4, 5, "A ward of black ink absorbs damage for 2 turns."),
    HUSH("Hush", 6, 7, "Press a finger to their lips: Stun for a turn (bosses may resist)."),
    UNNAME("Unname", 10, 10, "Speak the thing it forgot it was: triple damage to a Hollow."),
    REQUIEM("Requiem", 14, 14, "Sing them to rest: huge damage that grows with their wounds."),
    REMEMBER("Remember", 8, 99, "Grandmother Tallow's secret ink: heal half your HP and wash away every affliction."),
}

// ------------------------------------------------------------------ tongues
val TONGUE_PERKS = listOf(
    "Brine Tongue: you can no longer Rot.",
    "Tallow Tongue: your fire burns hotter (Burning +50%, Cinder Psalm costs 3).",
    "Marrow Tongue: +4 Might.",
    "Cinder Tongue: regain 2 Will every turn in battle.",
    "Veil Tongue: 15% chance to evade any attack.",
)

// ------------------------------------------------------------------ flavour
val FORGETTINGS = listOf(
    "Somewhere a mother forgets the sound of her daughter's laugh.",
    "The colour of the sea before the war is gone. No one notices.",
    "A street in Lowmere forgets its own name, and the people on it lose their way home.",
    "An old man forgets why he keeps a second chair at the table.",
    "The last verse of a lullaby is gone. Children everywhere fall asleep a little later.",
    "A village forgets the man who drowned saving it. His statue's face goes smooth.",
    "The word for a certain kind of autumn light is gone forever.",
    "A widow forgets her grief, and does not know why she is crying.",
    "The recipe for the bread of Candlewick is gone. Tomorrow's loaves taste of nothing.",
    "Someone, somewhere, forgets you. You feel it like a missed step.",
)

val LORE_STONES = listOf(
    "Carved in the cairn: 'WE RANG IT SO WE WOULD NOT HAVE TO REMEMBER. FORGIVE US.'",
    "Carved in the cairn: 'The Bellwrights used the bones of the beloved. Only the beloved can silence it.'",
    "Carved in the cairn: 'Every Hollow was once something someone loved enough to lose.'",
    "Carved in the cairn: 'Saint Vesper rang the Bell first. She asked to be its clapper when she died.'",
    "Carved in the cairn: 'If the Bell is silenced, everything returns. Everything. Even the war.'",
    "Carved in the cairn: 'Five refused it. Their grief made them terrible and true.'",
)


// ------------------------------------------------------------------ perks (one per level-up)
enum class Perk(val title: String, val desc: String) {
    STRENGTH("Grave-Strength", "+3 Might."),
    HIDE("Thick Hide", "+4 Grace."),
    BLOOD("Old Blood", "+15% maximum HP."),
    INKWELL("Inkwell", "+8 maximum Will."),
    LANTERN("Lantern-Bearer", "Dread rises half as fast."),
    VAMPIRE("Vampiric Hook", "Heal 10% of the damage your attacks deal."),
    EXECUTE("Executioner", "+40% damage to enemies below 30% HP."),
    SECOND("Second Wind", "Once per battle, survive a killing blow with 1 HP."),
    MERCHANT("Merchant's Eye", "Shops charge you 20% less."),
    ROBBER("Grave Robber", "Chests give 50% more silver."),
    DEAF("Bell-Deaf", "You cannot be Stunned."),
    EMBER("Ember Soul", "Your attacks have a 20% chance to Burn."),
    HUNTER("Hollow Hunter", "+20% Echoes from every kill."),
    THORNS("Thorned", "Enemies that strike you take 20% of the damage back."),
    STITCH("Stitched Flesh", "Regain 1 HP every step you take."),
    WARDWEAVER("Ward-Weaver", "Mourning Ward absorbs twice as much."),
    LITANY("Litany", "Every Ink costs 1 less Will."),
    BLOODLET("Bloodletter", "Bleeding you inflict hurts twice as much."),
    SWIFT("Swift Grief", "15% chance to act again immediately after attacking."),
    PILGRIM("Pilgrim's Feet", "Fleeing always succeeds."),
}

/** What carrying a Mourner's grief gives you (instead of granting them rest). */
val GRIEF_BOONS = listOf(
    "Brine Heart: +25% maximum HP.",
    "Undying Flame: every hit has a 25% chance to Burn.",
    "General's Resolve: +6 Might.",
    "Seven Voices: Inks cost 2 less Will.",
    "Mother's Watch: heal 5% of your HP every turn in battle.",
)

val INTRO_PAGES = listOf(
    "Three hundred years ago, the city of Mourncairn could no longer bear its grief.\n\nThe Bellwrights melted the bones of the mourned into a bell, and hung it in the Belfry of Saint Vesper.",
    "Every dusk it tolls once, and the world forgets something. A name. A colour. A city. A lullaby.\n\nThey call it mercy.\n\nBut nothing forgotten truly goes. It curdles into Hollows, shaped like the absence of what was lost.",
    "Five mourners refused the Bell. They held on to their dead so hard that grief remade them. Each now guards a Tongue of the Bell's clapper, deep beneath the island.\n\nYou are the Unrung. You have no voice. You have no name.\n\nYou are climbing out of a grave.",
)
