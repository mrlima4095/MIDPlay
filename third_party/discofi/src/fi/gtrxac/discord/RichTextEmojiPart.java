package fi.gtrxac.bluewap.ui;

import java.util.Vector;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Font;

public class RichTextEmojiPart extends RichTextPart {
    public RichTextEmojiPart() {
        width = Fonts.height;
        height = Fonts.height;
    }

    public void draw(Graphics g, boolean highlighted) {
        g.setColor(0xFFFF00);
        g.fillRect(x, y, width, height);
    }

    /**
     * Break this part into multiple parts that fit into the given screen width in pixels.
     */
    public RichTextPart[] breakToWidth(int width) {
        RichTextPart[] result = new RichTextPart[1];
        result[0] = this;
        return result;
    }

    /**
     * Determine if this part only consists of whitespace; if it's safe to discard at the beginning/end of lines.
     */
    public boolean isWhitespace() {
        return false;
    }

    /**
     * Try to merge this part with another part (this part on the left and the other part on the right).
     * Returns a new part without modifying the existing ones.
     * The result should be functionally identical to the two separate parts.
     * Returns null if the parts cannot be merged.
     */
    public RichTextPart merge(RichTextPart other) {
        return null;
    }
}