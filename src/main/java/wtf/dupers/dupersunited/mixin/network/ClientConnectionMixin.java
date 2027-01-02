package wtf.dupers.dupersunited.mixin.network;

import wtf.dupers.dupersunited.features.glitchutils.packetlogger.PacketLogger;
import wtf.dupers.dupersunited.features.glitchutils.packetlogger.PacketLogEntry;
import io.netty.channel.ChannelFutureListener;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.features.macrogui.GuiMacro;
import wtf.dupers.dupersunited.features.glitchutils.PacketPauseManager;
import wtf.dupers.dupersunited.modules.render.FreecamModule;
import wtf.dupers.dupersunited.api.module.Module;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static wtf.dupers.dupersunited.MainClient.mc;
import static wtf.dupers.dupersunited.features.glitchutils.SaveGuiManager.deadGui;
import static wtf.dupers.dupersunited.features.glitchutils.SaveGuiManager.savedScreen;

@Mixin(Connection.class)
public class ClientConnectionMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void onSend(Packet<?> packet, CallbackInfo ci) {
        if (PacketPauseManager.shouldPause(packet)) {
            PacketPauseManager.queue(packet);
            ci.cancel();
            return;
        }

        for (Module module : MainClient.MODULE_MANAGER.modules()) {
            if (module.isEnabled()) {
                module.onPacketSend(packet);
                if (module.shouldCancelPacket(packet)) {
                    ci.cancel();
                    return;
                }
            }
        }

        if (packet instanceof ServerboundContainerClosePacket && savedScreen != null) {
            mc.execute(() -> {
                if (!deadGui) {
                    deadGui = true;
                    MainCommand.sendMessage(Component.literal("Your saved GUI was closed by the client.").withStyle(ChatFormatting.RED), true);
                }
            });
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void onSendForLogger(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        PacketLogger.log(packet, PacketLogEntry.Direction.OUT);
    }

    @Inject(method = "channelInactive(Lio/netty/channel/ChannelHandlerContext;)V", at = @At("HEAD"))
    private void onDisconnectForLogger(ChannelHandlerContext ctx, CallbackInfo ci) {
        if (((Connection) (Object) this).getPacketListener() instanceof ClientGamePacketListener) {
            PacketLogger.logDisconnect();
        }
    }

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
        at = @At("HEAD"))
    private void onReceive(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
        for (Module module : MainClient.MODULE_MANAGER.modules()) {
            if (module.isEnabled()) module.onPacketReceive(packet);
        }

        PacketLogger.log(packet, PacketLogEntry.Direction.IN);

        if (packet instanceof ClientboundPlayerCombatKillPacket death) {
            if (mc.player != null && death.playerId() == mc.player.getId()) {
                mc.execute(() -> {
                    FreecamModule mod = MainClient.MODULE_MANAGER.getModule(FreecamModule.class);
                    if (mod != null && mod.isEnabled()) mod.setEnabled(false);
                });
            }
        }

        if (packet instanceof ClientboundRespawnPacket) {
            mc.execute(() -> {
                FreecamModule freecam = MainClient.MODULE_MANAGER.getModule(FreecamModule.class);
                if (freecam != null && freecam.isEnabled()) freecam.setEnabled(false);
            });
        }

        if (packet instanceof ClientboundContainerClosePacket || packet instanceof ClientboundOpenScreenPacket) {
            mc.execute(() -> {
                if (GuiMacro.getInstance().isRecording) {
                    GuiMacro.getInstance().registerCloseGui();
                }
                if (!deadGui && savedScreen != null) {
                    deadGui = true;
                    MainCommand.sendMessage(Component.literal("Your saved GUI was closed by the server.").withStyle(ChatFormatting.RED), true);
                }
            });
        }
    }
}
