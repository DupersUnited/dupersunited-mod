package wtf.dupers.dupersunited.features.macros;

import net.minecraft.world.inventory.ContainerInput;
import wtf.dupers.dupersunited.features.macros.Macros.ActionKind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static wtf.dupers.dupersunited.features.macros.Macros.DEFAULT_WAIT_TIMEOUT_TICKS;

public final class MacroCode {
    public record Diagnostic(int line, String message) {}

    public record Result(List<Macros.MacroAction> actions, List<Integer> lines, List<Diagnostic> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static final List<ActionKind> ACTIONS = Arrays.stream(ActionKind.values())
        .sorted(Comparator.comparing(action -> action.keyword)).toList();
    private static final Map<String, ActionKind> ACTION_BY_NAME = ACTIONS.stream()
        .collect(Collectors.toUnmodifiableMap(action -> action.keyword, Function.identity()));

    public static ActionKind action(String keyword) {
        return ACTION_BY_NAME.get(keyword);
    }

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
        List<Integer> actionLines = new ArrayList<>();
        List<Diagnostic> errors = new ArrayList<>();

        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            int commentStart = commentStartAt(lines[i], 0);
            String line = lines[i].substring(0, commentStart < 0 ? lines[i].length() : commentStart).trim();
            if (line.isEmpty()) continue;
            try {
                long delay = 0;
                if (line.startsWith("@")) {
                    int end = 1;
                    while (end < line.length() && !Character.isWhitespace(line.charAt(end))) end++;
                    try {
                        delay = Long.parseLong(line.substring(1, end));
                        if (delay <= 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Use @<positive milliseconds> before an action, e.g. @250 wait 5");
                    }
                    line = line.substring(end).stripLeading();
                }
                actions.add(parseLine(line).withSinceLastMs(delay));
                actionLines.add(i + 1);
            } catch (IllegalArgumentException e) {
                String name = line.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
                ActionKind action = action(name);
                String example = action == null ? "" : " | Example: " + action.example;
                errors.add(new Diagnostic(i + 1, e.getMessage() + example));
            }
        }
        return new Result(actions, actionLines, errors);
    }

