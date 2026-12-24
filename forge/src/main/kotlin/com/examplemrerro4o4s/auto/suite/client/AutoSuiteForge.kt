package com.examplemrerro4o4s.auto.suite.client

import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.commands.CommandSourceStack
import net.minecraftforge.client.event.RegisterClientCommandsEvent
import net.minecraftforge.client.event.RegisterKeyMappingsEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.fml.common.Mod

/** Forge entrypoint: connects [AutoSuite] to the loader's events. `clientSideOnly` keeps it off servers. */
@Mod("mrerro4o4s_auto_suite")
class AutoSuiteForge {
	init {
		AutoSuite.init()
		val keys = Controls.createKeys(KeyMapping.Category.register(AutoSuite.id("main")))
		RegisterKeyMappingsEvent.BUS.addListener { event -> keys.forEach(event::register) }
		RegisterClientCommandsEvent.BUS.addListener { event ->
			event.dispatcher.register(
				Controls.command<CommandSourceStack>(
					{ source, text -> source.sendSuccess({ text }, false) },
					{ source, text -> source.sendFailure(text) },
				),
			)
		}
		TickEvent.ClientTickEvent.Pre.BUS.addListener { AutoSuite.startTick(Minecraft.getInstance()) }
		TickEvent.ClientTickEvent.Post.BUS.addListener { AutoSuite.endTick(Minecraft.getInstance()) }
	}
}
