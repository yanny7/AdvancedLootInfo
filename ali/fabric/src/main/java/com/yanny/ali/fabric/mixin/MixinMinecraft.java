package com.yanny.ali.fabric.mixin;

import com.yanny.ali.compatibility.common.EntityStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MixinMinecraft {
    @Shadow
    public ClientLevel level;

    @Inject(method = "setLevel", at = @At("HEAD"))
    public void setLevelALI(ClientLevel clientLevel, ReceivingLevelScreen.Reason reason, CallbackInfo ci) {
        if (this.level != null) {
            EntityStorage.onUnloadLevel();
        }
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"))
    public void disconnectALI(Screen screen, boolean keepResourcePacks, CallbackInfo ci) {
        EntityStorage.onUnloadLevel();
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    public void clearClientLevelALI(Screen screen, CallbackInfo ci) {
        EntityStorage.onUnloadLevel();
    }
}
