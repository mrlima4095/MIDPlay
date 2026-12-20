package fi.gtrxac.bluewap.ui;

import fi.gtrxac.bluewap.*;
import tube42.lib.imagelib.ImageUtils;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Checkbox. Similar to radio button, but not tied to a group, and with different graphics.
 */
public class CheckboxItem extends Item {
    private StringItem strItem;
    private boolean checked;

    private static int imageSize;
    private static Image checkedImage;
    private static Image uncheckedImage;
    
    public CheckboxItem(String text) {
        super(true);
        this.strItem = new StringItem(text);
    }

    public void draw(Graphics g, ListScreen screen, int width, boolean highlighted) {
        if (highlighted) {
            g.setColor(Colors.radioButtonItemBackgroundSel);
            g.fillRect(0, 0, width, height);
            drawHighlight(g, width);
        }

        int pad = Fonts.height/10;
        g.drawImage(checked ? checkedImage : uncheckedImage, pad, pad, 0);

        int strOffset = Fonts.height*6/5;
        g.translate(strOffset, 0);
        strItem.draw(g, screen, width - strOffset, false);
        g.translate(-strOffset, 0);
    }

    private Image createCheckboxImage(int size, boolean checked) {
        int renderSize = (size*Platform.vectorRenderScale + 13)/14*14;
        int blockSize = renderSize/14;

        Image result = Image.createImage(renderSize, renderSize);
        Graphics g = result.getGraphics();

        // outline
        g.setColor(Colors.radioButtonOutline);
        g.fillRect(blockSize, blockSize, blockSize*12, blockSize*12);

        // fill insides
        g.setColor(Colors.radioButtonFill);
        g.fillRect(blockSize*2, blockSize*2, blockSize*10, blockSize*10);

        // checkmark
        if (checked) {
            int _2_5 = blockSize*5/2;
            int _4_5 = blockSize*9/2;
            int _5_5 = blockSize*11/2;
            int _8_5 = blockSize*17/2;
            int _9_5 = blockSize*19/2;
            int _12_5 = blockSize*25/2;

            g.setColor(0x111111);
            g.fillTriangle(_4_5, _5_5, blockSize*7, blockSize*11, blockSize*3, blockSize*7);
            g.fillTriangle(_4_5, _5_5, _8_5, _9_5, blockSize*7, blockSize*11);
            g.fillTriangle(_12_5, _2_5, _8_5, _9_5, blockSize*7, blockSize*8);
            g.fillTriangle(_12_5, _2_5, blockSize*14, blockSize*4, _8_5, _9_5);
        }
        
        // make transparent
        int[] rgb = new int[renderSize*renderSize];
        result.getRGB(rgb, 0, renderSize, 0, 0, renderSize, renderSize);
        result = null;
        int topLeft = rgb[0];  // color of an unpainted pixel

        for (int i = 0; i < rgb.length; i++) {
            // Make every unpainted (white) pixel transparent (0 alpha).
            // Using the same color as the button's outline to avoid ugly outlines
            if (rgb[i] == topLeft) {
                rgb[i] = Colors.radioButtonOutline;  // color entries have 0 alpha
            }
        }

        result = Image.createRGBImage(rgb, renderSize, renderSize, true);

        return ImageUtils.resize(result, size, size, true, true);
    }

    public void recalc(int width) {
        int newImageSize = Fonts.height - Fonts.height/10*2;

        if (imageSize != newImageSize) {
            uncheckedImage = null;
            checkedImage = null;
            uncheckedImage = createCheckboxImage(newImageSize, false);
            checkedImage = createCheckboxImage(newImageSize, true);
            imageSize = newImageSize;
        }

        strItem.recalc(width - Fonts.height*5/4);
        height = strItem.height;
    }

    public void itemSelected() {
        checked = !checked;
    }

    public void setChecked(boolean newChecked) {
        checked = newChecked;
        needRecalc();
    }

    public boolean isChecked() {
        return checked;
    }
}