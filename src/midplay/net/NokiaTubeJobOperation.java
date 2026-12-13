package midplay.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.TimerTask;
import javax.microedition.io.HttpConnection;
import midplay.store.SettingsManager;
import midplay.util.Lang;
import midplay.util.Utils;

/**
 * Asks NokiaTube to transcode one YouTube video and polls the conversion job until it is done.
 * The operation is asynchronous and reports progress through its listener; UI code is responsible
 * for marshalling those callbacks onto the display thread.
 */
public final class NokiaTubeJobOperation extends NetworkOperation {
  private static final long POLL_INTERVAL_MS = 1500L;
  private static final long JOB_TIMEOUT_MS = 20L * 60L * 1000L;
  /** Shows a hint when the server stays on the same step for this long. */
  private static final long SLOW_HINT_MS = 90L * 1000L;
  /** Closes one request that stops responding so a dead connection cannot block the job forever. */
  private static final long HTTP_TIMEOUT_MS = 30L * 1000L;

  /**
   * The download host can report a finished job a few seconds before the file itself is available.
   * Wait for the media URL before handing it to the external player.
   */
  private static final long MEDIA_READY_WAIT_MS = 60L * 1000L;
  private static final long MEDIA_READY_INTERVAL_MS = 2000L;

  public interface Listener {
    /**
     * Called for every poll and when the job takes too long. {@code state} is the raw NokiaTube
     * state ({@code queue}, {@code run} or {@code slow}) so the screen can use its own wording.
     */
    void onProgress(String state, int progress, String message);

    void onDone(String url, String audioUrl);

    void onError(Exception e);
  }

  private final String videoId;
  private final String title;
  private final int mode;
  private final int screenWidth;
  private final int screenHeight;
  private final Listener listener;

  public NokiaTubeJobOperation(
      String videoId,
      String title,
      int mode,
      int screenWidth,
      int screenHeight,
      Listener listener) {
    this.videoId = videoId;
    this.title = title;
    this.mode = mode;
    this.screenWidth = screenWidth;
    this.screenHeight = screenHeight;
    this.listener = listener;
  }

  protected void execute() {
    String jobId = null;
    boolean finished = false;
    try {
      NokiaTubeApi.VideoProfile profile = resolveProfile();
      String playUrl = NokiaTubeApi.playUrl(videoId, title, mode, profile);
      String playReply = get(playUrl);
      if (isStopped()) {
        return;
      }
      jobId = NokiaTubeApi.parseJobId(playReply);
      if (jobId.length() == 0) {
        throw new Exception(friendlyError(NokiaTubeApi.parseError(playReply)));
      }

      long deadline = System.currentTimeMillis() + JOB_TIMEOUT_MS;
      long lastChange = System.currentTimeMillis();
      int lastProgress = -1;
      String lastState = "";
      while (!isStopped() && System.currentTimeMillis() < deadline) {
        sleep(POLL_INTERVAL_MS);
        if (isStopped()) {
          return;
        }
        String reply = get(NokiaTubeApi.jobUrl(jobId));
        if (isStopped()) {
          return;
        }
        NokiaTubeApi.Job job = NokiaTubeApi.parseJob(reply);
        if (job.isDone()) {
          finished = true;
          String url = NokiaTubeApi.absoluteUrl(job.url);
          String audioUrl = NokiaTubeApi.absoluteUrl(job.audioUrl);
          if (mode != NokiaTubeApi.MODE_MJPEG && url.length() > 0) {
            waitForMedia(url);
          }
          if (isStopped()) {
            return;
          }
          listener.onDone(url, audioUrl);
          return;
        }
        if (job.isError()) {
          finished = true;
          String message = job.message;
          if (message == null || message.length() == 0) {
            message = job.state;
          }
          throw new Exception(friendlyError(message));
        }
        long now = System.currentTimeMillis();
        if (job.progress != lastProgress || !job.state.equals(lastState)) {
          lastProgress = job.progress;
          lastState = job.state;
          lastChange = now;
        }
        if (now - lastChange >= SLOW_HINT_MS && !"queue".equals(job.state)) {
          listener.onProgress("slow", job.progress, job.message);
        } else {
          listener.onProgress(job.state, job.progress, job.message);
        }
      }
      if (!isStopped()) {
        throw new Exception(Lang.tr("youtube.video_error_timeout"));
      }
    } catch (Exception e) {
      if (!isStopped()) {
        listener.onError(new Exception(friendlyException(e)));
      }
    } finally {
      if (jobId != null && jobId.length() > 0 && !finished) {
        stopJob(jobId);
      }
    }
  }

