package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.config.ArmorSettings
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.core.Baritone
import com.examplemrerro4o4s.auto.suite.client.core.HotbarLock
import com.examplemrerro4o4s.auto.suite.client.core.ItemStats
import com.examplemrerro4o4s.auto.suite.client.core.Module
import com.examplemrerro4o4s.auto.suite.client.core.Slots
import com.examplemrerro4o4s.auto.suite.client.core.Stillness
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantments
import java.util.EnumMap

/**
 * Equips the best armor found anywhere in the inventory, scored by [ArmorScoring].
 *
 * Only does real work when [Inventory.getTimesChanged] reports a change, so an idle player costs
 * one int comparison per tick. Each pass is a fresh "what's worn vs. what's available" comparison
 * with no remembered state that could go stale, which keeps it robust against manual armor
 * changes, other mods moving items, respawns and lag.
 *
 * Everything is done in one tick by default. For a server that rejects several clicks in one tick
 * (visibly snapping the armor back), [ArmorSettings.actionDelayTicks] rests after every single
 * click; since each click changes the inventory, the pass after the pause picks up what is left.
 *
 * Only real armor is scored: an elytra, carved pumpkin or mob head that's being worn was put on
 * purpose and is never swapped for armor (nothing worse than losing the elytra mid-flight), and such
 * items are never put on automatically either. The one exception: a nearly used-up elytra is
 * swapped for a fresher one of the same kind, only while standing on the ground.
 */
object AutoArmor : Module("armor") {
	override val settings: ArmorSettings
		get() = ConfigManager.config.armor

	private var lastInventoryChange = -1
	private val cooldown = EnumMap<EquipmentSlot, Int>(EquipmentSlot::class.java)

	// Ticks until the next click is allowed.
	private var actionDelay = 0
	private var detour: Detour? = null

	/**
	 * A piece from the main inventory replacing a worn one. SWAP only exchanges with a hotbar slot,
	 * so this takes three clicks (with a pause after each, if one is configured): piece -> hotbar slot [via], [via] <-> armor slot,
	 * then [via]'s own item back from [source], where step 1 parked it. Never uses the cursor, so
	 * nothing can get stuck "in hand" during the pauses.
	 */
	private class Detour(val slot: EquipmentSlot, val source: Int, val via: Int, val piece: ItemStack, val viaItem: ItemStack) {
		var nextStep = 2
	}

	override fun reset() {
		lastInventoryChange = -1
		cooldown.clear()
		actionDelay = 0
		detour = null
		HotbarLock.release(this)
	}

	override fun tick(mc: Minecraft, player: LocalPlayer) {
		cooldown.replaceAll { _, ticks -> (ticks - 1).coerceAtLeast(0) }
		if (actionDelay > 0) actionDelay--

		// A started detour is always finished, even if switched off meanwhile, so the hotbar item it
		// parked in the main inventory gets back.
		val pending = detour
		if (pending != null) {
			HotbarLock.tryAcquire(this) // keep the hold alive across the pauses
			if (Slots.ownMenuActive(player) && Stillness.clicksAllowed()) runDetour(mc, player)
			return
		}

		if (!active || !isSurvivalLike(mc) || actionDelay > 0) return

		val changeCounter = player.inventory.timesChanged
		// Landing changes nothing in the inventory, so a worn-out elytra is checked on its own.
		val elytraDue = settings.swapWornElytra && isWornOut(player.getItemBySlot(EquipmentSlot.CHEST))
		if (changeCounter == lastInventoryChange && !(elytraDue && canSwapElytra(player))) return
		// Not safe right now (other container open, walking, another module mid-action, Baritone
		// pathing - asked last, being the priciest): leave the change unconsumed so it's picked up the
		// moment it is safe again.
		if (!Slots.ownMenuActive(player) || !Stillness.clicksAllowed() || HotbarLock.isHeldByOther(this) || Baritone.isPathing()) return
		lastInventoryChange = changeCounter

		for (slot in ArmorScoring.ARMOR_SLOTS) {
			if ((cooldown[slot] ?: 0) != 0) continue
			val started = if (slot == EquipmentSlot.CHEST && elytraDue) tryReplaceElytra(mc, player) else tryUpgrade(mc, player, slot)
			if (!started) continue
			runDetour(mc, player)
			if (actionDelay > 0 || detour != null) return
		}
	}

	/** Takes the running detour, if any, as far as the configured pause allows right now. */
	private fun runDetour(mc: Minecraft, player: LocalPlayer) {
		while (actionDelay == 0) continueDetour(mc, player, detour ?: return)
	}

	/** Starts putting on the best upgrade for [slot], if there is one. True if a click was made. */
	private fun tryUpgrade(mc: Minecraft, player: LocalPlayer, slot: EquipmentSlot): Boolean {
		val current = player.getItemBySlot(slot)
		// Worn on purpose (elytra, pumpkin, head) or impossible to take off (Curse of Binding).
		if (!current.isEmpty &&
			(!ArmorScoring.isArmorFor(current, slot) || current.enchantments.keySet().any { it.`is`(Enchantments.BINDING_CURSE) })
		) return false

		val delta = ArmorScoring.deltaFor(player, slot, settings)
		val inventory = player.inventory
		var bestIndex = -1
		var bestDelta = settings.minImprovement
		for (i in 0 until Inventory.INVENTORY_SIZE) {
			val stack = inventory.getItem(i)
			if (!ArmorScoring.isArmorFor(stack, slot)) continue
			val d = delta(stack)
			if (d > bestDelta) {
				bestDelta = d
				bestIndex = i
			}
		}
		if (bestIndex < 0) return false
		return putOn(mc, player, slot, bestIndex)
	}

