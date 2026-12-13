package midplay.net;

import java.util.Vector;
import javax.microedition.lcdui.Canvas;
import midplay.store.Configuration;
import midplay.store.SettingsManager;
import midplay.util.Utils;

/**
 * URLs and response parsing for the NokiaTube server. NokiaTube extracts and transcodes YouTube
 * videos on the server, so the phone only exchanges short plain-text messages over HTTP. Audio
 * playback keeps using the S60Tube endpoint; this client is only used by the video player.
 */
public final class NokiaTubeApi {
  /**
   * User agent used by the official NokiaTube client. The server treats this client differently
   * from generic J2ME downloads, so keep it identical to the original application.
   */
  public static final String USER_AGENT = "NokiaTube/1.45 (J2ME)";

  /** Playback modes understood by {@code /nt/play}. */
  public static final int MODE_3GP = 0;
  public static final int MODE_MP4 = 1;
  public static final int MODE_MJPEG = 2;
  public static final int MODE_DOWNLOAD_MP4 = 3;
  public static final int MODE_DOWNLOAD_3GP = 4;

  /** One set of encoder parameters accepted by NokiaTube. */
  public static final class VideoProfile {
    public int width;
    public int height;
    public int fps;
    public int videoKbps;
    public int audioKbps;
    public int audioRate;
    public int audioChannels;
    public String videoCodec;
    public String mjpegAudio;
    public boolean h263;

    VideoProfile() {
      width = Configuration.DEFAULT_YOUTUBE_VIDEO_WIDTH;
      height = Configuration.DEFAULT_YOUTUBE_VIDEO_HEIGHT;
      fps = Configuration.DEFAULT_YOUTUBE_VIDEO_FPS;
      videoKbps = Configuration.DEFAULT_YOUTUBE_VIDEO_KBPS;
      audioKbps = Configuration.DEFAULT_YOUTUBE_AUDIO_KBPS;
      audioRate = Configuration.DEFAULT_YOUTUBE_AUDIO_RATE;
      audioChannels = 1;
      videoCodec = "mpeg4";
      mjpegAudio = "amr";
      h263 = false;
    }
  }

  /** Profiles returned by {@code /nt/detect}: one for native video, one for MJPEG. */
  public static final class DetectResult {
    public final VideoProfile video = new VideoProfile();
    public final VideoProfile mjpeg = new VideoProfile();
    public boolean detected;
  }

  /** Result of one {@code /nt/job} poll. */
  public static final class Job {
    public String state;
    public int progress;
    public String message;
    public String url;
    public String audioUrl;

    public boolean isDone() {
      return "done".equals(state);
    }

    public boolean isError() {
      return "err".equals(state) || "gone".equals(state);
    }
  }

  private NokiaTubeApi() {}

  public static String baseUrl() {
    String url = SettingsManager.getInstance().getNokiaTubeUrl();
    if (url == null) {
      return Configuration.DEFAULT_NOKIATUBE_URL;
    }
    url = url.trim();
    if (url.length() > 0 && url.indexOf("://") < 0) {
      url = "http://" + url;
    }
    while (url.endsWith("/")) {
      url = url.substring(0, url.length() - 1);
    }
    return url.length() == 0 ? Configuration.DEFAULT_NOKIATUBE_URL : url;
  }

  /** Turns a path returned by the server into an absolute URL. */
  public static String absoluteUrl(String url) {
    if (url == null) {
      return "";
    }
    url = url.trim();
    if (url.length() == 0) {
      return "";
    }
    if (url.startsWith("http://") || url.startsWith("https://")) {
      return url;
    }
    if (url.startsWith("/")) {
      return baseUrl() + url;
    }
    return baseUrl() + "/" + url;
  }

  public static String platform() {
    String value = null;
    try {
      value = System.getProperty("microedition.platform");
    } catch (Throwable t) {
    }
    return value == null ? "" : value;
  }

  /** True when the device reports a touch screen, which NokiaTube uses for its profiles. */
  public static boolean hasTouchScreen() {
    try {
      Canvas canvas =
          new Canvas() {
            protected void paint(javax.microedition.lcdui.Graphics g) {}
          };
      return canvas.hasPointerEvents();
    } catch (Throwable t) {
      return false;
    }
  }

  public static String detectUrl(int width, int height, boolean touch) {
    return baseUrl()
        + "/nt/detect?p="
        + encode(platform())
        + "&w="
        + width
        + "&h="
        + height
        + "&t="
        + (touch ? "1" : "0");
  }

