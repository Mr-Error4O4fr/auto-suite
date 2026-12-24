package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import com.examplemrerro4o4s.auto.suite.client.config.ConfigManager
import com.examplemrerro4o4s.auto.suite.client.config.ToolSettings
import com.examplemrerro4o4s.auto.suite.client.core.HotbarLock
import com.examplemrerro4o4s.auto.suite.client.core.InventoryWatch
import com.examplemrerro4o4s.auto.suite.client.core.Module
import com.examplemrerro4o4s.auto.suite.client.core.Slots
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.phys.EntityHitResult

/**
 * Switches to the best tool while mining and the best sword while fighting (see [ToolSelector]),
 * then back to the original slot. Mining/attack events come from
 * [com.examplemrerro4o4s.auto.suite.client.mixin.MultiPlayerGameModeMixin], since the loaders have
 * no start/stop-mining or pre-attack event.
 *
 * Switching back is deliberately delayed a few ticks after the last action. Otherwise back-to-back
 * actions (strip mining, a flurry of hits, Baritone chaining block breaks) flicker the hotbar, and
 * an immediate restore was seen breaking Baritone's `assumeExternalAutoTool` mode: changing the held
 * item cancels vanilla's in-progress mining, racing Baritone's next block start.
 *
 * Knows nothing about Baritone or any other mod: it only tracks the slot it last selected itself.
 * If the hotbar no longer matches that when the restore fires, something else (Baritone, the player
 * scrolling, another mod) took over the slot, and the restore is skipped instead of fighting it.
 *
 * The sword switch is proactive - as soon as the crosshair is on an entity, not at the swing:
 * ATTACK_DAMAGE is only recalculated once per entity tick and that can't be forced safely from the
 * client, so switching early gives it at least one full tick to catch up before the hit lands.
 *
 * An axe standing in for a missing sword is only drawn at the swing: drawn on aim it would take the
 * wheat out of the hand of someone about to feed a cow. The first hit still counts with the old damage.
 */
object AutoTool : Module("tool") {
	override val settings: ToolSettings
		get() = ConfigManager.config.tool

	override val atTickStart: Boolean
		get() = true

	private var isMining = false
	private var isTargetingEntity = false
	private var originalSlot = -1
	private var lastSwitchedSlot = -1
	private var restoreCountdown = -1

	// True while the current session was started by an axe standing in for a sword (see onAttack).
	private var usingFallbackAxe = false

	// Best sword in the hotbar, reused until the inventory changes - otherwise every sword would be
	// re-rated on every tick the crosshair rests on a mob.
	private var weaponSlot: Int? = null
	private val weaponWatch = InventoryWatch()

	private val inSession: Boolean
		get() = isMining || isTargetingEntity || restoreCountdown >= 0

	override fun reset() {
		isMining = false
		isTargetingEntity = false
		originalSlot = -1
		lastSwitchedSlot = -1
		restoreCountdown = -1
		usingFallbackAxe = false
		weaponSlot = null
		weaponWatch.reset()
		HotbarLock.release(this)
	}

	// ---- Events (from MultiPlayerGameModeMixin) -------------------------------------------------

	/** A new block starts breaking. */
	@JvmStatic
	fun onStartDestroyBlock(pos: BlockPos) {
		AutoSuite.guarded(this) {
			val mc = Minecraft.getInstance()
			val player = mc.player ?: return
			val level = mc.level ?: return
			if (!active || !settings.switchForMining || !isSurvivalLike(mc)) return

			// Mid-session, the player's real choice is the slot captured when the session started.
			val manualSlot = if (inSession) originalSlot else player.inventory.selectedSlot
			val best = ToolSelector.bestToolSlot(level.getBlockState(pos), player, manualSlot, ConfigManager.config.nearlyBrokenDurability) ?: return
			if (!switchTo(mc, player, best)) return
			isMining = true
			usingFallbackAxe = false
		}
	}

	/** Mining stopped - the block broke or breaking was aborted. */
	@JvmStatic
	fun onStopDestroyBlock() {
		AutoSuite.guarded(this) {
			if (!isMining) return
			isMining = false
			if (restoreCountdown < 0) restoreCountdown = settings.restoreDelayTicks
		}
	}

