package wtf.dupers.dupersunited.mixin.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.server.packs.repository.KnownPack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.dupers.dupersunited.utils.ServerUtils;

@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ConfigurationNetworkHandlerMixin extends ClientCommonPacketListenerImpl {

    protected ConfigurationNetworkHandlerMixin(Minecraft minecraft, Connection connection, CommonListenerCookie cookie) {
        super(minecraft, connection, cookie);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dupersunited$resetBackend(Minecraft minecraft, Connection connection, CommonListenerCookie cookie, CallbackInfo ci) {
        ServerUtils.resetBackendInfo(connection);
    }

    @Inject(method = "handleSelectKnownPacks", at = @At("TAIL"))
    private void dupersunited$onSelectKnownPacks(ClientboundSelectKnownPacks packet, CallbackInfo ci) {
        for (KnownPack pack : packet.knownPacks()) {
            if ("minecraft".equals(pack.namespace()) && "core".equals(pack.id()) && !pack.version().isBlank()) {
                ServerUtils.setBackendVersion(connection, pack.version());
                return;
            }
        }
    }
}