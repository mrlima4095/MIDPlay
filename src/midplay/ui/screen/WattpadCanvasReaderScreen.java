package midplay.ui.screen;

import java.util.Vector;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import midplay.MIDPlay;
import midplay.net.BinaryImageLoadOperation;
import midplay.net.WattpadApi;
import midplay.net.WattpadChapterRawOperation;
import midplay.store.SettingsManager;
import midplay.store.WattpadDownloadManager;
import midplay.store.WattpadProgressManager;
import midplay.ui.Commands;
import midplay.ui.DownloadActions;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.ui.Sharing;
import midplay.ui.Theme;
import midplay.util.Lang;
import midplay.util.Utils;
import midplay.util.WattpadContent;

/** Fullscreen canvas reader for Wattpad chapters with image support and paragraph comments. */
public final class WattpadCanvasReaderScreen extends Canvas implements CommandListener {
  private static final int MARGIN = 6;
  private static final int LINE_GAP = 2;
  private static final int PARA_GAP = 8;

  private final Navigator navigator;
  private final String storyId;
  private final String storyTitle;
  private final Vector parts;
  private int index;
  private String partId;
  private String chapterTitle;
  private final int storyCommentCount;

  private final Command prevChapterCmd = new Command(Lang.tr("wattpad.prev_page"), Command.SCREEN, 1);
  private final Command nextChapterCmd = new Command(Lang.tr("wattpad.next_chapter"), Command.SCREEN, 2);
  private final Command commentsCmd;
  private final Command paraCommentsCmd = new Command(Lang.tr("wattpad.paragraph_comments"), Command.SCREEN, 4);
  private final Command openImageCmd = new Command(Lang.tr("wattpad.open_image"), Command.SCREEN, 5);
  private final Command reloadCmd = new Command(Lang.tr("wattpad.reload"), Command.SCREEN, 6);
  private final Command shareCmd = new Command(Lang.tr("wattpad.share_chapter"), Command.SCREEN, 7);
  private final Command saveCmd = new Command(Lang.tr("wattpad.save_chapter_page"), Command.SCREEN, 8);
  private final Command gotoCmd = new Command(Lang.tr("wattpad.go_to_chapter"), Command.SCREEN, 9);

  private Vector blocks = new Vector();
  private final Vector pages = new Vector(); // int[]{blockIndex,lineOffset}
  private int pageIndex = 0;
  private int loadToken;
  private boolean loading;
  private String error;
  private String fullPlainText = "";

  // image cache per block index
  private final Vector imageKeys = new Vector();
  private final Vector imageValues = new Vector();

  public WattpadCanvasReaderScreen(Navigator navigator, String storyId, String storyTitle, Vector parts, int index, int startPage, int storyCommentCount) {
    this.navigator = navigator;
    this.storyId = storyId == null ? "" : storyId;
    this.storyTitle = storyTitle == null ? "" : storyTitle;
    this.parts = parts;
    this.index = index;
    this.storyCommentCount = storyCommentCount;
    this.partId = ((String[]) parts.elementAt(index))[WattpadApi.PART_ID];
    this.chapterTitle = chapterTitle(index);
    String commentsLabel = storyCommentCount > 0
        ? Lang.tr("wattpad.comments_total", Integer.toString(storyCommentCount))
        : Lang.tr("wattpad.comments");
    this.commentsCmd = new Command(commentsLabel, Command.SCREEN, 3);
    setTitle(buildTitle());
    setCommandListener(this);
    addCommand(Commands.back());
    addCommand(commentsCmd);
    addCommand(paraCommentsCmd);
    addCommand(reloadCmd);
    addCommand(shareCmd);
    addCommand(saveCmd);
    addCommand(gotoCmd);
    updateChapterCommands();
    recordProgress(startPage);
    loadChapter();
  }

  private String chapterTitle(int idx) {
    String title = ((String[]) parts.elementAt(idx))[WattpadApi.PART_TITLE];
    if (title == null || title.length() == 0) return Lang.tr("wattpad.chapter") + " " + (idx + 1);
    return title;
  }

