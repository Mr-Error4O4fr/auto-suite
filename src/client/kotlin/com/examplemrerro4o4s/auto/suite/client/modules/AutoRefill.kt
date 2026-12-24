package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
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
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/**
 * Refills a hotbar slot or the offhand from the main inventory once its stack is used up. The same
 * item is taken, preferring an exact copy (same name, enchantments, ...), then one that differs only
 * in wear - and never a different potion or tipped arrow. Optionally also swaps a nearly broken tool
 * for a fresher copy of the same item before it breaks.
 *
 * Only the hand slots are polled each tick; the main inventory is only scanned once a slot is
 * confirmed empty, or - for worn tools - after the inventory changed (see [InventoryWatch]).
 */
object AutoRefill : Module("refill") {
	override val settings: RefillSettings
		get() = ConfigManager.config.refill

	// After swapping in a fresher tool, the next worn-tool check waits this long, so a server that
	// rejects the swap doesn't get it retried on every resync.
	private const val RESTOCK_PAUSE_TICKS = 20

	// A refill whose item is back where it came from within this time was reverted by the server.
	private const val REVERT_WINDOW_TICKS = 40L

	// Every array below has one entry per watched slot, in the order of Slots.HANDS.
	// A copy of what each slot held last; replaced, never modified.
	private val lastSeen = Array(Slots.HANDS.size) { ItemStack.EMPTY }

	// Count last seen while the slot was non-empty. Real depletion (placing, eating, shooting) goes
	// down one at a time, so it passes through 1 right before empty; moving a stack out by hand
	// (shift-click, drag) jumps straight from its size to empty. Only the former should refill -
	// otherwise moving a stack out of the hotbar yourself gets it swapped right back in.
	private val lastSeenCount = IntArray(Slots.HANDS.size)
	private val pending = arrayOfNulls<ItemStack>(Slots.HANDS.size)
	private val pendingTicks = IntArray(Slots.HANDS.size)

	// Where each slot's last refill came from (-1: none) and when.
	private val refillSource = IntArray(Slots.HANDS.size) { -1 }
	private val refillTick = LongArray(Slots.HANDS.size)
	private val wornWatch = InventoryWatch()
	private var restockPause = 0
	private var hasBaseline = false

	override fun reset() {
		lastSeen.fill(ItemStack.EMPTY)
		lastSeenCount.fill(0)
		pending.fill(null)
		pendingTicks.fill(0)
		refillSource.fill(-1)
		wornWatch.reset()
		restockPause = 0
		hasBaseline = false
	}

