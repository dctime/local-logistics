package dev.locallogistics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.core.Selector;
import dev.locallogistics.logic.Node;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** The icosahedron itself, turning slowly, and its lines to everything it is bound to. */
public class IcosahedronRenderer implements BlockEntityRenderer<IcosahedronBlockEntity> {
    @Override
    public void render(IcosahedronBlockEntity hub, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft minecraft = Minecraft.getInstance();
        if (hub.getLevel() == null) {
            return;
        }
        double time = (hub.getLevel().getGameTime() % 240000 + partialTick) / 20.0;
        Vec3 origin = Vec3.atLowerCornerOf(hub.getBlockPos());
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition().subtract(origin);
        Draw.View view = new Draw.View(eye, false);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());
        Vec3 center = new Vec3(0.5, 0.5 + Math.sin(time * 1.3) * 0.04, 0.5);
        boolean on = hub.config().enabled();
        Draw.icosahedron(out, matrix, center, 0.27, on ? time * 0.5 : 0, on ? 0.92F : 0.3F);
        FlowLines.draw(out, matrix, view, Vec3.atCenterOf(hub.getBlockPos()),
                FlowLines.of(hub.config(), hub.clientFlows(), hub.getBlockPos()), origin.scale(-1), time, on ? 0.9F : 0.25F, 1);
        // A place that is only air has nothing to show where it is, so its outline is always drawn.
        boolean holding = minecraft.player != null && !Selector.held(minecraft.player).isEmpty();
        if (!holding) {
            for (Node node : hub.config().nodes()) {
                if (allAir(hub, node)) {
                    AABB box = node.selection().box().move(origin.scale(-1)).inflate(0.01);
                    Draw.box(buffers.getBuffer(RenderType.debugQuads()), matrix, view, box, 0.02, FlowLines.SKY, on ? 0.6F : 0.25F);
                }
            }
        }
        if (holding) {
            dev.locallogistics.logic.NetworkConfig held = Selector.config(Selector.held(minecraft.player));
            for (Node node : hub.config().nodes()) {
                AABB box = node.selection().box().move(origin.scale(-1)).inflate(0.01);
                // A label switches the shared buffer, so ask for it again each time.
                Draw.box(buffers.getBuffer(RenderType.debugQuads()), matrix, view, box, 0.025, 0xFFB98CFF, 0.5F);
                if (!held.has(node.selection())) {
                    AABB at = node.selection().box();
                    Vec3 top = new Vec3((at.minX + at.maxX) / 2, at.maxY + 0.3, (at.minZ + at.maxZ) / 2).subtract(origin);
                    BindingController.label(pose, buffers, top, Labels.name(node, hub.getLevel()::getBlockState), 0xFFE2D4FF);
                }
            }
        }
    }

    /** True when every block of the place is air; places of more than 512 blocks are judged by their middle block. */
    private static boolean allAir(IcosahedronBlockEntity hub, Node node) {
        if (node.selection().size() > 512) {
            return hub.getLevel().getBlockState(net.minecraft.core.BlockPos.containing(node.selection().center())).isAir();
        }
        boolean[] air = {true};
        node.selection().forEach(pos -> {
            if (air[0] && !hub.getLevel().getBlockState(pos).isAir()) {
                air[0] = false;
            }
        });
        return air[0];
    }

    @Override
    public AABB getRenderBoundingBox(IcosahedronBlockEntity hub) {
        return AABB.INFINITE;
    }

    @Override
    public boolean shouldRenderOffScreen(IcosahedronBlockEntity hub) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
