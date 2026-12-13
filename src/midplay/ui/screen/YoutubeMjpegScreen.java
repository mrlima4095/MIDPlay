package midplay.ui.screen;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import javax.microedition.io.HttpConnection;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.control.VolumeControl;
import midplay.net.Network;
import midplay.net.NokiaTubeApi;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.util.Lang;
import midplay.util.Utils;

/**
 * Small built-in player for the NokiaTube {@code m=mj} job. The server sends a simple streaming
 * container: the four bytes {@code NMJ1}, the frame width, height and rate, the frame count and
 * then length-prefixed JPEG frames. The audio track is a separate AMR file, played through MMAPI.
 *
 * <p>Older servers returned multipart JPEG frames instead, so the player also accepts that format.
 * Both paths only use small buffers and decode each frame with {@link Image#createImage(byte[],
 * int, int)}, which keeps memory usage low enough for CLDC devices.
 */
public final class YoutubeMjpegScreen extends Canvas implements CommandListener, Runnable {
  private static final int MAX_FRAME_BYTES = 2000 * 1024;
  private static final int AUDIO_WAIT_MS = 3000;

  private final Navigator navigator;
  private final String videoUrl;
  private final String audioUrl;
  private final Font font = Font.getDefaultFont();

  private volatile Image frame;
  private volatile String status = Lang.tr("youtube.video_loading");
  private volatile boolean running = true;
  private volatile boolean audioSettled;

  private HttpConnection connection;
  private InputStream input;
  private Player audioPlayer;
  private HttpConnection audioConnection;
  private InputStream audioStream;
  private Thread worker;
  private boolean audioStarted;
  private byte[] frameBuffer;

  public YoutubeMjpegScreen(
      Navigator navigator, String title, String videoUrl, String audioUrl) {
    this.navigator = navigator;
    this.videoUrl = videoUrl;
    this.audioUrl = audioUrl;
    setTitle(title);
    addCommand(Commands.back());
    setCommandListener(this);
  }

  protected void showNotify() {
    if (worker == null) {
      startAudio();
      worker = new Thread(this);
      worker.start();
    }
  }

  protected void hideNotify() {
    stop();
  }

  public void commandAction(Command c, Displayable d) {
    if (c == Commands.back()) {
      stop();
      navigator.back();
    }
  }

  protected void paint(Graphics g) {
    int width = getWidth();
    int height = getHeight();
    g.setColor(0x000000);
    g.fillRect(0, 0, width, height);
    Image image = frame;
    if (image != null) {
      int x = (width - image.getWidth()) / 2;
      int y = (height - image.getHeight()) / 2;
      g.drawImage(image, x, y, Graphics.TOP | Graphics.LEFT);
    }
    String message = status;
    if (message != null && message.length() > 0) {
      g.setColor(0xFFFFFF);
      g.setFont(font);
      g.drawString(
          message, width / 2, height - font.getHeight() - 4, Graphics.HCENTER | Graphics.BOTTOM);
    }
  }

  public void run() {
    try {
      connection = Network.openConnection(videoUrl);
      if (connection == null) {
        throw new IOException("connection");
      }
      connection.setRequestProperty("User-Agent", NokiaTubeApi.USER_AGENT);
      connection.setRequestMethod(HttpConnection.GET);
      int code = connection.getResponseCode();
      if (code != HttpConnection.HTTP_OK) {
        throw new IOException("HTTP " + code);
      }
      input = connection.openInputStream();
      DataInputStream data = new DataInputStream(input);
      byte[] magic = new byte[4];
      data.readFully(magic);
      if (magic[0] == 'N' && magic[1] == 'M' && magic[2] == 'J') {
        playNjStream(data);
      } else {
        playMultipart(new PrefixedInputStream(magic, data));
      }
      if (running) {
        status = "";
        repaint();
      }
    } catch (Throwable t) {
      if (running) {
        // EOF after the last frame is normal; only report an error when nothing was shown.
        status = frame == null ? Lang.tr("youtube.video_error") : "";
        repaint();
      }
    } finally {
      closeConnection();
      running = false;
    }
  }

