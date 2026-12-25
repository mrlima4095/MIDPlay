package midplay.ui.screen;

import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.StringItem;
import midplay.store.Configuration;
import midplay.ui.BaseForm;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.util.Lang;

/**
 * "Now Playing" screen shown when playback has not been started yet. It stays in the navigation
 * history (unlike a transient alert), so Back from the "Start" picker returns here before returning
 * to the screen that opened "Now Playing".
 */
public final class NowPlayingStartScreen extends BaseForm {
  private final Command startCommand;

  public NowPlayingStartScreen(Navigator navigator) {
    super(Lang.tr("menu.now_playing"), navigator);
    startCommand = Commands.playerStart();
    append(new StringItem(null, Lang.tr(Configuration.PLAYER_STATUS_STOPPED)));
    addCommand(startCommand);
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == startCommand) {
      navigator.forward(new NowPlayingStartPickerScreen(navigator));
    }
  }
}
