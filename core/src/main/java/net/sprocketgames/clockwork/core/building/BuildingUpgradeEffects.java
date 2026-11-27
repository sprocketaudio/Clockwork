package net.sprocketgames.clockwork.core.building;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

public final class BuildingUpgradeEffects {
    private static final double FACE_CLEARANCE = 0.05;

    private BuildingUpgradeEffects() {}

    public static void play(ServerLevel level, MiniatureOutline.Highlight building) {
        if (building.shape().isEmpty()) {
            level.playSound(null, building.origin(), SoundEvents.AXE_WAX_OFF, SoundSource.BLOCKS, 1.0F, 1.0F);
            return;
        }

        var bounds = building.shape().bounds().move(building.origin());
        var center = bounds.getCenter();
        level.playSound(null, center.x, center.y, center.z, SoundEvents.AXE_WAX_OFF, SoundSource.BLOCKS);

        // Match the axe's wax-off burst on the exposed faces of the miniature's bounds.
        var random = level.getRandom();
        double baseY = Math.max(bounds.minY, building.origin().getY());
        for (var face : Direction.values()) {
            if (face == Direction.DOWN) continue;
            int stepX = face.getStepX();
            int stepY = face.getStepY();
            int stepZ = face.getStepZ();
            int count = random.nextIntBetweenInclusive(3, 5);
            for (int i = 0; i < count; i++) {
                double x = faceCoordinate(random, bounds.minX, bounds.maxX, stepX);
                double y = faceCoordinate(random, baseY, bounds.maxY, stepY);
                double z = faceCoordinate(random, bounds.minZ, bounds.maxZ, stepZ);
                double dx = stepX == 0 ? Mth.nextDouble(random, -0.5, 0.5) : 0;
                double dy = stepY == 0 ? Mth.nextDouble(random, -0.5, 0.5) : 0;
                double dz = stepZ == 0 ? Mth.nextDouble(random, -0.5, 0.5) : 0;
                level.sendParticles(ParticleTypes.WAX_OFF, x, y, z, 0, dx, dy, dz, 1.0);
            }
        }
    }

    private static double faceCoordinate(RandomSource random, double min, double max, int step) {
        return switch (step) {
            case -1 -> min - FACE_CLEARANCE;
            case 1 -> max + FACE_CLEARANCE;
            default -> Mth.nextDouble(random, min, max);
        };
    }
}
