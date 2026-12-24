package com.examplemrerro4o4s.auto.suite.client.core

import net.minecraftforge.fml.ModList
import net.minecraftforge.fml.loading.FMLPaths
import java.nio.file.Path

/** What the shared code needs from the mod loader. Each loader has its own version of this object. */
object Platform {
	val configDir: Path
		get() = FMLPaths.CONFIGDIR.get()

	fun isModLoaded(id: String): Boolean = ModList.isLoaded(id)
}