    private static Macros.MacroAction parseLine(String line) {
        List<Word> t = splitLine(line);
        String kind = t.get(0).text().toLowerCase(Locale.ROOT);
        ActionKind action = action(kind);
        if (action == null) throw new IllegalArgumentException("unknown action: " + kind);
        int maxArgs = switch (action) {
            case SAVE_GUI, RESTORE_GUI, CLOSE_GUI, USE_ITEM, ATTACK, RESUME_PACKETS -> 0;
            case WAIT_TICKS, WAIT_MS, WAIT_FOR_GUI_CLOSE -> 1;
            case LOOK, WAIT_FOR_TELEPORT -> 2;
            case CLICK -> 3;
            default -> Integer.MAX_VALUE;
        };
        if (t.size() - 1 > maxArgs) throw new IllegalArgumentException("too many arguments for " + kind);

        return switch (action) {
            case CLICK -> {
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
            case WAIT_TICKS -> Macros.MacroAction.waitTicks(nonNegativeInt(t, 1, "ticks"));
            case WAIT_MS -> Macros.MacroAction.waitMs(nonNegativeInt(t, 1, "ms"));
            case SEND_CHAT -> Macros.MacroAction.sendChat(requiredText(t, "message"));
            case SEND_COMMAND -> {
                String command = requiredText(t, "command");
                if (command.equals("/")) throw new IllegalArgumentException("missing command");
                yield Macros.MacroAction.sendCommand(command.startsWith("/") ? command.substring(1) : command);
            }
            case LOOK -> Macros.MacroAction.look(floatArg(t, 1, "yaw"), floatArg(t, 2, "pitch"));
            case SAVE_GUI -> Macros.MacroAction.saveGui();
            case RESTORE_GUI -> Macros.MacroAction.restoreGui();
            case CLOSE_GUI -> Macros.MacroAction.closeGui();
            case USE_ITEM -> Macros.MacroAction.useItem();
            case ATTACK -> Macros.MacroAction.attack();
            case CONNECT -> Macros.MacroAction.connect(requiredText(t, "address"));
            case DISCONNECT -> Macros.MacroAction.disconnect(t.size() > 1 ? join(t, 1) : null);
            case PAUSE_PACKETS -> Macros.MacroAction.pausePackets(t.size() > 1 ? join(t, 1) : null);
            case RESUME_PACKETS -> Macros.MacroAction.resumePackets(null);
            case WAIT_FOR_GUI -> {
                int index = 1;
                int timeout = DEFAULT_WAIT_TIMEOUT_TICKS;
                if (t.size() > index && isInt(t.get(index))) {
                    timeout = positiveInt(t, index, "timeout");
                    index++;
                }
                String title = t.size() > index ? join(t, index) : null;
                yield Macros.MacroAction.waitForGui(title, timeout);
            }
            case WAIT_FOR_GUI_CLOSE -> {
                int timeout = t.size() > 1 ? positiveInt(t, 1, "timeout") : DEFAULT_WAIT_TIMEOUT_TICKS;
                yield Macros.MacroAction.waitForGuiClose(timeout);
            }
            case WAIT_FOR_TELEPORT -> {
                int index = 1;
                int timeout = DEFAULT_WAIT_TIMEOUT_TICKS;
                if (t.size() > index && isInt(t.get(index))) {
                    timeout = positiveInt(t, index, "timeout");
                    index++;
                }
                int radius = t.size() > index ? nonNegativeInt(t, index, "radius") : 0;
                yield Macros.MacroAction.waitForTeleport(radius, timeout);
            }
        };
    }

    private static String requiredText(List<Word> words, String name) {
        String text = join(words, 1);
        if (text.isBlank()) throw new IllegalArgumentException("missing " + name);
        return text;
    }

    private static int nonNegativeInt(List<Word> tokens, int index, String name) {
        int value = intArg(tokens, index, name);
        if (value < 0) throw new IllegalArgumentException(name + " must be zero or greater");
        return value;
    }

    public static String format(List<Macros.MacroAction> actions) {
        StringBuilder out = new StringBuilder();
        for (Macros.MacroAction action : actions) {
            if (action.sinceLastMs() > 0) out.append('@').append(action.sinceLastMs()).append(' ');
            out.append(toLine(action)).append('\n');
        }
        return out.toString();
    }

    public static String restoreDraft(String source, List<Macros.MacroAction> actions) {
        if (source == null) return format(actions);
        Result parsed = parse(source);
        if (!parsed.ok() || parsed.actions().size() != actions.size()) return format(actions);
        String[] lines = source.split("\\R", -1);
        for (int i = 0; i < actions.size(); i++) {
            var saved = actions.get(i);
            var shown = parsed.actions().get(i);
            if (!toLine(saved).equals(toLine(shown))) return format(actions);
            if (saved.sinceLastMs() == shown.sinceLastMs()) continue;
            if (shown.sinceLastMs() != 0) return format(actions);
            int line = parsed.lines().get(i) - 1;
            lines[line] = "@" + saved.sinceLastMs() + " " + lines[line];
        }
        return String.join("\n", lines);
    }

    private static String toLine(Macros.MacroAction action) {
        return action.kind().keyword + switch (action.kind()) {
            case CLICK -> " " + action.slotId() + " " + action.type().name().toLowerCase(Locale.ROOT) + " " + action.button();
            case PAUSE_PACKETS -> blank(action.guiTitle()) ? "" : " " + quote(action.guiTitle());
            case RESUME_PACKETS, SAVE_GUI, RESTORE_GUI, USE_ITEM, ATTACK, CLOSE_GUI -> "";
            case SEND_CHAT, SEND_COMMAND, CONNECT -> " " + quote(action.text());
            case WAIT_TICKS, WAIT_MS -> " " + action.count();
            case LOOK -> " " + action.yaw() + " " + action.pitch();
            case DISCONNECT -> blank(action.text()) ? "" : " " + quote(action.text());
            case WAIT_FOR_GUI -> (action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : "")
                + (blank(action.text()) ? "" : " " + quote(action.text()));
            case WAIT_FOR_GUI_CLOSE -> action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : "";
            case WAIT_FOR_TELEPORT -> action.count() > 0 ? " " + action.waitTimeoutTicks() + " " + action.count()
                : (action.waitTimeoutTicks() != DEFAULT_WAIT_TIMEOUT_TICKS ? " " + action.waitTimeoutTicks() : "");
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
            float value = Float.parseFloat(tokens.get(index).text());
            if (!Float.isFinite(value)) throw new NumberFormatException();
            return value;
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
