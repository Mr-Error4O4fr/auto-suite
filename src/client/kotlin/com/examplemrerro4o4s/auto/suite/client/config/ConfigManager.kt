package com.examplemrerro4o4s.auto.suite.client.config

import com.examplemrerro4o4s.auto.suite.client.AutoSuite
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

/**
 * Loads and saves [SuiteConfig] as human-readable JSON in the Fabric config directory. A broken
 * file never crashes the game and is never overwritten - the previous settings simply stay active.
 */
object ConfigManager {
	private val GSON = GsonBuilder().setPrettyPrinting().create()
	private val PATH: Path = FabricLoader.getInstance().configDir.resolve("${AutoSuite.MOD_ID}.json")

	/** The live settings. Modules re-read this on every access, so a reload takes effect immediately. */
	var config = SuiteConfig()
		private set

	/** (Re)reads the file, creating it with defaults if absent. Returns false if it couldn't be parsed. */
	fun load(): Boolean {
		if (!Files.exists(PATH)) {
			config = SuiteConfig()
			save()
			return true
		}

		return try {
			val json = Files.newBufferedReader(PATH).use { JsonParser.parseReader(it) }.asJsonObject
			val jsonCopy = GSON.fromJson(json.toString(), JsonObject::class.java).asJsonObject
			dropOutdated(jsonCopy)
			val filledIn = fillMissing(jsonCopy, GSON.toJsonTree(SuiteConfig()).asJsonObject)
			config = GSON.fromJson(jsonCopy, SuiteConfig::class.java)
			// Only rewrite the file when there's something new to show, not on every load.
			if (filledIn) save()
			true
		} catch (e: Exception) {
			AutoSuite.LOGGER.error("Failed to read {}, keeping the current settings", PATH.fileName, e)
			false
		}
	}

	fun save() {
		try {
			Files.createDirectories(PATH.parent)
			Files.newBufferedWriter(PATH).use { GSON.toJson(config, it) }
		} catch (e: Exception) {
			AutoSuite.LOGGER.error("Failed to write {}", PATH.fileName, e)
		}
	}

	/**
	 * Version 2 made the three delays much shorter. A file without a version still holds the old
	 * defaults, so those values are removed here and [fillMissing] puts the new ones in.
	 */
	private fun dropOutdated(json: JsonObject) {
		if (json.has("configVersion")) return
		json.remove("stillTicksBeforeClick")
		(json.get("armor") as? JsonObject)?.remove("actionDelayTicks")
		(json.get("refill") as? JsonObject)?.remove("confirmDelayTicks")
	}

	/**
	 * Copies every key of [defaults] that [target] lacks (or has as null) into [target], recursing
	 * into nested sections - so a file written before an option existed still gets that option's
	 * default, and a nulled-out section can't turn into a null at runtime.
	 */
	private fun fillMissing(target: JsonObject, defaults: JsonObject): Boolean {
		var changed = false
		for ((key, default) in defaults.entrySet()) {
			val current = target.get(key)
			if (current == null || current.isJsonNull) {
				target.add(key, default)
				changed = true
			} else if (current.isJsonObject && default.isJsonObject) {
				changed = fillMissing(current.asJsonObject, default.asJsonObject) || changed
			}
		}
		return changed
	}
}
