package midplay.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.microedition.io.HttpConnection;
import midplay.store.SettingsManager;
import midplay.util.Utils;

/**
 * Asks NokiaTube to transcode one YouTube video and polls the conversion job until it is done.
 * The operation is asynchronous and reports progress through its listener; UI code is responsible
 * for marshalling those callbacks onto the display thread.
 */
public final class NokiaTubeJobOperation extends NetworkOperation {
  private static final long POLL_INTERVAL_MS = 1500L;
  private static final long JOB_TIMEOUT_MS = 20L * 60L * 1000L;

  public interface Listener {
    void onProgress(int progress, String message);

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
        throw new Exception(NokiaTubeApi.parseError(playReply));
      }

      long deadline = System.currentTimeMillis() + JOB_TIMEOUT_MS;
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
          listener.onDone(
              NokiaTubeApi.absoluteUrl(job.url), NokiaTubeApi.absoluteUrl(job.audioUrl));
          return;
        }
        if (job.isError()) {
          finished = true;
          String message = job.message;
          if (message == null || message.length() == 0) {
            message = job.state;
          }
          throw new Exception(message);
        }
        String message = job.message;
        listener.onProgress(job.progress, message);
      }
      if (!isStopped()) {
        throw new Exception("timeout");
      }
    } catch (Exception e) {
      if (!isStopped()) {
        listener.onError(e);
      }
    } finally {
      if (jobId != null && !isStopped() && !finished) {
        try {
          get(NokiaTubeApi.stopUrl(jobId));
        } catch (Exception e) {
        }
      }
    }
  }

  protected void handleError(Exception e) {
    if (!isStopped()) {
      listener.onError(e);
    }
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
      try {
        network = new Network();
        connection = Network.openConnection(current);
        if (connection == null) {
          throw new IOException("connection");
        }
        connection.setRequestProperty("User-Agent", "MIDPlay/1.0 (MIDP-2.0; CLDC-1.1)");
        connection.setRequestMethod(HttpConnection.GET);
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