  /** Reads the NokiaTube {@code NMJ1} container: header, then length-prefixed JPEG frames. */
  private void playNjStream(DataInputStream data) throws IOException {
    int width = data.readUnsignedShort();
    int height = data.readUnsignedShort();
    int fps = data.readUnsignedShort();
    data.readInt();
    if (fps <= 0 || fps > 60) {
      fps = 12;
    }
    int frameMs = 1000 / fps;
    waitForAudio();
    long nextFrameAt = System.currentTimeMillis();
    while (running) {
      int length = data.readInt();
      if (length <= 0) {
        throw new IOException("frame");
      }
      if (length > MAX_FRAME_BYTES) {
        throw new IOException("frame too large");
      }
      if (frameBuffer == null || frameBuffer.length < length) {
        frameBuffer = new byte[length + 4096];
      }
      data.readFully(frameBuffer, 0, length);
      long now = System.currentTimeMillis();
      if (nextFrameAt > now) {
        sleep(nextFrameAt - now);
        now = System.currentTimeMillis();
      }
      if (!running) {
        return;
      }
      // When the stream cannot keep up with the audio, drop late frames instead of falling behind.
      boolean late = audioPlayer != null && now - nextFrameAt > frameMs * 4L;
      if (!late || frame == null) {
        show(frameBuffer, length);
      }
      nextFrameAt += frameMs;
      if (nextFrameAt < now - frameMs * 3L) {
        nextFrameAt = now + frameMs;
      }
    }
  }

  /** Fallback for servers that still send multipart JPEG frames with {@code Content-Length}. */
  private void playMultipart(InputStream stream) throws IOException {
    FrameReader reader = new FrameReader(stream);
    waitForAudio();
    long nextFrameAt = System.currentTimeMillis();
    while (running) {
      byte[] data = reader.nextFrame();
      if (data == null) {
        throw new EOFException();
      }
      long now = System.currentTimeMillis();
      if (nextFrameAt > now) {
        sleep(nextFrameAt - now);
        now = System.currentTimeMillis();
      }
      if (!running) {
        return;
      }
      boolean late = audioPlayer != null && now - nextFrameAt > 320L;
      if (!late || frame == null) {
        show(data, data.length);
      }
      nextFrameAt += 80;
      if (nextFrameAt < now - 240) {
        nextFrameAt = now + 80;
      }
    }
  }

  private void show(byte[] data, int length) {
    try {
      Image image = Image.createImage(data, 0, length);
      frame = fit(image);
      if (status.length() > 0) {
        status = "";
      }
      repaint();
    } catch (Throwable t) {
    }
  }

  private Image fit(Image image) {
    try {
      int width = getWidth();
      int height = getHeight();
      if (width <= 0 || height <= 0) {
        return image;
      }
      if (image.getWidth() <= width && image.getHeight() <= height) {
        return image;
      }
      return Utils.resizeImageToFitInside(image, width, height);
    } catch (Throwable t) {
      return image;
    }
  }

  /** Gives the audio player a moment to start so the first frames do not run ahead of the sound. */
  private void waitForAudio() {
    long deadline = System.currentTimeMillis() + AUDIO_WAIT_MS;
    while (running && !audioSettled && System.currentTimeMillis() < deadline) {
      sleep(50);
    }
  }

  private void startAudio() {
    if (audioStarted || audioUrl == null || audioUrl.length() == 0) {
      audioSettled = true;
      return;
    }
    audioStarted = true;
    Thread thread =
        new Thread() {
          public void run() {
            try {
              Player player = openAudio();
              if (!running) {
                try {
                  player.close();
                } catch (Throwable t) {
                }
                closeAudioConnection();
                return;
              }
              try {
                VolumeControl control = (VolumeControl) player.getControl("VolumeControl");
                if (control != null) {
                  control.setLevel(80);
                }
              } catch (Throwable t) {
              }
              audioPlayer = player;
              player.start();
            } catch (Throwable t) {
            } finally {
              audioSettled = true;
            }
          }
        };
    thread.start();
  }

  /** Tries the URL directly, then a prefetched AMR stream for devices that need a MIME type. */
  private Player openAudio() throws Exception {
    try {
      Player player = Manager.createPlayer(audioUrl);
      player.realize();
      player.prefetch();
      return player;
    } catch (Throwable first) {
    }
    String[] types = {"audio/amr", "audio/3gpp", "audio/mp4"};
    for (int i = 0; i < types.length; i++) {
      try {
        audioConnection = Network.openConnection(audioUrl);
        if (audioConnection == null) {
          throw new IOException("connection");
        }
        audioConnection.setRequestProperty("User-Agent", NokiaTubeApi.USER_AGENT);
        audioConnection.setRequestMethod(HttpConnection.GET);
        int code = audioConnection.getResponseCode();
        if (code != HttpConnection.HTTP_OK) {
          throw new IOException("HTTP " + code);
        }
        audioStream = audioConnection.openInputStream();
        Player player = Manager.createPlayer(audioStream, types[i]);
        player.realize();
        player.prefetch();
        return player;
      } catch (Throwable t) {
        closeAudioConnection();
      }
    }
    throw new Exception("audio");
  }

