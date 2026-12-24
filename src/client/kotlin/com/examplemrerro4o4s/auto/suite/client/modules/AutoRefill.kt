package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.RefillSettings
import com.examplemrerro4o4s.auto.suite.client.core.Baritone
import com.examplemrerro4o4s.auto.suite.client.core.HotbarLock
import com.examplemrerro4o4s.auto.suite.client.core.InventoryWatch
import com.examplemrerro4o4s.auto.suite.client.core.ItemStats
import com.examplemrerro4o4s.auto.suite.client.core.Module
import com.examplemrerro4o4s.auto.suite.client.core.Slots
import com.examplemrerro4o4s.auto.suite.client.core.Stillness
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack

/**
 * Refills a hotbar slot from the main inventory once its stack is used up, matching purely by item
 * (stack size and components don't matter), so items from any mod work out of the box. Optionally
 * also swaps a nearly broken tool for a fresher copy of the same item before it breaks.
 *
 * Only the 9 hotbar slots are polled each tick; the main inventory is only scanned once a slot is
 * confirmed empty, or - for worn tools - after the inventory changed (see [InventoryWatch]).
 */
object AutoRefill : Module("refill") {
	override val settings: RefillSettings
		get() = ConfigManager.config.refill

	// After swapping in a fresher tool, the next worn-tool check waits this long, so a server that
	// rejects the swap doesn't get it retried on every resync.
	private const val RESTOCK_PAUSE_TICKS = 20

	private val lastSeenItem = arrayOfNulls<Item>(Inventory.SELECTION_SIZE)

	// Count last seen while the slot was non-empty. Real depletion (placing, eating, shooting) goes
	// down one at a time, so it passes through 1 right before empty; moving a stack out by hand
	// (shift-click, drag) jumps straight from its size to empty. Only the former should refill -
	// otherwise moving a stack out of the hotbar yourself gets it swapped right back in.
	private val lastSeenCount = IntArray(Inventory.SELECTION_SIZE)
	private val pendingItem = arrayOfNulls<Item>(Inventory.SELECTION_SIZE)
	private val pendingTicks = IntArray(Inventory.SELECTION_SIZE)
	private val wornWatch = InventoryWatch()
	private var restockPause = 0
	private var hasBaseline = false

	override fun reset() {
		lastSeenItem.fill(null)
		lastSeenCount.fill(0)
		pendingItem.fill(null)
		pendingTicks.fill(0)
		wornWatch.reset()
		restockPause = 0
		hasBaseline = false
	}

	override fun tick(mc: Minecraft, player: LocalPlayer) {
		val inventory = player.inventory

		if (!hasBaseline || !active) {
			// Fresh player, or switched off: only keep the baseline in sync and never arm a refill,
			// so re-enabling can't suddenly act on a slot that was emptied while off.
			for (slot in Slots.HOTBAR) {
				remember(slot, inventory.getItem(slot))
				Slots.consumeOwnChange(slot)
			}
			pendingItem.fill(null)
			pendingTicks.fill(0)
			wornWatch.reset() // look for worn tools again once switched back on
			restockPause = 0
			hasBaseline = true
			return
		}

		// A screen has to be open to shift-click/drag a slot at all, and vanilla blocks everything
		// that really depletes a stack while one is open - so a slot emptied with a screen open is
		// always a manual move, whatever count was left.
		val screenOpen = mc.gui.screen() != null

		var refillDue = false
		for (slot in Slots.HOTBAR) {
			// Changes made by our own clicks (an armor piece put on, food swapped back) are never depletion.
			val ownChange = Slots.consumeOwnChange(slot)
			val stack = inventory.getItem(slot)
			val current = if (stack.isEmpty) null else stack.item
			val previous = lastSeenItem[slot]
			if (current !== previous) {
				val depleted = !ownChange && current == null && previous != null && lastSeenCount[slot] == 1 && !screenOpen
				pendingItem[slot] = if (depleted) previous else null
				pendingTicks[slot] = 0
			} else if (pendingItem[slot] != null && current == null) {
				pendingTicks[slot]++
			}
			remember(slot, stack)
			if (pendingItem[slot] != null && pendingTicks[slot] >= settings.confirmDelayTicks) refillDue = true
		}

		if (restockPause > 0) restockPause--
		// Tools only wear down through slot updates, so an unchanged inventory has no new worn tool.
		val restockDue = settings.restockWornTools && restockPause == 0 && wornWatch.hasChanged(inventory)
		// Nothing to do on most ticks - skip the checks below (Baritone is asked via reflection).
		if (!refillDue && !restockDue) return

		// Never act while the player or another module might be mid-interaction with the inventory.
		// Pending work just waits (e.g. until the player stops walking, see Stillness).
		val safeToAct = !screenOpen && !player.isUsingItem && isSurvivalLike(mc) &&
			!HotbarLock.isHeldByOther(this) && Stillness.clicksAllowed() && !Baritone.isPathing()
		if (!safeToAct) return

		for (slot in Slots.HOTBAR) {
			val item = pendingItem[slot] ?: continue
			if (pendingTicks[slot] < settings.confirmDelayTicks) continue
			pendingItem[slot] = null
			refill(mc, player, slot, item)
		}

		if (restockDue) restockWornTools(mc, player)
	}

	private fun remember(slot: Int, stack: ItemStack) {
		lastSeenItem[slot] = if (stack.isEmpty) null else stack.item
		lastSeenCount[slot] = if (stack.isEmpty) 0 else stack.count
	}

	private fun refill(mc: Minecraft, player: LocalPlayer, hotbarSlot: Int, item: Item) {
		val inventory = player.inventory
		if (!inventory.getItem(hotbarSlot).isEmpty) return // re-check right before acting
		val source = Slots.STORAGE.firstOrNull { inventory.getItem(it).let { s -> !s.isEmpty && s.item === item } } ?: return
		HotbarLock.withLock(this) { Slots.swapWithHotbar(mc, player, Slots.menuSlot(source), hotbarSlot) }
	}

	private fun restockWornTools(mc: Minecraft, player: LocalPlayer) {
		val threshold = ConfigManager.config.nearlyBrokenDurability
		val inventory = player.inventory
		wornWatch.markSeen(inventory)
		for (slot in Slots.HOTBAR) {
			val worn = inventory.getItem(slot)
			if (!ItemStats.isNearlyBroken(worn, threshold)) continue

			val source = Slots.STORAGE.firstOrNull {
				inventory.getItem(it).let { s -> s.item === worn.item && !ItemStats.isNearlyBroken(s, threshold) }
			} ?: continue
			HotbarLock.withLock(this) { Slots.swapWithHotbar(mc, player, Slots.menuSlot(source), slot) }
			// The swap itself changes the inventory, so the pass after the pause checks whether it stuck.
			restockPause = RESTOCK_PAUSE_TICKS
		}
	}
}