  protected void handleError(Exception e) {
    if (!isStopped()) {
      listener.onError(new Exception(friendlyException(e)));
    }
  }

  /**
   * NokiaTube reports extraction failures in Vietnamese (sometimes without accents). Replace the
   * known cases with a clear message in the app language and keep the raw text for unknown errors.
   */
  private static String friendlyError(String message) {
    if (message == null) {
      return Lang.tr("youtube.video_error");
    }
    String lower = message.toLowerCase();
    if (lower.indexOf("đã dừng") >= 0
        || lower.indexOf("dừng") >= 0
        || lower.indexOf("da dung") >= 0) {
      return Lang.tr("youtube.video_error_stopped");
    }
    if (lower.indexOf("chặn ip") >= 0
        || lower.indexOf("chan ip") >= 0
        || lower.indexOf("tải được video") >= 0
        || lower.indexOf("tai duoc video") >= 0) {
      return Lang.tr("youtube.video_error_server");
    }
    if (lower.indexOf("unavailable") >= 0
        || lower.indexOf("not available") >= 0
        || lower.indexOf("private video") >= 0
        || lower.indexOf("removed") >= 0) {
      return Lang.tr("youtube.video_error_unavailable");
    }
    if (lower.indexOf("empty job response") >= 0) {
      return Lang.tr("youtube.video_error");
    }
    if (message.length() == 0) {
      return Lang.tr("youtube.video_error");
    }
    return message;
  }

  private static String friendlyException(Exception e) {
    if (e instanceof IOException) {
      String message = e.getMessage();
      if ("HTTP 403".equals(message)) {
        return Lang.tr("youtube.video_error_captcha");
      }
      if (message != null && message.startsWith("HTTP ")) {
        return Lang.tr("youtube.video_error_http") + " (" + message + ")";
      }
      return Lang.tr("youtube.video_error_network");
    }
    String message = e.getMessage();
    return message == null || message.length() == 0 ? Lang.tr("youtube.video_error") : message;
  }

  private NokiaTubeApi.VideoProfile resolveProfile() {
    SettingsManager settings = SettingsManager.getInstance();
    if (settings.getYoutubeProfileMode()
        == midplay.store.Configuration.YOUTUBE_PROFILE_CUSTOM) {
      return NokiaTubeApi.customProfile();
    }
    try {
      int width = screenWidth > 0 ? screenWidth : 240;
      int height = screenHeight > 0 ? screenHeight : 320;
      String reply =
          get(NokiaTubeApi.detectUrl(width, height, NokiaTubeApi.hasTouchScreen()));
      if (isStopped()) {
        return NokiaTubeApi.customProfile();
      }
      NokiaTubeApi.DetectResult result = NokiaTubeApi.parseDetect(reply);
      if (mode == NokiaTubeApi.MODE_MJPEG) {
        return result.mjpeg;
      }
      if (result.detected) {
        return result.video;
      }
    } catch (Exception e) {
    }
    return NokiaTubeApi.customProfile();
  }

  private void waitForMedia(String url) {
    long deadline = System.currentTimeMillis() + MEDIA_READY_WAIT_MS;
    while (!isStopped() && System.currentTimeMillis() < deadline) {
      if (mediaReady(url)) {
        return;
      }
      sleep(MEDIA_READY_INTERVAL_MS);
    }
  }