  private String buildTitle() {
    String t = chapterTitle;
    if (t.length() > 24) t = t.substring(0, 21) + "...";
    return t + " " + (index + 1) + "/" + parts.size();
  }

  private void recordProgress(int page) {
    WattpadProgressManager.getInstance().record(storyId, storyTitle, index, parts.size(), chapterTitle, page);
  }

  private void updateChapterCommands() {
    if (index + 1 < parts.size()) addCommand(nextChapterCmd); else removeCommand(nextChapterCmd);
    if (index > 0) addCommand(prevChapterCmd); else removeCommand(prevChapterCmd);
  }

  protected void showNotify() {
    repaint();
  }

  public void commandAction(Command c, Displayable d) {
    if (c == Commands.back()) {
      navigator.back();
    } else if (c == reloadCmd) {
      loadChapter();
    } else if (c == commentsCmd) {
      String title = chapterTitle;
      if (storyCommentCount > 0) title = title;
      navigator.forward(new WattpadCommentsScreen(navigator, partId, title));
    } else if (c == paraCommentsCmd) {
      openParagraphComments();
    } else if (c == nextChapterCmd) {
      openChapter(index + 1);
    } else if (c == prevChapterCmd) {
      openChapter(index - 1);
    } else if (c == shareCmd) {
      Sharing.toMPGram(this, WattpadApi.storyWebUrl(storyId) + "\n" + chapterTitle);
    } else if (c == saveCmd) {
      saveCurrentPage();
    } else if (c == gotoCmd) {
      promptChapter();
    } else if (c == openImageCmd) {
      openCurrentImage();
    }
  }

  private void saveCurrentPage() {
    String text = getCurrentPageText();
    if (text == null || text.trim().length() == 0) {
      navigator.showAlert(Lang.tr("wattpad.empty"), AlertType.INFO);
      return;
    }
    String suffix = pages.size() > 1 ? " - " + Lang.tr("wattpad.page") + " " + (pageIndex + 1) + "/" + pages.size() : "";
    navigator.forward(new TextSaveScreen(navigator, this, chapterTitle + suffix, text));
  }

  private void promptChapter() {
    final javax.microedition.lcdui.Form form = new javax.microedition.lcdui.Form(Lang.tr("wattpad.go_to_chapter"));
    final javax.microedition.lcdui.TextField field = new javax.microedition.lcdui.TextField(Lang.tr("wattpad.chapter_number"), Integer.toString(index + 1), 5, javax.microedition.lcdui.TextField.NUMERIC);
    form.append(field);
    form.addCommand(Commands.ok());
    form.addCommand(Commands.cancel());
    form.setCommandListener(new CommandListener() {
      public void commandAction(Command command, Displayable displayable) {
        if (command == Commands.cancel()) {
          navigator.back();
        } else if (command == Commands.ok()) {
          int target = parseChapter(field.getString());
          if (target < 0 || target >= parts.size()) {
            navigator.showAlert(Lang.tr("wattpad.invalid_chapter"), AlertType.ERROR);
            return;
          }
          navigator.popTo(WattpadCanvasReaderScreen.this);
          openChapter(target);
        }
      }
    });
    navigator.forward(form);
  }

  private static int parseChapter(String value) {
    try { return Integer.parseInt(value.trim()) - 1; } catch (Exception e) { return -1; }
  }

  private void openChapter(int newIndex) {
    if (newIndex < 0 || newIndex >= parts.size()) return;
    index = newIndex;
    partId = ((String[]) parts.elementAt(index))[WattpadApi.PART_ID];
    chapterTitle = chapterTitle(index);
    pageIndex = 0;
    setTitle(buildTitle());
    updateChapterCommands();
    recordProgress(0);
    loadChapter();
  }

