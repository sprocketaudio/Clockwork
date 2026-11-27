package net.sprocketgames.clockwork.core.building;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class MiniatureStructure {
    private static final Tile EMPTY = new Tile(Shapes.empty(), Shapes.empty(), Shapes.empty());
    private final Map<BlockPos, BlockState> blocks;
    private final List<Detail> details;
    private final Map<Orientation, Tile[][]> shapes = new ConcurrentHashMap<>();
    private final Map<Orientation, VoxelShape> outlines = new ConcurrentHashMap<>();

    public MiniatureStructure(Map<BlockPos, BlockState> blocks) {
        this(blocks, List.of());
    }

    private MiniatureStructure(Map<BlockPos, BlockState> blocks, List<Detail> details) {
        this.blocks = Map.copyOf(blocks);
        this.details = List.copyOf(details);
    }

    public Map<BlockPos, BlockState> blocks() {
        return blocks;
    }

    public MiniatureStructure withDetail(Vec3 sourcePosition, BlockState state) {
        var next = new ArrayList<>(details);
        next.add(new Detail(sourcePosition, state));
        return new MiniatureStructure(blocks, next);
    }

    public Tile tile(CenteredMiniature layout, Rotation rotation, int x, int z) {
        if (x >= layout.footprintWidth(rotation) || z >= layout.footprintDepth(rotation)) {
            return EMPTY;
        }
        return shapes.computeIfAbsent(new Orientation(layout, rotation), this::build)[x][z];
    }

    public VoxelShape outline(CenteredMiniature layout, Rotation rotation) {
        return outlines.computeIfAbsent(new Orientation(layout, rotation), this::combineOutlines);
    }

    private VoxelShape combineOutlines(Orientation orientation) {
        var tiles = shapes.computeIfAbsent(orientation, this::build);
        var parts = new ArrayList<VoxelShape>();
        for (int x = 0; x < tiles.length; x++) {
            for (int z = 0; z < tiles[x].length; z++) {
                var outline = tiles[x][z].outline();
                if (!outline.isEmpty()) {
                    parts.add(outline.move(x, 0, z));
                }
            }
        }
        return join(parts, 0, parts.size());
    }

    private Tile[][] build(Orientation orientation) {
        var layout = orientation.layout;
        var rotation = orientation.rotation;
        int width = layout.footprintWidth(rotation);
        int depth = layout.footprintDepth(rotation);
        var parts = new TileParts[width][depth];
        for (var row : parts) {
            for (int z = 0; z < depth; z++) {
                row[z] = new TileParts();
            }
        }
        blocks.forEach((pos, state) -> add(parts, orientation, Vec3.atLowerCornerOf(pos), state));
        details.forEach(detail -> add(parts, orientation, detail.sourcePosition, detail.state));
        var groundStart = layout.position(0, 1, 0, rotation);
        var groundEnd = layout.position(layout.sourceWidth(), 1, layout.sourceDepth(), rotation);
        var result = new Tile[width][depth];
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                var tile = parts[x][z];
                var outline = join(tile.outline, 0, tile.outline.size());
                var collision = join(tile.collision, 0, tile.collision.size());
                var ground = groundTarget(groundStart, groundEnd, x, z);
                result[x][z] = new Tile(outline, collision, Shapes.or(outline, ground));
            }
        }
        return result;
    }

    private static VoxelShape groundTarget(Vec3 start, Vec3 end, int x, int z) {
        double minX = Math.max(0, Math.min(start.x, end.x) - x);
        double minZ = Math.max(0, Math.min(start.z, end.z) - z);
        double maxX = Math.min(1, Math.max(start.x, end.x) - x);
        double maxZ = Math.min(1, Math.max(start.z, end.z) - z);
        // Open ground is selectable without turning aisles and yards into physical obstructions.
        return minX >= maxX || minZ >= maxZ ? Shapes.empty()
                : Shapes.box(minX, 0, minZ, maxX, CenteredMiniature.SURFACE_CLEARANCE, maxZ);
    }

    private static void add(TileParts[][] tiles, Orientation orientation, Vec3 source, BlockState state) {
        var pos = BlockPos.containing(source);
        var outline = state.getShape(EmptyBlockGetter.INSTANCE, pos);
        var collision = state.getCollisionShape(EmptyBlockGetter.INSTANCE, pos);
        outline.forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                addBox(tiles, orientation, source.add(x0, y0, z0), source.add(x1, y1, z1), false));
        collision.forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                addBox(tiles, orientation, source.add(x0, y0, z0), source.add(x1, y1, z1), true));
    }

    private static void addBox(TileParts[][] tiles, Orientation orientation, Vec3 start, Vec3 end, boolean solid) {
        var a = orientation.layout.position(start.x, start.y, start.z, orientation.rotation);
        var b = orientation.layout.position(end.x, end.y, end.z, orientation.rotation);
        double minY = Math.max(0, a.y);
        double maxY = Math.min(1, b.y);
        if (minY >= maxY) {
            return;
        }
        double minX = Math.min(a.x, b.x);
        double minZ = Math.min(a.z, b.z);
        double maxX = Math.max(a.x, b.x);
        double maxZ = Math.max(a.z, b.z);
        // Vanilla targets and collides with each world block independently. Clip at tile boundaries.
        for (int x = Math.max(0, (int) Math.floor(minX)); x < Math.min(tiles.length, Math.ceil(maxX)); x++) {
            for (int z = Math.max(0, (int) Math.floor(minZ)); z < Math.min(tiles[x].length, Math.ceil(maxZ)); z++) {
                var box = Shapes.box(Math.max(0, minX - x), minY, Math.max(0, minZ - z),
                        Math.min(1, maxX - x), maxY, Math.min(1, maxZ - z));
                (solid ? tiles[x][z].collision : tiles[x][z].outline).add(box);
            }
        }
    }

    private static VoxelShape join(List<VoxelShape> pieces, int start, int end) {
        if (start == end) {
            return Shapes.empty();
        }
        if (end == start + 1) {
            return pieces.get(start);
        }
        int middle = (start + end) / 2;
        return Shapes.or(join(pieces, start, middle), join(pieces, middle, end));
    }

    public static MiniatureStructure read(Class<?> owner, String path) {
        try (var stream = owner.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing miniature template " + path);
            }
            var tag = NbtIo.readCompressed(stream, NbtAccounter.create(512 * 1024));
            var palette = new ArrayList<BlockState>();
            for (var state : tag.getListOrEmpty("palette")) {
                palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, state.asCompound().orElseThrow()));
            }
            var result = new HashMap<BlockPos, BlockState>();
            for (var entry : tag.getListOrEmpty("blocks")) {
                var block = entry.asCompound().orElseThrow();
                var pos = block.getListOrEmpty("pos");
                result.put(new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), palette.get(block.getIntOr("state", 0)));
            }
            return new MiniatureStructure(result);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read miniature template " + path, exception);
        }
    }

    public record Tile(VoxelShape outline, VoxelShape collision, VoxelShape target) {
        public PathType pathType() {
            return collision.isEmpty() || collision.max(Direction.Axis.Y) <= CenteredMiniature.SURFACE_CLEARANCE
                    ? PathType.OPEN : PathType.BLOCKED;
        }
    }

    private record Detail(Vec3 sourcePosition, BlockState state) {
    }

    private record Orientation(CenteredMiniature layout, Rotation rotation) {
    }

    private static final class TileParts {
        private final List<VoxelShape> outline = new ArrayList<>();
        private final List<VoxelShape> collision = new ArrayList<>();
    }
}