	/** About to hit an entity (fired for real clicks and for mods like Baritone alike). */
	@JvmStatic
	fun onAttack() {
		AutoSuite.guarded(this) {
			val mc = Minecraft.getInstance()
			val player = mc.player ?: return
			if (!active || !settings.switchForCombat || !isSurvivalLike(mc)) return

			val sword = bestWeapon(player)
			val best = sword ?: fallbackAxe(player) ?: return
			if (!switchTo(mc, player, best)) return
			usingFallbackAxe = sword == null
			// Mirrors checkAttackTarget, in case the attack fires before this tick's check ran.
			isTargetingEntity = true
			// A single attack has no "stop" event, so arm the restore now - unless mining is still in
			// progress, whose own stop event then takes care of it.
			if (!isMining) restoreCountdown = settings.restoreDelayTicks
		}
	}

	// ---- Tick -----------------------------------------------------------------------------------

	override fun tick(mc: Minecraft, player: LocalPlayer) {
		checkAttackTarget(mc, player)
		performDelayedRestore(mc, player)
		if (inSession) HotbarLock.tryAcquire(this) // keep a long mining/combat session's hold alive
	}

	private fun checkAttackTarget(mc: Minecraft, player: LocalPlayer) {
		if (active && settings.switchForCombat && isSurvivalLike(mc) && mc.hitResult is EntityHitResult) {
			// An axe that was drawn for a hit stays while the target stays in the crosshair.
			val best = bestWeapon(player) ?: if (isTargetingEntity) keptAxe(player) else null
			if (best != null && switchTo(mc, player, best)) {
				isTargetingEntity = true
				return
			}
		}
		// Just stopped aiming at an entity: arm the restore, unless mining owns it.
		if (isTargetingEntity && !isMining && restoreCountdown < 0) restoreCountdown = settings.restoreDelayTicks
		isTargetingEntity = false
	}

	private fun performDelayedRestore(mc: Minecraft, player: LocalPlayer) {
		if (restoreCountdown < 0) return
		if (restoreCountdown > 0) {
			restoreCountdown--
			return
		}
		restoreCountdown = -1
		usingFallbackAxe = false
		HotbarLock.release(this)

		val inventory = player.inventory
		// Something else took the slot over since we last set it - leave it alone.
		if (originalSlot < 0 || inventory.selectedSlot != lastSwitchedSlot) return
		Slots.select(mc, player, originalSlot)
	}

	/** [ToolSelector.bestFallbackAxeSlot], if that option is on. Only asked for on a hit. */
	private fun fallbackAxe(player: LocalPlayer): Int? {
		if (!settings.axeAsFallbackWeapon) return null
		return keptAxe(player) ?: ToolSelector.bestFallbackAxeSlot(player, ConfigManager.config.nearlyBrokenDurability)
	}

	/**
	 * The axe drawn earlier in this session, as long as it is still in hand and not nearly broken - not
	 * once the player has scrolled away or it has worn down.
	 */
	private fun keptAxe(player: LocalPlayer): Int? {
		if (!usingFallbackAxe || player.inventory.selectedSlot != lastSwitchedSlot) return null
		val stack = player.inventory.getItem(lastSwitchedSlot)
		return lastSwitchedSlot.takeIf { ToolSelector.isUsableAxe(stack, ConfigManager.config.nearlyBrokenDurability) }
	}

	/**
	 * Ends a running session at once and gives the hotbar back, for something more urgent than the
	 * fight (see [AutoEat]). Not while mining: switching back would cancel the block being broken.
	 */
	fun yieldHotbar(mc: Minecraft, player: LocalPlayer) {
		if (isMining || !inSession) return
		isTargetingEntity = false
		restoreCountdown = 0
		performDelayedRestore(mc, player)
	}

	/** [ToolSelector.bestWeaponSlot], re-rated only once the inventory changed. */
	private fun bestWeapon(player: LocalPlayer): Int? {
		val inventory = player.inventory
		if (weaponWatch.hasChanged(inventory)) {
			weaponSlot = ToolSelector.bestWeaponSlot(player, ConfigManager.config.nearlyBrokenDurability)
			weaponWatch.markSeen(inventory)
		}
		return weaponSlot
	}

	/**
	 * Selects [slot], starting a session if none is running. Returns false - changing nothing - if
	 * another module holds the hotbar.
	 */
	private fun switchTo(mc: Minecraft, player: LocalPlayer, slot: Int): Boolean {
		val freshSession = !inSession
		if (!HotbarLock.tryAcquire(this)) return false
		// Only a fresh session captures the original slot: retargeting mid-mine, aiming at the same
		// mob for several ticks or a follow-up hit must not overwrite it with a slot we picked.
		if (freshSession) originalSlot = player.inventory.selectedSlot
		restoreCountdown = -1
		Slots.select(mc, player, slot)
		lastSwitchedSlot = slot
		return true
	}
}
