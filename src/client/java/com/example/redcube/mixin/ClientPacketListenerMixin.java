package com.example.redcube.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.example.redcube.RedCubeClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
	@Inject(method = "handleEntityEvent", at = @At("TAIL"))
	private void redcube$onEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		if (packet.getEventId() != 3) return; // 3 = смерть
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Entity e = packet.getEntity(mc.level);
		if (e instanceof Player p) {
			RedCubeClient.onPlayerDeath(p.getX(), p.getY(), p.getZ());
		}
	}
}
