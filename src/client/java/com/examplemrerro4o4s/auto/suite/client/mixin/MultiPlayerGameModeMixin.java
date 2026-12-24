package com.examplemrerro4o4s.auto.suite.client.mixin;

import com.examplemrerro4o4s.auto.suite.client.modules.AutoTool;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No loader-independent "started/stopped mining" or "about to attack" event exists, so this hooks the vanilla
 * methods that own that state and forwards to {@link AutoTool}:
 * - startDestroyBlock: once when a new block starts breaking.
 * - continueDestroyBlock: every tick while breaking; when the block finishes naturally,
 *   isDestroying flips to false here rather than through stopDestroyBlock().
 * - stopDestroyBlock: breaking aborted (button released, looked away, ...).
 * - attack: once per entity hit, from a real player or a mod (e.g. Baritone) making the same call.
 *
 * Both switches inject at HEAD, i.e. before vanilla sends its own packets; AutoTool syncs the new
 * slot to the server immediately (see Slots.select), so the server judges the action against the
 * new item.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	@Shadow
	private boolean isDestroying;

	@Inject(method = "startDestroyBlock", at = @At("HEAD"))
	private void autosuite$onStartDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
		AutoTool.onStartDestroyBlock(pos);
	}

	@Inject(method = "continueDestroyBlock", at = @At("RETURN"))
	private void autosuite$onContinueDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
		if (!isDestroying) {
			AutoTool.onStopDestroyBlock();
		}
	}

	@Inject(method = "stopDestroyBlock", at = @At("HEAD"))
	private void autosuite$onStopDestroyBlock(CallbackInfo ci) {
		AutoTool.onStopDestroyBlock();
	}

	@Inject(method = "attack", at = @At("HEAD"))
	private void autosuite$onAttack(Player player, Entity target, CallbackInfo ci) {
		AutoTool.onAttack();
	}
}
