package wtf.dupers.dupersunited.features.screens.macroscreen;

import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

import static wtf.dupers.dupersunited.MainClient.mc;

final class MacroCodeFont implements GlyphSource {
    private static final FontDescription[] CODE = {fontAtScale(1), fontAtScale(2), fontAtScale(3), fontAtScale(4)};
    private static final float CELL = 6;
    private final GlyphSource source;
    private final BakedGlyph[] ascii = new BakedGlyph[95];

    private MacroCodeFont(GlyphSource source) {
        this.source = source;
    }

    private static FontDescription fontAtScale(int scale) {
        return new FontDescription.Resource(Identifier.fromNamespaceAndPath("dupersunited", "macro_code_" + scale));
    }

    static Font create(Font font) {
        Font.Provider provider = font.provider;
        return new Font(new Font.Provider() {
            private MacroCodeFont code;

            @Override
            public GlyphSource glyphs(FontDescription description) {
                if (!description.equals(FontDescription.DEFAULT)) return provider.glyphs(description);
                // Match the glyph atlas to the physical pixel grid at the current GUI scale.
                int scale = Math.clamp(mc.getWindow().getGuiScale(), 1, CODE.length);
                GlyphSource current = provider.glyphs(CODE[scale - 1]);
                if (code == null || code.source != current) code = new MacroCodeFont(current);
                return code;
            }

            @Override
            public EffectGlyph effect() { return provider.effect(); }
        });
    }

    @Override
    public BakedGlyph getGlyph(int codepoint) {
        int index = codepoint - ' ';
        if (index < 0 || index >= ascii.length) return source.getGlyph(codepoint);
        BakedGlyph glyph = ascii[index];
        if (glyph == null) {
            glyph = new CellGlyph(source.getGlyph(codepoint));
            ascii[index] = glyph;
        }
        return glyph;
    }

    @Override
    public BakedGlyph getRandomGlyph(RandomSource random, int codepoint) {
        return getGlyph(codepoint);
    }

    private record CellGlyph(BakedGlyph glyph) implements BakedGlyph {
        private static final GlyphInfo METRICS = GlyphInfo.simple(CELL);

        @Override
        public GlyphInfo info() { return METRICS; }

        @Override
        public TextRenderable.Styled createGlyph(float x, float y, int color, int shadow, Style style, float bold, float offset) {
            float centeredX = x + Math.round((CELL - glyph.info().getAdvance()) / 2);
            return glyph.createGlyph(centeredX, y, color, shadow, style, bold, offset);
        }
    }
}
