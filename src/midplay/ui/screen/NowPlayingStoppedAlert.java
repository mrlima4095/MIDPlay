package midplay.ui.screen;

import javax.microedition.lcdui.Alert;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import midplay.store.Configuration;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;

/** FOREVER "Parado" alert with an "Iniciar" command shown when Now Playing has no track. */
public final class NowPlayingStoppedAlert {
  private NowPlayingStoppedAlert() {}

  public static Alert create(final Navigator navigator) {
    Alert alert =
        new Alert(
            Lang.tr("menu.now_playing"),
            Lang.tr(Configuration.PLAYER_STATUS_STOPPED),
            null,
            AlertType.INFO);
    alert.setTimeout(Alert.FOREVER);
    final Command start = Commands.playerStart();
    alert.addCommand(start);
    alert.addCommand(Commands.back());
    alert.setCommandListener(
        new CommandListener() {
          public void commandAction(Command c, Displayable d) {
            if (c == start) {
              PlayerNavHelper.showStartPicker(navigator);
            } else if (c == Commands.back()) {
              navigator.back();
            }
          }
        });
    return alert;
  }
}