  /**
   * Builds the play request. {@code u} is a video id or URL; the profile parameters mirror the
   * original NokiaTube client.
   */
  public static String playUrl(String videoId, String title, int mode, VideoProfile profile) {
    StringBuffer url = new StringBuffer();
    if (videoId != null
        && (videoId.startsWith("http://") || videoId.startsWith("https://"))) {
      url.append(baseUrl()).append("/nt/play?u=").append(encode(videoId));
    } else {
      url.append(baseUrl()).append("/nt/play?id=").append(encode(videoId));
    }
    if (title != null && title.length() > 0) {
      url.append("&t=").append(encode(title));
    }
    if (mode == MODE_MJPEG) {
      url.append("&m=mj&mja=")
          .append(encode(profile.mjpegAudio == null ? "amr" : profile.mjpegAudio));
      appendProfile(url, profile, true);
    } else {
      // The streaming variants (m=3gp/m=mp4) ask the server to fetch the source a second time
      // before handing it to the external player. That second fetch is the step most affected by
      // YouTube blocking the server IP. The download variant returns the same compatible file
      // (3gp4/isom with MPEG-4 + AAC) from an already finished job, so use it for playback too.
      url.append("&m=dl&fmt=")
          .append(mode == MODE_3GP || mode == MODE_DOWNLOAD_3GP ? "3gp" : "mp4");
      appendProfile(url, profile, false);
    }
    return url.toString();
  }

  private static void appendProfile(StringBuffer url, VideoProfile p, boolean mjpeg) {
    url.append("&w=").append(p.width);
    url.append("&h=").append(p.height);
    url.append("&fps=").append(p.fps);
    url.append("&vb=").append(p.videoKbps);
    url.append("&ab=").append(p.audioKbps);
    url.append("&ar=").append(p.audioRate);
    url.append("&ac=").append(p.audioChannels);
    if (!mjpeg) {
      url.append("&vc=").append(encode(p.videoCodec == null ? "mpeg4" : p.videoCodec));
      if (p.h263) {
        url.append("&h263=1&amr=1");
      }
    }
  }

  public static String jobUrl(String jobId) {
    return baseUrl() + "/nt/job?id=" + encode(jobId);
  }

  public static String stopUrl(String jobId) {
    return baseUrl() + "/nt/stop?id=" + encode(jobId);
  }

  public static DetectResult parseDetect(String response) {
    DetectResult result = new DetectResult();
    Vector lines = splitLines(response);
    for (int i = 0; i < lines.size(); i++) {
      String[] cols = columns((String) lines.elementAt(i));
      if (cols.length == 0) {
        continue;
      }
      if ("P".equals(cols[0])) {
        VideoProfile p = new VideoProfile();
        p.width = toInt(col(cols, 3), p.width);
        p.height = toInt(col(cols, 4), p.height);
        p.fps = toInt(col(cols, 5), p.fps);
        p.videoKbps = toInt(col(cols, 6), p.videoKbps);
        p.audioKbps = toInt(col(cols, 7), p.audioKbps);
        p.audioRate = toInt(col(cols, 8), p.audioRate);
        p.audioChannels = toInt(col(cols, 9), p.audioChannels);
        String codec = col(cols, 10);
        if (codec.length() > 0) {
          p.videoCodec = codec;
        }
        p.h263 = "1".equals(col(cols, 11));
        copy(result.video, p);
        result.detected = true;
      } else if ("J".equals(cols[0])) {
        VideoProfile p = new VideoProfile();
        p.width = toInt(col(cols, 1), p.width);
        p.height = toInt(col(cols, 2), p.height);
        p.fps = toInt(col(cols, 3), p.fps);
        p.videoKbps = toInt(col(cols, 4), p.videoKbps);
        p.audioKbps = toInt(col(cols, 5), p.audioKbps);
        p.audioRate = toInt(col(cols, 6), p.audioRate);
        p.audioChannels = toInt(col(cols, 7), p.audioChannels);
        String audio = col(cols, 8);
        if (audio.length() > 0) {
          p.mjpegAudio = audio;
        }
        copy(result.mjpeg, p);
      }
    }
    return result;
  }

