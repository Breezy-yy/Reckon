package dev.breezy.reckon.mixin.client;

import dev.breezy.reckon.DamageCapture;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class DamageEventMixin {
	@Inject(method = "handleDamageEvent", at = @At("HEAD"))
	private void reckon$captureDamage(ClientboundDamageEventPacket packet, CallbackInfo callbackInfo) {
		DamageCapture.capture(packet);
	}
}