  private void loadChapter() {
    loading = true;
    error = null;
    blocks.removeAllElements();
    pages.removeAllElements();
    imageKeys.removeAllElements();
    imageValues.removeAllElements();
    repaint();
    final int token = ++loadToken;

    String local = WattpadDownloadManager.getInstance().readChapter(storyId, partId);
    if (local != null) {
      fullPlainText = local;
      blocks = makeTextOnlyBlocks(local);
      layoutPages();
      loading = false;
      repaint();
      return;
    }

    navigator.showLoadingAlert(Lang.tr("wattpad.loading_chapter"), new Runnable() {
      public void run() { loading = false; }
    });
    MIDPlay.startOperation(new WattpadChapterRawOperation(partId, new WattpadChapterRawOperation.Listener() {
      public void onProgress(int page) { }

      public void onSuccess(final String html) {
        navigator.callSerially(new Runnable() {
          public void run() {
            if (token != loadToken) return;
            loading = false;
            navigator.dismissAlert();
            blocks = WattpadContent.parseBlocks(html);
            fullPlainText = buildPlainText(blocks);
            layoutPages();
            if (pageIndex >= pages.size()) pageIndex = Math.max(0, pages.size() - 1);
            repaint();
          }
        });
      }

      public void onError(final Exception e) {
        navigator.callSerially(new Runnable() {
          public void run() {
            if (token != loadToken) return;
            loading = false;
            navigator.dismissAlert();
            error = Lang.tr("wattpad.error");
            repaint();
          }
        });
      }
    }));
  }

  private static Vector makeTextOnlyBlocks(String text) {
    Vector v = new Vector();
    WattpadContent.Block b = new WattpadContent.Block(WattpadContent.TYPE_TEXT);
    b.text = text == null ? "" : text;
    v.addElement(b);
    return v;
  }

