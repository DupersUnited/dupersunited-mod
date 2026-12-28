package wtf.dupers.dupersunited.mixin.render;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.modules.render.FreeLookModule;
import wtf.dupers.dupersunited.modules.render.FreecamModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow private Entity entity;
    @Shadow private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);
    @Shadow
    protected abstract void setPosition(Vec3 position);

    // Vanilla builds the culling frustum immediately after aligning the camera.
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void afterAlignWithEntity(float tickDelta, CallbackInfo ci) {
        FreecamModule freecam = MainClient.MODULE_MANAGER.getModule(FreecamModule.class);
        if (freecam != null && freecam.isEnabled() && entity != null) {
            this.setPosition(new Vec3(freecam.getLerpedX(tickDelta), freecam.getLerpedY(tickDelta), freecam.getLerpedZ(tickDelta)));
            this.setRotation((float) freecam.getLerpedYaw(tickDelta), (float) freecam.getLerpedPitch(tickDelta));
            return;
        }

        if (entity == null || !detached) return;

        FreeLookModule freeLook = MainClient.MODULE_MANAGER.getModule(FreeLookModule.class);
        if (freeLook == null || !freeLook.isEnabled()) return;

        float yaw = freeLook.cameraYaw + 180f;
        float pitch = freeLook.cameraPitch;
        Vec3 eye = entity.getPosition(tickDelta).add(0, entity.getEyeHeight(), 0);
        this.setPosition(eye.subtract(Vec3.directionFromRotation(pitch, yaw).scale(4.0)));
        this.setRotation(yaw, pitch);
    }
}
