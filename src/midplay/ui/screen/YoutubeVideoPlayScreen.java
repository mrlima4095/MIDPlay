package midplay.ui.screen;

import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import midplay.net.NokiaTubeApi;
import midplay.ui.BaseList;
import midplay.ui.Navigator;
import midplay.ui.YoutubeVideoPlayback;
import midplay.util.Lang;

/**
 * Asks how a YouTube video should be watched: the native Realplayer/Coreplayer paths or the
 * built-in MJPEG player. It also offers the two downloadable video formats.
 */
public final class YoutubeVideoPlayScreen extends BaseList {
  private static final int MODE_3GP = 0;
  private static final int MODE_MP4 = 1;
  private static final int MODE_MJPEG = 2;
  private static final int MODE_DOWNLOAD_MP4 = 3;
  private static final int MODE_DOWNLOAD_3GP = 4;

  private final String[] video;
  private final Command settingsCommand;

  public YoutubeVideoPlayScreen(Navigator navigator, String[] video) {
    super(Lang.tr("youtube.play_video"), navigator);
    this.video = video;
    settingsCommand = new Command(Lang.tr("youtube.video_settings"), Command.SCREEN, 2);
    addCommand(settingsCommand);
    refresh();
  }

  protected void populateItems() {
    append(Lang.tr("youtube.video_3gp"), null);
    append(Lang.tr("youtube.video_mp4"), null);
    append(Lang.tr("youtube.video_mjpeg"), null);
    append(Lang.tr("youtube.video_download_mp4"), null);
    append(Lang.tr("youtube.video_download_3gp"), null);
  }

  protected void handleSelection() {
    int index = getSelectedIndex();
    int mode;
    if (index == MODE_MP4) {
      mode = NokiaTubeApi.MODE_MP4;
    } else if (index == MODE_MJPEG) {
      mode = NokiaTubeApi.MODE_MJPEG;
    } else if (index == MODE_DOWNLOAD_MP4) {
      mode = NokiaTubeApi.MODE_DOWNLOAD_MP4;
    } else if (index == MODE_DOWNLOAD_3GP) {
      mode = NokiaTubeApi.MODE_DOWNLOAD_3GP;
    } else {
      mode = NokiaTubeApi.MODE_3GP;
    }
    navigator.back();
    YoutubeVideoPlayback.start(navigator, video, mode);
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == settingsCommand) {
      navigator.forward(new YoutubeSettingsScreen(navigator));
    }
  }
}
