package wtf.dupers.dupersunited.features.fleet;

import java.util.Locale;

public record FleetRunOptions(String payload, Long delayMs, Long staggerMs, boolean verbose) {
    private static final long MAX_MS = 86_400_000L;

    public static FleetRunOptions parse(String input) {
        return parse(input, false);
    }

    public static FleetRunOptions parse(String input, boolean allowVerbose) {
        String[] words = input.trim().split("\\s+");
        Long delay = null;
        Long stagger = null;
        boolean verbose = false;
        int i = 0;
        for (; i < words.length; i++) {
            String option = words[i].toLowerCase(Locale.ROOT);
            if (option.startsWith("delay:")) {
                if (delay != null) throw new IllegalArgumentException("delay was specified more than once");
                delay = parseDuration(option.substring(6));
            } else if (option.startsWith("stagger:")) {
                if (stagger != null) throw new IllegalArgumentException("stagger was specified more than once");
                stagger = parseDuration(option.substring(8));
            } else if (allowVerbose && option.equals("verbose")) {
                if (verbose) throw new IllegalArgumentException("verbose was specified more than once");
                verbose = true;
            } else {
                break;
            }
        }
        return new FleetRunOptions(String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length)), delay, stagger, verbose);
    }

    private static long parseDuration(String value) {
        String unit = value.endsWith("ms") ? "ms" : value.endsWith("s") ? "s" : value.endsWith("m") ? "m" : "ms";
        String amount = unit.equals("ms") && !value.endsWith("ms") ? value : value.substring(0, value.length() - unit.length());
        try {
            long n = Long.parseLong(amount);
            long multiplier = switch (unit) {
                case "s" -> 1000;
                case "m" -> 60_000;
                default -> 1;
            };
            long ms = Math.multiplyExact(n, multiplier);
            if (n < 0 || ms > MAX_MS) throw new IllegalArgumentException("duration must be between 0 and 24h");
            return ms;
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("invalid duration '" + value + "' (use ms, s, or m)");
        }
    }
}
