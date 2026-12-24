package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.core.AttributeAccumulator
import com.examplemrerro4o4s.auto.suite.client.core.ItemStats
import com.examplemrerro4o4s.auto.suite.client.core.Slots
import net.minecraft.tags.ItemTags
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ShearsItem
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.block.state.BlockState

/**
 * Picks the hotbar slot for [AutoTool], relying only on vanilla tool mechanics
 * (`isCorrectToolForDrops`, `getDestroySpeed`, attribute modifiers, item tags) - so tools and
 * swords from other mods are recognized without any block or tool tables.
 */
object ToolSelector {
	/**
	 * Best tool for breaking [state]. Among correct tools: Shears > Fortune > mining speed (Fortune
	 * beats raw speed since it changes the yield, not just the time). One exception: Fortune never
	 * displaces a Silk Touch tool the player had selected themselves ([manualSlot]) - that's read as
	 * a deliberate choice to keep the block intact.
	 *
	 * Without any correct tool, falls back to a slot that won't lose durability (non-tool or empty hand).
	 */
	fun bestToolSlot(state: BlockState, player: Player, manualSlot: Int, nearlyBroken: Int): Int? {
		val inventory = player.inventory
		var bestSlot: Int? = null
		var bestSpeed = 0f
		var bestIsShears = false
		var bestHasFortune = false
		var bestIsProtectedSilkTouch = false

		for (slot in Slots.HOTBAR) {
			val stack = inventory.getItem(slot)
			if (stack.isEmpty || !stack.isCorrectToolForDrops(state) || ItemStats.isNearlyBroken(stack, nearlyBroken)) continue

			val isShears = stack.item is ShearsItem
			val hasFortune = ItemStats.hasEnchantment(stack, Enchantments.FORTUNE)
			val isProtectedSilkTouch = slot == manualSlot && ItemStats.hasEnchantment(stack, Enchantments.SILK_TOUCH)
			val speed = effectiveDestroySpeed(stack, state, player)

			val isBetter = when {
				bestSlot == null -> true
				isShears != bestIsShears -> isShears
				isShears -> speed > bestSpeed
				// A Fortune tool never displaces the manually selected Silk Touch tool...
				hasFortune && bestIsProtectedSilkTouch -> false
				// ...but that Silk Touch tool does reclaim priority from Fortune.
				isProtectedSilkTouch && bestHasFortune -> true
				hasFortune != bestHasFortune -> hasFortune
				else -> speed > bestSpeed
			}
			if (isBetter) {
				bestSlot = slot
				bestSpeed = speed
				bestIsShears = isShears
				bestHasFortune = hasFortune
				bestIsProtectedSilkTouch = isProtectedSilkTouch
			}
		}

		return bestSlot ?: Slots.HOTBAR.firstOrNull { inventory.getItem(it).maxDamage == 0 }
	}

	/**
	 * Best sword for an attack: highest effective attack damage (base damage plus its own
	 * enchantments, e.g. Sharpness). Uses the `#minecraft:swords` tag, so modded swords count too.
	 */
	fun bestWeaponSlot(player: Player, nearlyBroken: Int): Int? =
		bestHitterSlot(player, ItemTags.SWORDS, nearlyBroken)

	/**
	 * Best axe (`#minecraft:axes`) to hit with when there is no sword - null if the player already holds
	 * another kind of weapon (mace, trident, spear), which an axe should not replace.
	 */
	fun bestFallbackAxeSlot(player: Player, nearlyBroken: Int): Int? {
		val held = player.inventory.getItem(player.inventory.selectedSlot).typeHolder()
		if (held.`is`(ItemTags.MACE_ENCHANTABLE) || held.`is`(ItemTags.TRIDENT_ENCHANTABLE) || held.`is`(ItemTags.SPEARS)) return null
		return bestHitterSlot(player, ItemTags.AXES, nearlyBroken)
	}

	fun isUsableAxe(stack: ItemStack, nearlyBroken: Int): Boolean =
		!stack.isEmpty && stack.typeHolder().`is`(ItemTags.AXES) && !ItemStats.isNearlyBroken(stack, nearlyBroken)

	private fun bestHitterSlot(player: Player, tag: TagKey<Item>, nearlyBroken: Int): Int? {
		val inventory = player.inventory
		var bestSlot: Int? = null
		var bestDamage = -1.0
		for (slot in Slots.HOTBAR) {
			val stack = inventory.getItem(slot)
			if (stack.isEmpty || !stack.typeHolder().`is`(tag) || ItemStats.isNearlyBroken(stack, nearlyBroken)) continue
			val damage = effectiveAttackDamage(stack, player)
			if (damage > bestDamage) {
				bestSlot = slot
				bestDamage = damage
			}
		}
		return bestSlot
	}

	/**
	 * Base tool speed plus this stack's own mining-efficiency enchantment bonus, so an Efficiency
	 * iron pickaxe can correctly beat a plain diamond one. The player's live attribute isn't used: it
	 * only reflects the held item and doesn't refresh on a mere slot change. Player-wide factors
	 * (Haste, Mining Fatigue, being underwater) are left out - they scale every candidate equally.
	 */
	private fun effectiveDestroySpeed(stack: ItemStack, state: BlockState, player: Player): Float {
		val baseSpeed = stack.getDestroySpeed(state)
		if (baseSpeed <= 1f) return baseSpeed
		val efficiency = AttributeAccumulator(Attributes.MINING_EFFICIENCY)
		EnchantmentHelper.forEachModifier(stack, EquipmentSlot.MAINHAND, efficiency::accept)
		return baseSpeed + efficiency.resolve(player.getAttributeBaseValue(Attributes.MINING_EFFICIENCY)).toFloat()
	}

	private fun effectiveAttackDamage(stack: ItemStack, player: Player): Double {
		val damage = AttributeAccumulator(Attributes.ATTACK_DAMAGE)
		stack.forEachModifier(EquipmentSlot.MAINHAND, damage::accept)
		EnchantmentHelper.forEachModifier(stack, EquipmentSlot.MAINHAND, damage::accept)
		return damage.resolve(player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE))
	}
}
