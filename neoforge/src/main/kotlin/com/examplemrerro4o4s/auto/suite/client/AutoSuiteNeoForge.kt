package com.examplemrerro4o4s.auto.suite.client

import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.commands.CommandSourceStack
import net.neoforged.api.distmarker.Dist
import net.neoforged.fml.common.Mod
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent
import net.neoforged.neoforge.common.NeoForge
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS
import java.util.function.Consumer

/** NeoForge entrypoint: connects [AutoSuite] to the loader's events. */
@Mod(value = "mrerro4o4s_auto_suite", dist = [Dist.CLIENT])
object AutoSuiteNeoForge {
	init {
		AutoSuite.init()
		val category = KeyMapping.Category(AutoSuite.id("main"))
		val keys = Controls.createKeys(category)
		// The event classes are named explicitly: the bus cannot read them from a Kotlin lambda.
		MOD_BUS.addListener(RegisterKeyMappingsEvent::class.java, Consumer { event ->
			event.registerCategory(category)
			keys.forEach(event::register)
		})
		NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent::class.java, Consumer { event ->
			event.dispatcher.register(
				Controls.command<CommandSourceStack>(
					{ source, text -> source.sendSuccess({ text }, false) },
					{ source, text -> source.sendFailure(text) },
				),
			)
		})
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre::class.java, Consumer { AutoSuite.startTick(Minecraft.getInstance()) })
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post::class.java, Consumer { AutoSuite.endTick(Minecraft.getInstance()) })
	}
}
