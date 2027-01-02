package wtf.dupers.dupersunited.features.macros;

import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

final class MacroExpressions {
    interface Context {
        String guiTitle();
        String heldItem();
        int itemCount(String item);
        int loopIndex();
        Object variable(String name);
        boolean isSet(String name);
        String slotItem(int slot);
        int selectedSlot();
        double health();
        int hunger();
        boolean onGround();
        String serverAddress();
        String dimension();
        boolean singleplayer();
    }

    interface BooleanValue { boolean get(Context context); }
    interface Value { Object get(Context context); }

    private static final Pattern TOKEN = Pattern.compile("\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|[()]|[^\\s()\"]+)");
    private static final Pattern VARIABLE = Pattern.compile("\\{[a-zA-Z_][a-zA-Z_0-9]*}");
    private static final Pattern INTERPOLATION = Pattern.compile("%%|%([^%]+)%");
    private static final Pattern LEGACY_HOLDING = Pattern.compile("(\"(?:[^\"\\\\]|\\\\.)*\")|(?<![^\\s(])(?i:holding)\\s+(\"(?:[^\"\\\\]|\\\\.)*\"|[a-z0-9_./:-]+)");
    private final List<String> words = new ArrayList<>();
    private int index;

    private MacroExpressions(String text) {
        var matcher = TOKEN.matcher(text.strip());
        int position = 0;
        while (matcher.find()) {
            if (matcher.start() != position) throw new IllegalArgumentException("Invalid expression text");
            words.add(matcher.group(1));
            if (words.size() > 128) throw new IllegalArgumentException("Expression exceeds 128 tokens");
            position = matcher.end();
        }
        if (position != text.strip().length()) throw new IllegalArgumentException("Invalid expression text");
    }

    static BooleanValue bool(String text) {
        var parser = new MacroExpressions(text);
        BooleanValue value = parser.or();
        parser.end();
        return value;
    }

    static Value value(String text) {
        var parser = new MacroExpressions(text);
        Value value = parser.value();
        parser.end();
        return value;
    }

    static Value message(String text) {
        var matcher = INTERPOLATION.matcher(text);
        List<Value> parts = new ArrayList<>();
        while (matcher.find()) parts.add(matcher.group(1) == null ? ctx -> "%" : value(matcher.group(1)));
        return ctx -> {
            var placeholders = INTERPOLATION.matcher(text);
            var out = new StringBuilder();
            int i = 0;
            while (placeholders.find()) {
                Object value = parts.get(i++).get(ctx);
                placeholders.appendReplacement(out, Matcher.quoteReplacement(value.toString()));
            }
            return placeholders.appendTail(out).toString();
        };
    }

    static boolean isVariable(String name) { return VARIABLE.matcher(name).matches(); }

    static boolean usesLoopIndex(String expression) {
        var tokens = TOKEN.matcher(expression);
        boolean loop = false;
        while (tokens.find()) {
            String token = tokens.group(1);
            if (loop && token.equalsIgnoreCase("index")) return true;
            loop = token.equalsIgnoreCase("loop");
        }
        return false;
    }

    static boolean messageUsesLoopIndex(String text) {
        var placeholders = INTERPOLATION.matcher(text);
        while (placeholders.find()) {
            if (placeholders.group(1) != null && usesLoopIndex(placeholders.group(1))) return true;
        }
        return false;
    }

    static String migrateHolding(String text) {
        return LEGACY_HOLDING.matcher(text).replaceAll(match -> {
            if (match.group(1) != null) return Matcher.quoteReplacement(match.group());
            String operand = match.group(2);
            String item = operand.startsWith("\"") ? operand.substring(1, operand.length() - 1) : operand;
            Identifier id = Identifier.tryParse(item);
            return Matcher.quoteReplacement(id == null ? match.group() : "held item is \"" + id + "\"");
        });
    }

    private BooleanValue or() {
        BooleanValue value = and();
        while (take("or")) {
            BooleanValue left = value;
            BooleanValue right = and();
            value = ctx -> left.get(ctx) || right.get(ctx);
        }
        return value;
    }

    private BooleanValue and() {
        BooleanValue value = predicate();
        while (take("and")) {
            BooleanValue left = value;
            BooleanValue right = predicate();
            value = ctx -> left.get(ctx) && right.get(ctx);
        }
        return value;
    }

