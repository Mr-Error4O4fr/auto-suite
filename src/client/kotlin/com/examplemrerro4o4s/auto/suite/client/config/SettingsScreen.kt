package com.examplemrerro4o4s.auto.suite.client.config

import com.examplemrerro4o4s.auto.suite.client.AutoSuite.MOD_ID
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.AbstractSliderButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.CycleButton
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.options.OptionsSubScreen
import net.minecraft.network.chat.Component
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * In-game editor for [SuiteConfig], built from vanilla's options widgets. Changes go straight into
 * the live config, so they apply at once; the file is written when the screen closes.
 *
 * A value outside a slider's range (set by hand in the file) is only overwritten if that slider is moved.
 *
 * It has no parent screen: it is only opened from the game, and closing it returns there. The parent is
 * declared non-null by vanilla but only handed to Gui.setScreen, where null means exactly that - so an
 * empty Java reference supplies it, which Kotlin passes on unchecked.
 */
class SettingsScreen :
	OptionsSubScreen(AtomicReference<Screen>().get(), Minecraft.getInstance().options, Component.translatable("screen.$MOD_ID.settings")) {

	private val config = ConfigManager.config

	// Text fields are applied on close: applied per keystroke, a half-typed blacklist would be in force.
	private val onSave = mutableListOf<() -> Unit>()

	override fun addOptions() {
		header("general")
		add(
			toggle("enabled", config.enabled) { config.enabled = it },
			toggle("notifications", config.notifications) { config.notifications = it },
			toggle("onlyClickWhenStill", config.onlyClickWhenStill) { config.onlyClickWhenStill = it },
			slider("stillTicksBeforeClick", 0..20, config.stillTicksBeforeClick) { config.stillTicksBeforeClick = it },
			slider("nearlyBrokenDurability", 0..50, config.nearlyBrokenDurability) { config.nearlyBrokenDurability = it },
		)

		val armor = config.armor
		header("armor")
		add(
			toggle("armor.enabled", armor.enabled) { armor.enabled = it },
			toggle("armor.considerEnchantments", armor.considerEnchantments) { armor.considerEnchantments = it },
			toggle("armor.considerDurability", armor.considerDurability) { armor.considerDurability = it },
			slider("armor.minImprovement", 0..20, (armor.minImprovement * 100).roundToInt()) { armor.minImprovement = it / 100.0 },
			toggle("armor.swapWornElytra", armor.swapWornElytra) { armor.swapWornElytra = it },
			slider("armor.elytraMinDurability", 5..200, armor.elytraMinDurability) { armor.elytraMinDurability = it },
			slider("armor.actionDelayTicks", 0..40, armor.actionDelayTicks) { armor.actionDelayTicks = it },
			slider("armor.retryCooldownTicks", 0..100, armor.retryCooldownTicks) { armor.retryCooldownTicks = it },
		)

		val eat = config.eat
		header("eat")
		add(
			toggle("eat.enabled", eat.enabled) { eat.enabled = it },
			thresholdMode(),
			slider("eat.hungerThreshold", 1..20, eat.hungerThreshold) { eat.hungerThreshold = it },
			slider("eat.lowHealthThreshold", 0..20, eat.lowHealthThreshold.roundToInt()) { eat.lowHealthThreshold = it.toFloat() },
			toggle("eat.emergencyGoldenApple", eat.emergencyGoldenApple) { eat.emergencyGoldenApple = it },
			slider("eat.emergencyHealth", 1..19, eat.emergencyHealth.roundToInt()) { eat.emergencyHealth = it.toFloat() },
			slider("eat.interruptedRetryTicks", 0..100, eat.interruptedRetryTicks) { eat.interruptedRetryTicks = it },
		)
		itemList("eat.blacklist", eat.blacklist) { eat.blacklist = it }
		itemList("eat.lastResort", eat.lastResort) { eat.lastResort = it }

		val refill = config.refill
		header("refill")
		add(
			toggle("refill.enabled", refill.enabled) { refill.enabled = it },
			toggle("refill.refillOffhand", refill.refillOffhand) { refill.refillOffhand = it },
			toggle("refill.restockWornTools", refill.restockWornTools) { refill.restockWornTools = it },
			slider("refill.confirmDelayTicks", 0..40, refill.confirmDelayTicks) { refill.confirmDelayTicks = it },
		)

		val tool = config.tool
		header("tool")
		add(
			toggle("tool.enabled", tool.enabled) { tool.enabled = it },
			toggle("tool.switchForMining", tool.switchForMining) { tool.switchForMining = it },
			toggle("tool.switchForCombat", tool.switchForCombat) { tool.switchForCombat = it },
			toggle("tool.axeAsFallbackWeapon", tool.axeAsFallbackWeapon) { tool.axeAsFallbackWeapon = it },
			slider("tool.restoreDelayTicks", 0..40, tool.restoreDelayTicks) { tool.restoreDelayTicks = it },
		)
	}

	override fun removed() {
		onSave.forEach { it() }
		ConfigManager.save()
		super.removed()
	}

	private fun name(key: String): Component = Component.translatable("option.$MOD_ID.$key")

	private fun <T : AbstractWidget> T.explained(key: String): T {
		setTooltip(Tooltip.create(Component.translatable("option.$MOD_ID.$key.tooltip")))
		return this
	}

	private fun header(key: String) {
		list?.addHeader(Component.translatable("screen.$MOD_ID.section.$key"))
	}

	/** Two widgets per row. */
	private fun add(vararg widgets: AbstractWidget) {
		list?.addSmall(widgets.toList())
	}

	private fun toggle(key: String, value: Boolean, set: (Boolean) -> Unit): AbstractWidget =
		CycleButton.onOffBuilder(value).create(0, 0, WIDTH, HEIGHT, name(key)) { _, new -> set(new) }.explained(key)

	private fun thresholdMode(): AbstractWidget {
		val eat = config.eat
		return CycleButton.builder(
			{ mode: ThresholdMode -> Component.translatable("option.$MOD_ID.eat.thresholdMode.${mode.name.lowercase()}") },
			eat.thresholdMode ?: ThresholdMode.AUTO_DETECT,
		)
			.withValues(ThresholdMode.entries)
			.create(0, 0, WIDTH, HEIGHT, name("eat.thresholdMode")) { _, new -> eat.thresholdMode = new }
			.explained("eat.thresholdMode")
	}

	private fun slider(key: String, range: IntRange, value: Int, set: (Int) -> Unit): AbstractWidget =
		IntSlider(name(key), range, value, set).explained(key)

	/** A full-width text field holding item ids separated by commas, with its own heading. */
	private fun itemList(key: String, value: List<String>, set: (List<String>) -> Unit) {
		list?.addHeader(name(key))
		val box = EditBox(font, 0, 0, FULL_WIDTH, HEIGHT, name(key))
		box.setMaxLength(MAX_LIST_LENGTH)
		box.setValue(value.joinToString(", "))
		// setValue leaves the cursor at the end; the list should start with its first entry.
		box.moveCursorToStart(false)
		// The box cuts off what is longer than it allows, so an untouched one is never written back.
		val initial = box.value
		onSave += {
			if (box.value != initial)
			set(box.value.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.map { if (':' in it) it else "minecraft:$it" })
		}
		list?.addBig(box.explained(key))
	}

	private class IntSlider(
		private val label: Component,
		private val range: IntRange,
		initial: Int,
		private val set: (Int) -> Unit,
	) : AbstractSliderButton(0, 0, WIDTH, HEIGHT, label, fraction(initial, range)) {
		private var shown = initial

		init {
			updateMessage()
		}

		override fun updateMessage() {
			setMessage(Component.empty().append(label).append(": $shown"))
		}

		override fun applyValue() {
			shown = range.first + (value * (range.last - range.first)).roundToInt()
			set(shown)
		}

		private companion object {
			fun fraction(value: Int, range: IntRange): Double =
				((value - range.first).toDouble() / (range.last - range.first)).coerceIn(0.0, 1.0)
		}
	}

	private companion object {
		const val WIDTH = 150
		const val FULL_WIDTH = 310
		const val HEIGHT = 20
		const val MAX_LIST_LENGTH = 4000
	}
}