  public static Job parseJob(String response) {
    Vector lines = splitLines(response);
    String[] cols = columns(lines.size() > 0 ? (String) lines.elementAt(0) : "");
    if (cols.length == 0) {
      throw new IllegalArgumentException("Empty job response");
    }
    Job job = new Job();
    job.state = col(cols, 0);
    job.progress = toInt(col(cols, 1), 0);
    job.message = col(cols, 2);
    job.url = col(cols, 3);
    job.audioUrl = col(cols, 4);
    return job;
  }

  /** Extracts the job id from the {@code /nt/play} reply ({@code ok<TAB>id}). */
  public static String parseJobId(String response) {
    Vector lines = splitLines(response);
    String[] cols = columns(lines.size() > 0 ? (String) lines.elementAt(0) : "");
    String state = col(cols, 0);
    if ("err".equals(state) || "gone".equals(state)) {
      return "";
    }
    if (cols.length >= 2 && col(cols, 1).length() > 0) {
      return col(cols, 1);
    }
    if (!"ok".equals(state) && state.length() > 0) {
      return state;
    }
    return "";
  }

  /** Human readable error from a failed play/job reply. */
  public static String parseError(String response) {
    Vector lines = splitLines(response);
    String[] cols = columns(lines.size() > 0 ? (String) lines.elementAt(0) : "");
    String message = col(cols, 2);
    if (message.length() == 0) {
      message = col(cols, 1);
    }
    return message;
  }

  /** Profile from the settings panel, used when the automatic detection is disabled. */
  public static VideoProfile customProfile() {
    SettingsManager settings = SettingsManager.getInstance();
    VideoProfile p = new VideoProfile();
    p.width = settings.getYoutubeVideoWidth();
    p.height = settings.getYoutubeVideoHeight();
    p.fps = settings.getYoutubeVideoFps();
    p.videoKbps = settings.getYoutubeVideoKbps();
    p.audioKbps = settings.getYoutubeAudioKbps();
    p.audioRate = settings.getYoutubeAudioRate();
    p.audioChannels = 1;
    p.videoCodec = "mpeg4";
    p.mjpegAudio = "amr";
    p.h263 = false;
    return p;
  }

  /** Same escaping rules as the NokiaTube client: spaces become {@code %20}, not {@code +}. */
  public static String encode(String value) {
    if (value == null) {
      return "";
    }
    byte[] bytes = Utils.utf8ToBytes(value);
    StringBuffer result = new StringBuffer(bytes.length + 8);
    String hex = "0123456789ABCDEF";
    for (int i = 0; i < bytes.length; i++) {
      int b = bytes[i] & 0xFF;
      if ((b >= 'a' && b <= 'z')
          || (b >= 'A' && b <= 'Z')
          || (b >= '0' && b <= '9')
          || b == '-'
          || b == '_'
          || b == '.'
          || b == '~') {
        result.append((char) b);
      } else {
        result.append('%').append(hex.charAt((b >> 4) & 0xF)).append(hex.charAt(b & 0xF));
      }
    }
    return result.toString();
  }

  private static void copy(VideoProfile target, VideoProfile source) {
    target.width = source.width;
    target.height = source.height;
    target.fps = source.fps;
    target.videoKbps = source.videoKbps;
    target.audioKbps = source.audioKbps;
    target.audioRate = source.audioRate;
    target.audioChannels = source.audioChannels;
    target.videoCodec = source.videoCodec;
    target.mjpegAudio = source.mjpegAudio;
    target.h263 = source.h263;
  }

  private static Vector splitLines(String text) {
    Vector lines = new Vector();
    if (text == null) {
      return lines;
    }
    int start = 0;
    int length = text.length();
    for (int i = 0; i <= length; i++) {
      if (i == length || text.charAt(i) == '\n') {
        int end = i;
        if (end > start && text.charAt(end - 1) == '\r') {
          end--;
        }
        lines.addElement(text.substring(start, end));
        start = i + 1;
      }
    }
    return lines;
  }

  private static String[] columns(String line) {
    Vector cols = new Vector();
    if (line == null) {
      line = "";
    }
    int start = 0;
    for (int i = 0; i <= line.length(); i++) {
      if (i == line.length() || line.charAt(i) == '\t') {
        cols.addElement(line.substring(start, i));
        start = i + 1;
      }
    }
    String[] result = new String[cols.size()];
    cols.copyInto(result);
    return result;
  }

  private static String col(String[] cols, int index) {
    return index < cols.length && cols[index] != null ? cols[index] : "";
  }

  private static int toInt(String value, int fallback) {
    try {
      return Integer.parseInt(value.trim());
    } catch (Exception e) {
      return fallback;
    }
  }
}
