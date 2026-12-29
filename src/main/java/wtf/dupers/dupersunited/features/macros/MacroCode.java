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

import static wtf.dupers.dupersunited.features.macros.Macros.DEFAULT_WAIT_TIMEOUT;

public final class MacroCode {
    public record Diagnostic(int line, String message) {}

    public record Result(List<Macros.MacroAction> actions, List<Integer> lines, List<Diagnostic> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static final List<ActionKind> ACTIONS = Arrays.stream(ActionKind.values())
        .filter(action -> action != ActionKind.WAIT_MS)
        .sorted(Comparator.comparing(action -> action.keyword)).toList();
    private static final Map<String, ActionKind> ACTION_BY_NAME = ACTIONS.stream()
        .collect(Collectors.toUnmodifiableMap(action -> action.keyword, Function.identity()));

    public static ActionKind actionForLine(String line) {
        String[] words = line.toLowerCase(Locale.ROOT).split("\\s+", 4);
        if (words.length >= 3 && words[0].equals("wait") && words[1].equals("for")) {
            return ACTION_BY_NAME.get("wait for " + words[2]);
        }
        return ACTION_BY_NAME.get(words[0]);
    }

    private record Word(String text, boolean quoted) {}
    private record ParsedTime(MacroTime time, int end) {}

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
        return parse(text, false);
    }

