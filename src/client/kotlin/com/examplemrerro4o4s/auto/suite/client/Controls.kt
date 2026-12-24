package com.examplemrerro4o4s.auto.suite.client

import com.examplemrerro4o4s.auto.suite.client.AutoSuite.MOD_ID
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.SettingsScreen
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.brigadier.Command
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.ChatFormatting
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * Every on/off switch gets a keybind (all unbound by default) and a client command:
 *
 * - `/autosuite` - show what's on and off
 * - `/autosuite reload` - re-read the config file after editing it
 * - `/autosuite config` - open the [SettingsScreen], same as its keybind
 * - `/autosuite <switch>` - flip one switch, same as its keybind: `all`, `still`, or a module id
 */
object Controls {
	/** One flippable config flag. [id] names its keybind (`toggle_<id>`) and command (`/autosuite <id>`). */
	private class Switch(val id: String, val name: Component, val get: () -> Boolean, val set: (Boolean) -> Unit)

	private val switches = mutableListOf<Switch>()
	private val keys = mutableListOf<Pair<KeyMapping, Switch>>()
	private lateinit var settingsKey: KeyMapping

	// Set by the command: the chat closes itself after it, which would close a screen opened right away.
	private var settingsRequested = false

	fun register() {
		switches += Switch("all", Component.translatable("module.$MOD_ID.suite"), { ConfigManager.config.enabled }, { ConfigManager.config.enabled = it })
		switches += Switch("still", Component.translatable("option.$MOD_ID.still"), { ConfigManager.config.onlyClickWhenStill }, { ConfigManager.config.onlyClickWhenStill = it })
		for (module in AutoSuite.MODULES) {
			switches += Switch(module.id, module.displayName, { module.settings.enabled }, { module.settings.enabled = it })
		}

		val category = KeyMapping.Category.register(AutoSuite.id("main"))
		for (switch in switches) {
			val key = KeyMapping("key.$MOD_ID.toggle_${switch.id}", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.value, category)
			keys += KeyMappingHelper.registerKeyMapping(key) to switch
		}
		settingsKey = KeyMappingHelper.registerKeyMapping(
			KeyMapping("key.$MOD_ID.open_settings", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.value, category),
		)

		ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ -> dispatcher.register(command()) }
	}

	/** Called once per client tick by [AutoSuite]. */
	fun tick() {
		while (settingsKey.consumeClick()) settingsRequested = true
		if (settingsRequested) {
			settingsRequested = false
			Minecraft.getInstance().gui.setScreen(SettingsScreen())
		}
		for ((key, switch) in keys) {
			while (key.consumeClick()) {
				val message = flip(switch)
				if (ConfigManager.config.notifications) Minecraft.getInstance().gui.hud.setOverlayMessage(message, false)
			}
		}
	}

	private fun flip(switch: Switch): Component {
		switch.set(!switch.get())
		ConfigManager.save()
		return stateLine(switch)
	}

	private fun stateLine(switch: Switch): Component {
		val enabled = switch.get()
		return Component.translatable("message.$MOD_ID.${if (enabled) "enabled" else "disabled"}", switch.name)
			.withStyle(if (enabled) ChatFormatting.GREEN else ChatFormatting.RED)
	}

	private fun status(): Component {
		val text = Component.empty()
		switches.forEachIndexed { i, switch ->
			if (i > 0) text.append("\n")
			text.append(stateLine(switch))
		}
		return text
	}

	private fun command(): LiteralArgumentBuilder<FabricClientCommandSource> {
		val root = literal("autosuite").executes {
			it.source.sendFeedback(status())
			Command.SINGLE_SUCCESS
		}
		root.then(literal("reload").executes {
			if (ConfigManager.load()) {
				it.source.sendFeedback(Component.translatable("message.$MOD_ID.reloaded"))
			} else {
				it.source.sendError(Component.translatable("message.$MOD_ID.reload_failed"))
			}
			Command.SINGLE_SUCCESS
		})
		root.then(literal("config").executes {
			settingsRequested = true
			Command.SINGLE_SUCCESS
		})
		for (switch in switches) {
			root.then(literal(switch.id).executes {
				it.source.sendFeedback(flip(switch))
				Command.SINGLE_SUCCESS
			})
		}
		return root
	}
}
