package fi.gtrxac.discord;

import fi.gtrxac.bluewap.ui.*;

public class LabelItem extends StringItem {
    public LabelItem(String text) {
        super(text);
    }

    public void recalc(int width) {
        setColor(Theme.labelItem);
        setFont(Fonts.get(-1, false, false, false));
        super.recalc(width);
    }
}