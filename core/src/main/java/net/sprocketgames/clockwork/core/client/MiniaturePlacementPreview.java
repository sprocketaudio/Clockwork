package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.building.MiniatureBuildingItem;
import net.sprocketgames.clockwork.core.building.MiniatureBuildingItem.Placement;
import net.sprocketgames.clockwork.core.building.PlacementPreviewQuery;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class MiniaturePlacementPreview {
    private static final int RECHECK_TICKS = 8;
    private static final RenderPipeline VISIBLE = pipeline("placement_ghost", true);
    private static final RenderPipeline BLOCKED = pipeline("blocked_placement_ghost", false);
    private static final Map<Identifier, RenderType> VISIBLE_LAYERS = new HashMap<>();
    private static final Map<Identifier, RenderType> BLOCKED_LAYERS = new HashMap<>();

    private static @Nullable Aim current;
    private static Verdict verdict = Verdict.CHECKING;
    private static boolean fits;
    private static int sequence;
    private static int ticksUntilCheck;

    private MiniaturePlacementPreview() {}

    private static RenderPipeline pipeline(String path, boolean depthTest) {
        return RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "pipeline/" + path))
                .withShaderDefine("ALPHA_CUTOUT", 0.1F)
                .withSampler("Sampler1")
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(depthTest ? Optional.of(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false)) : Optional.empty())
                .build();
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(VISIBLE);
        event.registerPipeline(BLOCKED);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(PlacementPreviewQuery.Result.TYPE, (packet, context) -> {
            if (current != null && packet.sequence() == sequence) {
                verdict = packet.allowed() ? Verdict.ALLOWED : Verdict.DENIED;
            }
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        var aim = updateAim(client);
        if (aim == null) {
            return;
        }
        if (!aim.item().checkPlacement(aim.context(), aim.placement())) {
            fits = false;
            ticksUntilCheck = 0;
            verdict = Verdict.CHECKING;
            return;
        }
        fits = true;
        var connection = client.getConnection();
        if (--ticksUntilCheck > 0 || connection == null || !connection.hasChannel(PlacementPreviewQuery.TYPE)) {
            return;
        }
        ticksUntilCheck = RECHECK_TICKS;
        var placement = aim.placement();
        ClientPacketDistributor.sendToServer(new PlacementPreviewQuery(++sequence, aim.context().getHand(), aim.hit(),
                BuiltInRegistries.ITEM.getKey(aim.item()), placement.origin(),
                placement.state().getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        var client = Minecraft.getInstance();
        var aim = updateAim(client);
        if (aim == null) {
            return;
        }
        var placement = aim.placement();
        var mesh = MiniaturePlacementModels.get(placement.state());
        if (mesh == null) {
            return;
        }
        var shown = fits ? verdict : Verdict.DENIED;
        var origin = placement.origin();
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
        var buffers = client.renderBuffers().bufferSource();
        var blocks = layer(TextureAtlas.LOCATION_BLOCKS, shown);
        mesh.renderBlocks(client, placement.state(), origin, pose, buffers.getBuffer(blocks), shown.color);
        buffers.endBatch(blocks);
        for (var chest : mesh.chests()) {
            var chests = layer(chest.sprite().atlasLocation(), shown);
            chest.render(client, pose, buffers.getBuffer(chests), shown.color);
        }
        if (!mesh.chests().isEmpty()) {
            buffers.endBatch(layer(mesh.chests().getFirst().sprite().atlasLocation(), shown));
        }
        pose.popPose();
    }

    private static RenderType layer(Identifier texture, Verdict shown) {
        boolean blocked = shown == Verdict.DENIED;
        var layers = blocked ? BLOCKED_LAYERS : VISIBLE_LAYERS;
        return layers.computeIfAbsent(texture, sprite -> RenderType.create("clockwork_placement_preview",
                RenderSetup.builder(blocked ? BLOCKED : VISIBLE).withTexture("Sampler0", sprite)
                        .useLightmap().useOverlay().sortOnUpload().createRenderSetup()));
    }

    private static @Nullable Aim updateAim(Minecraft client) {
        var player = client.player;
        var level = client.level;
        if (player == null || level == null || player.isSpectator() || client.screen != null
                || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            clearAim();
            return null;
        }
        var hand = player.getMainHandItem().getItem() instanceof MiniatureBuildingItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        var stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof MiniatureBuildingItem item)) {
            clearAim();
            return null;
        }
        var context = new BlockPlaceContext(player, hand, stack, hit);
        var placement = item.placement(context);
        var previous = current;
        if (previous == null || previous.level != level || previous.context().getHand() != hand
                || previous.sneaking != player.isSecondaryUseActive() || !ItemStack.isSameItemSameComponents(previous.stack, stack)
                || previous.hit().getDirection() != hit.getDirection() || !previous.hit().getBlockPos().equals(hit.getBlockPos())
                || !previous.placement().equals(placement)) {
            clearAim();
            fits = item.checkPlacement(context, placement);
            current = new Aim(level, item, stack.copy(), hit, context, placement, player.isSecondaryUseActive());
        }
        return current;
    }

    private static void clearAim() {
        if (current != null) {
            sequence++;
        }
        current = null;
        verdict = Verdict.CHECKING;
        ticksUntilCheck = 0;
    }

    private record Aim(ClientLevel level, MiniatureBuildingItem item, ItemStack stack, BlockHitResult hit,
                       BlockPlaceContext context, Placement placement, boolean sneaking) {}

    private enum Verdict {
        CHECKING(0x88ced9de), ALLOWED(0xa66aff86), DENIED(0x9aff5555);

        private final int color;

        Verdict(int color) {
            this.color = color;
        }
    }
}
