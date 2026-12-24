package br.com.petrick.fornalhastech.client;

import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import java.util.Map;
import java.util.WeakHashMap;

/** Two cached texture passes interpolate sixteen neutral frames at the existing recessed depth.
 * Only masked pixels render. There is no static emissive surface underneath in the world model.
 * Each sheet contains N,S,W,E,U in five 64px rows. All metal stays in the baked model.
 */
public final class TechFurnaceEnergyRenderer implements BlockEntityRenderer<TechFurnaceEntity, TechFurnaceEnergyRenderer.RenderState> {
    private static final float D = 0.372F / 16.0F;
    private static final float[][][] VERTICES = {
        {{1,1,D},{1,0,D},{0,0,D},{0,1,D}},
        {{0,1,1-D},{0,0,1-D},{1,0,1-D},{1,1,1-D}},
        {{D,1,0},{D,0,0},{D,0,1},{D,1,1}},
        {{1-D,1,1},{1-D,0,1},{1-D,0,0},{1-D,1,0}},
        {{0,1-D,0},{0,1-D,1},{1,1-D,1},{1,1-D,0}}
    };
    private static final float[][] NORMALS = {{0,0,-1},{0,0,1},{-1,0,0},{1,0,0},{0,1,0}};
    private static final float[][] UV = {{0,0},{0,1},{1,1},{1,0}};
    // Three emissive caps per corner, with the same recess and opening as the baked model.
    private static final float[][][] CORNER_VERTICES = new float[24][4][3];
    private static final float[][] CORNER_NORMALS = new float[24][3];
    private static final float CORNER_LIGHT_SIZE = 0.4921875F;
    private static final float CORNER_LIGHT_DEPTH = 0.024609375F;
    private static final float CORNER_U = 0.132812500000F;
    private static final float CORNER_V = 0.023437500000F;
    private static final RenderType[] PASSES = new RenderType[EnergyFlowPhase.FRAMES];
    private static final RenderType[] FIRE_PASSES = new RenderType[5];
    private static final float FIRE_LEFT = 4.50F / 16F;
    private static final float FIRE_RIGHT = 11.50F / 16F;
    private static final float FIRE_BOTTOM = 2.50F / 16F;
    private static final float FIRE_TOP = 6.10F / 16F;
    // The black panel surface sits at 0.372 model units. Pull the animated sheet
    // slightly toward the viewing side of that surface to prevent depth fighting,
    // while keeping it recessed behind the front metal bezel.
    private static final float FIRE_NEAR = 0.25F / 16F;
    private static final float[][] FIRE_UV = {{0,0},{1,0},{1,1},{0,1}};
    static {
        for (int i = 0; i < PASSES.length; i++) {
            PASSES[i] = RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath(
                "fornalhastech", "textures/block/energy_flow_" + i + ".png"));
        }
        for (int i = 0; i < FIRE_PASSES.length; i++) {
            FIRE_PASSES[i] = RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath(
                "fornalhastech", "textures/block/fire_panel_" + i + ".png"));
        }
        buildCornerQuads();
    }

    private static void buildCornerQuads() {
        float edge = TechFurnaceBlock.CORNER_INSET;
        float center = edge + TechFurnaceBlock.CORNER_SIZE / 2F;
        float depth = edge + CORNER_LIGHT_DEPTH;
        float low = center - CORNER_LIGHT_SIZE / 2F;
        float high = center + CORNER_LIGHT_SIZE / 2F;
        float[][][] nearCorner = {
            {{depth,high,low},{depth,low,low},{depth,low,high},{depth,high,high}},
            {{low,depth,high},{low,depth,low},{high,depth,low},{high,depth,high}},
            {{high,high,depth},{high,low,depth},{low,low,depth},{low,high,depth}}
        };
        for (int corner = 0; corner < 8; corner++) {
            boolean reverseWinding = (Integer.bitCount(corner) & 1) != 0;
            for (int sideIndex = 0; sideIndex < 3; sideIndex++) {
                int face = corner * 3 + sideIndex;
                CORNER_NORMALS[face][sideIndex] = (corner & (4 >> sideIndex)) == 0 ? -1F : 1F;
                for (int vertex = 0; vertex < 4; vertex++) {
                    float[] original = nearCorner[sideIndex][reverseWinding ? 3 - vertex : vertex];
                    for (int axis = 0; axis < 3; axis++) {
                        float coordinate = original[axis] / 16F;
                        CORNER_VERTICES[face][vertex][axis] =
                            (corner & (4 >> axis)) == 0 ? coordinate : 1F - coordinate;
                    }
                }
            }
        }
    }

    private static float casing(float coordinate) {
        float inset = TechFurnaceBlock.CASING_INSET / 16F;
        return inset + coordinate * (1F - 2F * inset);
    }

    // Weak keys release clocks when the client unloads/replaces a block entity.
    private final Map<TechFurnaceEntity, EnergyFlowPhase> clocks = new WeakHashMap<>();

    public TechFurnaceEnergyRenderer(BlockEntityRendererProvider.Context context) {}

    public static final class RenderState extends BlockEntityRenderState {
        Direction facing;
        int fireFrame;
        int energyFrame;
        int nextFrame;
        float blend;
        int color;
    }

    @Override
    public RenderState createRenderState() {
        return new RenderState();
    }

    @Override
    public void extractRenderState(TechFurnaceEntity entity, RenderState renderState, float partialTick,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(entity, renderState, partialTick, camera, crumbling);
        renderState.fireFrame = -1;
        renderState.energyFrame = -1;
        if (entity.getLevel() == null) return;
        BlockState state = entity.getBlockState();
        if (state.getValue(TechFurnaceBlock.MODE) != 0) return;
        renderState.facing = state.getValue(TechFurnaceBlock.FACING);
        boolean lit = state.getValue(TechFurnaceBlock.LIT);
        double time = entity.getLevel().getLevelData().getGameTime() + (double) partialTick;
        if (lit) renderState.fireFrame = (int) (time / 3.0 % 5.0);

        int colorIndex = state.getValue(TechFurnaceBlock.VISUAL_COLOR);
        if (colorIndex == 0) return;
        double phase = clocks.computeIfAbsent(entity, ignored -> new EnergyFlowPhase()).sample(time, lit);
        int phaseFrame = (int) phase;
        renderState.energyFrame = EnergyFlowPhase.FRAME_ORDER[phaseFrame];
        renderState.nextFrame = EnergyFlowPhase.FRAME_ORDER[(phaseFrame + 1) % EnergyFlowPhase.FRAMES];
        renderState.blend = (float) (phase - phaseFrame);
        renderState.color = TechFurnaceBlock.getTechnologyColor(colorIndex);
    }

    @Override
    public void submit(RenderState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        Direction facing = state.facing;
        if (state.fireFrame >= 0) {
            collector.submitCustomGeometry(poses, FIRE_PASSES[state.fireFrame],
                    (pose, out) -> drawFire(pose, out, facing));
        }
        if (state.energyFrame < 0) return;
        float r = ((state.color >> 16) & 255) / 255F;
        float g = ((state.color >> 8) & 255) / 255F;
        float b = (state.color & 255) / 255F;
        float blend = state.blend;
        float rotation = switch (facing) {
            case EAST -> -90F;
            case SOUTH -> -180F;
            case WEST -> -270F;
            default -> 0F;
        };

        poses.pushPose();
        poses.translate(.5, .5, .5);
        poses.mulPose(Axis.YP.rotationDegrees(rotation));
        poses.translate(-.5, -.5, -.5);
        // Use the same depth for both passes and queue the blend after its base.
        collector.order(0).submitCustomGeometry(poses, PASSES[state.energyFrame],
                (pose, out) -> draw(pose, out, r, g, b, 1F));
        if (blend > 0F) {
            collector.order(1).submitCustomGeometry(poses, PASSES[state.nextFrame],
                    (pose, out) -> draw(pose, out, r, g, b, blend));
        }
        poses.popPose();
    }

    private static void drawFire(PoseStack.Pose pose, VertexConsumer out, Direction facing) {
        // Build the quad directly on the physical front face. This avoids relying on
        // a second rotation convention that could invert the baked model's facing.
        float left = FIRE_LEFT, right = FIRE_RIGHT, top = FIRE_TOP, bottom = FIRE_BOTTOM;
        float[][] quad;
        float nx = 0F, ny = 0F, nz = 0F;
        switch (facing) {
            case SOUTH -> {
                quad = new float[][]{{right,top,1F-FIRE_NEAR},{left,top,1F-FIRE_NEAR},
                    {left,bottom,1F-FIRE_NEAR},{right,bottom,1F-FIRE_NEAR}};
                nz = 1F;
            }
            case EAST -> {
                quad = new float[][]{{1F-FIRE_NEAR,top,left},{1F-FIRE_NEAR,top,right},
                    {1F-FIRE_NEAR,bottom,right},{1F-FIRE_NEAR,bottom,left}};
                nx = 1F;
            }
            case WEST -> {
                quad = new float[][]{{FIRE_NEAR,top,right},{FIRE_NEAR,top,left},
                    {FIRE_NEAR,bottom,left},{FIRE_NEAR,bottom,right}};
                nx = -1F;
            }
            default -> {
                quad = new float[][]{{left,top,FIRE_NEAR},{right,top,FIRE_NEAR},
                    {right,bottom,FIRE_NEAR},{left,bottom,FIRE_NEAR}};
                nz = -1F;
            }
        }
        for (int i = 0; i < quad.length; i++) {
            float[] p = quad[i];
            out.addVertex(pose, casing(p[0]), casing(p[1]), casing(p[2])).setColor(1F, 1F, 1F, 1F)
                .setUv(FIRE_UV[i][0], FIRE_UV[i][1])
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        }
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer out, float r, float g, float b, float alpha) {
        for (int face = 0; face < 5; face++) {
            float[] n = NORMALS[face];
            for (int vertex = 0; vertex < 4; vertex++) {
                float[] p = VERTICES[face][vertex];
                out.addVertex(pose, casing(p[0]), casing(p[1]), casing(p[2])).setColor(r, g, b, alpha)
                    .setUv(UV[vertex][0], (face + UV[vertex][1]) / 5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose, n[0], n[1], n[2]);
            }
        }
        for (int face = 0; face < CORNER_VERTICES.length; face++) {
            float[] n = CORNER_NORMALS[face];
            for (float[] p : CORNER_VERTICES[face]) {
                out.addVertex(pose, p[0], p[1], p[2]).setColor(r, g, b, alpha)
                    .setUv(CORNER_U, CORNER_V)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }

    @Override public int getViewDistance() { return 256; }
}

