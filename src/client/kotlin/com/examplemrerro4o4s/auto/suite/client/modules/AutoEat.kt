package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.EatSettings
import com.examplemrerro4o4s.auto.suite.client.config.ThresholdMode
import com.examplemrerro4o4s.auto.suite.client.core.Baritone
import com.examplemrerro4o4s.auto.suite.client.core.HotbarLock
import com.examplemrerro4o4s.auto.suite.client.core.InventoryWatch
import com.examplemrerro4o4s.auto.suite.client.core.Module
import com.examplemrerro4o4s.auto.suite.client.core.Slots
import com.examplemrerro4o4s.auto.suite.client.core.Stillness
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.EntityHitResult

/**
 * Eats the best available food once hunger drops low enough, from the hotbar or - swapped in
 * temporarily - from the main inventory. Food is judged purely by its vanilla FOOD/CONSUMABLE
 * components (nutrition first, saturation as tiebreaker), so modded food works automatically.
 * Optionally also eats a golden apple in an emergency (see [EatSettings.emergencyGoldenApple]).
 *
 * While idle this costs a couple of comparisons per tick: the inventory is only searched for food
 * again after it changed (see [InventoryWatch]), not on every tick the hunger bar isn't full.
 */
object AutoEat : Module("eat") {
	override val settings: EatSettings
		get() = ConfigManager.config.eat

	override val atTickStart: Boolean
		get() = true

	private enum class State { IDLE, EATING, RESTORING }

	private var state = State.IDLE

	// Hotbar slot the player had selected before we touched anything.
	private var originalHotbarSlot = -1

	// Hotbar slot the food sits in while eating (may equal originalHotbarSlot).
	private var eatingHotbarSlot = -1

	// Raw inventory slot (9-35) the food was swapped in from, or -1 if it was already in the hotbar.
	private var swappedStorageSlot = -1

	private var ticksWaited = 0
	private var maxWaitTicks = 0
	private var consumeTicksExpected = 0
	private var falseUsingItemStreak = 0
	private var retryCooldown = 0

	// Whether *we* are holding the vanilla "use" key down (see tryStart), so cleanup only ever
	// releases a key we pressed - never one the player is really holding.
	private var heldUseKey = false

	// Raw slot of the food findFood() picked last (-1: none), reused until the inventory changes.
	private var foodSlot = -1
	private val foodWatch = InventoryWatch()

	override fun reset() {
		finishCycle(Minecraft.getInstance())
		retryCooldown = 0
		foodSlot = -1
		foodWatch.reset()
	}

	override fun tick(mc: Minecraft, player: LocalPlayer) {
		when (state) {
			State.IDLE -> if (retryCooldown > 0) retryCooldown-- else if (active) tryStart(mc, player)
			State.EATING -> if (active) {
				monitor(mc, player)
			} else {
				// Switched off mid-meal: stop right away instead of letting it (and its swap) run on.
				releaseUseKey(mc)
				state = State.RESTORING
				tryRestore(mc, player)
			}
			// Always allowed to finish, even if switched off meanwhile, so swapped-in food is never
			// stranded in the hotbar.
			State.RESTORING -> tryRestore(mc, player)
		}
		// Hold the hotbar while actually eating. Once only the swap-back is left, let go: it waits for
		// the same conditions as every other module's clicks (own menu open, standing still) and Auto
		// Eat ticks before those modules, so it still goes first - without blocking Auto Tool meanwhile.
		if (state == State.EATING) HotbarLock.tryAcquire(this) else HotbarLock.release(this)
	}

	private fun tryStart(mc: Minecraft, player: LocalPlayer) {
		// Dead (death screen) counts too: health 0 would look like the worst emergency.
		if (!player.isAlive) return
		if (!isSurvivalLike(mc) || player.isUsingItem) return // never interrupt manual eating/blocking/bow drawing
		if (tryGoldenApple(mc, player)) return
		// Aiming at an entity: fighting/interacting wins, don't put food in hand right now.
		if (mc.hitResult is EntityHitResult) return
		if (HotbarLock.isHeldByOther(this) || !Slots.ownMenuActive(player)) return

		val missing = 20 - player.foodData.foodLevel
		if (missing <= 0) return

		// Close to dying: forget efficiency and top the bar up, even if some nutrition is wasted.
		val emergency = settings.lowHealthThreshold > 0f && player.health <= settings.lowHealthThreshold
		val mode = settings.thresholdMode ?: ThresholdMode.AUTO_DETECT
		if (!emergency && mode == ThresholdMode.FIXED && missing < settings.hungerThreshold.coerceIn(1, 20)) return

		val inventory = player.inventory
		val foodIndex = food(inventory) ?: return
		if (!emergency && mode == ThresholdMode.AUTO_DETECT) {
			val nutrition = inventory.getItem(foodIndex).get(DataComponents.FOOD)?.nutrition() ?: return
			if (missing < nutrition) return
		}
		startEating(mc, player, foodIndex)
	}

