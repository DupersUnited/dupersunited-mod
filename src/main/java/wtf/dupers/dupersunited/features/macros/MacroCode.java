package wtf.dupers.dupersunited.features.macros;

import net.minecraft.world.inventory.ContainerInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static wtf.dupers.dupersunited.features.macros.Macros.DEFAULT_WAIT_TIMEOUT_TICKS;

public final class MacroCode {
    public record Result(List<Macros.MacroAction> actions, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static final List<String> ACTION_NAMES = List.of(
        "attack", "chat", "click", "closegui", "command", "connect", "disconnect",
        "look", "pause", "resume", "restoregui", "savegui", "use",
        "wait", "waitforgui", "waitforguiclose", "waitforteleport", "waitms"
    );

    public static final Map<String, String> ACTION_HINTS = Map.ofEntries(
        Map.entry("attack", "attack what is under the crosshair"),
        Map.entry("chat", "<text> - send a chat message"),
        Map.entry("click", "<slot> [type] [button] - click an inventory slot"),
        Map.entry("closegui", "close the current GUI"),
        Map.entry("command", "<command> - run a command"),
        Map.entry("connect", "<address> - connect to a server"),
        Map.entry("disconnect", "[reason] - disconnect from the server"),
        Map.entry("look", "<yaw> <pitch> - set rotation"),
        Map.entry("pause", "[gui title] - pause GUI packets"),
        Map.entry("resume", "resume GUI packets"),
        Map.entry("restoregui", "restore the saved GUI"),
        Map.entry("savegui", "save the open GUI"),
        Map.entry("use", "use the held item"),
        Map.entry("wait", "<ticks> - wait ticks"),
        Map.entry("waitforgui", "[timeout] [title] - wait for a GUI to open"),
        Map.entry("waitforguiclose", "[timeout] - wait for the GUI to close"),
        Map.entry("waitforteleport", "[timeout] [radius] - wait for a teleport"),
        Map.entry("waitms", "<ms> - wait milliseconds")
    );

    private record Word(String text, boolean quoted) {}

    private MacroCode() {}

    public static boolean isCommentAt(String text, int index) {
        int start = text.lastIndexOf('\n', index - 1) + 1;
        while (start < text.length() && text.charAt(start) != '\n' && text.charAt(start) <= ' ') start++;
        return start < text.length() && text.charAt(start) == '#';
    }

    public static int commentStartAt(String text, int index) {
        int start = text.lastIndexOf('\n', index - 1) + 1;
        int end = text.indexOf('\n', index);
        if (end < 0) end = text.length();

        boolean quoted = false;
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '\\' && i + 1 < end) i++;
                else if (c == '"') quoted = false;
            } else if (c == '"') {
                quoted = true;
            } else if (c == '#') {
                return i;
            }
        }
        return -1;
    }

    public static Result parse(String text) {
        List<Macros.MacroAction> actions = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            int commentStart = commentStartAt(lines[i], 0);
            String line = lines[i].substring(0, commentStart < 0 ? lines[i].length() : commentStart).trim();
            if (line.isEmpty()) continue;
            try {
                actions.add(parseLine(line));
            } catch (Exception e) {
                errors.add("Line " + (i + 1) + ": " + e.getMessage());
            }
        }
        return new Result(actions, errors);
    }

    private static Macros.MacroAction parseLine(String line) {
        List<Word> t = splitLine(line);
        String kind = t.get(0).text().toLowerCase(Locale.ROOT);

        return switch (kind) {
            case "click" -> {
                int slot = intArg(t, 1, "slot");
                ContainerInput type = ContainerInput.PICKUP;
                int button = 0;
                int index = 2;
                if (t.size() > index) {
                    Word next = t.get(index);
                    ContainerInput parsed = parseType(next.text());
                    if (parsed != null) {
                        type = parsed;
                        index++;
                    } else if (isInt(next)) {
                        button = intArg(t, index, "button");
                        index++;
                    } else {
                        throw new IllegalArgumentException("unknown click type: " + next.text());
                    }
                }
                if (t.size() > index) button = intArg(t, index, "button");
                yield Macros.MacroAction.click(slot, type, button);
            }
            case "wait" -> Macros.MacroAction.waitTicks(intArg(t, 1, "ticks"));
            case "waitms" -> Macros.MacroAction.waitMs(intArg(t, 1, "ms"));
            case "chat" -> Macros.MacroAction.sendChat(join(t, 1));
            case "command" -> {
                String command = join(t, 1);
                yield Macros.MacroAction.sendCommand(command.startsWith("/") ? command.substring(1) : command);
            }
            case "look" -> Macros.MacroAction.look(floatArg(t, 1, "yaw"), floatArg(t, 2, "pitch"));
            case "savegui" -> Macros.MacroAction.saveGui();
            case "restoregui" -> Macros.MacroAction.restoreGui();
            case "closegui" -> Macros.MacroAction.closeGui();
            case "use" -> Macros.MacroAction.useItem();
            case "attack" -> Macros.MacroAction.attack();
            case "connect" -> Macros.MacroAction.connect(join(t, 1));
            case "disconnect" -> Macros.MacroAction.disconnect(t.size() > 1 ? join(t, 1) : null);
            case "pause" -> t.size() > 1 ? Macros.MacroAction.pausePackets(join(t, 1)) : Macros.MacroAction.pausePackets(null);
            case "resume" -> Macros.MacroAction.resumePackets(null);
            case "waitforgui" -> {
                int index = 1;
                int timeout = DEFAULT_WAIT_TIMEOUT_TICKS;
                if (t.size() > index && isInt(t.get(index))) {
                    timeout = positiveInt(t, index, "timeout");
                    index++;
                }
                String title = t.size() > index ? join(t, index) : null;
                yield Macros.MacroAction.waitForGui(title, timeout);
            }
            case "waitforguiclose" -> {
                int timeout = t.size() > 1 ? positiveInt(t, 1, "timeout") : DEFAULT_WAIT_TIMEOUT_TICKS;
                yield Macros.MacroAction.waitForGuiClose(timeout);
            }
            case "waitforteleport" -> {
                int index = 1;
                int timeout = DEFAULT_WAIT_TIMEOUT_TICKS;
                if (t.size() > index && isInt(t.get(index))) {
                    timeout = positiveInt(t, index, "timeout");
                    index++;
                }
                int radius = t.size() > index ? intArg(t, index, "radius") : 0;
                yield Macros.MacroAction.waitForTeleport(Math.max(0, radius), timeout);
            }
            default -> throw new IllegalArgumentException("unknown action: " + kind);
        };
    }

    public static String format(List<Macros.MacroAction> actions) {
        StringBuilder out = new StringBuilder();
        for (Macros.MacroAction action : actions) {
            out.append(toLine(action)).append('\n');
        }
        return out.toString();
    }

    public static void keepUnchangedActions(List<Macros.MacroAction> original, List<Macros.MacroAction> edited) {
        int start = 0;
        while (start < original.size() && start < edited.size()
            && toLine(original.get(start)).equals(toLine(edited.get(start)))) {
            edited.set(start, original.get(start));
            start++;
        }

        int before = original.size() - 1;
        int after = edited.size() - 1;
        while (before >= start && after >= start && toLine(original.get(before)).equals(toLine(edited.get(after)))) {
            edited.set(after, original.get(before));
            before--;
            after--;
        }

        if (before == after) {
            for (int i = start; i <= after; i++) {
                if (toLine(original.get(i)).equals(toLine(edited.get(i)))) edited.set(i, original.get(i));
            }
        }
    }

    private static String toLine(Macros.MacroAction action) {
        return switch (action.kind()) {
            case CLICK -> "click " + action.slotId() + " " + action.type().name().toLowerCase(Locale.ROOT) + " " + action.button();
            case PAUSE_PACKETS -> "pause" + (blank(action.guiTitle()) ? "" : " " + quote(action.guiTitle()));
            case RESUME_PACKETS -> "resume";
            case SAVE_GUI -> "savegui";
            case RESTORE_GUI -> "restoregui";
            case SEND_CHAT -> "chat " + quote(action.text());
            case SEND_COMMAND -> "command " + quote(action.text());
            case WAIT_TICKS -> "wait " + action.count();
            case WAIT_MS -> "waitms " + action.count();
            case LOOK -> "look " + action.yaw() + " " + action.pitch();
            case USE_ITEM -> "use";
            case ATTACK -> "attack";
            case DISCONNECT -> "disconnect" + (blank(action.text()) ? "" : " " + quote(action.text()));
            case CONNECT -> "connect " + quote(action.text());
            case CLOSE_GUI -> "closegui";
            case WAIT_FOR_GUI -> "waitforgui"
                + (action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : "")
                + (blank(action.text()) ? "" : " " + quote(action.text()));
            case WAIT_FOR_GUI_CLOSE -> "waitforguiclose"
                + (action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : "");
            case WAIT_FOR_TELEPORT -> "waitforteleport"
                + (action.count() > 0
                    ? " " + action.waitTimeoutTicks() + " " + action.count()
                    : (action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : ""));
        };
    }

    private static List<Word> splitLine(String line) {
        List<Word> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean insideQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (insideQuotes) {
                if (c == '\\' && i + 1 < line.length()) {
                    current.append(line.charAt(++i));
                } else if (c == '"') {
                    insideQuotes = false;
                    words.add(new Word(current.toString(), true));
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                insideQuotes = true;
            } else if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    words.add(new Word(current.toString(), false));
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (insideQuotes) throw new IllegalArgumentException("unterminated quote");
        if (!current.isEmpty()) words.add(new Word(current.toString(), false));
        if (words.isEmpty()) throw new IllegalArgumentException("empty line");
        return words;
    }

    private static String join(List<Word> words, int from) {
        StringBuilder out = new StringBuilder();
        for (int i = from; i < words.size(); i++) {
            if (i > from) out.append(' ');
            out.append(words.get(i).text());
        }
        return out.toString();
    }

    private static int intArg(List<Word> tokens, int index, String name) {
        if (index >= tokens.size()) throw new IllegalArgumentException("missing " + name);
        try {
            return Integer.parseInt(tokens.get(index).text());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad " + name + ": " + tokens.get(index).text());
        }
    }

    private static int positiveInt(List<Word> tokens, int index, String name) {
        int value = intArg(tokens, index, name);
        if (value <= 0) throw new IllegalArgumentException(name + " must be positive");
        return value;
    }

    private static float floatArg(List<Word> tokens, int index, String name) {
        if (index >= tokens.size()) throw new IllegalArgumentException("missing " + name);
        try {
            return Float.parseFloat(tokens.get(index).text());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad " + name + ": " + tokens.get(index).text());
        }
    }

    private static boolean isInt(Word word) {
        return !word.quoted() && word.text().matches("-?\\d+");
    }

    private static ContainerInput parseType(String name) {
        try {
            return ContainerInput.valueOf(name.toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static String quote(String text) {
        if (text == null) return "\"\"";
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
