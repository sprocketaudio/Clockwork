package net.sprocketgames.clockwork.core.mixin;

import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CopperGolem.class)
abstract class CopperGolemMixin {
    @Inject(method = "turnToStatue", at = @At("HEAD"), cancellable = true)
    private void clockwork$freezeMiniature(ServerLevel level, CallbackInfo callback) {
        if ((Object) this instanceof MiniatureGolem miniature) {
            miniature.freezeIntoMiniature(level);
            callback.cancel();
        }
    }
}
