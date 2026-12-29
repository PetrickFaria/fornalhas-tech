package br.com.petrick.fornalhastech.client;

import br.com.petrick.fornalhastech.FornalhasTech;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pipeline.IrisPipelines;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ARGB;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

import java.io.IOException;

/** Supplies grayscale animation frames to Iris's emissive entity pass. */
final class IrisGlowAtlas extends ReloadableTexture {
    static final RenderPipeline EMISSIVE_PIPELINE = emissivePipeline("pipeline/tech_furnace_iris_emissive");
    static final RenderPipeline ACTIVE_EMISSIVE_PIPELINE = emissivePipeline("pipeline/tech_furnace_iris_active");
    static final RenderPipeline ACTIVE_RADIANCE_PIPELINE = emissivePipeline("pipeline/tech_furnace_iris_radiance");

    private static RenderPipeline emissivePipeline(String location) {
        return RenderPipeline.builder(RenderPipelines.ENTITY_EMISSIVE_SNIPPET)
            .withLocation(id(location))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withShaderDefine("PER_FACE_LIGHTING")
            .withSampler("Sampler1")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .withDepthWrite(false)
            .build();
    }

    private static final Identifier LOCATION = id("textures/generated/iris_glow");
    private static final int SIZE = 64;
    private static final int PADDING = 8;
    private static final int STRIDE = SIZE + 2 * PADDING;
    private static final int PANELS = 5;
    static final int CORNER = PANELS;
    private static final int CORNER_PIXELS = 16;
    private static final int CORNER_START = (SIZE - CORNER_PIXELS) / 2;
    // The same unbroken strip of the front channel used by the GLSL pass.
    private static final int CORNER_SOURCE_X = 8;
    private static final int CORNER_FIRST_ROW = 7;
    private static final int CORNER_LAST_ROW = 27;
    private static final int FACES = PANELS + 1;
    private static final int STEPS = 8;
    private static final int FRAMES = EnergyFlowPhase.FRAMES * STEPS;
    private static final int COLUMNS = 16;
    enum Shading { IDLE, ACTIVE, DARK_RADIANCE }

    private static final int STRIP_WIDTH = COLUMNS * STRIDE;
    private static final int WIDTH = Shading.values().length * STRIP_WIDTH;
    private static final int HEIGHT = FRAMES / COLUMNS * FACES * STRIDE;
    private static final int MIP_LEVELS = 4;
    private static RenderType emissivePass;
    private static RenderType activeEmissivePass;
    private static RenderType activeRadiancePass;

    private IrisGlowAtlas() {
        super(LOCATION);
    }

    static boolean shadersActive() {
        return IrisApi.getInstance().isShaderPackInUse();
    }

    static boolean renderingShadows() {
        return IrisApi.getInstance().isRenderingShadowPass();
    }

    static void registerPipeline(RegisterRenderPipelinesEvent event) {
        IrisPipelines.copyPipeline(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE, EMISSIVE_PIPELINE);
        // Use the shaderpack's unlit emissive program while burning. Its block-entity
        // program applies world lighting again even to full-bright vertices.
        IrisPipelines.assignPipeline(ACTIVE_EMISSIVE_PIPELINE, ShaderKey.ENTITIES_EYES);
        event.registerPipeline(EMISSIVE_PIPELINE);
        event.registerPipeline(ACTIVE_EMISSIVE_PIPELINE);
        IrisPipelines.assignPipeline(ACTIVE_RADIANCE_PIPELINE, ShaderKey.ENTITIES_EYES);
        event.registerPipeline(ACTIVE_RADIANCE_PIPELINE);
    }

    static RenderType renderType(boolean lit) {
        if (emissivePass == null) {
            Minecraft.getInstance().getTextureManager().registerAndLoad(LOCATION, new IrisGlowAtlas());
            emissivePass = renderPass("tech_furnace_iris_emissive", EMISSIVE_PIPELINE);
            activeEmissivePass = renderPass("tech_furnace_iris_active", ACTIVE_EMISSIVE_PIPELINE);
            activeRadiancePass = renderPass("tech_furnace_iris_radiance", ACTIVE_RADIANCE_PIPELINE);
        }
        return lit ? activeEmissivePass : emissivePass;
    }

    static RenderType activeRadiance() {
        return activeRadiancePass;
    }

    private static RenderType renderPass(String name, RenderPipeline pipeline) {
        return RenderType.create(name, RenderSetup.builder(pipeline)
                .withTexture("Sampler0", LOCATION).useOverlay().sortOnUpload().createRenderSetup());
    }

    static int frame(int framePair, float blend) {
        return (framePair * STEPS + Math.round(blend * STEPS)) % FRAMES;
    }

    static float u(int frame, float u, Shading shading) {
        int offset = shading.ordinal() * STRIP_WIDTH;
        return (offset + frame % COLUMNS * STRIDE + PADDING + u * SIZE) / WIDTH;
    }

    static float v(int frame, int face, float v) {
        return ((frame / COLUMNS * FACES + face) * STRIDE + PADDING + v * SIZE) / HEIGHT;
    }

    static float cornerUv(float coordinate) {
        return (CORNER_START + coordinate * CORNER_PIXELS) / SIZE;
    }

