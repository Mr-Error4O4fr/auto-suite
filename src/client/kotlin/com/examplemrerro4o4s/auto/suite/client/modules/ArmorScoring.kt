package com.examplemrerro4o4s.auto.suite.client.modules

import com.examplemrerro4o4s.auto.suite.client.config.ArmorSettings
import com.examplemrerro4o4s.auto.suite.client.core.AttributeAccumulator
import com.examplemrerro4o4s.auto.suite.client.core.ItemStats
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.resources.ResourceKey
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.Enchantments
import kotlin.math.max
import kotlin.math.min

/**
 * Scores armor for [AutoArmor] in a single unit: "fraction of incoming damage blocked". Armor and
 * toughness go through vanilla's own damage-reduction curve; enchantments and durability are
 * converted onto the same scale, so everything can simply be added up.
 *
 * Comparisons are *marginal*: a candidate is scored by how the player's whole armor total changes
 * when it replaces the piece in that slot (the other three slots held fixed), which matches how
 * armor really stacks far better than flat per-item weights. Everything is read from data
 * components and attribute modifiers, so modded armor works without any item lists.
 */
object ArmorScoring {
	// ---- Tuning ---------------------------------------------------------------------------------

	// Stand-in "solid melee hit" for the damage curve, since there's no real DamageSource while
	// comparing inventory items. Mostly shapes the curve's steepness, rarely which candidate wins.
	private const val REFERENCE_DAMAGE = 10.0

	// Knockback resistance reduces knockback, not damage, so it's its own, lighter-weighted term.
	private const val KNOCKBACK_WEIGHT = 0.5

	// Tiebreaker only: well below one Protection level (0.04), so it only decides between near-equal pieces.
	private const val DURABILITY_WEIGHT = 0.02

	// Protection family: EPF per level as in this version's enchantment data, times a heuristic for
	// how often that damage type comes up (unlike EPF, not a vanilla constant). Vanilla converts
	// EPF to a damage fraction as min(EPF, 20) / 25.
	private class Protection(val key: ResourceKey<Enchantment>, val epfPerLevel: Double, val applicability: Double)

	private val PROTECTION = listOf(
		Protection(Enchantments.PROTECTION, 1.0, 1.0),
		Protection(Enchantments.FIRE_PROTECTION, 2.0, 0.15),
		Protection(Enchantments.BLAST_PROTECTION, 2.0, 0.15),
		Protection(Enchantments.PROJECTILE_PROTECTION, 2.0, 0.25),
		Protection(Enchantments.FEATHER_FALLING, 3.0, 0.2),
	)
	private const val EPF_TO_FRACTION = 1.0 / 25.0

	// Small situational perks, per level: they can nudge a decision, never outweigh real protection.
	private val UTILITY = mapOf(
		Enchantments.RESPIRATION to 0.005,
		Enchantments.AQUA_AFFINITY to 0.005,
		Enchantments.DEPTH_STRIDER to 0.004,
		Enchantments.SWIFT_SNEAK to 0.004,
		Enchantments.SOUL_SPEED to 0.003,
		Enchantments.FROST_WALKER to 0.006,
		Enchantments.THORNS to 0.006,
		Enchantments.MENDING to 0.02,
	)

	// Binding makes equipping a one-way decision - a much bigger deal for an automatic equipper than
	// for a player choosing by hand. Other curses, modded ones included, are caught via the curse tag.
	private const val BINDING_CURSE_PENALTY = 0.15
	private const val VANISHING_CURSE_PENALTY = 0.05
	private const val OTHER_CURSE_PENALTY = 0.05

	// ---- API ------------------------------------------------------------------------------------

	/** The four player armor slots (no BODY/animal armor, no hands). */
	val ARMOR_SLOTS: List<EquipmentSlot> = EquipmentSlot.VALUES.filter { it.type == EquipmentSlot.Type.HUMANOID_ARMOR }

	/**
	 * Wearable in [slot] *and* gives armor or toughness. Excludes elytra, carved pumpkins, mob heads
	 * and the like, which are worn for what they do, not for protection.
	 */
	fun isArmorFor(stack: ItemStack, slot: EquipmentSlot): Boolean {
		if (stack.isEmpty) return false
		val equip = stack.get(DataComponents.EQUIPPABLE) ?: return false
		if (equip.slot() != slot) return false
		val stats = stats(stack, slot)
		return stats.armor > 0 || stats.toughness > 0
	}

