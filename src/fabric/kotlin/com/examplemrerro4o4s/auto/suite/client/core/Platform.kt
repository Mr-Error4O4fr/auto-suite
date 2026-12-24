package com.examplemrerro4o4s.auto.suite.client.core

import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Path

/** What the shared code needs from the mod loader. Each loader has its own version of this object. */
object Platform {
	val configDir: Path
		get() = FabricLoader.getInstance().configDir

	fun isModLoaded(id: String): Boolean = FabricLoader.getInstance().isModLoaded(id)
}
