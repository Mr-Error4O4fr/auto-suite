package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.mixin.MultiPlayerGameModeAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.InventoryMenu

/**
 * Slot numbering and the only ways modules ever move items: [swapWithHotbar], [quickMove] and
 * [select]. All are plain vanilla actions the server validates, so nothing here can desync or dupe.
 */
object Slots {
	/** Raw player-inventory indices of the hotbar (0-8)... */
	val HOTBAR: IntRange = 0 until Inventory.SELECTION_SIZE

	/** ...and of the main inventory above it (9-35). */
	val STORAGE: IntRange = Inventory.SELECTION_SIZE until Inventory.INVENTORY_SIZE

	/** Raw player-inventory index of the offhand. SWAP accepts it as its target just like a hotbar slot. */
	const val OFFHAND: Int = Inventory.SLOT_OFFHAND

	/** The slots an item is used from: the hotbar and the offhand. */
	val HANDS: List<Int> = HOTBAR + OFFHAND

	// InventoryMenu adds its four armor slots in this order, starting at ARMOR_SLOT_START (checked
	// against its constructor); ArmorSlot itself doesn't expose which EquipmentSlot it shows.
	private val ARMOR_MENU_ORDER = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)

	// Hand slots our own clicks changed since Auto Refill last looked, so it can tell e.g. an armor
	// piece leaving the hotbar because it was put on apart from a stack really being used up.
	// Indexed by raw inventory index; only the entries for [HANDS] are ever read.
	private val ownChanges = BooleanArray(OFFHAND + 1)

	/** True - once - if one of our own clicks changed [handSlot] (see [HANDS]) since the last call. */
	fun consumeOwnChange(handSlot: Int): Boolean {
		val changed = ownChanges[handSlot]
		ownChanges[handSlot] = false
		return changed
	}

	/** [InventoryMenu] slot index of a raw inventory index: the hotbar sits at the bottom of the menu (36-44), the offhand after it (45), the rest keeps its number. */
	fun menuSlot(rawIndex: Int): Int = when (rawIndex) {
		in HOTBAR -> InventoryMenu.USE_ROW_SLOT_START + rawIndex
		OFFHAND -> InventoryMenu.SHIELD_SLOT
		else -> rawIndex
	}

	/** [InventoryMenu] slot index (5-8) showing what's worn in [slot]. */
	fun armorMenuSlot(slot: EquipmentSlot): Int =
		InventoryMenu.ARMOR_SLOT_START + ARMOR_MENU_ORDER.indexOf(slot)

	/** False while some other container (chest, furnace, ...) is open - those number their slots differently. */
	fun ownMenuActive(player: LocalPlayer): Boolean =
		player.containerMenu === player.inventoryMenu

	/**
	 * Exchanges the item in [menuSlot] with [handSlot]: one SWAP click, exactly like hovering a slot
	 * and pressing a number key (or the offhand key). SWAP can only ever exchange *with a hand slot*
	 * (vanilla only accepts 0-8 or 40 as the key), so two other slots need a detour.
	 */
	fun swapWithHotbar(mc: Minecraft, player: LocalPlayer, menuSlot: Int, handSlot: Int) {
		mc.gameMode?.handleContainerInput(player.inventoryMenu.containerId, menuSlot, handSlot, ContainerInput.SWAP, player)
		ownChanges[handSlot] = true
		val menuHotbarSlot = menuSlot - InventoryMenu.USE_ROW_SLOT_START
		if (menuHotbarSlot in HOTBAR) ownChanges[menuHotbarSlot] = true
		if (menuSlot == InventoryMenu.SHIELD_SLOT) ownChanges[OFFHAND] = true
	}

	/**
	 * Shift-click on [menuSlot]. With nothing worn in the matching slot, vanilla sends an armor piece
	 * straight there (checked against InventoryMenu.quickMoveStack) - one click, no hotbar involved.
	 */
	fun quickMove(mc: Minecraft, player: LocalPlayer, menuSlot: Int) {
		mc.gameMode?.handleContainerInput(player.inventoryMenu.containerId, menuSlot, 0, ContainerInput.QUICK_MOVE, player)
		ownChanges.fill(true) // where a shift-click lands isn't known up front
	}

	/**
	 * Selects [hotbarSlot] and tells the server right away instead of on the next game-mode tick, so
	 * an action fired in the same tick already uses the new item. Without that, e.g. an instant
	 * block break with a just-selected tool reaches the server before the slot change and is
	 * rejected as "too fast" for the old tool.
	 */
	fun select(mc: Minecraft, player: LocalPlayer, hotbarSlot: Int) {
		if (player.inventory.selectedSlot == hotbarSlot) return
		player.inventory.selectedSlot = hotbarSlot
		(mc.gameMode as? MultiPlayerGameModeAccessor)?.autosuiteSyncCarriedItem()
	}
}
