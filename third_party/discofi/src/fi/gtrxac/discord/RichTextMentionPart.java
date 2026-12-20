package fi.gtrxac.discord;

import java.util.Vector;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Font;
import fi.gtrxac.bluewap.ui.*;

public class RichTextMentionPart extends RichTextStringPart {
    public RichTextMentionPart(String text) {
        super(text, Fonts.plain);
    }

    public void draw(Graphics g, boolean highlighted) {
        int lastColor = g.getColor();

        g.setFont(getFont());
        g.setColor(Theme.mentionBackground);
        g.fillRect(x, y, width, height);
        g.setColor(Theme.mentionText);
        g.drawString(getText(), x, y, 0);

        g.setColor(lastColor);
    }

    public RichTextStringPart createCopy(String newText) {
        return new RichTextMentionPart(newText);
    }
}