  private void stop() {
    running = false;
    closeConnection();
    if (worker != null) {
      worker.interrupt();
    }
    Player player = audioPlayer;
    audioPlayer = null;
    if (player != null) {
      try {
        player.stop();
      } catch (Throwable t) {
      }
      try {
        player.deallocate();
      } catch (Throwable t) {
      }
      try {
        player.close();
      } catch (Throwable t) {
      }
    }
    closeAudioConnection();
  }

  private void closeAudioConnection() {
    if (audioStream != null) {
      Utils.closeQuietly(audioStream);
      audioStream = null;
    }
    if (audioConnection != null) {
      Utils.closeQuietly(audioConnection);
      audioConnection = null;
    }
  }

  private void closeConnection() {
    if (input != null) {
      Utils.closeQuietly(input);
      input = null;
    }
    if (connection != null) {
      Utils.closeQuietly(connection);
      connection = null;
    }
  }

  private static void sleep(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException e) {
    }
  }

  /** Stream that first replays a few already-read bytes, used for the multipart fallback. */
  private static final class PrefixedInputStream extends InputStream {
    private final byte[] prefix;
    private final InputStream input;
    private int position;

    PrefixedInputStream(byte[] prefix, InputStream input) {
      this.prefix = prefix;
      this.input = input;
    }

    public int read() throws IOException {
      if (position < prefix.length) {
        return prefix[position++] & 0xFF;
      }
      return input.read();
    }

    public int read(byte[] target, int offset, int length) throws IOException {
      if (length == 0) {
        return 0;
      }
      int available = prefix.length - position;
      if (available > 0) {
        int count = Math.min(available, length);
        System.arraycopy(prefix, position, target, offset, count);
        position += count;
        return count;
      }
      return input.read(target, offset, length);
    }

    public void close() throws IOException {
      input.close();
    }
  }

  /** Reads one multipart part and returns its JPEG payload. */
  private static final class FrameReader {
    private final InputStream input;
    private final byte[] buffer = new byte[4096];
    private int position;
    private int length;

    FrameReader(InputStream input) {
      this.input = input;
    }

    byte[] nextFrame() throws IOException {
      while (true) {
        String line = readLine();
        if (line == null) {
          return null;
        }
        if (!line.startsWith("--")) {
          continue;
        }
        int contentLength = -1;
        while (true) {
          line = readLine();
          if (line == null) {
            return null;
          }
          if (line.length() == 0) {
            break;
          }
          String lower = line.toLowerCase();
          if (lower.startsWith("content-length:")) {
            try {
              contentLength = Integer.parseInt(line.substring(15).trim());
            } catch (Exception e) {
              contentLength = -1;
            }
          }
        }
        if (contentLength > 0) {
          if (contentLength > MAX_FRAME_BYTES) {
            throw new IOException("frame too large");
          }
          byte[] data = new byte[contentLength];
          int read = 0;
          while (read < contentLength) {
            int n = readData(data, read, contentLength - read);
            if (n <= 0) {
              return null;
            }
            read += n;
          }
          return data;
        }
      }
    }

    private int readData(byte[] target, int offset, int count) throws IOException {
      if (position >= length && !fill()) {
        return -1;
      }
      int n = Math.min(count, length - position);
      System.arraycopy(buffer, position, target, offset, n);
      position += n;
      return n;
    }

    private String readLine() throws IOException {
      StringBuffer line = new StringBuffer();
      while (true) {
        if (position >= length && !fill()) {
          return line.length() == 0 ? null : line.toString();
        }
        int b = buffer[position++] & 0xFF;
        if (b == '\n') {
          return line.toString();
        }
        if (b != '\r') {
          line.append((char) b);
        }
      }
    }

    private boolean fill() throws IOException {
      length = input.read(buffer, 0, buffer.length);
      position = 0;
      return length > 0;
    }
  }
}
