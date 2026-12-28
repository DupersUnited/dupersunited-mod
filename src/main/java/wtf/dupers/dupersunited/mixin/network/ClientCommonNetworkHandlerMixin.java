package wtf.dupers.dupersunited.mixin.network;

import wtf.dupers.dupersunited.features.glitchutils.GuiPacketDelayManager;
import wtf.dupers.dupersunited.features.glitchutils.PacketPauseManager;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.dupers.dupersunited.utils.ServerUtils;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonNetworkHandlerMixin {

    @Shadow
    @Final
    protected Connection connection;

    @Inject(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V", at = @At("TAIL"))
    private void dupersunited$trackBackendBrand(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (packet.payload() instanceof BrandPayload(String brand1)) {
            ServerUtils.setBackendBrand(connection, brand1);
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void dupersunited$pausePackets(Packet<?> packet, CallbackInfo ci) {
        if (PacketPauseManager.isReleasing()) {
            this.connection.send(packet);
            ci.cancel();
            return;
        }

        if (PacketPauseManager.shouldPause(packet)) {
            PacketPauseManager.queue(packet);
            ci.cancel(); // prevent it from actually sending (shocked face emoji tone 2)
            return;
        }

        if (GuiPacketDelayManager.shouldPause(packet)) {
            GuiPacketDelayManager.queue(packet);
            ci.cancel();
            return;
        }

        if (GuiPacketDelayManager.isReleasing()) {
            this.connection.send(packet);
            ci.cancel();
            return;
        }

        this.connection.send(packet);
        ci.cancel();
    }
}