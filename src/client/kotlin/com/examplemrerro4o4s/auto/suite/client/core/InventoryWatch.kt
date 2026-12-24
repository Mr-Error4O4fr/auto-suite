package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.SuiteConfig
import net.minecraft.world.entity.player.Inventory

/**
 * Tells a module whether the inventory is worth looking at again, so a scan only happens after
 * something actually changed instead of on every tick.
 *
 * Driven by [Inventory.getTimesChanged], which vanilla bumps on every slot change - each click and
 * each server slot update included. The one exception is the server putting items back into the
 * inventory (Inventory.placeItemBackInInventory, e.g. when closing a crafting grid), which the
 * client applies without counting it; [REFRESH_TICKS] bounds how long that can go unnoticed. A
 * config reload counts as a change too, since it can change what a module is looking for.
 */
class InventoryWatch {
	private var seenStamp = -1
	private var seenConfig: SuiteConfig? = null
	private var seenAtTick = 0L

	/** True if the inventory may have changed since the last [markSeen]. */
	fun hasChanged(inventory: Inventory): Boolean =
		inventory.timesChanged != seenStamp || ConfigManager.config !== seenConfig ||
			AutoSuite.ticks - seenAtTick >= REFRESH_TICKS

	fun markSeen(inventory: Inventory) {
		seenStamp = inventory.timesChanged
		seenConfig = ConfigManager.config
		seenAtTick = AutoSuite.ticks
	}

	/** Forgets what was seen, so the next [hasChanged] is true. */
	fun reset() {
		seenStamp = -1
		seenConfig = null
	}

	private companion object {
		const val REFRESH_TICKS = 20L // 1s at 20 TPS
	}
}
