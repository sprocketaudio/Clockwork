package net.sprocketgames.clockwork.colonies.client;

import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.FlameParticle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;

@EventBusSubscriber(modid = ClockworkColonies.MOD_ID, value = Dist.CLIENT)
final class WorkplaceParticles {
    private WorkplaceParticles() {}

    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ColoniesContent.FORGE_SMOKE.get(), sprites -> {
            var campfire = new CampfireSmokeParticle.CosyProvider(sprites);
            return (type, level, x, y, z, dx, dy, dz, random) ->
                    campfire.createParticle(type, level, x, y, z, dx, dy, dz, random).scale((float) CenteredMiniature.SCALE);
        });
        event.registerSpriteSet(ColoniesContent.FORGE_FLAME.get(), sprites -> {
            var flame = new FlameParticle.SmallFlameProvider(sprites);
            return (type, level, x, y, z, dx, dy, dz, random) ->
                    flame.createParticle(type, level, x, y, z, dx, dy, dz, random).scale(0.25F);
        });
    }
}
