package com.examplemrerro4o4s.auto.suite.client.core

import net.minecraft.core.Holder
import net.minecraft.resources.ResourceKey
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment

/**
 * Combines every modifier targeting one attribute with vanilla's own ADD_VALUE /
 * ADD_MULTIPLIED_BASE / ADD_MULTIPLIED_TOTAL formula, so an item's real value for that attribute
 * (mining speed with Efficiency, attack damage with Sharpness, armor of a chestplate, ...) can be
 * computed without equipping it.
 *
 * Feed it via [ItemStack.forEachModifier] and/or
 * [net.minecraft.world.item.enchantment.EnchantmentHelper.forEachModifier], then [resolve] it with
 * the entity's base value for that attribute.
 */
class AttributeAccumulator(private val target: Holder<Attribute>) {
	private var addValue = 0.0
	private var addMultipliedBase = 0.0
	private var addMultipliedTotal = 1.0

	fun accept(attribute: Holder<Attribute>, modifier: AttributeModifier) {
		if (attribute.value() !== target.value()) return
		when (modifier.operation()) {
			AttributeModifier.Operation.ADD_VALUE -> addValue += modifier.amount()
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE -> addMultipliedBase += modifier.amount()
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL -> addMultipliedTotal *= (1.0 + modifier.amount())
		}
	}

	fun resolve(base: Double): Double =
		(base + addValue) * (1.0 + addMultipliedBase) * addMultipliedTotal
}

object ItemStats {
	/** Level of enchantment [key] on [stack], or 0. */
	fun enchantmentLevel(stack: ItemStack, key: ResourceKey<Enchantment>): Int {
		if (stack.isEmpty) return 0
		val enchantments = stack.enchantments
		for (holder in enchantments.keySet()) {
			if (holder.`is`(key)) return enchantments.getLevel(holder)
		}
		return 0
	}

	fun hasEnchantment(stack: ItemStack, key: ResourceKey<Enchantment>): Boolean =
		enchantmentLevel(stack, key) > 0

	/** Damageable and down to [threshold] uses left or fewer. Items without durability never count. */
	fun isNearlyBroken(stack: ItemStack, threshold: Int): Boolean =
		stack.maxDamage > 0 && stack.maxDamage - stack.damageValue <= threshold
}
