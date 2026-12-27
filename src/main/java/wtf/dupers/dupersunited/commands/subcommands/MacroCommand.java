package wtf.dupers.dupersunited.commands.subcommands;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.SharedVariables;
import wtf.dupers.dupersunited.api.command.Command;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.macros.MacroManager;
import wtf.dupers.dupersunited.features.fleet.FleetNet;
import wtf.dupers.dupersunited.features.fleet.FleetRunOptions;
import wtf.dupers.dupersunited.features.screens.macroscreen.MacroEditorScreen;
import wtf.dupers.dupersunited.features.screens.macroscreen.MacroScreen;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class MacroCommand extends Command {
    public MacroCommand() {
        super("macro", "Record, run, and manage macros.");
    }

    private static SuggestionProvider<FabricClientCommandSource> macroNames() {
        return (ctx, sb) -> {
            Macros.getInstance().getMacroNames().forEach(sb::suggest);
            return sb.buildFuture();
        };
    }

    @Override
    public void build(LiteralArgumentBuilder<FabricClientCommandSource> builder, CommandBuildContext registryAccess) {
        builder
            .then(literal("record")
                .executes(ctx -> {
                    if (!Macros.getInstance().prepareRecording(null, "Any")) return 0;
                    String name = Macros.getInstance().getCurrentMacroName();
                    MainCommand.sendMessage(Component.literal("Recording macro ")
                        .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                        .append(Component.literal(" on "))
                        .append(Component.literal("any GUI").withStyle(ChatFormatting.DARK_AQUA))
                        .append(Component.literal(".")), true);
                    return 1;
                })
                .then(argument("name", StringArgumentType.word())
                    .then(argument("gui", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            String gui = StringArgumentType.getString(ctx, "gui");
                            if (!Macros.getInstance().prepareRecording(name, gui)) return 0;
                            MainCommand.sendMessage(Component.literal("Recording macro ")
                                .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                                .append(Component.literal(" when GUI "))
                                .append(Component.literal(gui).withStyle(ChatFormatting.DARK_AQUA))
                                .append(Component.literal(" opens.")), true);
                            return 1;
                        }))
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        if (!Macros.getInstance().prepareRecording(name, "Any")) return 0;
                        MainCommand.sendMessage(Component.literal("Recording macro ")
                            .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(" on "))
                            .append(Component.literal("any GUI").withStyle(ChatFormatting.DARK_AQUA))
                            .append(Component.literal(".")), true);
                        return 1;
                    })))
            .then(literal("edit")
                .executes(ctx -> {
                    SharedVariables.screenToOpen = new MacroScreen(null);
                    return 1;
                })
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        Macros.Macro macro = Macros.getInstance().getMacro(name);
                        if (macro == null) {
                            ctx.getSource().sendError(Component.literal("Macro not found: " + name));
                            return 0;
                        }
                        SharedVariables.screenToOpen = new MacroEditorScreen(null, macro);
                        return 1;
                    })))
            .then(literal("run")
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .then(literal("verbose").executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        Macros.Macro macro = Macros.getInstance().getMacro(name);
                        if (macro == null || !MacroManager.startVerboseChatMacro(macro)) {
                            ctx.getSource().sendError(Component.literal("Choose a nonempty macro containing only chat, wait, and waitms actions."));
                            return 0;
                        }
                        return 1;
                    }))
                    .then(argument("options", StringArgumentType.greedyString()).executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        Macros.Macro macro = Macros.getInstance().getMacro(name);
                        if (macro == null) {
                            ctx.getSource().sendError(Component.literal("Macro not found: " + name));
                            return 0;
                        }
                        if (macro.actions().isEmpty()) {
                            ctx.getSource().sendError(Component.literal("This macro has no actions."));
                            return 0;
                        }
                        FleetRunOptions options;
                        try {
                            options = FleetRunOptions.parse(StringArgumentType.getString(ctx, "options"), true);
                        } catch (IllegalArgumentException e) {
                            ctx.getSource().sendError(Component.literal(e.getMessage()));
                            return 0;
                        }
                        if (!options.payload().isBlank()) {
                            ctx.getSource().sendError(Component.literal("Usage: /du macro run " + name + " [delay:10s] [stagger:3s] [verbose]"));
                            return 0;
                        }
                        if (options.verbose()) {
                            if (!MacroManager.startVerboseChatMacro(macro, options.delayMs(), options.staggerMs())) {
                                ctx.getSource().sendError(Component.literal("Verbose mode only supports chat and wait actions."));
                                return 0;
                            }
                        } else {
                            FleetNet.shareMacro(name, macro.actions(), options.delayMs(), options.staggerMs(), false);
                        }
                        return 1;
                    }))
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        Macros.Macro macro = Macros.getInstance().getMacro(name);
                        if (macro == null) {
                            ctx.getSource().sendError(Component.literal("Macro not found: " + name));
                            return 0;
                        }
                        if (macro.actions().isEmpty()) {
                            ctx.getSource().sendError(Component.literal("This macro has no actions. Add some in the macro editor first."));
                            return 0;
                        }
                        Macros.getInstance().runMacro(macro);
                        MainCommand.sendMessage(Component.literal("Macro ")
                            .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(" has been "))
                            .append(Component.literal("enabled").withStyle(ChatFormatting.GREEN))
                            .append(Component.literal(".")), true);
                        return 1;
                    })))
            .then(literal("stop")
                .executes(ctx -> {
                    MacroManager.stop();
                    MainCommand.sendMessage(Component.literal("All macros are now ")
                        .append(Component.literal("disabled").withStyle(ChatFormatting.RED))
                        .append(Component.literal(".")), true);
                    return 1;
                }))
            .then(literal("finish")
                .executes(ctx -> {
                    Macros.getInstance().finalizeRecording();
                    return 1;
                }))
            .then(literal("list")
                .executes(ctx -> {
                    var list = Macros.getInstance().getMacroNames();
                    if (list.isEmpty()) {
                        MainCommand.sendMessage(Component.literal("No macros saved."), true);
                    } else {
                        MainCommand.sendMessage(Component.literal("Macros: ")
                            .append(Component.literal(String.join(", ", list)).withStyle(ChatFormatting.AQUA)), true);
                    }
                    var incompatible = Macros.getInstance().getIncompatibleMacros();
                    if (!incompatible.isEmpty()) {
                        MainCommand.sendMessage(Component.literal("Incompatible macros: ")
                            .append(Component.literal(String.join(", ", incompatible)).withStyle(ChatFormatting.RED)), true);
                    }
                    return 1;
                }))
            .then(literal("delete")
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        if (!Macros.getInstance().deleteMacro(name)) {
                            ctx.getSource().sendError(Component.literal("Macro not found: " + name));
                            return 0;
                        }
                        MainCommand.sendMessage(Component.literal("Deleted macro ")
                            .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(".")), true);
                        return 1;
                    })))
            .then(literal("export")
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        String json = Macros.getInstance().exportJson(name);
                        if (json == null) {
                            MainCommand.sendMessage(Component.literal("No macro named " + name + ".").withStyle(ChatFormatting.RED), true);
                            return 0;
                        }
                        mc.keyboardHandler.setClipboard(json);
                        MainCommand.sendMessage(Component.literal("Copied ")
                            .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(" JSON to clipboard.")), true);
                        return 1;
                    })))
            .then(literal("import")
                .then(argument("name", StringArgumentType.word())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        if (!Macros.getInstance().importJson(name, mc.keyboardHandler.getClipboard())) {
                            MainCommand.sendMessage(Component.literal("Import failed: clipboard is not valid macro JSON, or the name is taken.").withStyle(ChatFormatting.RED), true);
                            return 0;
                        }
                        MainCommand.sendMessage(Component.literal("Imported macro ")
                            .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(".")), true);
                        return 1;
                    })))
            .then(literal("describe")
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .then(argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            if (!Macros.getInstance().setMacroDescription(name, StringArgumentType.getString(ctx, "text"))) {
                                ctx.getSource().sendError(Component.literal("Macro not found: " + name));
                                return 0;
                            }
                            MainCommand.sendMessage(Component.literal("Updated description of ")
                                .append(Component.literal(name).withStyle(ChatFormatting.AQUA)), true);
                            return 1;
                        }))))
            .then(literal("pause")
                .executes(ctx -> {
                    MacroManager.pause();
                    MainCommand.sendMessage(Component.literal("Macro paused."), true);
                    return 1;
                }))
            .then(literal("resume")
                .executes(ctx -> {
                    MacroManager.resume();
                    MainCommand.sendMessage(Component.literal("Macro resumed."), true);
                    return 1;
                }))
            .then(literal("step")
                .executes(ctx -> {
                    MacroManager.step();
                    MainCommand.sendMessage(Component.literal("Stepped one action."), true);
                    return 1;
                }))
            .then(literal("validate")
                .then(argument("name", StringArgumentType.word())
                    .suggests(macroNames())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        var problems = Macros.getInstance().validateMacro(name);
                        if (problems.isEmpty()) {
                            MainCommand.sendMessage(Component.literal("Macro ")
                                .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                                .append(Component.literal(" looks valid.").withStyle(ChatFormatting.GREEN)), true);
                        } else {
                            for (String problem : problems) {
                                MainCommand.sendMessage(Component.literal("! ").append(Component.literal(problem)).withStyle(ChatFormatting.RED), true);
                            }
                        }
                        return 1;
                    })));
    }
}
