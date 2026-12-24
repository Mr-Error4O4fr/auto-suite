package com.examplemrerro4o4s.auto.suite.client.core

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import java.lang.reflect.Method

/**
 * Soft Baritone integration via reflection rather than a compile dependency: official Baritone
 * builds lag behind new Minecraft versions, and reflection keeps working with whichever build is
 * installed. Uses Baritone's long-stable public API
 * (`BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing()`); any mismatch -
 * mod absent, API renamed - simply reads as "not pathing".
 */
object Baritone {
	// Baritone's Forge and NeoForge builds call themselves "baritoe"; only the Fabric one is "baritone".
	private val installed = Platform.isModLoaded("baritone") || Platform.isModLoaded("baritoe")

	// The four calls above, looked up once instead of on every check. Each one is taken from the
	// declared return type of the one before - the public API interfaces - so it works whatever
	// implementation class sits behind them. Null if Baritone is absent or its API doesn't match.
	private val chain: Array<Method>? by lazy(LazyThreadSafetyMode.NONE) { if (installed) resolve() else null }

	fun isPathing(): Boolean {
		val chain = chain ?: return false
		return try {
			var value: Any? = null // the first call is static
			for (method in chain) value = method.invoke(value)
			value as? Boolean ?: false
		} catch (e: Throwable) {
			false
		}
	}

	private fun resolve(): Array<Method>? = try {
		var type: Class<*> = Class.forName("baritone.api.BaritoneAPI")
		arrayOf("getProvider", "getPrimaryBaritone", "getPathingBehavior", "isPathing").map { name ->
			type.getMethod(name).also { type = it.returnType }
		}.toTypedArray()
	} catch (e: Throwable) {
		AutoSuite.LOGGER.warn("Baritone is installed, but its API doesn't look as expected - ignoring it", e)
		null
	}
}