	private fun isWornOut(stack: ItemStack): Boolean =
		stack.has(DataComponents.GLIDER) && ItemStats.isNearlyBroken(stack, settings.elytraMinDurability)

	private fun canSwapElytra(player: LocalPlayer): Boolean =
		player.onGround() && !player.isFallFlying && (cooldown[EquipmentSlot.CHEST] ?: 0) == 0

	/** Starts replacing the worn-out elytra with the least used one of the same kind. True if a click was made. */
	private fun tryReplaceElytra(mc: Minecraft, player: LocalPlayer): Boolean {
		if (!canSwapElytra(player)) return false
		val current = player.getItemBySlot(EquipmentSlot.CHEST)
		if (current.enchantments.keySet().any { it.`is`(Enchantments.BINDING_CURSE) }) return false

		val inventory = player.inventory
		var bestIndex = -1
		var bestLeft = settings.elytraMinDurability
		for (i in 0 until Inventory.INVENTORY_SIZE) {
			val stack = inventory.getItem(i)
			if (stack.item !== current.item || stack.enchantments.keySet().any { it.`is`(Enchantments.BINDING_CURSE) }) continue
			val left = stack.maxDamage - stack.damageValue
			if (left > bestLeft) {
				bestLeft = left
				bestIndex = i
			}
		}
		if (bestIndex < 0) {
			// Nothing to swap in: look again later instead of on every tick.
			cooldown[EquipmentSlot.CHEST] = settings.retryCooldownTicks
			return false
		}
		return putOn(mc, player, EquipmentSlot.CHEST, bestIndex)
	}

	/** Puts the piece at raw inventory index [bestIndex] into [slot]. False if another module holds the hotbar. */
	private fun putOn(mc: Minecraft, player: LocalPlayer, slot: EquipmentSlot, bestIndex: Int): Boolean {
		if (!HotbarLock.tryAcquire(this)) return false
		val current = player.getItemBySlot(slot)
		val inventory = player.inventory

		when {
			bestIndex in Slots.HOTBAR -> Slots.swapWithHotbar(mc, player, Slots.armorMenuSlot(slot), bestIndex)
			current.isEmpty && player.containerMenu.carried.isEmpty -> Slots.quickMove(mc, player, Slots.menuSlot(bestIndex))
			else -> {
				val via = spareHotbarSlot(inventory)
				detour = Detour(slot, bestIndex, via, inventory.getItem(bestIndex).copy(), inventory.getItem(via).copy())
				Slots.swapWithHotbar(mc, player, Slots.menuSlot(bestIndex), via)
				actionDelay = settings.actionDelayTicks
				return true // the lock stays held until the detour is done
			}
		}
		finishAction(slot)
		return true
	}

	private fun continueDetour(mc: Minecraft, player: LocalPlayer, detour: Detour) {
		val inventory = player.inventory
		if (detour.nextStep == 2) {
			// Only put it on if the piece really is in the hotbar now - the server may have reverted
			// step 1, or the player moved things during the pause.
			val worn = player.getItemBySlot(detour.slot)
			// An elytra is only swapped on the ground, also after a click pause.
			val grounded = !detour.piece.has(DataComponents.GLIDER) || (player.onGround() && !player.isFallFlying)
			if (grounded && ItemStack.isSameItemSameComponents(inventory.getItem(detour.via), detour.piece) &&
				worn.enchantments.keySet().none { it.`is`(Enchantments.BINDING_CURSE) }
			) {
				Slots.swapWithHotbar(mc, player, Slots.armorMenuSlot(detour.slot), detour.via)
			}
			detour.nextStep = 3
			actionDelay = settings.actionDelayTicks
			return
		}

		// Swap back only if the hotbar slot's own item is still where step 1 parked it; otherwise
		// step 1 was reverted or someone moved it, and swapping would just shuffle things around.
		if (ItemStack.matches(inventory.getItem(detour.source), detour.viaItem)) {
			Slots.swapWithHotbar(mc, player, Slots.menuSlot(detour.source), detour.via)
		}
		this.detour = null
		finishAction(detour.slot)
	}

	private fun finishAction(slot: EquipmentSlot) {
		HotbarLock.release(this)
		// The cooldown both lets the server round-trip settle and keeps a server that rejects the
		// change from being retried every single pass.
		cooldown[slot] = settings.retryCooldownTicks
		actionDelay = settings.actionDelayTicks
	}

	// Any hotbar slot works for the detour; an empty one means less shuffling, and skipping the
	// selected one leaves the item in hand untouched.
	private fun spareHotbarSlot(inventory: Inventory): Int {
		val selected = inventory.selectedSlot
		return Slots.HOTBAR.firstOrNull { it != selected && inventory.getItem(it).isEmpty }
			?: ((selected + 1) % Inventory.SELECTION_SIZE)
	}
}