  /**
   * Returns false only when the server explicitly says the file is still missing (404 or a
   * temporary server error). Devices whose HTTP stack does not support HEAD are not delayed.
   */
  private boolean mediaReady(String url) {
    HttpConnection connection = null;
    TimerTask watchdog = null;
    try {
      connection = Network.openConnection(url);
      if (connection == null) {
        return true;
      }
      connection.setRequestProperty("User-Agent", NokiaTubeApi.USER_AGENT);
      connection.setRequestMethod(HttpConnection.HEAD);
      watchdog = Network.armPlaybackWatchdog(connection, HTTP_TIMEOUT_MS);
      int code = connection.getResponseCode();
      if (code == HttpConnection.HTTP_OK || code == 206) {
        return true;
      }
      return code != 404 && code != 500 && code != 502 && code != 503;
    } catch (Exception e) {
      // Some MIDP stacks reject HEAD; do not make the user wait because of that.
      return true;
    } finally {
      if (watchdog != null) {
        watchdog.cancel();
      }
      Utils.closeQuietly(connection);
    }
  }

  /** Cancels the job on the server even when the local operation was already stopped. */
  private void stopJob(String jobId) {
    HttpConnection connection = null;
    TimerTask watchdog = null;
    try {
      connection = Network.openConnection(NokiaTubeApi.stopUrl(jobId));
      if (connection == null) {
        return;
      }
      connection.setRequestProperty("User-Agent", NokiaTubeApi.USER_AGENT);
      connection.setRequestMethod(HttpConnection.GET);
      watchdog = Network.armPlaybackWatchdog(connection, HTTP_TIMEOUT_MS);
      connection.getResponseCode();
    } catch (Exception e) {
    } finally {
      if (watchdog != null) {
        watchdog.cancel();
      }
      Utils.closeQuietly(connection);
    }
  }

  private String get(String url) throws Exception {
    if (isStopped()) {
      throw new Exception("cancelled");
    }
    String current = url;
    for (int hop = 0; hop <= 5; hop++) {
      if (isStopped()) {
        throw new Exception("cancelled");
      }
      HttpConnection connection = null;
      TimerTask watchdog = null;
      try {
        network = new Network();
        connection = Network.openConnection(current);
        if (connection == null) {
          throw new IOException("connection");
        }
        connection.setRequestProperty("User-Agent", NokiaTubeApi.USER_AGENT);
        connection.setRequestMethod(HttpConnection.GET);
        watchdog = Network.armPlaybackWatchdog(connection, HTTP_TIMEOUT_MS);
        int code = connection.getResponseCode();
        if (code == HttpConnection.HTTP_OK) {
          return Utils.bytesToUtf8(readAll(connection));
        }
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
          String location = connection.getHeaderField("Location");
          if (location == null || location.length() == 0) {
            throw new IOException("redirect");
          }
          current = resolveUrl(current, location);
          continue;
        }
        throw new IOException("HTTP " + code);
      } catch (Exception e) {
        if (isStopped()) {
          throw new Exception("cancelled");
        }
        throw e;
      } finally {
        if (watchdog != null) {
          watchdog.cancel();
        }
        Utils.closeQuietly(connection);
      }
    }
    throw new IOException("redirect loop");
  }

  private static byte[] readAll(HttpConnection connection) throws IOException {
    InputStream input = connection.openInputStream();
    try {
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      byte[] buffer = new byte[2048];
      int read;
      while ((read = input.read(buffer)) != -1) {
        output.write(buffer, 0, read);
      }
      return output.toByteArray();
    } finally {
      Utils.closeQuietly(input);
    }
  }

  private static String resolveUrl(String base, String location) {
    if (location.startsWith("http://") || location.startsWith("https://")) {
      return location;
    }
    int scheme = base.indexOf("://");
    if (scheme < 0) {
      return location;
    }
    int hostEnd = base.indexOf('/', scheme + 3);
    String root = hostEnd < 0 ? base : base.substring(0, hostEnd);
    if (location.startsWith("/")) {
      return root + location;
    }
    int slash = base.lastIndexOf('/');
    return slash > scheme + 2 ? base.substring(0, slash + 1) + location : root + "/" + location;
  }

  private static void sleep(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException e) {
    }
  }
}