  private static String buildPlainText(Vector blocks) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < blocks.size(); i++) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(i);
      if (b.type == WattpadContent.TYPE_TEXT && b.text != null && b.text.length() > 0) {
        if (sb.length() > 0) sb.append("\n\n");
        sb.append(b.text);
      } else if (b.type == WattpadContent.TYPE_IMAGE) {
        if (sb.length() > 0) sb.append('\n');
        sb.append("[image]");
      }
    }
    return sb.toString();
  }

  private void layoutPages() {
    pages.removeAllElements();
    Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    int w = getWidth() - MARGIN * 2;
    int h = getHeight() - MARGIN * 2 - font.getHeight() - 4;
    if (w < 40) w = 40;
    if (h < 40) h = 40;
    if (blocks.size() == 0) {
      pages.addElement(new int[] {0, 0});
      return;
    }
    int blockIndex = 0;
    int lineOffset = 0;
    while (blockIndex < blocks.size()) {
      pages.addElement(new int[] {blockIndex, lineOffset});
      int y = 0;
      int bi = blockIndex;
      int lo = lineOffset;
      boolean consumed = false;
      while (bi < blocks.size()) {
        WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(bi);
        if (b.type == WattpadContent.TYPE_IMAGE) {
          int ih = Math.min(h / 2, Math.max(60, w * 2 / 3));
          if (y > 0 && y + ih > h) break;
          y += ih + PARA_GAP;
          bi++; lo = 0; consumed = true;
          if (y >= h) break;
          continue;
        }
        String[] lines = wrapLines(b.text == null ? "" : b.text, font, w);
        if (lines.length == 0) { bi++; lo = 0; continue; }
        if (lo >= lines.length) { bi++; lo = 0; continue; }
        int lineH = font.getHeight() + LINE_GAP;
        boolean placedAny = false;
        while (lo < lines.length) {
          if (y + lineH > h && (placedAny || y > 0)) {
            break;
          }
          y += lineH;
          lo++;
          placedAny = true;
          consumed = true;
          if (y >= h) break;
        }
        if (lo < lines.length) {
          // page full mid-block
          blockIndex = bi;
          lineOffset = lo;
          break;
        } else {
          // block finished
          y += PARA_GAP;
          bi++; lo = 0;
          if (y >= h) { blockIndex = bi; lineOffset = 0; break; }
        }
      }
      if (bi >= blocks.size() && lo == 0) {
        break; // done
      }
      if (bi >= blocks.size()) break;
      // if not advanced, force advance to avoid infinite loop
      if (blockIndex == bi && lineOffset == lo) {
        if (lo + 1 < 100000) { lineOffset = lo + 1; } else { blockIndex = bi + 1; lineOffset = 0; }
      } else {
        // blockIndex/lineOffset already set when mid-block; otherwise set to next
        if (!(blockIndex == bi && lineOffset == lo)) {
          // already updated
        }
      }
      if (!consumed) { blockIndex++; lineOffset = 0; }
      if (pages.size() > 500) break; // safety
    }
    if (pages.size() == 0) pages.addElement(new int[] {0,0});
    updateImageCommandForCurrentPage();
  }

  private static String[] wrapLines(String text, Font font, int maxWidth) {
    if (text == null || text.length() == 0) return new String[0];
    Vector v = new Vector();
    int start = 0;
    int len = text.length();
    while (start <= len) {
      int nl = text.indexOf('\n', start);
      String para = nl < 0 ? text.substring(start) : text.substring(start, nl);
      wrapParagraph(para, font, maxWidth, v);
      if (nl < 0) break;
      start = nl + 1;
      if (start == len) { v.addElement(""); break; }
    }
    String[] out = new String[v.size()];
    for (int i = 0; i < v.size(); i++) out[i] = (String) v.elementAt(i);
    return out;
  }

  private static void wrapParagraph(String para, Font font, int maxWidth, Vector out) {
    if (para == null || para.length() == 0) { out.addElement(""); return; }
    int i = 0;
    while (i < para.length()) {
      // skip leading spaces except keep single
      while (i < para.length() && para.charAt(i) == ' ') i++;
      if (i >= para.length()) break;
      int end = i;
      int lastSpace = -1;
      while (end < para.length()) {
        char c = para.charAt(end);
        if (c == ' ') lastSpace = end;
        int w = font.stringWidth(para.substring(i, end + 1));
        if (w > maxWidth && end > i) {
          if (lastSpace > i) {
            out.addElement(para.substring(i, lastSpace));
            i = lastSpace + 1;
          } else {
            out.addElement(para.substring(i, end));
            i = end;
          }
          break;
        }
        end++;
        if (end >= para.length()) {
          out.addElement(para.substring(i).trim());
          i = end;
          break;
        }
      }
    }
  }

  protected void paint(Graphics g) {
    int w = getWidth();
    int h = getHeight();
    g.setColor(Theme.getBackgroundColor());
    g.fillRect(0, 0, w, h);
    Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    g.setFont(font);

    if (loading && blocks.size() == 0) {
      g.setColor(Theme.getOnSurfaceVariantColor());
      drawCentered(g, Lang.tr("wattpad.loading_chapter"), w, h);
      return;
    }
    if (error != null && blocks.size() == 0) {
      g.setColor(Theme.getOnSurfaceVariantColor());
      drawCentered(g, error, w, h);
      return;
    }
    if (pages.size() == 0) layoutPages();

    int[] start = (int[]) pages.elementAt(pageIndex);
    int bi = start[0];
    int lo = start[1];
    int y = MARGIN;
    int contentH = h - MARGIN * 2 - font.getHeight() - 4;
    int maxW = w - MARGIN * 2;

    while (bi < blocks.size() && y < MARGIN + contentH) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(bi);
      if (b.type == WattpadContent.TYPE_IMAGE) {
        int ih = Math.min(contentH / 2, Math.max(60, maxW * 2 / 3));
        if (y > MARGIN && y + ih > MARGIN + contentH) break;
        Image img = getCachedImage(b.imageUrl, maxW, ih);
        if (img != null) {
          g.drawImage(img, w / 2, y + ih / 2, Graphics.HCENTER | Graphics.VCENTER);
        } else {
          g.setColor(Theme.getSurfaceVariantColor());
          g.fillRect(MARGIN, y, maxW, ih);
          g.setColor(Theme.getOnSurfaceVariantColor());
          g.drawRect(MARGIN, y, maxW - 1, ih - 1);
          String label = isImageLoading(b.imageUrl) ? Lang.tr("wattpad.reader_loading_image") : "[ " + Lang.tr("wattpad.open_image") + " ]";
          g.drawString(label, w / 2, y + ih / 2, Graphics.HCENTER | Graphics.BASELINE);
          requestImageLoad(b.imageUrl, maxW, ih);
        }
        y += ih + PARA_GAP;
        bi++; lo = 0;
        continue;
      }

      String[] lines = wrapLines(b.text == null ? "" : b.text, font, maxW);
      if (lo >= lines.length) { bi++; lo = 0; y += PARA_GAP; continue; }
      g.setColor(Theme.getOnBackgroundColor());
      int lineH = font.getHeight() + LINE_GAP;
      while (lo < lines.length && y + lineH <= MARGIN + contentH) {
        String line = lines[lo];
        g.drawString(line == null ? "" : line, MARGIN, y, Graphics.TOP | Graphics.LEFT);
        lo++;
        y += lineH;
      }
      if (lo < lines.length) break;
      // paragraph end marker for comments
      if (b.paragraphId != null && b.paragraphId.length() > 0) {
        g.setColor(Theme.getOnSurfaceVariantColor());
        g.drawString("[+]", w - MARGIN, y - lineH, Graphics.TOP | Graphics.RIGHT);
        g.setColor(Theme.getOnBackgroundColor());
      }
      y += PARA_GAP;
      bi++; lo = 0;
    }

    // footer
    g.setColor(Theme.getSurfaceVariantColor());
    g.fillRect(0, h - font.getHeight() - 4, w, font.getHeight() + 4);
    g.setColor(Theme.getOnSurfaceVariantColor());
    String footer = (pageIndex + 1) + "/" + Math.max(1, pages.size());
    if (storyCommentCount > 0) {
      footer = footer + "  ·  " + Lang.tr("wattpad.comments_total", Integer.toString(storyCommentCount));
    }
    g.drawString(footer, w / 2, h - 2, Graphics.HCENTER | Graphics.BOTTOM);
  }

  private void drawCentered(Graphics g, String text, int w, int h) {
    g.drawString(text == null ? "" : text, w / 2, h / 2, Graphics.HCENTER | Graphics.BASELINE);
  }

  protected void keyPressed(int keyCode) {
    int action = getGameAction(keyCode);
    if (action == LEFT || keyCode == KEY_NUM4) {
      prevPage();
    } else if (action == RIGHT || keyCode == KEY_NUM6) {
      nextPage();
    } else if (action == UP || keyCode == KEY_NUM2) {
      prevPage();
    } else if (action == DOWN || keyCode == KEY_NUM8) {
      nextPage();
    } else if (action == FIRE || keyCode == KEY_NUM5) {
      openParagraphComments();
    }
  }

  protected void pointerReleased(int x, int y) {
    int w = getWidth();
    if (x < w / 3) prevPage();
    else if (x > (w * 2) / 3) nextPage();
    else openParagraphComments();
  }

  private void prevPage() {
    if (pageIndex > 0) {
      pageIndex--;
      recordProgress(pageIndex);
      updateImageCommandForCurrentPage();
      repaint();
    } else if (index > 0) {
      openChapter(index - 1);
    }
  }

  private void nextPage() {
    if (pageIndex + 1 < pages.size()) {
      pageIndex++;
      recordProgress(pageIndex);
      updateImageCommandForCurrentPage();
      repaint();
    } else if (index + 1 < parts.size()) {
      openChapter(index + 1);
    }
  }

  private String getCurrentPageText() {
    if (pages.size() == 0 || blocks.size() == 0) return fullPlainText;
    int[] start = (int[]) pages.elementAt(pageIndex);
    int bi = start[0];
    int lo = start[1];
    Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    int w = getWidth() - MARGIN * 2;
    int h = getHeight() - MARGIN * 2 - font.getHeight() - 4;
    if (w < 40) w = 40;
    if (h < 40) h = 40;
    StringBuffer sb = new StringBuffer();
    int y = 0;
    while (bi < blocks.size() && y < h) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(bi);
      if (b.type == WattpadContent.TYPE_IMAGE) {
        int ih = Math.min(h / 2, Math.max(60, w * 2 / 3));
        if (y > 0 && y + ih > h) break;
        if (sb.length() > 0) sb.append('\n');
        sb.append("[image] ").append(b.imageUrl);
        y += ih + PARA_GAP;
        bi++; lo = 0; continue;
      }
      String[] lines = wrapLines(b.text == null ? "" : b.text, font, w);
      if (lo >= lines.length) { bi++; lo = 0; continue; }
      int lineH = font.getHeight() + LINE_GAP;
      while (lo < lines.length && y + lineH <= h) {
        if (sb.length() > 0) sb.append('\n');
        sb.append(lines[lo]);
        lo++; y += lineH;
      }
      if (lo < lines.length) break;
      bi++; lo = 0; y += PARA_GAP;
      if (sb.length() > 0) sb.append('\n');
    }
    return sb.toString().trim();
  }

  private String currentParagraphId() {
    if (pages.size() == 0 || blocks.size() == 0) return "";
    int[] start = (int[]) pages.elementAt(pageIndex);
    int bi = start[0];
    // find nearest block with paragraphId at or after start
    for (int i = bi; i < blocks.size(); i++) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(i);
      if (b.paragraphId != null && b.paragraphId.length() > 0) return b.paragraphId;
    }
    for (int i = bi - 1; i >= 0; i--) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(i);
      if (b.paragraphId != null && b.paragraphId.length() > 0) return b.paragraphId;
    }
    return "";
  }

  private void openParagraphComments() {
    String pid = currentParagraphId();
    if (pid == null || pid.length() == 0) {
      navigator.showAlert(Lang.tr("wattpad.no_paragraph_comments"), AlertType.INFO);
      return;
    }
    navigator.forward(new WattpadCommentsScreen(navigator, partId, pid, Lang.tr("wattpad.paragraph_comments"), true));
  }

  private void openCurrentImage() {
    String url = currentImageUrl();
    if (url == null || url.length() == 0) return;
    navigator.forward(new WattpadImageViewer(navigator, url));
  }

  private String currentImageUrl() {
    if (pages.size() == 0 || blocks.size() == 0) return null;
    int[] start = (int[]) pages.elementAt(pageIndex);
    int bi = start[0];
    for (int i = bi; i < blocks.size() && i < bi + 3; i++) {
      WattpadContent.Block b = (WattpadContent.Block) blocks.elementAt(i);
      if (b.type == WattpadContent.TYPE_IMAGE && b.imageUrl != null && b.imageUrl.length() > 0) return b.imageUrl;
    }
    return null;
  }

  private void updateImageCommandForCurrentPage() {
    if (currentImageUrl() != null) addCommand(openImageCmd); else removeCommand(openImageCmd);
  }

  private Image getCachedImage(String url, int maxW, int maxH) {
    if (url == null) return null;
    for (int i = 0; i < imageKeys.size(); i++) {
      if (url.equals(imageKeys.elementAt(i))) {
        Object v = imageValues.elementAt(i);
        if (v instanceof Image) return (Image) v;
        return null;
      }
    }
    return null;
  }

  private boolean isImageLoading(String url) {
    for (int i = 0; i < imageKeys.size(); i++) {
      if (url.equals(imageKeys.elementAt(i))) {
        return "loading".equals(imageValues.elementAt(i));
      }
    }
    return false;
  }

  private void requestImageLoad(final String url, final int maxW, final int maxH) {
    if (url == null || url.length() == 0) return;
    for (int i = 0; i < imageKeys.size(); i++) {
      if (url.equals(imageKeys.elementAt(i))) return; // loading or loaded
    }
    imageKeys.addElement(url);
    imageValues.addElement("loading");
    final String proxied = WattpadApi.imageUrl(url);
    MIDPlay.startOperation(new BinaryImageLoadOperation(proxied, maxW, new BinaryImageLoadOperation.Listener() {
      public void onImageLoaded(final Image image) {
        navigator.callSerially(new Runnable() {
          public void run() {
            for (int i = 0; i < imageKeys.size(); i++) {
              if (url.equals(imageKeys.elementAt(i))) {
                imageValues.setElementAt(image, i);
                break;
              }
            }
            repaint();
          }
        });
      }

      public void onImageLoadError(Exception e) {
        navigator.callSerially(new Runnable() {
          public void run() {
            for (int i = 0; i < imageKeys.size(); i++) {
              if (url.equals(imageKeys.elementAt(i))) {
                imageValues.setElementAt("error", i);
                break;
              }
            }
            repaint();
          }
        });
      }
    }));
  }
}
