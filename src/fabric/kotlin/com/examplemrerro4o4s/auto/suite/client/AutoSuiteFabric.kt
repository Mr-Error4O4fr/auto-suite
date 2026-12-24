package com.examplemrerro4o4s.auto.suite.client

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping

/** Fabric entrypoint: connects [AutoSuite] to the loader's events. */
object AutoSuiteFabric : ClientModInitializer {
	override fun onInitializeClient() {
		AutoSuite.init()
		val category = KeyMapping.Category.register(AutoSuite.id("main"))
		Controls.createKeys(category).forEach(KeyMappingHelper::registerKeyMapping)
		ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
			dispatcher.register(
				Controls.command<FabricClientCommandSource>(
					{ source, text -> source.sendFeedback(text) },
					{ source, text -> source.sendError(text) },
				),
			)
		}
		ClientTickEvents.START_CLIENT_TICK.register(AutoSuite::startTick)
		ClientTickEvents.END_CLIENT_TICK.register(AutoSuite::endTick)
	}
}
