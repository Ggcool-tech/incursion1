package id.galang.incursion;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class Incursion implements ClientModInitializer {
    private static final int IMPACT = 400; // ledakan pelan 20 detik
    private static boolean active;
    private static int age, approach;
    private static float yaw, shakeYaw, shakePitch;
    private static VertexBuffer earth, clouds, cracks;

    public static float strength() {
        if (!active) return 0f;
        float in = Math.min(1f, age / 100f);
        float out = MathHelper.clamp((approach + IMPACT - age) / 100f, 0f, 1f);
        return Math.min(in, out);
    }

    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register((d, access) -> d.register(literal("incursion")
            .then(literal("start").executes(c -> start(90))
                .then(argument("detik", IntegerArgumentType.integer(20, 1200))
                    .executes(c -> start(IntegerArgumentType.getInteger(c, "detik")))))
            .then(literal("stop").executes(c -> { active = false; return 1; }))));
        ClientTickEvents.END_CLIENT_TICK.register(Incursion::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> active = false);
        WorldRenderEvents.AFTER_SETUP.register(Incursion::renderSky);
        WorldRenderEvents.LAST.register(Incursion::renderWave);
        HudRenderCallback.EVENT.register((ctx, counter) -> renderFlash(ctx));
    }

    private static int start(int seconds) {
        MinecraftClient mc = MinecraftClient.getInstance();
        active = true;
        age = 0;
        approach = seconds * 20;
        yaw = mc.player.getYaw();
        shakeYaw = shakePitch = 0;
        mc.player.sendMessage(Text.literal("§cINCURSION DIMULAI"), true);
        sound("entity.wither.spawn", 0.6f, 0.5f);
        return 1;
    }

    private static void sound(String name, float volume, float pitch) {
        MinecraftClient.getInstance().getSoundManager().play(new PositionedSoundInstance(
            Identifier.of("minecraft", name), SoundCategory.MASTER, volume, pitch,
            SoundInstance.createRandom(), false, 0, SoundInstance.AttenuationType.NONE, 0, 0, 0, true));
    }

    private static void tick(MinecraftClient mc) {
        if (!active || mc.world == null || mc.player == null || mc.isPaused()) return;
        age++;
        float p = MathHelper.clamp((float) age / approach, 0, 1);
        int after = age - approach; // >= 0 berarti sudah nabrak

        // musik kiamat: detak jantung makin cepat, lonceng, gemuruh, raungan
        if (after < 0) {
            int beat = (int) MathHelper.lerp(p, 40, 9);
            if (age % beat == 0) sound("entity.warden.heartbeat", 0.5f + p * 0.5f, 0.8f + p * 0.3f);
            if (age % 160 == 20) sound("block.bell.resonate", 0.7f, 0.5f);
            if (age % 130 == 60) sound("entity.lightning_bolt.thunder", 0.4f + p * 0.6f, 0.5f);
            if (age % 220 == 110) sound("entity.ender_dragon.growl", 0.3f + p * 0.4f, 0.5f);
            if (p > 0.6f && age % 45 == 0) sound("entity.generic.explode", p * 0.5f, 0.5f);
            if (after == -100) sound("block.portal.trigger", 1f, 0.6f);
        } else {
            if (after == 0) {
                sound("entity.warden.sonic_boom", 1f, 0.5f);
                sound("entity.generic.explode", 1f, 0.5f);
                sound("entity.lightning_bolt.impact", 1f, 0.5f);
            }
            if (after < IMPACT - 100 && after % 14 == 7) sound("entity.generic.explode", 0.7f, 0.5f + mc.world.random.nextFloat() * 0.3f);
            if (after % 60 == 30) sound("entity.lightning_bolt.thunder", 0.8f, 0.5f);
            if (after == IMPACT - 110) sound("block.beacon.deactivate", 1f, 0.5f);
        }

        // getaran layar (selalu kembali ke posisi semula)
        float amp = after < 0 ? Math.max(0, p - 0.65f) * 1.6f : 2.2f * MathHelper.clamp(1f - after / (float) IMPACT, 0, 1);
        Random rnd = mc.world.random;
        float ny = (rnd.nextFloat() - 0.5f) * amp, np = (rnd.nextFloat() - 0.5f) * amp;
        mc.player.setYaw(mc.player.getYaw() - shakeYaw + ny);
        mc.player.setPitch(mc.player.getPitch() - shakePitch + np);
        shakeYaw = ny;
        shakePitch = np;

        for (int i = 0; i < 14 * strength(); i++) {
            double x = mc.player.getX() + rnd.nextDouble() * 40 - 20;
            double y = mc.player.getY() + rnd.nextDouble() * 12 - 2;
            double z = mc.player.getZ() + rnd.nextDouble() * 40 - 20;
            mc.world.addParticle(after >= 0 && i % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.WHITE_ASH, x, y, z, 0, 0.08, 0);
        }
        if (age >= approach + IMPACT) active = false;
    }

    // ---------- noise untuk tekstur ----------
    private static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

    private static float noise(float x, float y, float z) {
        int xi = MathHelper.floor(x), yi = MathHelper.floor(y), zi = MathHelper.floor(z);
        float u = x - xi, v = y - yi, w = z - zi;
        u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v); w = w * w * (3 - 2 * w);
        return (float) MathHelper.lerp3(u, v, w,
            hash(xi, yi, zi), hash(xi + 1, yi, zi), hash(xi, yi + 1, zi), hash(xi + 1, yi + 1, zi),
            hash(xi, yi, zi + 1), hash(xi + 1, yi, zi + 1), hash(xi, yi + 1, zi + 1), hash(xi + 1, yi + 1, zi + 1));
    }

    private static float fbm(float x, float y, float z) {
        float sum = 0, a = 0.5f;
        for (int i = 0; i < 6; i++) {
            sum += a * noise(x, y, z);
            x = x * 2.03f + 11; y = y * 2.03f + 7; z = z * 2.03f + 3;
            a *= 0.5f;
        }
        return sum;
    }

    private static float[] mix(float[] a, float[] b, float t) {
        t = MathHelper.clamp(t, 0, 1);
        return new float[]{MathHelper.lerp(t, a[0], b[0]), MathHelper.lerp(t, a[1], b[1]),
                           MathHelper.lerp(t, a[2], b[2]), MathHelper.lerp(t, a[3], b[3])};
    }

    private static float[] rgb(int c, float a) {
        return new float[]{c >> 16 & 255, c >> 8 & 255, c & 255, a};
    }

    private static float light(Vector3f n) {
        float d = n.x * -0.45f + n.y * 0.35f + n.z * -0.82f;
        return 0.28f + 0.82f * MathHelper.clamp(d * 0.7f + 0.45f, 0, 1);
    }

    private static float[] earthColor(Vector3f n) {
        float h = fbm(n.x * 2.1f + 5, n.y * 2.1f, n.z * 2.1f);
        float moist = fbm(n.x * 3.5f, n.y * 3.5f + 9, n.z * 3.5f);
        float detail = fbm(n.x * 18, n.y * 18, n.z * 18);
        h += (detail - 0.5f) * 0.12f;
        float[] c;
        if (h < 0.5f) {
            c = mix(rgb(0x06163A, 255), rgb(0x1B5C8C, 255), (h - 0.36f) / 0.14f);
        } else {
            c = mix(rgb(0x9C8456, 255), rgb(0x1F4A26, 255), (moist - 0.4f) * 6);
            c = mix(c, rgb(0x6B5A45, 255), (h - 0.6f) * 12);
            c = mix(c, rgb(0xD8D8D8, 255), (h - 0.68f) * 20);
        }
        c = mix(c, rgb(0xE8EEF2, 255), (Math.abs(n.y) + detail * 0.2f - 0.93f) * 12);
        float l = light(n) * (0.88f + detail * 0.24f);
        return new float[]{Math.min(255, c[0] * l), Math.min(255, c[1] * l), Math.min(255, c[2] * l), 255};
    }

    private static float[] cloudColor(Vector3f n) {
        float wx = fbm(n.x * 2, n.y * 2, n.z * 2), wz = fbm(n.z * 2 + 20, n.x * 2, n.y * 2);
        float d = fbm(n.x * 3 + wx * 3, n.y * 8 + wz * 2, n.z * 3 + wz * 3);
        float a = MathHelper.clamp((d - 0.47f) * 4.5f, 0, 1) * 225;
        float l = 245 * light(n);
        return new float[]{Math.min(255, l), Math.min(255, l), Math.min(255, l * 1.02f), a};
    }

    private static float[] crackColor(Vector3f n) {
        float v = Math.abs(fbm(n.x * 5 + 31, n.y * 5, n.z * 5) - 0.5f);
        float glow = MathHelper.clamp(1 - v * 28, 0, 1);
        return new float[]{255, 80 + 170 * glow * glow, 20 + 80 * glow * glow * glow, glow * 255};
    }

    private interface Painter { float[] color(Vector3f n); }

    // bola halus, dihitung sekali lalu disimpan di GPU (ringan)
    private static VertexBuffer sphere(int lon, int lat, float radius, Painter painter) {
        Vector3f[] pos = new Vector3f[(lat + 1) * (lon + 1)];
        float[][] col = new float[pos.length][];
        for (int j = 0; j <= lat; j++) for (int i = 0; i <= lon; i++) {
            float a = ((float) j / lat - 0.5f) * MathHelper.PI;
            float b = (float) (i % lon) / lon * MathHelper.TAU;
            Vector3f n = new Vector3f(MathHelper.cos(a) * MathHelper.cos(b), MathHelper.sin(a), MathHelper.cos(a) * MathHelper.sin(b));
            int k = j * (lon + 1) + i;
            col[k] = painter.color(n);
            pos[k] = new Vector3f(n).mul(radius);
        }
        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int j = 0; j < lat; j++) for (int i = 0; i < lon; i++) {
            int k = j * (lon + 1) + i;
            for (int q : new int[]{k, k + lon + 1, k + lon + 2, k + 1}) {
                buf.vertex(pos[q].x, pos[q].y, pos[q].z).color((int) col[q][0], (int) col[q][1], (int) col[q][2], (int) col[q][3]);
            }
        }
        VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vb.bind();
        vb.upload(buf.end());
        VertexBuffer.unbind();
        return vb;
    }

    private static void draw(VertexBuffer vb, Matrix4f m, Matrix4f projection, float alpha) {
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        vb.bind();
        vb.draw(m, projection, GameRenderer.getPositionColorProgram());
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    private static Matrix4fStack begin() {
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        return mv;
    }

    private static void end(Matrix4fStack mv) {
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static Vector3f direction(float elevationDeg, float yawDeg) {
        float e = elevationDeg * MathHelper.RADIANS_PER_DEGREE, y = yawDeg * MathHelper.RADIANS_PER_DEGREE;
        return new Vector3f(-MathHelper.sin(y) * MathHelper.cos(e), MathHelper.sin(e), MathHelper.cos(y) * MathHelper.cos(e));
    }

    // cincin / piringan bercahaya yang menghadap pemain
    private static void glow(Matrix4f view, Vector3f dir, float dist, float inner, float outer, int color, int alpha) {
        Vector3f u = new Vector3f(dir).cross(0, 1, 0).normalize();
        Vector3f v = new Vector3f(dir).cross(u).normalize();
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int i = 0; i < 64; i++) {
            float[][] q = {{inner, i, alpha}, {outer, i, 0}, {outer, i + 1, 0}, {inner, i + 1, alpha}};
            for (float[] c : q) {
                float a = c[1] / 64f * MathHelper.TAU;
                float cu = MathHelper.cos(a) * c[0], sv = MathHelper.sin(a) * c[0];
                b.vertex(view, dir.x * dist + u.x * cu + v.x * sv, dir.y * dist + u.y * cu + v.y * sv, dir.z * dist + u.z * cu + v.z * sv)
                 .color(color >> 16 & 255, color >> 8 & 255, color & 255, (int) c[2]);
            }
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---------- langit + planet (sebelum terrain) ----------
    private static void renderSky(WorldRenderContext ctx) {
        if (!active) return;
        if (earth == null) {
            earth = sphere(320, 160, 1f, Incursion::earthColor);
            clouds = sphere(224, 112, 1.018f, Incursion::cloudColor);
            cracks = sphere(224, 112, 1.022f, Incursion::crackColor);
        }
        float time = age + ctx.tickCounter().getTickDelta(false);
        float s = strength();
        float p = MathHelper.clamp(time / approach, 0, 1);
        float boom = MathHelper.clamp((time - approach) / IMPACT, 0, 1);
        float dist = MinecraftClient.getInstance().options.getClampedViewDistance() * 16f * 1.5f;
        Matrix4f view = new Matrix4f(ctx.positionMatrix());
        Matrix4f proj = ctx.projectionMatrix();
        Matrix4fStack mv = begin();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        BufferBuilder sky = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        float k = dist * 1.7f;
        for (int lat = -8; lat < 8; lat++) for (int lon = 0; lon < 32; lon++) {
            int[][] corner = {{lat, lon}, {lat + 1, lon}, {lat + 1, lon + 1}, {lat, lon + 1}};
            for (int[] c : corner) {
                float a = c[0] / 8f * MathHelper.HALF_PI, b = c[1] / 32f * MathHelper.TAU;
                float x = MathHelper.cos(a) * MathHelper.cos(b), y = MathHelper.sin(a), z = MathHelper.cos(a) * MathHelper.sin(b);
                float up = Math.max(0, y);
                float streak = fbm(x * 3 + time * 0.002f, y * 9, z * 3); // awan merah bergerak
                float l = 0.65f + streak * 0.75f;
                sky.vertex(view, k * x, k * y, k * z)
                   .color((int) Math.min(255, (185 - 135 * up) * l), (int) ((42 - 34 * up) * l), (int) ((30 - 18 * up) * l), (int) (248 * s));
            }
        }
        BufferRenderer.drawWithGlobalProgram(sky.end());

        // bumi kedua, jauh di belakang (incursion tiga arah)
        float farR = dist * 0.085f;
        Vector3f farDir = direction(48, yaw + 62);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        draw(earth, new Matrix4f(view).translate(farDir.x * dist, farDir.y * dist, farDir.z * dist).scale(farR).rotateY(2.4f), proj, s * 0.8f);
        RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);

        // bumi utama: makin cepat, turun ke cakrawala
        float eased = (float) Math.pow(p, 2.2);
        float angle = (9 + 51 * eased + 4 * boom) * MathHelper.RADIANS_PER_DEGREE;
        float radius = dist * MathHelper.sin(angle);
        Vector3f dir = direction(36 - 18 * eased - 6 * boom, yaw);
        float rim = dist * (float) Math.tan(angle);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        glow(view, dir, dist, rim * 0.97f, rim * 1.14f, p > 0.75f ? 0xFF8840 : 0x8CC4FF, (int) (170 * s));
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);

        Matrix4f base = new Matrix4f(view).translate(dir.x * dist, dir.y * dist, dir.z * dist).scale(radius).rotateZ(0.35f);
        draw(earth, new Matrix4f(base).rotateY(time * 0.0009f), proj, s);
        draw(clouds, new Matrix4f(base).rotateY(time * 0.0016f), proj, s);
        float crack = MathHelper.clamp((p - 0.72f) * 3.5f + boom * 2, 0, 1);
        if (crack > 0) draw(cracks, new Matrix4f(base).rotateY(time * 0.0009f), proj, crack * s);

        // serpihan batu yang hancur dari planet
        float burst = Math.max(0, p - 0.55f) * 0.5f + boom * 2.5f;
        if (burst > 0) {
            BufferBuilder rock = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            Random rnd = Random.create(42);
            Vector3f q = new Vector3f();
            for (int n = 0; n < 350; n++) {
                q.set(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f).normalize();
                q.mul(1.03f + rnd.nextFloat() * burst);
                float h = 0.004f + rnd.nextFloat() * rnd.nextFloat() * 0.03f;
                int shade = 40 + rnd.nextInt(70);
                boolean hot = rnd.nextInt(5) == 0;
                float[][] c = {{-h,-h,0},{h,-h*0.4f,0},{h*0.5f,h,0},{-h*0.8f,h*0.6f,0}};
                for (float[] o : c) {
                    rock.vertex(base, q.x + o[0], q.y + o[1], q.z + o[2])
                        .color(hot ? 255 : shade, hot ? 130 : shade * 3 / 4, hot ? 40 : shade * 2 / 3, (int) (255 * s));
                }
            }
            BufferRenderer.drawWithGlobalProgram(rock.end());
        }

        // bola api di titik tabrakan, membesar pelan
        if (boom > 0) {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            Vector3f hit = direction(2, yaw);
            float size = dist * (0.1f + 1.3f * boom);
            glow(view, hit, dist, 0, size, 0xFF5010, (int) (255 * s));
            glow(view, hit, dist, 0, size * 0.55f, 0xFFD080, (int) (255 * s));
            glow(view, hit, dist, 0, size * 0.25f, 0xFFFFFF, (int) (255 * s));
        }

        // supaya terrain tetap menutupi planet
        RenderSystem.depthMask(true);
        RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);
        end(mv);
    }

    // ---------- gelombang api yang menyapu world ----------
    private static void renderWave(WorldRenderContext ctx) {
        if (!active || age < approach) return;
        float t = (age + ctx.tickCounter().getTickDelta(false) - approach) / (IMPACT * 0.7f);
        if (t > 1) return;
        float far = MinecraftClient.getInstance().options.getClampedViewDistance() * 16f;
        float r = MathHelper.lerp(t, far, 2f);
        Matrix4f view = new Matrix4f(ctx.positionMatrix());
        Matrix4fStack mv = begin();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int i = 0; i < 96; i++) {
            float a = i / 96f * MathHelper.TAU, c = (i + 1) / 96f * MathHelper.TAU;
            float h1 = 18 + 30 * noise(i * 0.4f, age * 0.08f, 0), h2 = 18 + 30 * noise((i + 1) % 96 * 0.4f, age * 0.08f, 0);
            b.vertex(view, r * MathHelper.cos(a), -40, r * MathHelper.sin(a)).color(255, 190, 90, 220);
            b.vertex(view, r * MathHelper.cos(c), -40, r * MathHelper.sin(c)).color(255, 190, 90, 220);
            b.vertex(view, r * MathHelper.cos(c), h2, r * MathHelper.sin(c)).color(255, 60, 10, 0);
            b.vertex(view, r * MathHelper.cos(a), h1, r * MathHelper.sin(a)).color(255, 60, 10, 0);
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
        end(mv);
    }

    // ---------- kilatan dan layar memutih pelan ----------
    private static void renderFlash(DrawContext ctx) {
        if (!active || age < approach) return;
        int after = age - approach;
        float hit = MathHelper.clamp(1 - after / 30f, 0, 1) * 0.85f;
        float white = after < IMPACT - 160 ? 0 : MathHelper.clamp((after - (IMPACT - 160)) / 60f, 0, 1)
                * MathHelper.clamp((IMPACT - after) / 80f, 0, 1);
        int a = (int) (255 * Math.max(hit, white));
        if (a > 3) ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), a << 24 | 0xFFF4E6);
    }
}
