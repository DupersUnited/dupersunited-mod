package wtf.dupers.dupersunited.features.macros;

import net.minecraft.world.inventory.ContainerInput;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.macros.Macros.ActionKind;

import java.util.ArrayList;
import java.util.ArrayDeque;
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
        .filter(action -> action != ActionKind.WAIT_MS && action != ActionKind.ELSE && action != ActionKind.END_IF)
        .sorted(Comparator.comparing(action -> action.keyword)).toList();
    private static final Map<String, ActionKind> ACTION_BY_NAME = ACTIONS.stream()
        .collect(Collectors.toUnmodifiableMap(action -> action.keyword, Function.identity()));

    public static final List<String> COMPLETIONS = java.util.stream.Stream.concat(
        ACTIONS.stream().map(action -> action == ActionKind.CLOSE_GUI ? action.example : action.keyword),
        java.util.stream.Stream.of("say", "run command", "halt", "sleep"))
        .sorted().toList();

    private static String canonicalKeyword(String word) {
        return switch (word) {
            case "say", "chat" -> "send";
            case "run" -> "command";
            case "halt", "sleep" -> "wait";
            case "closegui" -> "close";
            default -> word;
        };
    }

    public static ActionKind actionForLine(String line) {
        String[] words = line.toLowerCase(Locale.ROOT).split("\\s+", 4);
        if (words.length >= 3 && words[0].equals("wait") && words[1].equals("for")) {
            return ACTION_BY_NAME.get("wait for " + words[2]);
        }
        if (words.length >= 2 && words[0].equals("wait") && words[1].equals("until")) return ActionKind.WAIT_UNTIL;
        return ACTION_BY_NAME.get(canonicalKeyword(words[0]));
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
                    if (!legacy) throw new IllegalArgumentException("Use a separate wait, halt, or sleep line for a delay");
                    int end = 1;
                    while (end < line.length() && !Character.isWhitespace(line.charAt(end))) end++;
                    try {
                        delay = Long.parseLong(line.substring(1, end));
                        if (delay <= 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Invalid legacy recording delay");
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
        if (errors.isEmpty()) {
            Branches branches = branches(actions);
            if (branches.error() != null) errors.add(new Diagnostic(actionLines.get(branches.index()), branches.error()));
        }
        return new Result(actions, actionLines, errors);
    }

    record Branches(int[] targets, int index, String error) {}

    static Branches branches(List<Macros.MacroAction> actions) {
        int[] targets = new int[actions.size()];
        var open = new ArrayDeque<Integer>();
        var repeats = new ArrayDeque<Integer>();
        for (int i = 0; i < actions.size(); i++) {
            var action = actions.get(i);
            if (repeats.isEmpty() && usesLoopIndex(action)) return new Branches(targets, i, "loop index is only available inside repeat");
            switch (action.kind()) {
                case IF -> open.push(i);
                case REPEAT -> {
                    open.push(i);
                    repeats.push(i);
                }
                case BREAK, CONTINUE -> {
                    if (repeats.isEmpty()) return new Branches(targets, i, actions.get(i).kind().keyword + " must be inside repeat");
                    targets[i] = repeats.peek();
                }
                case ELSE -> {
                    if (open.isEmpty() || actions.get(open.peek()).kind() != ActionKind.IF) {
                        return new Branches(targets, i, "else must follow an if block");
                    }
                    targets[open.pop()] = i + 1;
                    open.push(i);
                }
                case END_IF -> {
                    if (open.isEmpty()) return new Branches(targets, i, "Unexpected closing brace");
                    int start = open.pop();
                    targets[start] = i + 1;
                    if (actions.get(start).kind() == ActionKind.REPEAT) {
                        repeats.pop();
                        targets[i] = start + 1;
                    }
                }
                default -> {}
            }
        }
        return open.isEmpty() ? new Branches(targets, -1, null)
            : new Branches(targets, open.peek(), "Missing closing brace");
    }

    private static boolean usesLoopIndex(Macros.MacroAction action) {
        return switch (action.kind()) {
            case IF -> {
                var condition = (Macros.Condition) action.arguments();
                yield condition.expression() == Macros.BooleanExpression.EXPRESSION && MacroExpressions.usesLoopIndex(condition.operand());
            }
            case WAIT_UNTIL -> MacroExpressions.usesLoopIndex(((Macros.ExpressionWait) action.arguments()).expression());
            case SET_NUMBER -> MacroExpressions.usesLoopIndex(((Macros.Assignment) action.arguments()).expression());
            case NOTIFY -> action.text() != null && MacroExpressions.messageUsesLoopIndex(action.text());
            default -> false;
        };
    }

    private static Macros.MacroAction parseLine(String line, boolean legacy) {
        ActionKind hint = actionForLine(line);
        List<Word> t = splitLine(line, hint == ActionKind.IF || hint == ActionKind.WAIT_UNTIL);
        String spelling = t.getFirst().text().toLowerCase(Locale.ROOT);
        if (wordAt(t, 0, "}")) {
            if (t.size() == 1) return new Macros.MacroAction(ActionKind.END_IF, new Macros.NoArguments(), 0);
            if (t.size() == 3 && wordAt(t, 1, "else") && wordAt(t, 2, "{")) {
                return new Macros.MacroAction(ActionKind.ELSE, new Macros.NoArguments(), 0);
            }
            throw new IllegalArgumentException("Use } or } else {");
        }
        String kind = canonicalKeyword(spelling);
        if (spelling.equals("run")) {
            if (!wordAt(t, 1, "command")) throw new IllegalArgumentException("Expected command after run");
            t = t.subList(1, t.size());
        } else if (spelling.equals("close")) {
            int index = wordAt(t, 1, "the") ? 2 : 1;
            if (wordAt(t, index, "current")) index++;
            if (!wordAt(t, index, "gui")) throw new IllegalArgumentException("Expected gui after close");
            requireEnd(t, index + 1);
            t = t.subList(index, t.size());
        }
        ActionKind action = ACTION_BY_NAME.get(kind);
        if (spelling.equals("wait") && wordAt(t, 1, "for")) {
            if (t.size() < 3 || t.get(2).quoted()) throw new IllegalArgumentException("Expected gui, gui-close, or teleport after wait for");
            kind = "wait for " + t.get(2).text().toLowerCase(Locale.ROOT);
            action = ACTION_BY_NAME.get(kind);
            if (action == null) throw new IllegalArgumentException("Unknown wait provider: " + t.get(2).text());
            t = t.subList(2, t.size());
        } else if (spelling.equals("wait") && wordAt(t, 1, "until")) {
            action = ActionKind.WAIT_UNTIL;
            t = t.subList(1, t.size());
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
            case SAVE_GUI, RESTORE_GUI, CLOSE_GUI, USE_ITEM, ATTACK, RESUME_PACKETS, BREAK, CONTINUE -> 0;
            case WAIT_MS -> 1;
            case LOOK -> 2;
            case CLICK -> 3;
            default -> Integer.MAX_VALUE;
        };
        if (t.size() - 1 > maxArgs) throw new IllegalArgumentException("too many arguments for " + kind);

        return switch (action) {
            case IF -> new Macros.MacroAction(ActionKind.IF, condition(t, legacy), 0);
            case WAIT_UNTIL -> {
                int end = 1;
                while (end < t.size() && !wordAt(t, end, "within")) end++;
                MacroTime timeout = DEFAULT_WAIT_TIMEOUT;
                if (end < t.size()) {
                    ParsedTime parsed = duration(t, end + 1, true, false);
                    requireEnd(t, parsed.end());
                    timeout = parsed.time();
                }
                String condition = expression(t, 1, end);
                yield new Macros.MacroAction(action, new Macros.ExpressionWait(legacy ? MacroExpressions.migrateHolding(condition) : condition, timeout), 0);
            }
            case REPEAT -> {
                if (t.size() != 4 || !wordAt(t, 2, "times") || !wordAt(t, 3, "{")) {
                    throw new IllegalArgumentException("Use repeat <count> times {");
                }
                yield new Macros.MacroAction(action, new Macros.Repeat(nonNegativeInt(t, 1, "count")), 0);
            }
            case SET_NUMBER -> {
                if (!wordAt(t, 2, "to") || t.get(1).quoted()) throw new IllegalArgumentException("Use set {name} to <value>");
                yield new Macros.MacroAction(action, new Macros.Assignment(t.get(1).text(), expression(t, 3, t.size())), 0);
            }
            case NOTIFY -> {
                String message = requiredText(t, "message");
                MacroExpressions.message(message);
                yield new Macros.MacroAction(action, new Macros.Text(message), 0);
            }
            case STOP -> new Macros.MacroAction(action, new Macros.Text(join(t, 1)), 0);
            case ELSE, END_IF -> throw new IllegalArgumentException("Unexpected block delimiter");
            case BREAK, CONTINUE -> new Macros.MacroAction(action, new Macros.NoArguments(), 0);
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
            case SEND_CHAT -> {
                String message = requiredText(t, "message");
                yield !spelling.equals("chat") && message.startsWith("/")
                    ? command(message) : Macros.MacroAction.sendChat(message);
            }
            case SEND_COMMAND -> command(requiredText(t, "command"));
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
                int or = timeoutSeparator(t, legacy);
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
                int or = timeoutSeparator(t, legacy);
                if (or >= 0) {
                    requireEnd(t.subList(0, or), 1);
                    yield Macros.MacroAction.waitForGuiClose(trailingTimeout(t, or));
                }
                ParsedTime timeout = t.size() > 1 ? duration(t, 1, true, legacy) : new ParsedTime(DEFAULT_WAIT_TIMEOUT, 1);
                requireEnd(t, timeout.end());
                yield Macros.MacroAction.waitForGuiClose(timeout.time());
            }
            case WAIT_FOR_TELEPORT -> {
                int or = timeoutSeparator(t, legacy);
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

    private static Macros.Condition condition(List<Word> words, boolean legacy) {
        int end = words.size() - 1;
        if (!wordAt(words, end, "{")) throw new IllegalArgumentException("Expected { after the condition");
        boolean negated = wordAt(words, 1, "not");
        int start = negated ? 2 : 1;
        if (end == start + 1) {
            if (wordAt(words, start, "true")) return new Macros.Condition(Macros.BooleanExpression.TRUE, null, negated);
            if (wordAt(words, start, "false")) return new Macros.Condition(Macros.BooleanExpression.FALSE, null, negated);
        }
        if (wordAt(words, start, "gui") && wordAt(words, start + 1, "title") && wordAt(words, start + 2, "is")) {
            int value = start + 3;
            boolean notEqual = wordAt(words, value, "not");
            if (notEqual) value++;
            if (value + 1 == end && words.get(value).quoted()) {
                return new Macros.Condition(Macros.BooleanExpression.GUI_TITLE, words.get(value).text(), negated ^ notEqual);
            }
        }
        String value = expression(words, 1, end);
        return new Macros.Condition(Macros.BooleanExpression.EXPRESSION, legacy ? MacroExpressions.migrateHolding(value) : value, false);
    }

    private static String expression(List<Word> words, int start, int end) {
        return words.subList(start, end).stream().map(word -> word.quoted() ? quote(word.text()) : word.text()).collect(Collectors.joining(" "));
    }

    private static int timeoutSeparator(List<Word> words, boolean legacy) {
        for (int i = 1; i < words.size(); i++) {
            if (wordAt(words, i, "within") || legacy && wordAt(words, i, "or")) return i;
            if (wordAt(words, i, "or")) throw new IllegalArgumentException("Use within <duration> for a timeout");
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

    private static boolean wordAt(List<Word> words, int index, String expected) {
        return index < words.size() && !words.get(index).quoted() && words.get(index).text().equalsIgnoreCase(expected);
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

    private static Macros.MacroAction command(String text) {
        String command = text.startsWith("/") ? text.substring(1) : text;
        if (command.isBlank()) throw new IllegalArgumentException("missing command");
        return Macros.MacroAction.sendCommand(command);
    }

    private static int nonNegativeInt(List<Word> tokens, int index, String name) {
        int value = intArg(tokens, index, name);
        if (value < 0) throw new IllegalArgumentException(name + " must be zero or greater");
        return value;
    }

    public static String format(List<Macros.MacroAction> actions) {
        StringBuilder out = new StringBuilder();
        int depth = 0;
        for (Macros.MacroAction action : actions) {
            if (action.kind() == ActionKind.ELSE || action.kind() == ActionKind.END_IF) depth = Math.max(0, depth - 1);
            String indent = "    ".repeat(Math.min(depth, 32));
            out.append(formatWithDelay(action, indent)).append('\n');
            if (action.kind() == ActionKind.IF || action.kind() == ActionKind.ELSE || action.kind() == ActionKind.REPEAT) depth++;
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
            if (legacyLines.contains(line + 1) || saved.sinceLastMs() > 0) {
                int comment = commentStartAt(lines[line], 0);
                String suffix = comment < 0 ? "" : " " + lines[line].substring(comment);
                String indent = lines[line].substring(0, lines[line].length() - lines[line].stripLeading().length());
                lines[line] = formatWithDelay(saved, indent) + suffix;
            }
        }
        return String.join("\n", lines);
    }

    private static String formatWithDelay(Macros.MacroAction action, String indent) {
        long ticks = MacroManager.msToTicks(action.sinceLastMs());
        if (ticks <= 1) return indent + toLine(action);
        if (action.kind() == ActionKind.WAIT_MS) {
            long millis = (long) ((Macros.Duration) action.arguments()).time().amount();
            return indent + "wait " + Math.max(ticks, MacroManager.msToTicks(millis)) + " ticks";
        }
        if (action.arguments() instanceof Macros.Duration duration && duration.time().usesGameTime()) {
            return duration.time().elapsed(ticks, 0) ? indent + "wait " + ticks + " ticks" : indent + toLine(action);
        }
        // The action itself runs one tick after its standalone wait finishes.
        return indent + "wait " + (ticks - 1) + " ticks\n" + indent + toLine(action);
    }

    static String toLine(Macros.MacroAction action) {
        String keyword = action.kind() == ActionKind.WAIT_MS ? ActionKind.WAIT_TICKS.keyword : action.kind().keyword;
        if (action.kind() == ActionKind.SEND_CHAT && action.text() != null && action.text().startsWith("/")) keyword = "chat";
        return keyword + switch (action.kind()) {
            case IF -> " " + formatCondition((Macros.Condition) action.arguments()) + " {";
            case WAIT_UNTIL -> {
                var wait = (Macros.ExpressionWait) action.arguments();
                yield " " + wait.expression() + (wait.timeout().equals(DEFAULT_WAIT_TIMEOUT) ? "" : " within " + wait.timeout());
            }
            case REPEAT -> " " + ((Macros.Repeat) action.arguments()).count() + " times {";
            case SET_NUMBER -> {
                var set = (Macros.Assignment) action.arguments();
                yield " " + set.name() + " to " + set.expression();
            }
            case NOTIFY -> " " + quote(action.text());
            case STOP -> blank(action.text()) ? "" : " " + quote(action.text());
            case ELSE, END_IF, BREAK, CONTINUE -> "";
            case CLICK -> " " + action.slotId() + " " + action.type().name().toLowerCase(Locale.ROOT) + " " + action.button();
            case PAUSE_PACKETS -> blank(action.guiTitle()) ? "" : " " + quote(action.guiTitle());
            case RESUME_PACKETS, SAVE_GUI, RESTORE_GUI, USE_ITEM, ATTACK -> "";
            case CLOSE_GUI -> " gui";
            case SEND_CHAT, SEND_COMMAND, CONNECT -> " " + quote(action.text());
            case WAIT_TICKS -> " " + ((Macros.Duration) action.arguments()).time();
            case WAIT_MS -> " " + MacroManager.msToTicks((long) ((Macros.Duration) action.arguments()).time().amount()) + " ticks";
            case LOOK -> " " + action.yaw() + " " + action.pitch();
            case DISCONNECT -> blank(action.text()) ? "" : " " + quote(action.text());
            case WAIT_FOR_GUI -> (blank(action.text()) ? "" : " " + quote(action.text())) + formatTimeout(action);
            case WAIT_FOR_GUI_CLOSE -> formatTimeout(action);
            case WAIT_FOR_TELEPORT -> action.count() > 0 ? " " + action.count() + " within " + action.timeout() : formatTimeout(action);
        };
    }

    private static String formatCondition(Macros.Condition condition) {
        return (condition.negated() ? "not " : "") + switch (condition.expression()) {
            case TRUE -> "true";
            case FALSE -> "false";
            case HOLDING -> "held item is " + quote(condition.operand());
            case GUI_TITLE -> "gui title is " + quote(condition.operand());
            case EXPRESSION -> condition.operand();
        };
    }

    private static String formatTimeout(Macros.MacroAction action) {
        return action.timeout().equals(DEFAULT_WAIT_TIMEOUT) ? "" : " within " + action.timeout();
    }

    private static List<Word> splitLine(String line, boolean expression) {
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
            } else if (Character.isWhitespace(c) || expression && (c == '(' || c == ')')) {
                if (!current.isEmpty()) {
                    words.add(new Word(current.toString(), false));
                    current.setLength(0);
                }
                if (!Character.isWhitespace(c)) words.add(new Word(Character.toString(c), false));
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