    @Override
    public TextureContents loadContents(ResourceManager resources) throws IOException {
        int[][] sheets = new int[EnergyFlowPhase.FRAMES][];
        for (int i = 0; i < sheets.length; i++) {
            int source = EnergyFlowPhase.FRAME_ORDER[i];
            try (TextureContents contents = TextureContents.load(resources, id("textures/block/energy_flow_" + source + ".png"))) {
                sheets[i] = readSheet(contents.image());
            }
        }
        NativeImage atlas = new NativeImage(WIDTH, HEIGHT, true);
        for (int index = 0; index < FRAMES; index++) {
            int[] current = sheets[index / STEPS];
            int[] next = sheets[(index / STEPS + 1) % sheets.length];
            float blend = (float) (index % STEPS) / STEPS;
            for (int face = 0; face < FACES; face++) {
                writeTile(atlas, index, face, current, next, blend);
            }
        }
        return new TextureContents(atlas, null);
    }

    private static int[] readSheet(NativeImage image) {
        int[] sheet = new int[SIZE * SIZE * PANELS];
        for (int y = 0; y < SIZE * PANELS; y++) {
            int sourceY = (2 * y + 1) * image.getHeight() / (2 * SIZE * PANELS);
            for (int x = 0; x < SIZE; x++) {
                int sourceX = (2 * x + 1) * image.getWidth() / (2 * SIZE);
                sheet[y * SIZE + x] = image.getPixel(sourceX, sourceY);
            }
        }
        return sheet;
    }

    private static void writeTile(NativeImage atlas, int frame, int face, int[] current, int[] next, float blend) {
        int tileX = (frame % COLUMNS) * STRIDE + PADDING;
        int tileY = (frame / COLUMNS * FACES + face) * STRIDE + PADDING;
        boolean corner = face == CORNER;
        for (int y = -PADDING; y < SIZE + PADDING; y++) {
            float cornerRow = (y + 0.5F - CORNER_START) / CORNER_PIXELS;
            float cornerShade = corner
                    ? cornerShade(current, next, blend, cornerRow)
                    : 0;
            for (int x = -PADDING; x < SIZE + PADDING; x++) {
                int sample = corner ? CORNER_FIRST_ROW * SIZE + CORNER_SOURCE_X
                        : (face * SIZE + Math.clamp(y, 0, SIZE - 1)) * SIZE + Math.clamp(x, 0, SIZE - 1);
                int from = current[sample];
                int to = next[sample];
                float shade = corner ? cornerShade : ARGB.red(from) + (ARGB.red(to) - ARGB.red(from)) * blend;
                // Grayscale scales the selected RGB uniformly. Alpha is coverage only.
                int gray = Math.round(0.48F * 255 + 0.52F * shade);
                float activeShade = 0.82F * 255 + 0.18F * shade;
                float brightWeight = corner ? 1F : EnergyFlowContrast.brightWeight(shade / 255F);
                activeShade *= EnergyFlowContrast.shaderpackGain(brightWeight);
                int activeGray = Math.round(activeShade);
                boolean inside = corner
                        ? inCorner(x) && inCorner(y)
                        : x >= 0 && x < SIZE && y >= 0 && y < SIZE;
                int alpha = inside ? ARGB.alpha(from) : 0;
                // Keep transparent texels bright so filtering reduces coverage without dark fringes.
                if (alpha == 0 && !corner && ARGB.alpha(from) == 0) {
                    gray = 235;
                    activeGray = 255;
                }
                atlas.setPixel(tileX + x, tileY + y, ARGB.color(alpha, gray, gray, gray));
                atlas.setPixel(STRIP_WIDTH + tileX + x, tileY + y, ARGB.color(alpha, activeGray, activeGray, activeGray));
                if (!corner && alpha != 0 && brightWeight < 1F) {
                    // The eyes program raises RGB to 1.5 before tone mapping.
                    int darkGray = Math.round(255F * (float) Math.pow(1F - brightWeight, 2.0 / 3.0));
                    atlas.setPixel(2 * STRIP_WIDTH + tileX + x, tileY + y, ARGB.color(alpha, darkGray, darkGray, darkGray));
                }
            }
        }
    }

    private static boolean inCorner(int coordinate) {
        return coordinate >= CORNER_START && coordinate < CORNER_START + CORNER_PIXELS;
    }

    private static float cornerShade(int[] current, int[] next, float blend, float position) {
        float row = CORNER_FIRST_ROW + Math.clamp(position, 0F, 1F) * (CORNER_LAST_ROW - CORNER_FIRST_ROW);
        int first = (int) row;
        int index = first * SIZE + CORNER_SOURCE_X;
        int neighbor = Math.min(first + 1, CORNER_LAST_ROW) * SIZE + CORNER_SOURCE_X;
        float a = ARGB.red(current[index]) + (ARGB.red(next[index]) - ARGB.red(current[index])) * blend;
        float b = ARGB.red(current[neighbor]) + (ARGB.red(next[neighbor]) - ARGB.red(current[neighbor])) * blend;
        return a + (b - a) * (row - first);
    }

    @Override
    protected void doLoad(NativeImage image) {
        NativeImage[] levels = MipmapGenerator.generateMipLevels(LOCATION, new NativeImage[]{image}, MIP_LEVELS,
                MipmapStrategy.MEAN, 0.0F);
        try {
            close();
            var device = RenderSystem.getDevice();
            texture = device.createTexture(LOCATION::toString, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8, image.getWidth(), image.getHeight(), 1, levels.length);
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                    FilterMode.LINEAR, FilterMode.NEAREST, true);
            var encoder = device.createCommandEncoder();
            for (int i = 0; i < levels.length; i++) {
                NativeImage level = levels[i];
                encoder.writeToTexture(texture, level, i, 0, 0, 0, level.getWidth(), level.getHeight(), 0, 0);
            }
        } finally {
            // ReloadableTexture closes the base image.
            for (int i = 1; i < levels.length; i++) levels[i].close();
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(FornalhasTech.MODID, path);
    }
}
