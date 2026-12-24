package com.examplemrerro4o4s.auto.suite.client

import com.examplemrerro4o4s.auto.suite.client.AutoSuite.MOD_ID
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.SettingsScreen
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.brigadier.Command
import com.mojang.brigadier.builder.LiteralArgumentBuilder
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

	private val switches: List<Switch> by lazy {
		listOf(
			Switch("all", Component.translatable("module.$MOD_ID.suite"), { ConfigManager.config.enabled }, { ConfigManager.config.enabled = it }),
			Switch("still", Component.translatable("option.$MOD_ID.still"), { ConfigManager.config.onlyClickWhenStill }, { ConfigManager.config.onlyClickWhenStill = it }),
		) + AutoSuite.MODULES.map { module ->
			Switch(module.id, module.displayName, { module.settings.enabled }, { module.settings.enabled = it })
		}
	}
	private val keys = mutableListOf<Pair<KeyMapping, Switch>>()
	private var settingsKey: KeyMapping? = null

	// Set by the command: the chat closes itself after it, which would close a screen opened right away.
	private var settingsRequested = false

	/** Creates every keybind in [category], for the loader's entrypoint to register. Call once. */
	fun createKeys(category: KeyMapping.Category): List<KeyMapping> {
		for (switch in switches) keys += key("toggle_${switch.id}", category) to switch
		val settings = key("open_settings", category)
		settingsKey = settings
		return keys.map { it.first } + settings
	}

	private fun key(name: String, category: KeyMapping.Category) =
		KeyMapping("key.$MOD_ID.$name", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.value, category)

	/** Called once per client tick by [AutoSuite]. */
	fun tick() {
		while (settingsKey?.consumeClick() == true) settingsRequested = true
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

	/**
	 * The `/autosuite` client command. Each loader has its own command source type [S], so the
	 * entrypoint says how to answer through it.
	 */
	fun <S> command(feedback: (S, Component) -> Unit, error: (S, Component) -> Unit): LiteralArgumentBuilder<S> {
		fun literal(name: String) = LiteralArgumentBuilder.literal<S>(name)

		val root = literal("autosuite").executes {
			feedback(it.source, status())
			Command.SINGLE_SUCCESS
		}
		root.then(literal("reload").executes {
			if (ConfigManager.load()) {
				feedback(it.source, Component.translatable("message.$MOD_ID.reloaded"))
			} else {
				error(it.source, Component.translatable("message.$MOD_ID.reload_failed"))
			}
			Command.SINGLE_SUCCESS
		})
		root.then(literal("config").executes {
			settingsRequested = true
			Command.SINGLE_SUCCESS
		})
		for (switch in switches) {
			root.then(literal(switch.id).executes {
				feedback(it.source, flip(switch))
				Command.SINGLE_SUCCESS
			})
		}
		return root
	}
}
