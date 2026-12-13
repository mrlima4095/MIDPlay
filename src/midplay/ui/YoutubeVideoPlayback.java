package midplay.ui;

import midplay.net.NokiaTubeApi;
import midplay.store.Configuration;
import midplay.store.SettingsManager;
import midplay.ui.screen.YoutubeVideoJobScreen;
import midplay.ui.screen.YoutubeVideoPlayScreen;

/** Entry point for the YouTube video player backed by the NokiaTube server. */
public final class YoutubeVideoPlayback {
  private YoutubeVideoPlayback() {}

  public static void play(Navigator navigator, String[] video) {
    int mode = SettingsManager.getInstance().getYoutubeVideoMode();
    if (mode == Configuration.YOUTUBE_VIDEO_ASK) {
      navigator.forward(new YoutubeVideoPlayScreen(navigator, video));
    } else {
      start(navigator, video, toNokiaTubeMode(mode));
    }
  }

  public static void start(Navigator navigator, String[] video, int mode) {
    navigator.forward(new YoutubeVideoJobScreen(navigator, video, mode));
  }

  private static int toNokiaTubeMode(int mode) {
    if (mode == Configuration.YOUTUBE_VIDEO_MP4) {
      return NokiaTubeApi.MODE_MP4;
    }
    if (mode == Configuration.YOUTUBE_VIDEO_MJPEG) {
      return NokiaTubeApi.MODE_MJPEG;
    }
    return NokiaTubeApi.MODE_3GP;
  }
}