	override fun tick(mc: Minecraft, player: LocalPlayer) {
		val inventory = player.inventory

		if (!hasBaseline || !active) {
			// Fresh player, or switched off: only keep the baseline in sync and never arm a refill,
			// so re-enabling can't suddenly act on a slot that was emptied while off.
			Slots.HANDS.forEachIndexed { i, slot ->
				remember(i, inventory.getItem(slot))
				Slots.consumeOwnChange(slot)
			}
			pending.fill(null)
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
		Slots.HANDS.forEachIndexed { i, slot ->
			// Changes made by our own clicks (an armor piece put on, food swapped back) are never depletion.
			val ownChange = Slots.consumeOwnChange(slot)
			val stack = inventory.getItem(slot)
			val current = if (stack.isEmpty) null else stack.item
			val previous = lastSeen[i]
			val previousItem = if (previous.isEmpty) null else previous.item
			if (current !== previousItem) {
				val depleted = !ownChange && current == null && previousItem != null && lastSeenCount[i] == 1 &&
					!screenOpen && (slot != Slots.OFFHAND || settings.refillOffhand) && !wasReverted(inventory, i, previous)
				pending[i] = if (depleted) previous else null
				pendingTicks[i] = 0
			} else if (pending[i] != null && current == null) {
				pendingTicks[i]++
			}
		}
		// Checked before the slots are remembered: it compares each hand with what the other one had.
		dropHandSwaps(inventory)
		Slots.HANDS.forEachIndexed { i, slot ->
			remember(i, inventory.getItem(slot))
			if (pending[i] != null && pendingTicks[i] >= settings.confirmDelayTicks) refillDue = true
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

		Slots.HANDS.forEachIndexed { i, slot ->
			val wanted = pending[i]
			if (wanted != null && pendingTicks[i] >= settings.confirmDelayTicks) {
				pending[i] = null
				refill(mc, player, i, wanted)
			}
		}

		if (restockDue) restockWornTools(mc, player)
	}

	private fun remember(i: Int, stack: ItemStack) {
		lastSeenCount[i] = if (stack.isEmpty) 0 else stack.count
		// Only copied when something other than the count changed, not on every tick.
		if (stack.isEmpty) {
			lastSeen[i] = ItemStack.EMPTY
		} else if (!ItemStack.isSameItemSameComponents(lastSeen[i], stack)) {
			lastSeen[i] = stack.copy()
		}
	}

	/**
	 * The swap-hands key moves a single item between the selected slot and the offhand, which looks
	 * exactly like the emptied side being used up. Not so if the item just showed up in the other hand.
	 * Every hotbar slot is checked: the selection may have changed before the server's update arrived.
	 */
	private fun dropHandSwaps(inventory: Inventory) {
		val offhand = Slots.HANDS.indexOf(Slots.OFFHAND)
		for (hotbar in Slots.HOTBAR) {
			dropIfMoved(inventory, hotbar, offhand)
			dropIfMoved(inventory, offhand, hotbar)
		}
	}

	private fun dropIfMoved(inventory: Inventory, emptied: Int, other: Int) {
		// A swap shows both changes at once (one tick of slack). Later, the same item turning up in the
		// other hand was picked up, and must not cancel a refill that is still waiting.
		if (pendingTicks[emptied] > 1) return
		val gone = pending[emptied] ?: return
		val arrived = inventory.getItem(Slots.HANDS[other])
		if (ItemStack.isSameItemSameComponents(arrived, gone) && !ItemStack.isSameItemSameComponents(lastSeen[other], gone)) {
			pending[emptied] = null
		}
	}

	/**
	 * A server that forbids an item in that hand undoes the refill, which then looks used up again.
	 * Without this it would be clicked in once per round trip, forever.
	 */
	private fun wasReverted(inventory: Inventory, i: Int, gone: ItemStack): Boolean {
		val source = refillSource[i]
		if (source < 0 || AutoSuite.ticks - refillTick[i] > REVERT_WINDOW_TICKS) return false
		return ItemStack.isSameItemSameComponents(inventory.getItem(source), gone)
	}

	private fun refill(mc: Minecraft, player: LocalPlayer, i: Int, wanted: ItemStack) {
		val slot = Slots.HANDS[i]
		val inventory = player.inventory
		if (!inventory.getItem(slot).isEmpty) return // re-check right before acting
		val source = findSource(inventory, wanted) { true } ?: return
		HotbarLock.withLock(this) {
			Slots.swapWithHotbar(mc, player, Slots.menuSlot(source), slot)
			refillSource[i] = source
			refillTick[i] = AutoSuite.ticks
		}
	}

	private fun restockWornTools(mc: Minecraft, player: LocalPlayer) {
		val threshold = ConfigManager.config.nearlyBrokenDurability
		val inventory = player.inventory
		wornWatch.markSeen(inventory)
		for (slot in Slots.HANDS) {
			if (slot == Slots.OFFHAND && !settings.refillOffhand) continue
			val worn = inventory.getItem(slot)
			if (!ItemStats.isNearlyBroken(worn, threshold)) continue

			val source = findSource(inventory, worn) { !ItemStats.isNearlyBroken(it, threshold) } ?: continue
			HotbarLock.withLock(this) { Slots.swapWithHotbar(mc, player, Slots.menuSlot(source), slot) }
			// The swap itself changes the inventory, so the pass after the pause checks whether it stuck.
			restockPause = RESTOCK_PAUSE_TICKS
		}
	}

	/**
	 * Main-inventory slot holding the best replacement for [wanted] among the stacks [usable] accepts:
	 * an exact copy, else one differing only in wear, else any stack of the same item that does the same
	 * thing (see [doesTheSame]).
	 */
	private fun findSource(inventory: Inventory, wanted: ItemStack, usable: (ItemStack) -> Boolean): Int? {
		var differsInWear: Int? = null
		var sameItem: Int? = null
		for (i in Slots.STORAGE) {
			val stack = inventory.getItem(i)
			if (stack.isEmpty || stack.item !== wanted.item || !usable(stack)) continue
			if (!doesTheSame(stack, wanted)) continue
			if (ItemStack.isSameItemSameComponents(stack, wanted)) return i
			// Compared with equal counts: only the components matter here.
			if (differsInWear == null &&
				ItemStack.matchesIgnoringComponents(stack.copyWithCount(1), wanted.copyWithCount(1)) { it === DataComponents.DAMAGE }
			) differsInWear = i
			if (sameItem == null) sameItem = i
		}
		return differsInWear ?: sameItem
	}

	/**
	 * False where the same item can have a different effect: a healing potion is never replaced by a
	 * harming one, a plain rocket not by one that explodes, nor one stew or ominous bottle by another.
	 */
	private fun doesTheSame(a: ItemStack, b: ItemStack): Boolean =
		a.get(DataComponents.POTION_CONTENTS) == b.get(DataComponents.POTION_CONTENTS) &&
			a.get(DataComponents.SUSPICIOUS_STEW_EFFECTS) == b.get(DataComponents.SUSPICIOUS_STEW_EFFECTS) &&
			a.get(DataComponents.OMINOUS_BOTTLE_AMPLIFIER) == b.get(DataComponents.OMINOUS_BOTTLE_AMPLIFIER) &&
			a.get(DataComponents.FIREWORKS)?.explosions().orEmpty() == b.get(DataComponents.FIREWORKS)?.explosions().orEmpty()
}
