package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer

/**
 * Tracks whether the player has let go - the only situation in which a real player can be clicking
 * around in their inventory, since an open inventory screen releases every key in vanilla. Sliding
 * or falling on is fine: that happens with an open inventory too.
 * Some servers' anti-cheat reverts inventory clicks made while walking; with
 * [com.examplemrerro4o4s.auto.suite.client.config.SuiteConfig.onlyClickWhenStill] on, every module
 * that clicks in the inventory waits for [clicksAllowed] instead. Plain hotbar slot changes aren't
 * clicks and are never held back.
 */
object Stillness {
	private var stillTicks = 0

	/** Called at the end of every client tick by [com.examplemrerro4o4s.auto.suite.client.AutoSuite]. */
	fun tick(mc: Minecraft, player: LocalPlayer) {
		stillTicks = if (isStillNow(mc, player)) stillTicks + 1 else 0
	}

	fun reset() {
		stillTicks = 0
	}

	/** Inventory clicks may happen right now: always, unless the option is on and the player isn't settled yet. */
	fun clicksAllowed(): Boolean {
		val config = ConfigManager.config
		return !config.onlyClickWhenStill || stillTicks >= config.stillTicksBeforeClick
	}

	private fun isStillNow(mc: Minecraft, player: LocalPlayer): Boolean {
		// All things vanilla stops the moment a screen opens.
		val keys = player.input.keyPresses
		if (keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump() || keys.shift()) return false
		return !player.isSprinting && !player.isUsingItem && mc.gameMode?.isDestroying != true
	}
}
