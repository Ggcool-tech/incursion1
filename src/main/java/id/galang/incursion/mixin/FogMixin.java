package id.galang.incursion.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import id.galang.incursion.Incursion;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BackgroundRenderer.class)
public class FogMixin {
    @Shadow private static float red;
    @Shadow private static float green;
    @Shadow private static float blue;

    @Inject(method = "render", at = @At("TAIL"))
    private static void redFog(Camera camera, float delta, ClientWorld world, int distance, float darkness, CallbackInfo ci) {
        float s = Incursion.strength();
        if (s <= 0) return;
        red = MathHelper.lerp(s, red, 0.62f);
        green = MathHelper.lerp(s, green, 0.10f);
        blue = MathHelper.lerp(s, blue, 0.10f);
        RenderSystem.clearColor(red, green, blue, 0);
    }
}
