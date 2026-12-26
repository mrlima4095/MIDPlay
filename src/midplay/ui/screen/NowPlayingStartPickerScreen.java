package midplay.ui.screen;

import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.List;
import midplay.store.Configuration;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.util.Lang;

/** List shown by "Iniciar" to pick where to start a song from. */
public final class NowPlayingStartPickerScreen extends List implements CommandListener {
  private static final int ITEM_SEARCH = 0;
  private static final int ITEM_FAVORITES = 1;
  private static final int ITEM_DOWNLOADS = 2;

  private final Navigator navigator;

  public NowPlayingStartPickerScreen(Navigator navigator) {
    super(Lang.tr("player.start"), List.IMPLICIT);
    this.navigator = navigator;
    append(Lang.tr("menu.search"), Configuration.searchIcon);
    append(Lang.tr("menu.favorites"), Configuration.favoriteIcon);
    append(Lang.tr("menu.downloads"), Configuration.musicIcon);
    addCommand(Commands.back());
    setCommandListener(this);
  }

  public void commandAction(Command c, Displayable d) {
    if (c == Commands.back()) {
      navigator.back();
      return;
    }
    if (c != List.SELECT_COMMAND) {
      return;
    }
    try {
      int selected = getSelectedIndex();
      if (selected == ITEM_SEARCH) {
        navigator.forward(new SearchScreen(navigator));
      } else if (selected == ITEM_FAVORITES) {
        navigator.forward(new FavoritesScreen(navigator));
      } else if (selected == ITEM_DOWNLOADS) {
        navigator.forward(new DownloadsScreen(navigator));
      }
    } catch (Exception e) {
      navigator.showAlert(e.toString(), AlertType.ERROR);
    }
  }
}
