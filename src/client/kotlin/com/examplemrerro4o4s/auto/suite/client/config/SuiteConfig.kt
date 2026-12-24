package com.examplemrerro4o4s.auto.suite.client.config

const val CURRENT_CONFIG_VERSION = 2

/**
 * Every tweakable knob of the suite, in one place. Serialized 1:1 to
 * `config/mrerro4o4s-auto-suite.json` (see [ConfigManager]); keys missing from an older file are
 * filled in from the defaults declared here, so adding an option needs no migration code.
 *
 * Changes made to the file while the game runs take effect via `/autosuite reload`.
 */
class SuiteConfig {
	/** Bumped when a default changes that existing files should pick up (see [ConfigManager]). */
	var configVersion = CURRENT_CONFIG_VERSION

	/** Master switch: false pauses every module at once, without touching their own switches. */
	var enabled = true

	/** Actionbar message whenever something is toggled by keybind. */
	var notifications = true

	/**
	 * Tools and weapons with this many uses left (or fewer) count as nearly broken: Auto Tool won't
	 * pick them, and Auto Refill swaps in a fresher copy of the same item if one exists.
	 */
	var nearlyBrokenDurability = 5

	/**
	 * Only click in the inventory (refill, armor, food fetched from the inventory) while standing
	 * still. An open inventory stops all movement in vanilla, so some servers' anti-cheat reverts
	 * inventory clicks made while walking; with this on, those actions wait until you stop.
	 * Hotbar slot switching (Auto Tool, eating from the hotbar) isn't a click and never waits.
	 */
	var onlyClickWhenStill = true

	/** Ticks with no movement key down before such a click. 0 would click while walking. */
	var stillTicksBeforeClick = 1

	var armor = ArmorSettings()
	var eat = EatSettings()
	var refill = RefillSettings()
	var tool = ToolSettings()
}

/** The part every module's settings section shares. */
interface ModuleSettings {
	var enabled: Boolean
}

class ArmorSettings : ModuleSettings {
	override var enabled = true

	/**
	 * Minimum score gain before a piece is swapped in, in "fraction of incoming damage blocked"
	 * (0.02 = roughly 2% more damage blocked, or the enchantment/durability equivalent). Stops
	 * flip-flopping between two near-identical pieces.
	 */
	var minImprovement = 0.02
	var considerEnchantments = true
	var considerDurability = true

	/**
	 * Pause after every single inventory click; 0 puts on everything in one tick. Raise it if a
	 * server rejects several clicks at once and snaps the armor back. 10 = 0.5 s.
	 */
	var actionDelayTicks = 0

	/** A slot is left alone this long after a swap attempt (server round-trip, rejected swaps). */
	var retryCooldownTicks = 20

	/** Swap a worn elytra that is nearly used up for a fresher one - only while standing on the ground. */
	var swapWornElytra = true

	/** An elytra with this many uses left or fewer is swapped out; without Unbreaking 30 is about 30 s of flight. */
	var elytraMinDurability = 30
}

enum class ThresholdMode {
	/** Eat once the best available food's full nutrition fits into the hunger bar - nothing wasted. */
	AUTO_DETECT,

	/** Eat once at least [EatSettings.hungerThreshold] hunger points are missing. */
	FIXED,
}

class EatSettings : ModuleSettings {
	override var enabled = true

	// Nullable only because Gson writes null for an unknown enum name; read it via `?: AUTO_DETECT`.
	var thresholdMode: ThresholdMode? = ThresholdMode.AUTO_DETECT
	var hungerThreshold = 4

	/**
	 * At or below this health (20 = full), ignore the threshold and eat until full - regeneration
	 * needs a food level of 18+, which matters more than efficiency when close to dying. 0 disables it.
	 */
	var lowHealthThreshold = 10f

	/** Never eaten automatically. Potions etc. need no entry: anything without a food component is skipped anyway. */
	var blacklist = listOf(
		"minecraft:golden_apple",
		"minecraft:enchanted_golden_apple",
		"minecraft:suspicious_stew",
		"minecraft:pufferfish",
		"minecraft:spider_eye",
		"minecraft:poisonous_potato",
	)

	/** Only eaten once nothing else edible is left anywhere in the inventory. */
	var lastResort = listOf("minecraft:rotten_flesh")

	/** Wait this long before retrying after something interrupted eating, instead of retrying in a flickering loop. */
	var interruptedRetryTicks = 20

	/**
	 * Eat a golden apple when health drops to [emergencyHealth] or below, even with a full hunger bar
	 * and although golden apples are on the [blacklist]. Off by default: they're precious.
	 * Enchanted golden apples are never eaten.
	 */
	var emergencyGoldenApple = false

	/** Health points (20 = full) at or below which the golden apple is eaten. 6 = three hearts. */
	var emergencyHealth = 6f
}

class RefillSettings : ModuleSettings {
	override var enabled = true

	/** Swap a nearly broken hotbar tool for a fresher copy of the same item before it breaks. */
	var restockWornTools = true

	/**
	 * An emptied slot must stay empty this many ticks before it's refilled; 0 refills in the same
	 * tick. Raise it if another mod borrows items from the hotbar for a few ticks.
	 */
	var confirmDelayTicks = 0

	/** Also refill the offhand (totems, torches, rockets) and swap a nearly broken item held there. */
	var refillOffhand = true
}

class ToolSettings : ModuleSettings {
	override var enabled = true
	var switchForMining = true
	var switchForCombat = true

	/** Use the best axe for a hit when the hotbar has no usable sword. */
	var axeAsFallbackWeapon = true

	/**
	 * Grace period after the last mining/attack action before switching back. Keeps back-to-back
	 * actions from flickering the hotbar, and gives Baritone time to start its next block.
	 */
	var restoreDelayTicks = 5
}
