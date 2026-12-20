package fi.gtrxac.bluewap.ui;

import fi.gtrxac.bluewap.*;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * A ListScreen item that shows a basic string of text.
 */
public class StringItem extends Item {
    protected String text;
    
    private String[] textLines;
    private int align;
    private int x;

    private boolean isCustomFont;
    private Font font;

    private boolean isCustomColor;
    private int color;

    public StringItem(String text) {
        this(text, null);
    }

    public StringItem(String text, Font font) {
        this(text, font, Graphics.TOP | Graphics.LEFT);
    }

    public StringItem(String text, Font font, int align) {
        super(false);
        this.text = text;
        this.align = align;
        setFont(font);
    }

    public void draw(Graphics g, ListScreen screen, int width, boolean highlighted) {
        g.setFont(font);
        g.setColor(color);
        int y = 0;

        for (int i = 0; i < textLines.length; i++) {
            g.drawString(textLines[i], x, y, align);
            y += font.getHeight();
        }
    }

    public void recalc(int width) {
        if (!isCustomColor) {
            color = Colors.stringItemText;
        }
        if (!isCustomFont) {
            font = Fonts.plain;
        }

        textLines = Util.wordWrap(text, width, font);
        height = font.getHeight()*textLines.length;

        x = getAlignedX(align, width);
    }

    public String getText() {
        return text;
    }

    public void setText(String newText) {
        text = newText;
        needRecalc();
    }

    public int getAlign() {
        return align;
    }

    /**
     * Set the alignment for this item.
     * The alignment value must be a valid LCDUI align value for Graphics.drawString().
     */
    public void setAlign(int newAlign) {
        align = newAlign;
        needRecalc();
    }

    public int getX() {
        return x;
    }
    
    /**
     * Set a custom color for the text shown in this item.
     * 
     * If the color is expected to change on the fly (e.g. due to theme change),
     * setColor() should be called in the StringItem subclass's recalc() method.
     */
    public void setColor(int newColor) {
        isCustomColor = true;
        color = newColor;
        needRecalc();
    }

    /**
     * Remove the custom color for this item.
     * When the item is next drawn, it will use the default StringItem text color.
     */
    public void clearColor() {
        isCustomColor = false;
        needRecalc();
    }

    public int getColor() {
        return isCustomColor ? color : Colors.stringItemText;
    }

    /**
     * Set a custom font for the text shown in this item.
     * 
     * If the font is expected to change on the fly (e.g. due to font size change),
     * setFont() should be called in the StringItem subclass's recalc() method.
     */
    public void setFont(Font newFont) {
        if (newFont == null) {
            clearFont();
        }
        else {
            isCustomFont = true;
            font = newFont;
            needRecalc();
        }
    }

    /**
     * Remove the custom font for this item.
     * When the item is next drawn, it will use the plain font.
     */
    public void clearFont() {
        isCustomFont = false;
        needRecalc();
    }

    public Font getFont() {
        return isCustomFont ? font : Fonts.plain;
    }
}