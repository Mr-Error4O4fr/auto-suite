package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.AutoSuite

/**
 * Which module currently "owns" the hotbar/inventory. A module acquires it *before* touching slots
 * and releases it when done, so e.g. Auto Refill never swaps a slot while Auto Eat is mid-meal or
 * Auto Tool is mid-mining-session. Reentrant: the owner can re-acquire to extend its hold.
 *
 * Instant actions (a refill, an armor swap) hold it only for the clicks themselves via [withLock];
 * multi-tick ones (an eat cycle, a tool-switch session) hold it until they've put everything back,
 * re-acquiring every tick to stay clear of the stale timeout.
 */
object HotbarLock {
	// Safety net only: recovers from a holder that never released (a bug, an exception mid-action),
	// so one mistake can't lock every other module out of the hotbar for good.
	private const val STALE_TIMEOUT_TICKS = 200L // 10s at 20 TPS

	private var owner: Module? = null
	private var expiresAtTick = 0L
	private var tickCounter = 0L

	/** True if [module] now holds the lock (newly or already), false if another module does. */
	fun tryAcquire(module: Module): Boolean {
		checkNotNull(module) { "HotbarLock: module must not be null" }
		val current = owner
		if (current != null && current !== module) return false
		owner = module
		expiresAtTick = tickCounter + STALE_TIMEOUT_TICKS
		return true
	}

	/** No-op unless [module] is the current holder. */
	fun release(module: Module) {
		checkNotNull(module) { "HotbarLock: module must not be null" }
		if (owner === module) owner = null
	}

	fun isHeldByOther(module: Module): Boolean {
		checkNotNull(module) { "HotbarLock: module must not be null" }
		val current = owner
		return current != null && current !== module
	}

	/** Runs [action] while holding the lock. Returns false - without running it - if another module holds it. */
	inline fun withLock(module: Module, action: () -> Unit): Boolean {
		if (!tryAcquire(module)) return false
		try {
			action()
		} finally {
			release(module)
		}
		return true
	}

	/** Advances the stale-lock watchdog. Called once per client tick by [AutoSuite]. */
	fun tick() {
		tickCounter++
		val current = owner ?: return
		if (tickCounter >= expiresAtTick) {
			AutoSuite.LOGGER.warn("Hotbar lock held by '{}' for {} ticks without release, force-releasing", current.id, STALE_TIMEOUT_TICKS)
			owner = null
		}
	}
}