	/**
	 * A golden apple when health is critical: it ignores the hunger bar, the blacklist and whatever is
	 * in the crosshair, since this is about surviving the fight. True if it was started.
	 */
	private fun tryGoldenApple(mc: Minecraft, player: LocalPlayer): Boolean {
		if (!settings.emergencyGoldenApple || player.health > settings.emergencyHealth) return false
		// Still healing from the last one.
		if (player.hasEffect(MobEffects.REGENERATION) || !Slots.ownMenuActive(player)) return false
		val inventory = player.inventory
		val index = (Slots.HOTBAR + Slots.STORAGE).firstOrNull { inventory.getItem(it).item === Items.GOLDEN_APPLE } ?: return false
		// Checked before the fight is interrupted: otherwise an apple that can't be fetched yet would
		// swap the sword away and back on every tick.
		if (!canFetch(index)) return false
		AutoTool.yieldHotbar(mc, player)
		if (HotbarLock.isHeldByOther(this) || !startEating(mc, player, index)) return false
		// Waited out after the meal, so a late regeneration effect can't cost a second apple.
		retryCooldown = settings.interruptedRetryTicks
		return true
	}

	/** Selects the food at raw inventory index [foodIndex], fetching it first if needed, and starts eating. */
	private fun startEating(mc: Minecraft, player: LocalPlayer, foodIndex: Int): Boolean {
		val inventory = player.inventory
		val fromStorage = foodIndex in Slots.STORAGE
		if (!canFetch(foodIndex)) return false

		val gameMode = mc.gameMode ?: return false
		// Held for the whole cycle (released in finishCycle), since eating spans many ticks.
		if (!HotbarLock.tryAcquire(this)) return false

		val originalSlot = inventory.selectedSlot
		var hotbarSlot = foodIndex
		if (fromStorage) {
			// Prefer an empty hotbar slot so whatever the player holds isn't displaced.
			hotbarSlot = Slots.HOTBAR.firstOrNull { inventory.getItem(it).isEmpty } ?: originalSlot
			Slots.swapWithHotbar(mc, player, Slots.menuSlot(foodIndex), hotbarSlot)
		}
		Slots.select(mc, player, hotbarSlot)

		val consumeTicks = inventory.getItem(hotbarSlot).get(DataComponents.CONSUMABLE)?.consumeTicks() ?: 32

		// Minecraft.handleKeybinds() calls releaseUsingItem() every tick the vanilla "use" key isn't
		// down, which would cancel a simulated eat after one tick regardless of consumeTicks. Holding
		// the key ourselves prevents that; monitor() lets go the instant eating stops.
		mc.options.keyUse.setDown(true)
		heldUseKey = true
		gameMode.useItem(player, InteractionHand.MAIN_HAND)

		originalHotbarSlot = originalSlot
		eatingHotbarSlot = hotbarSlot
		swappedStorageSlot = if (fromStorage) foodIndex else -1
		consumeTicksExpected = consumeTicks
		maxWaitTicks = consumeTicks + 20
		ticksWaited = 0
		state = State.EATING
		return true
	}

	// Fetching food from the inventory is a click; eating straight from the hotbar never waits.
	// Baritone is asked last, being the priciest (reflection).
	private fun canFetch(foodIndex: Int): Boolean =
		foodIndex !in Slots.STORAGE || (Stillness.clicksAllowed() && !Baritone.isPathing())

	private fun monitor(mc: Minecraft, player: LocalPlayer) {
		ticksWaited++

		val usingItem = player.isUsingItem
		if (heldUseKey) {
			if (usingItem) {
				// Re-asserted every tick: a real right-click during our eat (raising a shield, opening
				// a chest) fires the same press/release callbacks and would otherwise flip the key
				// back up mid-eat, letting handleKeybinds() cancel us early.
				mc.options.keyUse.setDown(true)
			} else {
				// Release the moment eating stops: a key still "down" with nothing in use makes vanilla
				// start the next bite by itself. This runs before vanilla looks at the keys this tick
				// (see atTickStart), and the server's "done eating" is processed before that.
				releaseUseKey(mc)
			}
		}

		// Once the food's eat duration is over, "not using" is the normal end. Before that, one reading
		// isn't trusted to mean an interruption; two in a row confirm it.
		falseUsingItemStreak = if (usingItem) 0 else falseUsingItemStreak + 1
		val stopped = !usingItem && (ticksWaited >= consumeTicksExpected || falseUsingItemStreak >= 2)

		if (stopped || ticksWaited > maxWaitTicks) {
			// Stopping at/after consumeTicksExpected is a normal finish; meaningfully earlier means
			// something actually cancelled it.
			if (falseUsingItemStreak >= 2 && ticksWaited < consumeTicksExpected) {
				AutoSuite.LOGGER.warn("Auto Eat: eating was interrupted after {} tick(s) (slot {})", ticksWaited, eatingHotbarSlot)
				retryCooldown = settings.interruptedRetryTicks
			}
			releaseUseKey(mc) // only needed on the maxWaitTicks safety path
			state = State.RESTORING
			tryRestore(mc, player)
		}
	}

