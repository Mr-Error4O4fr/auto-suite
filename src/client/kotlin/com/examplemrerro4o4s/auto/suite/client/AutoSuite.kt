package com.examplemrerro4o4s.auto.suite.client

import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.core.HotbarLock
import com.examplemrerro4o4s.auto.suite.client.core.Module
import com.examplemrerro4o4s.auto.suite.client.core.Stillness
import com.examplemrerro4o4s.auto.suite.client.modules.AutoArmor
import com.examplemrerro4o4s.auto.suite.client.modules.AutoEat
import com.examplemrerro4o4s.auto.suite.client.modules.AutoRefill
import com.examplemrerro4o4s.auto.suite.client.modules.AutoTool
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.resources.Identifier
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * Client entrypoint. Owns the one tick loop every module runs in, and keeps a bug in one module
 * from crashing the game or stalling the others.
 */
object AutoSuite : ClientModInitializer {
	const val MOD_ID: String = "mrerro4o4s-auto-suite"

	val LOGGER: Logger = LoggerFactory.getLogger(MOD_ID)

	/**
	 * Every module, in tick order (see [Module.atTickStart] for the two halves of a tick). Adding one: write a [Module] object, give it a settings section
	 * in [com.examplemrerro4o4s.auto.suite.client.config.SuiteConfig], list it here, and add its
	 * `module.*` and `key.*.toggle_*` names to the lang files. Keybind and command come for free.
	 */
	val MODULES: List<Module> = listOf(AutoTool, AutoEat, AutoRefill, AutoArmor)

	// A module that threw sits out this long (after a reset) instead of failing - and logging - every tick.
	private const val ERROR_PAUSE_TICKS = 100

	private var trackedPlayer: LocalPlayer? = null

	/** Client ticks since startup - a clock for things that only need doing every so often. */
	var ticks = 0L
		private set

	override fun onInitializeClient() {
		ConfigManager.load()
		Controls.register()
		ClientTickEvents.START_CLIENT_TICK.register(::startTick)
		ClientTickEvents.END_CLIENT_TICK.register(::endTick)
		LOGGER.info("Auto Suite initialized with {} modules", MODULES.size)
	}

	fun id(path: String): Identifier = Identifier.fromNamespaceAndPath(MOD_ID, path)

	private fun startTick(mc: Minecraft) {
		val player = currentPlayer(mc) ?: return
		tickModules(mc, player, atStart = true)
	}

	private fun endTick(mc: Minecraft) {
		ticks++
		Controls.tick()
		HotbarLock.tick()

		val player = currentPlayer(mc) ?: return
		// At the end of the tick, when the server has just been told what's pressed: clicks made from
		// here until the end of the next tick are judged against exactly this.
		Stillness.tick(mc, player)
		tickModules(mc, player, atStart = false)
	}

	/** The player to act on, or null outside a world. Resets every module when it changes. */
	private fun currentPlayer(mc: Minecraft): LocalPlayer? {
		val player = mc.player
		if (player == null || mc.level == null) {
			if (trackedPlayer != null) resetAll()
			return null
		}
		// New player instance (join, respawn, dimension or server change): any slot index or session
		// state remembered for the old one means nothing anymore.
		if (player !== trackedPlayer) {
			resetAll()
			trackedPlayer = player
		}
		return player
	}

	private fun tickModules(mc: Minecraft, player: LocalPlayer, atStart: Boolean) {
		for (module in MODULES) {
			if (module.atTickStart != atStart) continue
			if (module.pausedTicks > 0) {
				module.pausedTicks--
				continue
			}
			guarded(module) { module.tick(mc, player) }
		}
	}

	/**
	 * Runs [action] on behalf of [module], unless the module is paused after an earlier error. An
	 * exception never reaches Minecraft: it's logged, the module is reset and paused for a few seconds.
	 */
	inline fun guarded(module: Module, action: () -> Unit) {
		if (module.pausedTicks > 0) return
		try {
			action()
		} catch (e: Exception) {
			onModuleError(module, e)
		}
	}

	fun onModuleError(module: Module, e: Exception) {
		LOGGER.error("Module '{}' failed - resetting it and pausing it for {} ticks", module.id, ERROR_PAUSE_TICKS, e)
		module.pausedTicks = ERROR_PAUSE_TICKS
		safeReset(module)
	}

	private fun resetAll() {
		trackedPlayer = null
		Stillness.reset()
		MODULES.forEach(::safeReset)
	}

	private fun safeReset(module: Module) {
		try {
			module.reset()
		} catch (e: Exception) {
			LOGGER.error("Module '{}' failed to reset", module.id, e)
		}
	}
}
