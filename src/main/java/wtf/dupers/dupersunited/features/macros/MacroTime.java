package wtf.dupers.dupersunited.features.macros;

import java.math.BigDecimal;
import java.util.Objects;

public record MacroTime(double amount, Unit unit) {
    public enum Unit {
        TICK("tick", true, 1),
        GAME_SECOND("second", true, 24_000d / 86_400),
        GAME_MINUTE("minute", true, 24_000d / 1_440),
        GAME_HOUR("hour", true, 1_000),
        GAME_DAY("day", true, 24_000),
        MILLISECOND("millisecond", false, 1_000_000),
        SECOND("second", false, 1_000_000_000d),
        MINUTE("minute", false, 60_000_000_000d),
        HOUR("hour", false, 3_600_000_000_000d),
        DAY("day", false, 86_400_000_000_000d);

        final String name;
        final boolean gameTime;
        final double scale;

        Unit(String name, boolean gameTime, double scale) {
            this.name = name;
            this.gameTime = gameTime;
            this.scale = scale;
        }
    }

    public MacroTime {
        Objects.requireNonNull(unit, "Missing time unit");
        if (!Double.isFinite(amount) || amount < 0 || amount * unit.scale >= Long.MAX_VALUE) {
            throw new IllegalArgumentException("Duration must be a finite, non-negative value in range");
        }
    }

    public static MacroTime ticks(int ticks) {
        return new MacroTime(ticks, Unit.TICK);
    }

    public boolean elapsed(long ticks, long nanos) {
        return (unit.gameTime ? ticks : nanos) >= Math.ceil(amount * unit.scale);
    }

    boolean usesGameTime() {
        return unit.gameTime;
    }

    @Override
    public String toString() {
        String number = BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString();
        return number + (unit.gameTime && unit != Unit.TICK ? " minecraft " : " ") + unit.name + (amount == 1 ? "" : "s");
    }
}
