package br.com.petrick.fornalhastech.client;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;
import java.util.Map;
import java.util.WeakHashMap;

/** Interpolates two animation textures on one surface at the original recessed depth.
 * The sheets contain north, south, west, east, top and corner animation tiles.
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
    private static final float[][] UV = {{0,0},{0,1},{1,1},{1,0}};
    private static final Direction[] PANEL_NORMALS = {
        Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP
    };
    // Three emissive caps per corner, with the same recess and opening as the baked model.
    private static final float[][][] CORNER_VERTICES = new float[24][4][3];
    private static final Direction[] CORNER_NORMALS = new Direction[CORNER_VERTICES.length];
    private static final float CORNER_LIGHT_SIZE = 1.3724885F;
    private static final float CORNER_LIGHT_DEPTH = 0.203125F;
    private static final float CORNER_FACE_RATIO = TechFurnaceBlock.CORNER_SIZE / CORNER_LIGHT_SIZE;
    private static final float IDLE_GLOW_INTENSITY = 0.8F;
    private static final int IRIS_ACTIVE_RADIANCE = 153;
    private static final Identifier GLOW_SHADER = id("core/tech_furnace_glow");
    static final RenderPipeline GLOW_PIPELINE = glowPipeline(false);
    static final RenderPipeline ACTIVE_GLOW_PIPELINE = glowPipeline(true);

    private static RenderPipeline glowPipeline(boolean lit) {
        var pipeline = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(id(lit ? "pipeline/tech_furnace_glow_active" : "pipeline/tech_furnace_glow"))
            .withVertexShader(GLOW_SHADER)
            .withFragmentShader(GLOW_SHADER)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
            .withSampler("CurrentFrame")
            .withSampler("NextFrame")
            .withShaderDefine("FLOW_PANELS", EnergyFlowPhase.PANEL_COUNT)
            .withShaderDefine("FLOW_TILES", EnergyFlowPhase.SHEET_TILES)
            .withShaderDefine("FLOW_CORNER_PIXELS", EnergyFlowPhase.CORNER_PIXELS)
            .withCull(true)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT);
        if (lit) {
            pipeline.withShaderDefine("ACTIVE_GLOW")
                    .withShaderDefine("FLOW_DARK_SHADE", EnergyFlowContrast.DARK_SHADE)
                    .withShaderDefine("FLOW_BRIGHT_SHADE", EnergyFlowContrast.BRIGHT_SHADE)
                    .withShaderDefine("FLOW_DARK_LUMINANCE", EnergyFlowContrast.DARK_LUMINANCE);
        }
        return pipeline.build();
    }

    private static final RenderType[] IDLE_FRAME_PAIRS = framePairs(GLOW_PIPELINE);
    private static final RenderType[] ACTIVE_FRAME_PAIRS = framePairs(ACTIVE_GLOW_PIPELINE);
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
        for (int i = 0; i < FIRE_PASSES.length; i++) {
            FIRE_PASSES[i] = RenderTypes.entityTranslucentEmissive(id("textures/block/fire_panel_" + i + ".png"));
        }
        buildCornerQuads();
    }

    private static RenderType[] framePairs(RenderPipeline pipeline) {
        var frames = new RenderType[EnergyFlowPhase.FRAMES];
        for (int i = 0; i < frames.length; i++) {
            int current = EnergyFlowPhase.FRAME_ORDER[i];
            int next = EnergyFlowPhase.FRAME_ORDER[(i + 1) % frames.length];
            frames[i] = RenderType.create("tech_furnace_glow", RenderSetup.builder(pipeline)
                    .withTexture("CurrentFrame", id("textures/block/energy_flow_" + current + ".png"))
                    .withTexture("NextFrame", id("textures/block/energy_flow_" + next + ".png"))
                    .createRenderSetup());
        }
        return frames;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(FornalhasTech.MODID, path);
    }

    static int glowColor(int color) {
        return switch (color) {
            case 1 -> 0xFFFF343E;
            case 2 -> 0xFFF3FCFF;
            case 3 -> 0xFFFFD221;
            case 4 -> 0xFF2DF76A;
            case 5 -> 0xFF24ECFF;
            case 6 -> 0xFFD4864B;
            default -> 0xFF000000;
        };
    }

    static int activeGlowColor(int color) {
        return switch (color) {
            case 1 -> 0xFFFF2828;
            case 2 -> 0xFFFFFFFF;
            case 3 -> 0xFFFFDD00;
            case 4 -> 0xFF29FF32;
            case 5 -> 0xFF00E5FF;
            case 6 -> 0xFFE08C48;
            default -> 0xFF000000;
        };
    }

    private static void buildCornerQuads() {
        Direction[] negativeSides = {Direction.WEST, Direction.DOWN, Direction.NORTH};
        float edge = TechFurnaceBlock.CORNER_INSET;
        float depth = edge + CORNER_LIGHT_DEPTH;
        // Use the surrounding metal frame for antialiasing padding without
        // extending the quad past the corner cube.
        float low = edge;
        float high = edge + TechFurnaceBlock.CORNER_SIZE;
        float[][][] nearCorner = {
            {{depth,high,low},{depth,low,low},{depth,low,high},{depth,high,high}},
            {{low,depth,high},{low,depth,low},{high,depth,low},{high,depth,high}},
            {{high,high,depth},{high,low,depth},{low,low,depth},{low,high,depth}}
        };
        for (int corner = 0; corner < 8; corner++) {
            boolean reverseWinding = (Integer.bitCount(corner) & 1) != 0;
            for (int sideIndex = 0; sideIndex < 3; sideIndex++) {
                int face = corner * 3 + sideIndex;
                Direction negativeSide = negativeSides[sideIndex];
                CORNER_NORMALS[face] = (corner & (4 >> sideIndex)) == 0 ? negativeSide : negativeSide.getOpposite();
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

    private static float cornerCoordinate(float coordinate) {
        return 0.5F + (coordinate - 0.5F) * CORNER_FACE_RATIO;
    }

    // Weak keys release clocks when the client unloads/replaces a block entity.
    private final Map<TechFurnaceEntity, EnergyFlowPhase> clocks = new WeakHashMap<>();
    private final boolean irisInstalled = ModList.get().isLoaded("iris");

    public TechFurnaceEnergyRenderer(BlockEntityRendererProvider.Context context) {}

    public static final class RenderState extends BlockEntityRenderState {
        Direction facing;
        int fireFrame;
        int framePair;
        float blend;
        int color;
        int colorIndex;
        boolean lit;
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
        renderState.framePair = -1;
        if (entity.getLevel() == null) return;
        BlockState state = entity.getBlockState();
        if (state.getValue(TechFurnaceBlock.MODE) != 0) return;
        renderState.facing = state.getValue(TechFurnaceBlock.FACING);
        boolean lit = state.getValue(TechFurnaceBlock.LIT);
        double time = entity.getLevel().getLevelData().getGameTime() + (double) partialTick;
        if (lit) renderState.fireFrame = (int) (time / 3.0 % 5.0);

        int colorIndex = state.getValue(TechFurnaceBlock.VISUAL_COLOR);
        if (!state.getValue(TechFurnaceBlock.CORE) || colorIndex == 0) return;
        double phase = clocks.computeIfAbsent(entity, ignored -> new EnergyFlowPhase()).sample(time, lit);
        int phaseFrame = (int) phase;
        renderState.framePair = phaseFrame;
        renderState.blend = (float) (phase - phaseFrame);
        renderState.color = lit ? activeGlowColor(colorIndex) : ARGB.scaleRGB(glowColor(colorIndex), IDLE_GLOW_INTENSITY);
        renderState.colorIndex = colorIndex;
        renderState.lit = lit;
    }

    @Override
    public void submit(RenderState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        Direction facing = state.facing;
        if (state.fireFrame >= 0) {
            collector.submitCustomGeometry(poses, FIRE_PASSES[state.fireFrame],
                    (pose, out) -> drawFire(pose, out, facing));
        }
        if (state.framePair < 0) return;
        int color = state.color;
        boolean lit = state.lit;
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
        if (irisInstalled && IrisGlowAtlas.shadersActive()) {
            if (!IrisGlowAtlas.renderingShadows()) {
                Vec3 eyeOffset = camera.pos.subtract(Vec3.atCenterOf(state.blockPos));
                Vec3 eye = eyeOffset.yRot((float) Math.toRadians(-rotation)).add(.5, .5, .5);
                double distance = eyeOffset.length();
                int frame = IrisGlowAtlas.frame(state.framePair, blend);
                IrisGlowAtlas.Shading shading = lit ? IrisGlowAtlas.Shading.ACTIVE : IrisGlowAtlas.Shading.IDLE;
                collector.submitCustomGeometry(poses, IrisGlowAtlas.renderType(lit),
                        (pose, out) -> drawIrisGlow(pose, out, eye, distance, frame, color, shading));
                if (lit) {
                    // Reinforce the same RGB in the shaderpack's HDR pass before tone mapping.
                    // Both draws test scene depth without writing it and use the same coverage mask.
                    int radiance = ARGB.color(IRIS_ACTIVE_RADIANCE, color);
                    var hdr = collector.order(1);
                    hdr.submitCustomGeometry(poses, IrisGlowAtlas.activeRadiance(),
                            (pose, out) -> drawIrisGlow(pose, out, eye, distance, frame, radiance, shading));
                    int darkRadiance = EnergyFlowContrast.shaderpackDarkRadiance(state.colorIndex);
                    if (darkRadiance > 0) {
                        int darkTint = ARGB.color(darkRadiance, color);
                        hdr.submitCustomGeometry(poses, IrisGlowAtlas.activeRadiance(),
                                (pose, out) -> drawIrisGlow(pose, out, eye, distance, frame, darkTint,
                                        IrisGlowAtlas.Shading.DARK_RADIANCE));
                    }
                }
            }
        } else {
            // Color alpha carries the interpolation fraction. Coverage comes from the texture mask.
            float r = ((color >> 16) & 255) / 255F;
            float g = ((color >> 8) & 255) / 255F;
            float b = (color & 255) / 255F;
            RenderType[] frames = lit ? ACTIVE_FRAME_PAIRS : IDLE_FRAME_PAIRS;
            collector.submitCustomGeometry(poses, frames[state.framePair],
                    (pose, out) -> drawGlow(pose, out, r, g, b, blend));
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

    private static void drawGlow(PoseStack.Pose pose, VertexConsumer out, float r, float g, float b, float blend) {
        for (int face = 0; face < VERTICES.length; face++) {
            for (int vertex = 0; vertex < 4; vertex++) {
                float[] p = VERTICES[face][vertex];
                out.addVertex(pose, casing(p[0]), casing(p[1]), casing(p[2])).setColor(r, g, b, blend)
                    .setUv(UV[vertex][0], (face + UV[vertex][1]) / EnergyFlowPhase.SHEET_TILES);
            }
        }
        for (float[][] face : CORNER_VERTICES) {
            for (int vertex = 0; vertex < 4; vertex++) {
                float[] p = face[vertex];
                // Negative V reserves these coordinates for the corner mask.
                out.addVertex(pose, p[0], p[1], p[2]).setColor(r, g, b, blend)
                    .setUv(cornerCoordinate(UV[vertex][0]), cornerCoordinate(UV[vertex][1]) - 3F);
            }
        }
    }

    private static void drawIrisGlow(PoseStack.Pose pose, VertexConsumer out, Vec3 eye, double distance, int frame, int color, IrisGlowAtlas.Shading shading) {
        // Move along the sight ray rather than along the face normal. This leaves
        // the projected outline intact and bounds the occlusion adjustment to 1/16 block.
        double shift = distance > 0.125 ? Math.min(1.0 / 16.0, distance * distance * 24.0 / (0.05 * 16777216.0)) : 0.0;
        float scale = shift > 0.0 ? (float) (1.0 - shift / distance) : 1.0F;
        Matrix4f depthAdjusted = new Matrix4f().scaling(scale).mul(pose.pose());
        for (int face = 0; face < VERTICES.length; face++) {
            drawIrisFace(pose, depthAdjusted, out, eye, VERTICES[face], PANEL_NORMALS[face], frame, face, color, shading);
        }
        for (int face = 0; face < CORNER_VERTICES.length; face++) {
            drawIrisFace(pose, depthAdjusted, out, eye, CORNER_VERTICES[face], CORNER_NORMALS[face],
                    frame, IrisGlowAtlas.CORNER, color, shading);
        }
    }

    private static void drawIrisFace(PoseStack.Pose pose, Matrix4f matrix, VertexConsumer out, Vec3 eye,
            float[][] quad, Direction normal, int frame, int tile, int color, IrisGlowAtlas.Shading shading) {
        boolean panel = tile != IrisGlowAtlas.CORNER;
        int axis = normal.getAxis().ordinal();
        double cameraDepth = normal.getAxis().choose(eye.x, eye.y, eye.z);
        float faceDepth = panel ? casing(quad[0][axis]) : quad[0][axis];
        if ((cameraDepth - faceDepth) * normal.getAxisDirection().getStep() <= 0.0) return;
        for (int vertex = 0; vertex < 4; vertex++) {
            float[] p = quad[vertex];
            float u = UV[vertex][0];
            float v = UV[vertex][1];
            if (!panel) {
                u = IrisGlowAtlas.cornerUv(cornerCoordinate(u));
                v = IrisGlowAtlas.cornerUv(cornerCoordinate(v));
            }
            out.addVertex(matrix, panel ? casing(p[0]) : p[0], panel ? casing(p[1]) : p[1], panel ? casing(p[2]) : p[2])
                    .setColor(color)
                    .setUv(IrisGlowAtlas.u(frame, u, shading), IrisGlowAtlas.v(frame, tile, v))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose, normal.getStepX(), normal.getStepY(), normal.getStepZ());
        }
    }

    @Override public int getViewDistance() { return 256; }
}

