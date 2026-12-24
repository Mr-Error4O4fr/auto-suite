package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.ModuleSettings
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.Component
import net.minecraft.world.level.GameType

/**
 * One automation feature. [AutoSuite] ticks every module once per client tick (in
 * [AutoSuite.MODULES] order) and resets all of them whenever the player instance changes - join,
 * respawn, dimension or server change - so a module never acts on slot indices from a stale player.
 *
 * [tick] also runs while the module is switched off, so a module can finish or undo something it
 * already started (e.g. Auto Eat putting swapped-in food back). Check [active] before starting
 * anything new.
 */
abstract class Module(
	/** Short id, used for the config section name, keybind, command and translation keys. */
	val id: String,
) {
	/** This module's section of the live config. */
	abstract val settings: ModuleSettings

	/** Both the master switch and this module's own switch are on. */
	val active: Boolean
		get() = ConfigManager.config.enabled && settings.enabled

	val displayName: Component
		get() = Component.translatable("module.${AutoSuite.MOD_ID}.$id")

	/**
	 * True for modules that change the selected slot or hold a key: they run at the start of a client
	 * tick, right before vanilla handles the keys - the window in which vanilla sends those packets
	 * itself. Sent after a tick they arrive out of order (Grim: Post). Modules that only click in the
	 * inventory run at the end of the tick, so they react to what the player just did in that tick.
	 */
	open val atTickStart: Boolean
		get() = false

	/** Ticks left before a module that threw an exception gets to run again. Managed by [AutoSuite.guarded]. */
	var pausedTicks = 0

	abstract fun tick(mc: Minecraft, player: LocalPlayer)

	/** Drops all per-player state and gives back anything held (hotbar lock, pressed keys). */
	abstract fun reset()

	/** Every module stays passive in Creative and Spectator. */
	protected fun isSurvivalLike(mc: Minecraft): Boolean {
		val mode = mc.gameMode?.playerMode ?: return true
		return mode != GameType.CREATIVE && mode != GameType.SPECTATOR
	}
}
