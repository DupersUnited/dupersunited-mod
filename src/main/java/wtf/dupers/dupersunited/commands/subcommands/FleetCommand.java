package wtf.dupers.dupersunited.commands.subcommands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.api.command.Command;
import wtf.dupers.dupersunited.features.fleet.FleetNet;
import wtf.dupers.dupersunited.features.fleet.FleetRunOptions;
import wtf.dupers.dupersunited.modules.ModuleManager;
import wtf.dupers.dupersunited.modules.glitcha.FleetModule;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public final class FleetCommand extends Command {
    public FleetCommand() {
        super("fleet", "Control multiple Minecraft clients with one client.");
    }

    @Override
    public void build(LiteralArgumentBuilder<FabricClientCommandSource> builder, CommandBuildContext registryAccess) {
        builder.executes(_ -> {
            String msg = switch (FleetNet.state()) {
                case HOSTING -> "hosting locally. Use /du fleet list to see workers.";
                case CONNECTING -> "connecting to local host. Use /du fleet disconnect to cancel.";
                case CONNECTED -> "currently connected.";
                case IDLE -> "idle. Enable Fleet in Host mode to host locally, or use /du fleet connect <port> to join.";
            };
            ModuleManager.moduleLog("Fleet", msg);
            return 1;
        })
        .then(literal("host")
            .executes(_ -> FleetNet.host(8778) ? 1 : 0)
            .then(argument("port", IntegerArgumentType.integer(1024, 65535))
                .executes(c -> FleetNet.host(IntegerArgumentType.getInteger(c, "port")) ? 1 : 0)))
        .then(literal("connect")
            .executes(_ -> {
                return FleetNet.connect(8778) ? 1 : 0;
            })
            .then(argument("port", IntegerArgumentType.integer(1024, 65535))
                .executes(c -> {
                    return FleetNet.connect(IntegerArgumentType.getInteger(c, "port")) ? 1 : 0;
                })))
        .then(literal("disconnect")
            .executes(_ -> disconnect()))
        .then(literal("stop")
            .executes(_ -> disconnect()))
        .then(literal("status")
            .executes(_ -> {
                FleetNet.State state = FleetNet.state();
                FleetModule module = MainClient.getModule(FleetModule.class);
                String port = module == null ? "?"
                    : String.valueOf(state == FleetNet.State.IDLE ? module.getConfiguredPort() : module.getActivePort());
                var workers = FleetNet.workers();
                String msg = "state: " + state + ", port: " + port + ", workers (" + workers.size() + ")"
                    + (workers.isEmpty() ? "." : ": " + FleetNet.workerNames());
                ModuleManager.moduleLog("Fleet", msg);
                return 1;
            }))
        .then(literal("say")
            .then(argument("message", StringArgumentType.greedyString())
                .executes(c -> {
                    FleetNet.State state = FleetNet.state();
                    if (state == FleetNet.State.IDLE) {
                        ModuleManager.moduleLog("Fleet", "not hosting or connected.");
                        return 0;
                    }
                    if (state == FleetNet.State.CONNECTING) {
                        ModuleManager.moduleLog("Fleet", "still connecting.");
                        return 0;
                    }
                    FleetRunOptions options;
                    try {
                        options = FleetRunOptions.parse(StringArgumentType.getString(c, "message"));
                    } catch (IllegalArgumentException e) {
                        c.getSource().sendError(Component.literal(e.getMessage()));
                        return 0;
                    }
                    if (options.payload().isBlank()) {
                        c.getSource().sendError(Component.literal("Usage: /du fleet say [delay:10s] [stagger:3s] <message>"));
                        return 0;
                    }
                    FleetNet.say(options.payload(), options.delayMs(), options.staggerMs());
                    return 1;
                })))
        .then(literal("list")
            .executes(_ -> {
                FleetNet.State state = FleetNet.state();
                if (state != FleetNet.State.HOSTING && state != FleetNet.State.CONNECTED) {
                    ModuleManager.moduleLog("Fleet", "not hosting or connected.");
                    return 1;
                }
                var workers = FleetNet.workers();
                if (workers.isEmpty()) ModuleManager.moduleLog("Fleet", "no workers.");
                else ModuleManager.moduleLog("Fleet", "workers (" + workers.size() + "): " + FleetNet.workerNames());
                return 1;
            }));
    }

    private int disconnect() {
        if (FleetNet.state() == FleetNet.State.IDLE) {
            ModuleManager.moduleLog("Fleet", "not running.");
        } else {
            FleetNet.stop();
            ModuleManager.moduleLog("Fleet", "stopped.");
        }
        return 1;
    }
}
