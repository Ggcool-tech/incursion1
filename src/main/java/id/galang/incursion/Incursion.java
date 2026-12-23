package id.galang.incursion;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class Incursion implements ClientModInitializer {
    private static boolean active;
    private static int age, duration;
    private static float yaw;
    private static final int R = 26; // radius planet dalam blok mini
    private record Face(float[] v, int r, int g, int b) {}
    private static final List<Face> PLANET = new ArrayList<>();

    public static float strength() {
        return active ? Math.min(1f, age / 100f) : 0f;
    }

    @Override
    public void onInitializeClient() {
        buildPlanet();
        ClientCommandRegistrationCallback.EVENT.register((d, access) -> d.register(literal("incursion")
            .then(literal("start").executes(c -> start(120))
                .then(argument("detik", IntegerArgumentType.integer(10, 1200))
                    .executes(c -> start(IntegerArgumentType.getInteger(c, "detik")))))
            .then(literal("stop").executes(c -> { active = false; return 1; }))));
        ClientTickEvents.END_CLIENT_TICK.register(Incursion::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> active = false);
        WorldRenderEvents.AFTER_SETUP.register(Incursion::render);
    }

    private static int start(int seconds) {
        MinecraftClient mc = MinecraftClient.getInstance();
        active = true;
        age = 0;
        duration = seconds * 20;
        yaw = mc.player.getYaw(); // planet muncul di arah pandanganmu
        mc.player.sendMessage(Text.literal("§cINCURSION DIMULAI"), true);
        return 1;
    }

    private static void tick(MinecraftClient mc) {
        if (!active || mc.world == null || mc.player == null || mc.isPaused()) return;
        age++;
        Random rnd = mc.world.random;
        for (int i = 0; i < 12 * strength(); i++) {
            double x = mc.player.getX() + rnd.nextDouble() * 40 - 20;
            double y = mc.player.getY() + rnd.nextDouble() * 12 - 2;
            double z = mc.player.getZ() + rnd.nextDouble() * 40 - 20;
            mc.world.addParticle(rnd.nextBoolean() ? ParticleTypes.WHITE_ASH : ParticleTypes.END_ROD, x, y, z, 0, 0.06, 0);
        }
        if (age % 90 == 1) {
            mc.player.playSound(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 0.5f);
        }
    }

    // --- Planet voxel ---
    private static boolean solid(int x, int y, int z) {
        return x * x + y * y + z * z <= R * R;
    }

    private static double noise(int x, int y, int z) {
        return Math.sin(x * 0.17 + Math.sin(z * 0.11) * 2) + Math.sin(y * 0.19 + Math.sin(x * 0.13) * 2)
             + Math.sin(z * 0.15 + Math.sin(y * 0.09) * 2) + 0.4 * Math.sin((x + y - z) * 0.45);
    }

    private static void buildPlanet() {
        int[][] dirs = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        float[] shade = {0.8f, 0.7f, 1f, 0.55f, 0.9f, 0.75f};
        for (int x = -R; x <= R; x++) for (int y = -R; y <= R; y++) for (int z = -R; z <= R; z++) {
            if (!solid(x, y, z)) continue;
            double n = noise(x, y, z);
            int color = n < 0.2 ? 0x3355BB : n < 0.45 ? 0xD8CB8F : n < 1.6 ? 0x5F9F3F : 0xD6C78A;
            for (int i = 0; i < 6; i++) {
                int[] d = dirs[i];
                if (!solid(x + d[0], y + d[1], z + d[2])) addFace(x, y, z, i, color, shade[i]);
            }
        }
        // awan
        int c = R + 2;
        for (int x = -c; x <= c; x++) for (int y = -c; y <= c; y++) for (int z = -c; z <= c; z++) {
            double len = Math.sqrt(x * x + y * y + z * z);
            if (len > c - 0.5 && len <= c + 0.5 && noise(z * 2, x * 2, y * 3) > 1.5) {
                for (int i = 0; i < 6; i++) addFace(x, y, z, i, 0xF4F4F4, shade[i]);
            }
        }
    }

    private static void addFace(int x, int y, int z, int dir, int color, float s) {
        int[][][] q = {
            {{1,0,0},{1,1,0},{1,1,1},{1,0,1}}, {{0,0,0},{0,0,1},{0,1,1},{0,1,0}},
            {{0,1,0},{0,1,1},{1,1,1},{1,1,0}}, {{0,0,0},{1,0,0},{1,0,1},{0,0,1}},
            {{0,0,1},{1,0,1},{1,1,1},{0,1,1}}, {{0,0,0},{0,1,0},{1,1,0},{1,0,0}}};
        float[] v = new float[12];
        for (int i = 0; i < 4; i++) {
            v[i * 3] = x + q[dir][i][0] - 0.5f;
            v[i * 3 + 1] = y + q[dir][i][1] - 0.5f;
            v[i * 3 + 2] = z + q[dir][i][2] - 0.5f;
        }
        PLANET.add(new Face(v, (int) ((color >> 16 & 255) * s), (int) ((color >> 8 & 255) * s), (int) ((color & 255) * s)));
    }

    // --- Render: digambar setelah langit, sebelum terrain ---
    private static void render(WorldRenderContext ctx) {
        if (!active) return;
        float delta = ctx.tickCounter().getTickDelta(false);
        float time = age + delta;
        float s = strength();
        float progress = MathHelper.clamp(time / duration, 0, 1);
        float dist = MinecraftClient.getInstance().options.getClampedViewDistance() * 16f * 1.5f;
        Matrix4f view = new Matrix4f(ctx.positionMatrix());

        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // langit merah
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        BufferBuilder sky = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        float k = dist * 1.6f;
        for (int lat = -6; lat < 6; lat++) for (int lon = 0; lon < 24; lon++) {
            int[][] corner = {{lat, lon}, {lat + 1, lon}, {lat + 1, lon + 1}, {lat, lon + 1}};
            for (int[] p : corner) {
                float a = p[0] / 6f * MathHelper.HALF_PI;
                float b = p[1] / 24f * MathHelper.TAU;
                float up = Math.max(0, MathHelper.sin(a));
                sky.vertex(view, k * MathHelper.cos(a) * MathHelper.cos(b), k * MathHelper.sin(a), k * MathHelper.cos(a) * MathHelper.sin(b))
                   .color((int) (190 - 90 * up), (int) (45 - 35 * up), (int) (40 - 25 * up), (int) (245 * s));
            }
        }
        BufferRenderer.drawWithGlobalProgram(sky.end());

        // planet
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        float angle = (10 + 34 * progress) * MathHelper.RADIANS_PER_DEGREE; // makin besar = makin dekat
        float scale = dist * MathHelper.sin(angle) / R;
        float elev = 32 * MathHelper.RADIANS_PER_DEGREE;
        float yr = yaw * MathHelper.RADIANS_PER_DEGREE;
        Matrix4f m = new Matrix4f(view)
            .translate(-MathHelper.sin(yr) * MathHelper.cos(elev) * dist, MathHelper.sin(elev) * dist,
                       MathHelper.cos(yr) * MathHelper.cos(elev) * dist)
            .scale(scale)
            .rotateZ(0.4f)
            .rotateY(time * 0.0015f);

        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        Vector3f p = new Vector3f();
        for (Face f : PLANET) {
            for (int i = 0; i < 4; i++) {
                buf.vertex(m, f.v[i * 3], f.v[i * 3 + 1], f.v[i * 3 + 2]).color(f.r, f.g, f.b, (int) (255 * s));
            }
        }
        // serpihan yang lepas dari planet
        Random rnd = Random.create(42);
        for (int n = 0; n < 220; n++) {
            p.set(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f).normalize();
            float out = R + 3 + (rnd.nextFloat() * 14 + time * 0.04f) % 14;
            p.mul(out);
            float h = 0.2f + rnd.nextFloat() * 0.6f;
            int col = rnd.nextBoolean() ? 90 : 160;
            float[][] q = {{-h,-h,0},{h,-h,0},{h,h,0},{-h,h,0}, {0,-h,-h},{0,-h,h},{0,h,h},{0,h,-h}, {-h,0,-h},{h,0,-h},{h,0,h},{-h,0,h}};
            for (float[] c : q) {
                buf.vertex(m, p.x + c[0], p.y + c[1], p.z + c[2]).color(col, col * 2 / 3, col / 2, (int) (255 * s));
            }
        }
        BufferRenderer.drawWithGlobalProgram(buf.end());

        // supaya terrain tetap menutupi planet
        RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }
}
