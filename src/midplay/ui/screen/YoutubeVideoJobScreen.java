package midplay.ui.screen;

import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Gauge;
import javax.microedition.lcdui.StringItem;
import midplay.MIDPlay;
import midplay.model.Track;
import midplay.net.NokiaTubeApi;
import midplay.net.NokiaTubeJobOperation;
import midplay.net.YoutubeApi;
import midplay.ui.BaseForm;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;

/**
 * Shows the conversion progress reported by NokiaTube. When the job finishes, native formats get a
 * link that is sent to the phone's own player, while MJPEG opens the built-in player.
 */
public final class YoutubeVideoJobScreen extends BaseForm {
  private final String[] video;
  private int activeMode;
  private final Gauge gauge;
  private final StringItem statusItem = new StringItem(null, "");
  private final Command openCommand;
  private final Command retryCommand;
  private final Command audioCommand;
  private final Command mjpegCommand;
  private NokiaTubeJobOperation operation;
  private String resultUrl;
  private boolean resultShown;
  private boolean cancelled;

  public YoutubeVideoJobScreen(Navigator navigator, String[] video, int mode) {
    super(videoTitle(video), navigator);
    this.video = video;
    this.activeMode = mode;
    gauge = new Gauge(Lang.tr("youtube.video_progress"), false, 100, 0);
    append(gauge);
    append(statusItem);
    openCommand = new Command(Lang.tr("youtube.video_open"), Command.SCREEN, 1);
    retryCommand = new Command(Lang.tr("youtube.retry"), Command.SCREEN, 1);
    audioCommand = new Command(Lang.tr("youtube.video_audio_fallback"), Command.SCREEN, 2);
    mjpegCommand = new Command(Lang.tr("youtube.video_try_mjpeg"), Command.SCREEN, 2);
    statusItem.setText(Lang.tr("youtube.video_preparing"));
    start();
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == openCommand) {
      openResult();
    } else if (c == retryCommand) {
      retry();
    } else if (c == audioCommand) {
      playAudio();
    } else if (c == mjpegCommand) {
      tryMjpeg();
    }
  }

  protected boolean onBackPressed() {
    cancelled = true;
    stopOperation();
    return false;
  }

  private void start() {
    String id = value(YoutubeApi.VIDEO_ID);
    if (id.length() == 0) {
      showError(Lang.tr("youtube.video_error"));
      return;
    }
    Displayable current = navigator.getCurrent();
    int width = current != null ? current.getWidth() : 0;
    int height = current != null ? current.getHeight() : 0;
    operation =
        new NokiaTubeJobOperation(
            id,
            value(YoutubeApi.VIDEO_TITLE),
            activeMode,
            width,
            height,
            new NokiaTubeJobOperation.Listener() {
              public void onProgress(
                  final String state, final int progress, final String message) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        updateProgress(state, progress, message);
                      }
                    });
              }

              public void onDone(final String url, final String audioUrl) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        finish(url, audioUrl);
                      }
                    });
              }

              public void onError(final Exception e) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        showError(e.getMessage());
                      }
                    });
              }
            });
    MIDPlay.startOperation(operation);
  }

  private void updateProgress(String state, int progress, String message) {
    if (cancelled || resultShown) {
      return;
    }
    int value = progress;
    if (value < 0) {
      value = 0;
    } else if (value > 100) {
      value = 100;
    }
    gauge.setValue(value);
    if ("queue".equals(state)) {
      String text = Lang.tr("youtube.video_queue");
      if (message != null && message.length() > 0) {
        text += " " + message;
      }
      statusItem.setText(text);
    } else if ("slow".equals(state)) {
      statusItem.setText(
          message != null && message.length() > 0
              ? message
              : Lang.tr("youtube.video_slow"));
    } else if (message != null && message.length() > 0) {
      statusItem.setText(message);
    } else {
      statusItem.setText(Lang.tr("youtube.video_converting"));
    }
  }

  private void finish(String url, String audioUrl) {
    operation = null;
    if (cancelled || resultShown) {
      return;
    }
    if (url == null || url.length() == 0) {
      if (audioUrl != null && audioUrl.length() > 0) {
        url = audioUrl;
      } else {
        showError(Lang.tr("youtube.video_error"));
        return;
      }
    }
    gauge.setValue(100);
    if (activeMode == NokiaTubeApi.MODE_MJPEG) {
      statusItem.setText(Lang.tr("youtube.video_opening"));
      navigator.back();
      navigator.forward(
          new YoutubeMjpegScreen(
              navigator,
              videoTitle(video),
              url,
              audioUrl));
      return;
    }
    resultShown = true;
    resultUrl = url;
    deleteItem(statusItem);
    deleteItem(gauge);
    StringItem link = new StringItem(Lang.tr("youtube.video_link"), url);
    append(link);
    statusItem.setText(
        activeMode == NokiaTubeApi.MODE_MP4 || activeMode == NokiaTubeApi.MODE_3GP
            ? Lang.tr("youtube.video_ready")
            : Lang.tr("youtube.video_download_ready"));
    append(statusItem);
    addCommand(openCommand);
    if (activeMode == NokiaTubeApi.MODE_MP4 || activeMode == NokiaTubeApi.MODE_3GP) {
      openResult();
    }
  }

  private void openResult() {
    if (resultUrl == null || resultUrl.length() == 0) {
      return;
    }
    try {
      boolean opened = MIDPlay.getInstance().openExternalUrl(resultUrl);
      if (!opened) {
        navigator.showAlert(Lang.tr("youtube.browser_error"), AlertType.INFO);
      }
    } catch (Exception e) {
      navigator.showAlert(Lang.tr("youtube.browser_error"), AlertType.ERROR);
    }
  }

  private void showError(String message) {
    operation = null;
    if (cancelled) {
      return;
    }
    if (message == null || message.length() == 0) {
      message = Lang.tr("youtube.video_error");
    }
    gauge.setValue(0);
    statusItem.setText(message);
    addCommand(retryCommand);
    addCommand(audioCommand);
    if (activeMode != NokiaTubeApi.MODE_MJPEG) {
      addCommand(mjpegCommand);
    }
  }

  /** Starts a new conversion. The server reuses the previous job when the request is identical. */
  private void retry() {
    if (cancelled || operation != null) {
      return;
    }
    removeCommand(retryCommand);
    removeCommand(audioCommand);
    removeCommand(mjpegCommand);
    resultShown = false;
    resultUrl = null;
    gauge.setValue(0);
    statusItem.setText(Lang.tr("youtube.video_preparing"));
    start();
  }

  /**
   * Last resort when the native formats keep failing: the built-in MJPEG player uses a different
   * server pipeline and usually works even when the 3GP/MP4 jobs are blocked.
   */
  private void tryMjpeg() {
    if (cancelled || operation != null) {
      return;
    }
    activeMode = NokiaTubeApi.MODE_MJPEG;
    retry();
  }

  /** Fallback when the server cannot deliver video: keep the S60Tube audio playback. */
  private void playAudio() {
    String id = value(YoutubeApi.VIDEO_ID);
    if (id.length() == 0) {
      return;
    }
    String title = value(YoutubeApi.VIDEO_TITLE);
    if (title.length() == 0) {
      title = id;
    }
    Track track =
        new Track(
            "youtube_" + id,
            title,
            YoutubeApi.audioUrl(id),
            YoutubeApi.parseDurationSeconds(value(YoutubeApi.VIDEO_DURATION)),
            value(YoutubeApi.VIDEO_CHANNEL),
            YoutubeApi.thumbnailUrl(id));
    PlayerNavHelper.playSingleTrack(title, track, navigator);
  }

  private void stopOperation() {
    if (operation != null) {
      operation.stop();
      operation = null;
    }
  }

  private void deleteItem(javax.microedition.lcdui.Item item) {
    try {
      for (int i = size() - 1; i >= 0; i--) {
        if (get(i) == item) {
          delete(i);
          return;
        }
      }
    } catch (Exception e) {
    }
  }

  private static String videoTitle(String[] video) {
    if (video == null || video.length <= YoutubeApi.VIDEO_TITLE) {
      return Lang.tr("youtube.video_play");
    }
    String title = video[YoutubeApi.VIDEO_TITLE];
    return title == null || title.length() == 0 ? Lang.tr("youtube.video_play") : title;
  }

  private String value(int index) {
    if (video == null || index < 0 || index >= video.length || video[index] == null) {
      return "";
    }
    return video[index];
  }
}
