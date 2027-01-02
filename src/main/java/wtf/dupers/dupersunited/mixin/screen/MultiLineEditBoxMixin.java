package wtf.dupers.dupersunited.mixin.screen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.screens.macroscreen.MacroEditorScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;

@Mixin(MultiLineEditBox.class)
public class MultiLineEditBoxMixin {
    @ModifyConstant(method = {"extractContents", "getInnerHeight", "preeditUpdated", "scrollToCursor"}, constant = @Constant(intValue = 9))
    private int macroLineHeight(int original) {
        return isMacroEditor() ? MacroEditorScreen.CODE_LINE_HEIGHT : original;
    }

    @ModifyConstant(method = "scrollToCursor", constant = @Constant(doubleValue = 9))
    private double macroScrollLineHeight(double original) {
        return isMacroEditor() ? MacroEditorScreen.CODE_LINE_HEIGHT : original;
    }

    @WrapOperation(method = "seekCursorScreen", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/MultilineTextField;seekCursorToPoint(DD)V"))
    private void seekMacroLine(MultilineTextField field, double x, double y, Operation<Void> original) {
        original.call(field, x, isMacroEditor() ? y * 9 / MacroEditorScreen.CODE_LINE_HEIGHT : y);
    }

    private boolean isMacroEditor() {
        return ((MultiLineEditBox) (Object) this).getMessage() == MacroEditorScreen.SCRIPT_LABEL;
    }

    @WrapOperation(method = "extractContents", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V"), require = 3)
    private void colorComments(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int color, boolean shadow,
                               Operation<Void> original, @Local MultilineTextField.StringView line) {
        MultiLineEditBox editor = (MultiLineEditBox) (Object) this;
        if (isMacroEditor()) {
            int commentStart = MacroCode.commentStartAt(editor.getValue(), line.beginIndex());
            int commentOffset = commentStart - line.beginIndex();
            if (commentStart >= 0 && commentOffset < text.length()) {
                commentOffset = Math.max(0, commentOffset);
                String beforeComment = text.substring(0, commentOffset);
                if (!beforeComment.isEmpty()) {
                    original.call(graphics, font, beforeComment, x, y, color, shadow);
                }
                String comment = text.substring(commentOffset);
                original.call(
                    graphics, font, comment, x + font.width(beforeComment), y, Theme.soft, shadow);
                return;
            }
        }
        original.call(graphics, font, text, x, y, color, shadow);
    }
}
