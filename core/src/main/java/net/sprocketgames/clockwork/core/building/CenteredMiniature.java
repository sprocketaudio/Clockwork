package net.sprocketgames.clockwork.core.building;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

public record CenteredMiniature(int sourceWidth, int sourceDepth, int footprintWidth, int footprintDepth) {
    public static final double SCALE = 0.125;
    public static final double SURFACE_CLEARANCE = 1.0 / 256.0;

    public CenteredMiniature(int sourceWidth, int sourceDepth) {
        this(sourceWidth, sourceDepth, (int) Math.ceil(sourceWidth * SCALE), (int) Math.ceil(sourceDepth * SCALE));
    }

    public CenteredMiniature {
        if (sourceWidth < 1 || sourceDepth < 1 || sourceWidth * SCALE > footprintWidth || sourceDepth * SCALE > footprintDepth) {
            throw new IllegalArgumentException("The miniature must fit within its footprint");
        }
    }

    public double insetX() {
        return (footprintWidth - sourceWidth * SCALE) / 2;
    }

    public double insetZ() {
        return (footprintDepth - sourceDepth * SCALE) / 2;
    }

    public int footprintWidth(Rotation rotation) {
        return swapsAxes(rotation) ? footprintDepth : footprintWidth;
    }

    public int footprintDepth(Rotation rotation) {
        return swapsAxes(rotation) ? footprintWidth : footprintDepth;
    }

    private static boolean swapsAxes(Rotation rotation) {
        return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
    }

    public static Rotation rotation(Direction source, Direction facing) {
        if (source == facing) {
            return Rotation.NONE;
        }
        if (source.getClockWise() == facing) {
            return Rotation.CLOCKWISE_90;
        }
        return source.getOpposite() == facing ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90;
    }

    public Vec3 position(double sourceX, double sourceY, double sourceZ, Rotation rotation) {
        double x = sourceX * SCALE + insetX();
        // Layer zero is the captured ground. Keep its top just above the terrain to avoid z-fighting.
        double y = (sourceY - 1) * SCALE + SURFACE_CLEARANCE;
        double z = sourceZ * SCALE + insetZ();
        return switch (rotation) {
            case NONE -> new Vec3(x, y, z);
            case CLOCKWISE_90 -> new Vec3(footprintDepth - z, y, x);
            case CLOCKWISE_180 -> new Vec3(footprintWidth - x, y, footprintDepth - z);
            case COUNTERCLOCKWISE_90 -> new Vec3(z, y, footprintWidth - x);
        };
    }
}
