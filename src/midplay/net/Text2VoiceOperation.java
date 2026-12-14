package midplay.net;

import cc.nnproject.json.JSON;
import cc.nnproject.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import javax.microedition.io.HttpConnection;
import midplay.store.SettingsManager;
import midplay.util.Utils;

/** Calls the text2voice Flask service and returns the generated MP3 URL. */
public final class Text2VoiceOperation extends NetworkOperation {
  public interface Listener {
    void onSuccess(String audioUrl);

    void onError(Exception e);
  }

  private final String text;
  private final String lang;
  private final Listener listener;

  public Text2VoiceOperation(String text, String lang, Listener listener) {
    this.text = text == null ? "" : text;
    this.lang = (lang == null || lang.length() == 0) ? "pt" : lang;
    this.listener = listener;
  }

  protected void execute() {
    run();
  }

  protected void handleError(Exception e) {
    if (listener != null) {
      listener.onError(e);
    }
  }

  private void run() {
    HttpConnection connection = null;
    OutputStream out = null;
    InputStream in = null;
    try {
      String base = SettingsManager.getInstance().getText2VoiceUrl();
      if (base == null || base.length() == 0) {
        base = "http://audio.opentty.fun";
      }
      while (base.endsWith("/")) {
        base = base.substring(0, base.length() - 1);
      }
      String endpoint = base + "/speak";
      byte[] body =
          ("text=" + Utils.urlEncode(text) + "&lang=" + Utils.urlEncode(lang))
              .getBytes("UTF-8");

      connection = Network.openConnection(endpoint);
      if (connection == null) {
        throw new IOException("Connection failed");
      }
      connection.setRequestMethod(HttpConnection.POST);
      connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
      connection.setRequestProperty("Accept", "application/json");
      connection.setRequestProperty("Content-Length", String.valueOf(body.length));
      out = connection.openOutputStream();
      out.write(body);
      out.flush();

      int code = connection.getResponseCode();
      in = connection.openInputStream();
      String response = readString(in);
      if (code < 200 || code >= 300) {
        throw new IOException("HTTP " + code + ": " + trim(response, 120));
      }
      JSONObject json = JSON.getObject(response);
      String url = json == null ? null : json.getString("url", null);
      if (url == null || url.length() == 0) {
        String id = json == null ? null : json.getString("id", null);
        if (id != null && id.length() > 0) {
          url = base + "/audio/" + id + ".mp3";
        }
      }
      if (url == null || url.length() == 0) {
        throw new IOException("No audio URL");
      }
      if (listener != null) {
        listener.onSuccess(url);
      }
    } catch (Exception e) {
      if (listener != null) {
        listener.onError(e);
      }
    } finally {
      Utils.closeQuietly(out);
      Utils.closeQuietly(in);
      Utils.closeQuietly(connection);
    }
  }

  private static String readString(InputStream in) throws IOException {
    if (in == null) {
      return "";
    }
    byte[] buf = new byte[512];
    StringBuffer sb = new StringBuffer();
    int n;
    int total = 0;
    while ((n = in.read(buf)) != -1) {
      sb.append(new String(buf, 0, n, "UTF-8"));
      total += n;
      if (total > 8192) {
        break;
      }
    }
    return sb.toString();
  }

  private static String trim(String s, int max) {
    if (s == null) {
      return "";
    }
    s = s.replace('\n', ' ').replace('\r', ' ').trim();
    return s.length() > max ? s.substring(0, max) : s;
  }
}