    private static Result parse(String text, boolean legacy) {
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
                        throw new IllegalArgumentException("Use @<positive milliseconds> before an action, e.g. @250 wait 5 ticks");
                    }
                    line = line.substring(end).stripLeading();
                }
                actions.add(parseLine(line, legacy).withSinceLastMs(delay));
                actionLines.add(i + 1);
            } catch (IllegalArgumentException e) {
                ActionKind action = actionForLine(line);
                String example = action == null ? "" : " | Example: " + action.example;
                errors.add(new Diagnostic(i + 1, e.getMessage() + example));
            }
        }
        return new Result(actions, actionLines, errors);
    }

    private static Macros.MacroAction parseLine(String line, boolean legacy) {
        List<Word> t = splitLine(line);
        String kind = t.get(0).text().toLowerCase(Locale.ROOT);
        ActionKind action = ACTION_BY_NAME.get(kind);
        if (kind.equals("wait") && t.size() > 1 && !t.get(1).quoted() && t.get(1).text().equalsIgnoreCase("for")) {
            if (t.size() < 3 || t.get(2).quoted()) throw new IllegalArgumentException("Expected gui, gui-close, or teleport after wait for");
            kind = "wait for " + t.get(2).text().toLowerCase(Locale.ROOT);
            action = ACTION_BY_NAME.get(kind);
            if (action == null) throw new IllegalArgumentException("Unknown wait provider: " + t.get(2).text());
            t = t.subList(2, t.size());
        }
        if (action == null && legacy) {
            action = switch (kind) {
                case "waitms" -> ActionKind.WAIT_MS;
                case "waitforgui" -> ActionKind.WAIT_FOR_GUI;
                case "waitforguiclose" -> ActionKind.WAIT_FOR_GUI_CLOSE;
                case "waitforteleport" -> ActionKind.WAIT_FOR_TELEPORT;
                default -> null;
            };
        }
        if (action == null && kind.equals(ActionKind.WAIT_MS.keyword)) {
            throw new IllegalArgumentException("Use wait with an explicit unit, e.g. wait 5 ticks or wait 250 ms");
        }
        if (action == null) throw new IllegalArgumentException("unknown action: " + kind);
        int maxArgs = switch (action) {
            case SAVE_GUI, RESTORE_GUI, CLOSE_GUI, USE_ITEM, ATTACK, RESUME_PACKETS -> 0;
            case WAIT_MS -> 1;
            case LOOK -> 2;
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
            case WAIT_TICKS -> {
                ParsedTime time = duration(t, 1, false, legacy);
                requireEnd(t, time.end());
                yield Macros.MacroAction.waitFor(time.time());
            }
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
                int or = timeoutSeparator(t);
                if (or >= 0 && (!legacy || or == 1 || t.get(1).quoted() || or + 1 < t.size() && isNumber(t.get(or + 1)))) {
                    String title = or > 1 ? join(t.subList(0, or), 1) : null;
                    yield Macros.MacroAction.waitForGui(title, trailingTimeout(t, or));
                }
                ParsedTime timeout = t.size() > 1 && isNumber(t.get(1))
                    ? duration(t, 1, true, legacy) : new ParsedTime(DEFAULT_WAIT_TIMEOUT, 1);
                int index = timeout.end();
                String title = t.size() > index ? join(t, index) : null;
                yield Macros.MacroAction.waitForGui(title, timeout.time());
            }
            case WAIT_FOR_GUI_CLOSE -> {
                int or = timeoutSeparator(t);
                if (or >= 0) {
                    requireEnd(t.subList(0, or), 1);
                    yield Macros.MacroAction.waitForGuiClose(trailingTimeout(t, or));
                }
                ParsedTime timeout = t.size() > 1 ? duration(t, 1, true, legacy) : new ParsedTime(DEFAULT_WAIT_TIMEOUT, 1);
                requireEnd(t, timeout.end());
                yield Macros.MacroAction.waitForGuiClose(timeout.time());
            }
            case WAIT_FOR_TELEPORT -> {
                int or = timeoutSeparator(t);
                if (or >= 0) {
                    requireEnd(t.subList(0, or), 2);
                    int radius = or == 2 ? nonNegativeInt(t, 1, "radius") : 0;
                    yield Macros.MacroAction.waitForTeleport(radius, trailingTimeout(t, or));
                }
                ParsedTime timeout = t.size() > 1 ? duration(t, 1, true, legacy) : new ParsedTime(DEFAULT_WAIT_TIMEOUT, 1);
                int index = timeout.end();
                int radius = t.size() > index ? nonNegativeInt(t, index, "radius") : 0;
                requireEnd(t, Math.min(t.size(), index + 1));
                yield Macros.MacroAction.waitForTeleport(radius, timeout.time());
            }
        };
    }

    private static int timeoutSeparator(List<Word> words) {
        for (int i = 1; i < words.size(); i++) {
            Word word = words.get(i);
            if (!word.quoted() && word.text().equalsIgnoreCase("or")) return i;
        }
        return -1;
    }

    private static MacroTime trailingTimeout(List<Word> words, int separator) {
        ParsedTime timeout = duration(words, separator + 1, true, false);
        requireEnd(words, timeout.end());
        return timeout.time();
    }

    private static void requireEnd(List<Word> words, int index) {
        if (index < words.size()) throw new IllegalArgumentException("Unexpected argument: " + words.get(index).text());
    }

    private static boolean isNumber(Word word) {
        return !word.quoted() && word.text().matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");
    }

    private static ParsedTime duration(List<Word> words, int index, boolean timeout, boolean legacy) {
        if (index >= words.size() || !isNumber(words.get(index))) throw new IllegalArgumentException("Expected a duration, e.g. 2 seconds");
        double amount = Double.parseDouble(words.get(index++).text());
        if (timeout && amount <= 0) throw new IllegalArgumentException("Timeout must be positive");
        boolean minecraft = index < words.size() && !words.get(index).quoted()
            && words.get(index).text().equalsIgnoreCase("minecraft");
        if (minecraft) index++;
        if (index < words.size() && !words.get(index).quoted()) {
            String unit = words.get(index).text().toLowerCase(Locale.ROOT);
            if (unit.equals("ms")) unit = "millisecond";
            for (var candidate : MacroTime.Unit.values()) {
                if (candidate != MacroTime.Unit.TICK && candidate.gameTime != minecraft) continue;
                if (unit.equals(candidate.name) || unit.equals(candidate.name + "s")) {
                    return new ParsedTime(new MacroTime(amount, candidate), index + 1);
                }
            }
        }
        if (minecraft) throw new IllegalArgumentException("Expected Minecraft ticks, seconds, minutes, hours, or days");
        if (!legacy) throw new IllegalArgumentException("Specify a time unit, e.g. ticks or seconds");
        return new ParsedTime(new MacroTime(amount, MacroTime.Unit.TICK), index);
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
        Result strict = parse(source);
        Result parsed = strict.ok() ? strict : parse(source, true);
        if (!parsed.ok() || parsed.actions().size() != actions.size()) return format(actions);
        var legacyLines = strict.errors().stream().map(Diagnostic::line).collect(Collectors.toSet());
        String[] lines = source.split("\\R", -1);
        for (int i = 0; i < actions.size(); i++) {
            var saved = actions.get(i);
            var shown = parsed.actions().get(i);
            if (!toLine(saved).equals(toLine(shown))) return format(actions);
            if (saved.sinceLastMs() != shown.sinceLastMs() && shown.sinceLastMs() != 0) return format(actions);
            int line = parsed.lines().get(i) - 1;
            if (legacyLines.contains(line + 1)) {
                int comment = commentStartAt(lines[line], 0);
                String suffix = comment < 0 ? "" : " " + lines[line].substring(comment);
                lines[line] = format(List.of(saved)).stripTrailing() + suffix;
            } else if (saved.sinceLastMs() != shown.sinceLastMs() && saved.sinceLastMs() > 0) {
                lines[line] = "@" + saved.sinceLastMs() + " " + lines[line];
            }
        }
        return String.join("\n", lines);
    }

    static String toLine(Macros.MacroAction action) {
        String keyword = action.kind() == ActionKind.WAIT_MS ? ActionKind.WAIT_TICKS.keyword : action.kind().keyword;
        return keyword + switch (action.kind()) {
            case CLICK -> " " + action.slotId() + " " + action.type().name().toLowerCase(Locale.ROOT) + " " + action.button();
            case PAUSE_PACKETS -> blank(action.guiTitle()) ? "" : " " + quote(action.guiTitle());
            case RESUME_PACKETS, SAVE_GUI, RESTORE_GUI, USE_ITEM, ATTACK, CLOSE_GUI -> "";
            case SEND_CHAT, SEND_COMMAND, CONNECT -> " " + quote(action.text());
            case WAIT_TICKS -> " " + ((Macros.Duration) action.arguments()).time();
            case WAIT_MS -> " " + MacroManager.msToTicks((long) ((Macros.Duration) action.arguments()).time().amount()) + " ticks";
            case LOOK -> " " + action.yaw() + " " + action.pitch();
            case DISCONNECT -> blank(action.text()) ? "" : " " + quote(action.text());
            case WAIT_FOR_GUI -> (blank(action.text()) ? "" : " " + quote(action.text())) + formatTimeout(action);
            case WAIT_FOR_GUI_CLOSE -> formatTimeout(action);
            case WAIT_FOR_TELEPORT -> action.count() > 0 ? " " + action.count() + " or " + action.timeout() : formatTimeout(action);
        };
    }

    private static String formatTimeout(Macros.MacroAction action) {
        return action.timeout().equals(DEFAULT_WAIT_TIMEOUT) ? "" : " or " + action.timeout();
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
