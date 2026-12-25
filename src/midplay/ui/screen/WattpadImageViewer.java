package midplay.ui.screen;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import midplay.MIDPlay;
import midplay.net.BinaryImageLoadOperation;
import midplay.net.WattpadApi;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.ui.Theme;
import midplay.util.Lang;
import midplay.util.Utils;

/** Fullscreen viewer for a Wattpad inline chapter image. */
public final class WattpadImageViewer extends Canvas implements CommandListener {
  private final Navigator navigator;
  private final String imageUrl;
  private Image original;
  private Image scaled;
  private String error;
  private boolean visible = true;

  public WattpadImageViewer(Navigator navigator, String imageUrl) {
    this.navigator = navigator;
    this.imageUrl = imageUrl == null ? "" : imageUrl;
    setTitle(Lang.tr("wattpad.open_image"));
    addCommand(Commands.back());
    setCommandListener(this);
    load();
  }

  public void commandAction(Command command, Displayable displayable) {
    if (command == Commands.back()) navigator.back();
  }

  protected void paint(Graphics graphics) {
    graphics.setColor(0x000000);
    graphics.fillRect(0, 0, getWidth(), getHeight());
    if (scaled != null) {
      graphics.drawImage(scaled, getWidth() / 2, getHeight() / 2, Graphics.HCENTER | Graphics.VCENTER);
    } else {
      graphics.setColor(0xFFFFFF);
      String message = error == null ? Lang.tr("wattpad.reader_loading_image") : error;
      graphics.drawString(message, getWidth() / 2, getHeight() / 2, Graphics.HCENTER | Graphics.BASELINE);
    }
  }

  protected void sizeChanged(int width, int height) { scaleToCanvas(); }
  protected void showNotify() { visible = true; scaleToCanvas(); }
  protected void hideNotify() { visible = false; }

  private void load() {
    if (imageUrl.length() == 0) { error = Lang.tr("wattpad.reader_image_error"); return; }
    MIDPlay.startOperation(new BinaryImageLoadOperation(WattpadApi.imageUrl(imageUrl), new BinaryImageLoadOperation.Listener() {
      public void onImageLoaded(final Image image) {
        navigator.callSerially(new Runnable() {
          public void run() { original = image; scaleToCanvas(); }
        });
      }
      public void onImageLoadError(Exception e) {
        navigator.callSerially(new Runnable() {
          public void run() { error = Lang.tr("wattpad.reader_image_error"); repaint(); }
        });
      }
    }));
  }

  private void scaleToCanvas() {
    if (original == null || getWidth() <= 0 || getHeight() <= 0) return;
    scaled = Utils.resizeImageToFitInside(original, getWidth(), getHeight());
    if (visible) repaint();
  }
}