	private fun tryRestore(mc: Minecraft, player: LocalPlayer) {
		// Switching back is no click, so it happens right away - but only once, and only if the
		// player hasn't picked a different slot themselves in the meantime.
		if (originalHotbarSlot in Slots.HOTBAR) {
			if (player.inventory.selectedSlot == eatingHotbarSlot && originalHotbarSlot != eatingHotbarSlot) {
				Slots.select(mc, player, originalHotbarSlot)
			}
			originalHotbarSlot = -1
		}

		if (swappedStorageSlot >= 0) {
			// The swap-back is a click: same conditions as fetching the food in tryStart.
			if (!Slots.ownMenuActive(player) || !Stillness.clicksAllowed()) return
			// Swapping the same two slots again always undoes the first swap, however much of the
			// stack was eaten or whatever touched those slots meanwhile.
			Slots.swapWithHotbar(mc, player, Slots.menuSlot(swappedStorageSlot), eatingHotbarSlot)
		}

		finishCycle(mc)
	}

	private fun finishCycle(mc: Minecraft) {
		releaseUseKey(mc)
		HotbarLock.release(this)
		state = State.IDLE
		originalHotbarSlot = -1
		eatingHotbarSlot = -1
		swappedStorageSlot = -1
		ticksWaited = 0
		maxWaitTicks = 0
		consumeTicksExpected = 0
		falseUsingItemStreak = 0
	}

	private fun releaseUseKey(mc: Minecraft) {
		if (heldUseKey) {
			mc.options.keyUse.setDown(false)
			heldUseKey = false
		}
	}

	// ---- Food selection -------------------------------------------------------------------------

	/** [findFood], searched again only once the inventory changed. */
	private fun food(inventory: Inventory): Int? {
		// Eating shrinks a stack in place, which only counts as a change once the server's slot update arrives.
		if (foodWatch.hasChanged(inventory) || (foodSlot >= 0 && inventory.getItem(foodSlot).isEmpty)) {
			foodSlot = findFood(inventory) ?: -1
			foodWatch.markSeen(inventory)
		}
		return if (foodSlot >= 0) foodSlot else null
	}

	/**
	 * Raw slot of the food to eat: best real food in the hotbar, then the main inventory; only if
	 * neither has any, the same again with last-resort food (rotten flesh) allowed.
	 */
	private fun findFood(inventory: Inventory): Int? =
		bestFoodIn(inventory, Slots.HOTBAR, false) ?: bestFoodIn(inventory, Slots.STORAGE, false)
			?: bestFoodIn(inventory, Slots.HOTBAR, true) ?: bestFoodIn(inventory, Slots.STORAGE, true)

	private fun bestFoodIn(inventory: Inventory, range: IntRange, allowLastResort: Boolean): Int? {
		var best: Int? = null
		var bestNutrition = -1
		var bestSaturation = -1f
		for (i in range) {
			val stack = inventory.getItem(i)
			if (!isEdible(stack, allowLastResort)) continue
			val food = stack.get(DataComponents.FOOD) ?: continue
			if (food.nutrition() > bestNutrition || (food.nutrition() == bestNutrition && food.saturation() > bestSaturation)) {
				best = i
				bestNutrition = food.nutrition()
				bestSaturation = food.saturation()
			}
		}
		return best
	}

	private fun isEdible(stack: ItemStack, allowLastResort: Boolean): Boolean {
		// CONSUMABLE is what makes right-click eating happen; FOOD supplies the nutrition. Potions
		// never carry FOOD, so they're filtered out without needing a list entry.
		if (stack.isEmpty || !stack.has(DataComponents.FOOD) || !stack.has(DataComponents.CONSUMABLE)) return false
		val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
		if (id in settings.blacklist) return false
		return allowLastResort || id !in settings.lastResort
	}
}
