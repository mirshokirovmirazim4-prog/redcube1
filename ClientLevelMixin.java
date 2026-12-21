package com.example.redcube.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.example.redcube.FrozenBodies;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/**
 * Не даёт игре удалить модель убитого игрока, пока над ней работает анимация.
 * require = 0: если в этой версии Minecraft метод называется иначе, мод всё равно запустится
 * (просто модель будет пропадать как обычно).
 */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {
	@Inject(method = "removeEntity", at = @At("HEAD"), cancellable = true, require = 0)
	private void redcube$keepFrozenBody(int entityId, Entity.RemovalReason reason, CallbackInfo ci) {
		if (FrozenBodies.isFrozen(entityId)) {
			ci.cancel();
		}
	}
}