	/**
	 * Returns a scorer for "wear the candidate instead of what's in [slot] now": positive means
	 * better. Everything that doesn't depend on the candidate is computed once, up front.
	 */
	fun deltaFor(player: Player, slot: EquipmentSlot, settings: ArmorSettings): (ItemStack) -> Double {
		val current = player.getItemBySlot(slot)
		val currentStats = stats(current, slot)
		val others = ARMOR_SLOTS.filter { it != slot }
			.fold(Stats.ZERO) { total, other -> total + stats(player.getItemBySlot(other), other) }
		val currentScore = mitigation(others + currentStats) + extras(current, settings)

		return { candidate ->
			val candidateStats = stats(candidate, slot)
			mitigation(others + candidateStats) + extras(candidate, settings) - currentScore +
				(candidateStats.knockback - currentStats.knockback) * KNOCKBACK_WEIGHT
		}
	}

	// ---- Internals ------------------------------------------------------------------------------

	/** What one stack itself adds while worn in [slot] - not the player's resolved total. */
	private data class Stats(val armor: Double, val toughness: Double, val knockback: Double) {
		operator fun plus(other: Stats) = Stats(armor + other.armor, toughness + other.toughness, knockback + other.knockback)

		companion object {
			val ZERO = Stats(0.0, 0.0, 0.0)
		}
	}

	private fun stats(stack: ItemStack, slot: EquipmentSlot): Stats {
		if (stack.isEmpty) return Stats.ZERO
		val armor = AttributeAccumulator(Attributes.ARMOR)
		val toughness = AttributeAccumulator(Attributes.ARMOR_TOUGHNESS)
		val knockback = AttributeAccumulator(Attributes.KNOCKBACK_RESISTANCE)
		stack.forEachModifier(slot) { attribute, modifier ->
			armor.accept(attribute, modifier)
			toughness.accept(attribute, modifier)
			knockback.accept(attribute, modifier)
		}
		return Stats(armor.resolve(0.0), toughness.resolve(0.0), knockback.resolve(0.0))
	}

	/**
	 * Fraction (0-0.8) of [REFERENCE_DAMAGE] blocked by armor/toughness - vanilla's
	 * `CombatRules.getDamageAfterAbsorb` before its enchantment stage:
	 * `clamp(armor - damage / (2 + toughness / 4), armor * 0.2, 20) / 25`.
	 */
	private fun mitigation(total: Stats): Double {
		val f = 2.0 + total.toughness / 4.0
		val f1 = min(max(total.armor - REFERENCE_DAMAGE / f, total.armor * 0.2), 20.0)
		return f1 / 25.0
	}

	private fun extras(stack: ItemStack, settings: ArmorSettings): Double {
		var score = 0.0
		if (settings.considerEnchantments) score += enchantmentScore(stack)
		if (settings.considerDurability) score += DURABILITY_WEIGHT * durabilityScore(stack)
		return score
	}

	/**
	 * Remaining-durability fraction, scaled up by Unbreaking's real per-level chance to skip a
	 * durability hit on armor (`(2 + 2(l-1)) / (10 + 5(l-1))`, from this version's unbreaking.json),
	 * so heavily-Unbreaking armor at half durability can correctly beat plain armor at two thirds.
	 */
	private fun durabilityScore(stack: ItemStack): Double {
		if (stack.isEmpty) return 0.0
		if (stack.maxDamage <= 0) return 1.0
		val remaining = (stack.maxDamage - stack.damageValue).toDouble() / stack.maxDamage
		val unbreaking = ItemStats.enchantmentLevel(stack, Enchantments.UNBREAKING)
		if (unbreaking <= 0) return remaining
		val skipChance = (2.0 + 2.0 * (unbreaking - 1)) / (10.0 + 5.0 * (unbreaking - 1))
		return remaining / (1.0 - skipChance)
	}

	// Unbreaking is deliberately absent here - it's already part of durabilityScore.
	private fun enchantmentScore(stack: ItemStack): Double {
		if (stack.isEmpty) return 0.0
		val enchantments = stack.enchantments
		var total = 0.0
		for (holder in enchantments.keySet()) {
			val level = enchantments.getLevel(holder)
			if (level > 0) total += enchantmentValue(holder, level)
		}
		return total
	}

	private fun enchantmentValue(holder: Holder<Enchantment>, level: Int): Double {
		PROTECTION.firstOrNull { holder.`is`(it.key) }?.let {
			return level * it.epfPerLevel * it.applicability * EPF_TO_FRACTION
		}
		if (holder.`is`(Enchantments.BINDING_CURSE)) return -BINDING_CURSE_PENALTY
		if (holder.`is`(Enchantments.VANISHING_CURSE)) return -VANISHING_CURSE_PENALTY
		if (holder.`is`(EnchantmentTags.CURSE)) return -OTHER_CURSE_PENALTY
		return UTILITY.entries.firstOrNull { holder.`is`(it.key) }?.let { level * it.value } ?: 0.0
	}
}
