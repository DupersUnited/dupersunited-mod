package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.core.registries.BuiltInRegistries;
import wtf.dupers.dupersunited.features.macros.MacroCode;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class MacroEditorSyntax {
    private static final Pattern ITEM = Pattern.compile("(?i)(?:held item is(?: not)?|inventory contains|amount of|item in slot \\d+ is)\\s+\"([a-z0-9_./:-]*)$");
    private static final Pattern TIME = Pattern.compile("(?i)(?:^(?:wait|halt|sleep)\\s+|\\bwithin\\s+)[+-]?[0-9.]+\\s+(?:(minecraft)\\s+)?([a-z]*)$");
    private static final List<String> UNITS = List.of("ticks", "ms", "seconds", "minutes", "hours", "days", "minecraft");
    private static final List<String> GAME_UNITS = List.of("ticks", "seconds", "minutes", "hours", "days");

    record Completion(int start, List<String> values) {}

    static Completion complete(String before) {
        String text = before.stripLeading();
        int offset = before.length() - text.length();
        if (text.toLowerCase(Locale.ROOT).startsWith("wait for ")) {
            String provider = text.substring(9);
            if (provider.chars().noneMatch(Character::isWhitespace)) {
                return choices(offset + 9, provider, List.of("gui", "gui-close", "teleport"));
            }
        }
        var item = ITEM.matcher(text);
        if (item.find()) {
            String prefix = item.group(1).toLowerCase(Locale.ROOT);
            return new Completion(offset + item.start(1), BuiltInRegistries.ITEM.keySet().stream()
                .filter(id -> id.toString().startsWith(prefix) || !prefix.contains(":") && id.getPath().startsWith(prefix))
                .limit(8).map(Object::toString).toList());
        }
        var time = TIME.matcher(text);
        if (time.find()) return choices(offset + time.start(2), time.group(2), time.group(1) == null ? UNITS : GAME_UNITS);
        if (text.isEmpty() || MacroCode.commentStartAt(text, 0) >= 0) return new Completion(offset, List.of());
        return choices(offset, text, MacroCode.COMPLETIONS);
    }

    private static Completion choices(int offset, String prefix, List<String> options) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return new Completion(offset, options.stream().filter(value -> value.startsWith(lower) && !value.equals(lower)).limit(8).toList());
    }

    static int[] matchingBraces(String text, int cursor) {
        int target = cursor < text.length() && isBrace(text.charAt(cursor)) ? cursor : cursor - 1;
        if (target < 0 || !isBrace(text.charAt(target))) return new int[0];
        var opens = new ArrayDeque<Integer>();
        boolean quote = false;
        boolean comment = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                quote = false;
                comment = false;
            } else if (comment) {
                continue;
            } else if (quote && c == '\\') {
                if (i + 1 < text.length() && text.charAt(i + 1) != '\n') i++;
            } else if (c == '"') {
                quote = !quote;
            } else if (!quote && c == '#') {
                comment = true;
            } else if (!quote && c == '{') {
                opens.push(i);
            } else if (!quote && c == '}' && !opens.isEmpty()) {
                int open = opens.pop();
                if (open == target || i == target) return new int[] {open, i};
            }
        }
        return new int[0];
    }

    private static boolean isBrace(char c) { return c == '{' || c == '}'; }

    static boolean isCode(String before) {
        boolean quoted = false;
        for (int i = 0; i < before.length(); i++) {
            char c = before.charAt(i);
            if (quoted && c == '\\') i++;
            else if (c == '"') quoted = !quoted;
            else if (!quoted && c == '#') return false;
        }
        return !quoted;
    }
}
