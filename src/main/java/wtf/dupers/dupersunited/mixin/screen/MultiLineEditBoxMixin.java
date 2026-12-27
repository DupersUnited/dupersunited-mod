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
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.screens.macroscreen.MacroEditorScreen;

@Mixin(MultiLineEditBox.class)
public class MultiLineEditBoxMixin {
    @WrapOperation(method = "extractContents", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V"), require = 3)
    private void colorComments(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int color, boolean shadow,
                               Operation<Void> original, @Local MultilineTextField.StringView line) {
        MultiLineEditBox editor = (MultiLineEditBox) (Object) this;
        if (editor.getMessage() == MacroEditorScreen.SCRIPT_LABEL) {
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
                    graphics, font, comment, x + font.width(beforeComment), y, 0xFF666666, shadow);
                return;
            }
        }
        original.call(graphics, font, text, x, y, color, shadow);
    }
}