    private BooleanValue predicate() {
        if (take("not")) {
            BooleanValue value = predicate();
            return ctx -> !value.get(ctx);
        }
        if (take("(")) {
            BooleanValue value = or();
            expect(")");
            return value;
        }
        if (take("true")) return ctx -> true;
        if (take("false")) return ctx -> false;
        if (take("inventory")) {
            expect("contains");
            String item = item();
            return ctx -> ctx.itemCount(item) > 0;
        }
        if (at(0, "gui") && at(1, "is")) {
            expect("gui");
            expect("is");
            if (take("open")) return ctx -> ctx.guiTitle() != null;
            expect("closed");
            return ctx -> ctx.guiTitle() == null;
        }
        if (take("item")) {
            expect("in");
            expect("slot");
            int slot = slot();
            expect("is");
            String item = item();
            return ctx -> item.equals(ctx.slotItem(slot));
        }
        if (take("slot")) {
            int slot = slot();
            expect("is");
            expect("empty");
            return ctx -> "".equals(ctx.slotItem(slot));
        }
        if (take("is")) {
            if (take("in")) {
                if (take("singleplayer")) return Context::singleplayer;
                expect("multiplayer");
                return ctx -> !ctx.singleplayer();
            }
            expect("on");
            expect("ground");
            return Context::onGround;
        }
        if (index < words.size() && isVariable(words.get(index)) && at(1, "is") && at(2, "set")) {
            String name = next();
            index += 2;
            return ctx -> ctx.isSet(name);
        }
        boolean heldItem = at(0, "held") && at(1, "item");
        int leftStart = index;
        Value left = value();
        if (take("contains")) {
            checkType(leftStart, false);
            checkType(index, false);
            Value right = value();
            return ctx -> asText(left.get(ctx)).contains(asText(right.get(ctx)));
        }
        expect("is");
        if (take("at")) {
            checkType(leftStart, true);
            if (take("least")) {
                checkType(index, true);
                Value right = value();
                return ctx -> numeric(left.get(ctx)) >= numeric(right.get(ctx));
            }
            expect("most");
            checkType(index, true);
            Value right = value();
            return ctx -> numeric(left.get(ctx)) <= numeric(right.get(ctx));
        }
        if (take("greater")) {
            expect("than");
            checkType(leftStart, true);
            checkType(index, true);
            Value right = value();
            return ctx -> numeric(left.get(ctx)) > numeric(right.get(ctx));
        }
        if (take("less")) {
            expect("than");
            checkType(leftStart, true);
            checkType(index, true);
            Value right = value();
            return ctx -> numeric(left.get(ctx)) < numeric(right.get(ctx));
        }
        boolean negate = take("not");
        if (take("blank")) {
            checkType(leftStart, false);
            return ctx -> (left.get(ctx) instanceof String text && text.isBlank()) != negate;
        }
        if (index < words.size() && !isVariable(words.get(leftStart)) && !isVariable(words.get(index))) {
            checkType(index, !isText(leftStart));
        }
        Value right;
        if (heldItem && index < words.size() && words.get(index).startsWith("\"")) {
            String item = item();
            right = ctx -> item;
        } else {
            right = value();
        }
        return ctx -> equal(left.get(ctx), right.get(ctx)) != negate;
    }

    private boolean isText(int offset) {
        String word = words.get(offset).toLowerCase(Locale.ROOT);
        return word.startsWith("\"") || switch (word) {
            case "gui", "held", "server", "dimension" -> true;
            default -> false;
        };
    }

    private void checkType(int offset, boolean number) {
        if (offset < words.size() && !isVariable(words.get(offset)) && isText(offset) == number) {
            throw new IllegalArgumentException(number ? "Comparison requires numbers" : "Comparison requires text");
        }
    }

    private static boolean equal(Object left, Object right) {
        if (left instanceof Number && right instanceof Number) return numeric(left) == numeric(right);
        return left instanceof String text && right instanceof String other && text.equalsIgnoreCase(other);
    }

    private static double numeric(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        throw new IllegalArgumentException("Comparison requires numbers");
    }

    private static String asText(Object value) {
        if (value instanceof String text) return text.toLowerCase(Locale.ROOT);
        throw new IllegalArgumentException("contains requires text");
    }

    private int slot() {
        int slot = integer(next());
        if (slot < 0) throw new IllegalArgumentException("Slot must be zero or greater");
        return slot;
    }

    private Value value() {
        if (take("server")) {
            expect("address");
            return Context::serverAddress;
        }
        if (take("dimension")) return Context::dimension;
        if (take("held")) {
            expect("item");
            return Context::heldItem;
        }
        if (take("gui")) {
            expect("title");
            return ctx -> java.util.Objects.toString(ctx.guiTitle(), "");
        }
        if (take("selected")) {
            expect("hotbar");
            expect("slot");
            return Context::selectedSlot;
        }
        if (take("health")) return Context::health;
        if (take("hunger")) return Context::hunger;
        if (take("amount")) {
            expect("of");
            String item = item();
            expect("in");
            expect("inventory");
            return ctx -> ctx.itemCount(item);
        }
        if (take("loop")) {
            expect("index");
            return Context::loopIndex;
        }
        if (take("random")) {
            int min = integer(next());
            expect("to");
            int max = integer(next());
            if (min > max) throw new IllegalArgumentException("Random minimum must not exceed maximum");
            return ctx -> (int) ThreadLocalRandom.current().nextLong(min, (long) max + 1);
        }
        if (index < words.size() && words.get(index).startsWith("\"")) {
            String text = text();
            return ctx -> text;
        }
        String word = next();
        if (isVariable(word)) return ctx -> ctx.variable(word);
        if (word.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) {
            double number = Double.parseDouble(word);
            if (Double.isFinite(number) && word.contains(".")) return ctx -> number;
        }
        int number = integer(word);
        return ctx -> number;
    }

    private static int integer(String word) {
        try {
            return Integer.parseInt(word);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected a number expression, got " + word);
        }
    }

    private String item() {
        Identifier id = Identifier.tryParse(text());
        if (id == null) throw new IllegalArgumentException("Expected an item ID, e.g. \"minecraft:stick\"");
        if (!BuiltInRegistries.ITEM.containsKey(id)) throw new IllegalArgumentException("Unknown item ID: " + id);
        return id.toString();
    }

    private String text() {
        String value = next();
        if (!value.startsWith("\"")) throw new IllegalArgumentException("Expected quoted text");
        return value.substring(1, value.length() - 1).replaceAll("\\\\(.)", "$1");
    }

    private String next() {
        if (index == words.size()) throw new IllegalArgumentException("Incomplete expression");
        return words.get(index++);
    }

    private boolean take(String word) {
        if (!at(0, word)) return false;
        index++;
        return true;
    }

    private boolean at(int offset, String word) {
        return index + offset < words.size() && words.get(index + offset).equalsIgnoreCase(word);
    }

    private void expect(String word) {
        if (!take(word)) throw new IllegalArgumentException("Expected " + word);
    }

    private void end() {
        if (index < words.size()) throw new IllegalArgumentException("Unexpected expression token: " + words.get(index));
    }
}
