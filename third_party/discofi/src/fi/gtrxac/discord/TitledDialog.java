package fi.gtrxac.discord;

import javax.microedition.lcdui.Font;
import fi.gtrxac.bluewap.ui.*;

public class TitledDialog extends Dialog {
    public TitledDialog(String title) {
        Font largerBold = Fonts.get(1, true, false, false);

        listView.addItem(new StringItem(title, largerBold));
    }

    public void addItem(String text) {
        listView.addItem(text);
    }

    public void addItem(Item item) {
        listView.addItem(item);
    }
}