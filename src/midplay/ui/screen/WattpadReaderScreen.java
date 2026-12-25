package midplay.ui.screen;

import java.util.Vector;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.ImageItem;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.ItemCommandListener;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextField;
import midplay.MIDPlay;
import midplay.net.BinaryImageLoadOperation;
import midplay.net.WattpadApi;
import midplay.net.WattpadChapterRawOperation;
import midplay.store.SettingsManager;
import midplay.store.WattpadDownloadManager;
import midplay.store.WattpadProgressManager;
import midplay.ui.BaseForm;
import midplay.ui.Commands;
import midplay.ui.DownloadActions;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.ui.Sharing;
import midplay.util.Lang;
import midplay.util.WattpadContent;

/**
 * Reads one Wattpad chapter as read-only scrollable content. Content is rendered as one item per
 * paragraph/image so paragraph comments can be opened from the paragraph item itself.
 */
public final class WattpadReaderScreen extends BaseForm implements ItemCommandListener {
  private static final int TITLE_MAX = 40;
  private static final int BLOCKS_PER_PAGE = 12;

  private final String storyId;
  private final String storyTitle;
  private final Vector parts;
  private int index;
  private String partId;
  private String chapterTitle;
  private final int storyCommentCount;

  private final Command prevPage;
  private final Command nextPage;
  private final Command gotoChapter;
  private final Command nextChapter;
  private final Command commentsCommand;
  private final Command shareChapterCommand;
  private final Command saveChapterCommand;
  private final Command listenCommand;
  private final Command downloadAudioCommand;
  private final Command openParaCommentsCommand;

  private Vector blocks = new Vector();
  private int page;
  private int pageCount;
  private int loadToken;
  private boolean prevAdded;
  private boolean nextAdded;
  private boolean chapterNextAdded;
  private String fullText = "";

  private final Vector imageUrls = new Vector();
  private final Vector imageItems = new Vector();

  public WattpadReaderScreen(
      Navigator navigator, String storyId, String storyTitle, Vector parts, int index) {
    this(navigator, storyId, storyTitle, parts, index, 0, 0);
  }

  public WattpadReaderScreen(
      Navigator navigator,
      String storyId,
      String storyTitle,
      Vector parts,
      int index,
      int startPage,
      int storyCommentCount) {
    super(buildTitle(parts, index), navigator);
    this.storyId = storyId == null ? "" : storyId;
    this.storyTitle = storyTitle == null ? "" : storyTitle;
    this.parts = parts;
    this.index = index;
    this.storyCommentCount = storyCommentCount;
    this.partId = ((String[]) parts.elementAt(index))[WattpadApi.PART_ID];
    this.chapterTitle = chapterTitle(index);
    WattpadProgressManager.getInstance()
        .record(this.storyId, this.storyTitle, index, parts.size(), this.chapterTitle, startPage);

    prevPage = new Command(Lang.tr("wattpad.prev_page"), Command.SCREEN, 1);
    nextPage = new Command(Lang.tr("wattpad.next_page"), Command.SCREEN, 2);
    gotoChapter = new Command(Lang.tr("wattpad.go_to_chapter"), Command.SCREEN, 3);
    nextChapter = new Command(Lang.tr("wattpad.next_chapter"), Command.SCREEN, 2);
    String commentsLabel = storyCommentCount > 0
        ? Lang.tr("wattpad.comments_total", Integer.toString(storyCommentCount))
        : Lang.tr("wattpad.comments");
    commentsCommand = new Command(commentsLabel, Command.SCREEN, 5);
    shareChapterCommand = new Command(Lang.tr("wattpad.share_chapter"), Command.SCREEN, 6);
    saveChapterCommand = new Command(Lang.tr("wattpad.save_chapter_page"), Command.SCREEN, 7);
    listenCommand = new Command(Lang.tr("wattpad.listen"), Command.SCREEN, 8);
    downloadAudioCommand = new Command(Lang.tr("wattpad.listen_download"), Command.SCREEN, 9);
    openParaCommentsCommand = new Command(Lang.tr("wattpad.paragraph_comments"), Command.ITEM, 1);

    addCommand(gotoChapter);
    addCommand(commentsCommand);
    addCommand(shareChapterCommand);
    addCommand(saveChapterCommand);
    addCommand(listenCommand);
    addCommand(downloadAudioCommand);
    updateChapterNextCommand();
    addCommand(Commands.playerNowPlaying());
    showStatus(Lang.tr("wattpad.loading_chapter"));
    load(startPage);
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == Commands.playerNowPlaying()) {
      PlayerNavHelper.showNowPlaying(navigator, this, null);
    } else if (c == prevPage) {
      showPage(page - 1);
    } else if (c == nextPage) {
      if (page + 1 < pageCount) {
        showPage(page + 1);
      } else if (index + 1 < parts.size()) {
        openChapter(index + 1, 0);
      }
    } else if (c == gotoChapter) {
      promptChapter();
    } else if (c == nextChapter) {
      openChapter(index + 1, 0);
    } else if (c == commentsCommand) {
      navigator.forward(new WattpadCommentsScreen(navigator, partId, chapterTitle));
    } else if (c == shareChapterCommand) {
      Sharing.toMPGram(this, chapterTitle + "\nhttps://www.wattpad.com/" + partId);
    } else if (c == saveChapterCommand) {
      saveCurrentPage();
    } else if (c == listenCommand) {
      listenChapter(false);
    } else if (c == downloadAudioCommand) {
      listenChapter(true);
    }
  }

  public void commandAction(Command c, Item item) {
    if (c == openParaCommentsCommand && item != null) {
      String pid = getParagraphId(item);
      if (pid != null && pid.length() > 0) {
        navigator.forward(new WattpadCommentsScreen(navigator, partId, pid, Lang.tr("wattpad.paragraph_comments"), true));
      } else {
        navigator.showAlert(Lang.tr("wattpad.no_paragraph_comments"), AlertType.INFO);
      }
    }
  }

  private void openChapter(int target, int startPage) {
    if (target < 0 || target >= parts.size()) {
      return;
    }
    index = target;
    partId = ((String[]) parts.elementAt(target))[WattpadApi.PART_ID];
    chapterTitle = chapterTitle(target);
    setTitle(shorten(chapterTitle));
    WattpadProgressManager.getInstance()
        .record(storyId, storyTitle, index, parts.size(), chapterTitle, startPage);
    blocks.removeAllElements();
    fullText = "";
    page = 0;
    pageCount = 0;
    imageUrls.removeAllElements();
    imageItems.removeAllElements();
    updateNavCommands();
    updateChapterNextCommand();
    showStatus(Lang.tr("wattpad.loading_chapter"));
    load(startPage);
  }

  private void load(final int startPage) {
    final int token = ++loadToken;
    String offlineText = WattpadDownloadManager.getInstance().readChapter(storyId, partId);
    if (offlineText != null) {
      fullText = offlineText;
      blocks = textToBlocks(offlineText);
      applyBlocks(startPage, true);
      return;
    }

    navigator.showLoadingAlert(Lang.tr("wattpad.loading_chapter"));
    MIDPlay.startOperation(
        new WattpadChapterRawOperation(
            partId,
            new WattpadChapterRawOperation.Listener() {
              public void onProgress(final int pageNumber) {}

              public void onSuccess(final String html) {
                final Vector parsed = WattpadContent.parseBlocks(html);
                final String plain = buildPlainText(parsed);
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        if (token != loadToken) return;
                        navigator.dismissAlert();
                        fullText = plain;
                        blocks = parsed;
                        applyBlocks(startPage, false);
                      }
                    });
              }

              public void onError(final Exception e) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        if (token != loadToken) return;
                        navigator.dismissAlert();
                        showStatus(Lang.tr("wattpad.error") + "\n" + e);
                      }
                    });
              }
            }));
  }

  private void applyBlocks(int startPage, boolean offline) {
    pageCount = (blocks.size() + BLOCKS_PER_PAGE - 1) / BLOCKS_PER_PAGE;
    if (pageCount < 1) pageCount = 1;
    int target = startPage;
    if (target < 0 || target >= pageCount) target = 0;
    setTitle(shorten(chapterTitle + (offline ? " [" + Lang.tr("wattpad.offline") + "]" : "")));
    showPage(target);
  }

  private void showPage(int target) {
    if (target < 0 || target >= pageCount) return;
    page = target;
    deleteAll();
    clearParaMap();
    imageUrls.removeAllElements();
    imageItems.removeAllElements();

    int start = page * BLOCKS_PER_PAGE;
    int end = start + BLOCKS_PER_PAGE;
    if (end > blocks.size()) end = blocks.size();

    append(new StringItem(null, Lang.tr("wattpad.page") + " " + (page + 1) + "/" + pageCount + "\n\n"));

    for (int i = start; i < end; i++) {
      Object o = blocks.elementAt(i);
      if (!(o instanceof WattpadContent.Block)) continue;
      WattpadContent.Block b = (WattpadContent.Block) o;
      if (b.type == WattpadContent.TYPE_IMAGE) {
        appendImageBlock(b);
      } else {
        appendTextBlock(b);
      }
    }

    WattpadProgressManager.getInstance()
        .record(storyId, storyTitle, index, parts.size(), chapterTitle, page);
    updateNavCommands();
    loadVisibleImages();
  }

  private void appendTextBlock(WattpadContent.Block b) {
    String text = b.text == null ? "" : b.text.trim();
    if (text.length() == 0) return;
    StringItem item = new StringItem(null, text + "\n");
    if (b.paragraphId != null && b.paragraphId.length() > 0) {
      item.setDefaultCommand(openParaCommentsCommand);
      item.setItemCommandListener(this);
      item.setText(text + "\n[" + Lang.tr("wattpad.comments") + "]\n");
      registerParaItem(item, b.paragraphId);
    }
    append(item);
  }

  private void appendImageBlock(WattpadContent.Block b) {
    String url = b.imageUrl == null ? "" : b.imageUrl;
    if (url.length() == 0) return;
    ImageItem item = new ImageItem(null, null, ImageItem.LAYOUT_LEFT | ImageItem.LAYOUT_NEWLINE_BEFORE | ImageItem.LAYOUT_NEWLINE_AFTER, Lang.tr("wattpad.reader_loading_image"));
    append(item);
    imageUrls.addElement(url);
    imageItems.addElement(item);
  }

  private void loadVisibleImages() {
    for (int i = 0; i < imageUrls.size() && i < imageItems.size(); i++) {
      final String url = (String) imageUrls.elementAt(i);
      final ImageItem item = (ImageItem) imageItems.elementAt(i);
      final int token = loadToken;
      MIDPlay.startOperation(
          new BinaryImageLoadOperation(
              WattpadApi.imageUrl(url),
              new BinaryImageLoadOperation.Listener() {
                public void onImageLoaded(final Image image) {
                  navigator.callSerially(
                      new Runnable() {
                        public void run() {
                          if (token != loadToken) return;
                          try {
                            Image scaled = image;
                            int w = getWidth() > 0 ? getWidth() - 20 : 0;
                            int h = getHeight() > 0 ? getHeight() - 40 : 0;
                            if (w > 40 && h > 40) {
                              scaled = scaleToFit(image, w, h);
                            }
                            item.setImage(scaled);
                            item.setAltText("");
                          } catch (Exception e) {
                            item.setAltText(Lang.tr("wattpad.reader_image_error"));
                          }
                        }
                      });
                }

                public void onImageLoadError(Exception e) {
                  navigator.callSerially(
                      new Runnable() {
                        public void run() {
                          if (token != loadToken) return;
                          item.setAltText(Lang.tr("wattpad.reader_image_error"));
                        }
                      });
                }
              }));
    }
  }

  private static Image scaleToFit(Image img, int maxW, int maxH) {
    if (img == null) return null;
    int w = img.getWidth();
    int h = img.getHeight();
    if (w <= 0 || h <= 0) return img;
    int nw = w;
    int nh = h;
    if (nw > maxW) { nh = nh * maxW / nw; nw = maxW; }
    if (nh > maxH) { nw = nw * maxH / nh; nh = maxH; }
    if (nw < 1) nw = 1;
    if (nh < 1) nh = 1;
    if (nw == w && nh == h) return img;
    try {
      return resizeImage(img, nw, nh);
    } catch (Throwable t) {
      return img;
    }
  }

  private static Image resizeImage(Image src, int w, int h) {
    int sw = src.getWidth();
    int sh = src.getHeight();
    int[] srcPixels = new int[sw * sh];
    src.getRGB(srcPixels, 0, sw, 0, 0, sw, sh);
    int[] dst = new int[w * h];
    for (int y = 0; y < h; y++) {
      int sy = y * sh / h;
      for (int x = 0; x < w; x++) {
        int sx = x * sw / w;
        dst[y * w + x] = srcPixels[sy * sw + sx];
      }
    }
    return Image.createRGBImage(dst, w, h, true);
  }

  private String getParagraphId(Item item) {
    // Match by scanning current page items and their labels isn't reliable; store ids in label prefix? no.
    // Instead keep parallel vectors for text items.
    for (int i = 0; i < paraItems.size(); i++) {
      if (paraItems.elementAt(i) == item) {
        Object v = paraIds.elementAt(i);
        return v == null ? "" : String.valueOf(v);
      }
    }
    return "";
  }

  private final Vector paraItems = new Vector();
  private final Vector paraIds = new Vector();

  private void clearParaMap() {
    paraItems.removeAllElements();
    paraIds.removeAllElements();
  }

  private void registerParaItem(Item item, String pid) {
    paraItems.addElement(item);
    paraIds.addElement(pid == null ? "" : pid);
  }

  private void showStatus(String msg) {
    deleteAll();
    clearParaMap();
    imageUrls.removeAllElements();
    imageItems.removeAllElements();
    append(new StringItem(null, msg));
  }

  private void updateNavCommands() {
    boolean wantPrev = page > 0;
    boolean wantNext = (page + 1 < pageCount) || (index + 1 < parts.size());
    if (wantPrev && !prevAdded) { addCommand(prevPage); prevAdded = true; }
    else if (!wantPrev && prevAdded) { removeCommand(prevPage); prevAdded = false; }
    if (wantNext && !nextAdded) { addCommand(nextPage); nextAdded = true; }
    else if (!wantNext && nextAdded) { removeCommand(nextPage); nextAdded = false; }
  }

  private void updateChapterNextCommand() {
    boolean hasNext = index + 1 < parts.size();
    if (hasNext && !chapterNextAdded) { addCommand(nextChapter); chapterNextAdded = true; }
    else if (!hasNext && chapterNextAdded) { removeCommand(nextChapter); chapterNextAdded = false; }
  }

  private static String buildPlainText(Vector blocks) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < blocks.size(); i++) {
      Object o = blocks.elementAt(i);
      if (!(o instanceof WattpadContent.Block)) continue;
      WattpadContent.Block b = (WattpadContent.Block) o;
      if (b.type == WattpadContent.TYPE_TEXT && b.text != null && b.text.length() > 0) {
        if (sb.length() > 0) sb.append("\n\n");
        sb.append(b.text);
      }
    }
    return sb.toString();
  }

  private static Vector textToBlocks(String text) {
    Vector out = new Vector();
    if (text == null || text.trim().length() == 0) return out;
    String t = text.replace('\r', '\n');
    int start = 0;
    while (start < t.length()) {
      int end = t.indexOf("\n\n", start);
      String part = end < 0 ? t.substring(start) : t.substring(start, end);
      part = part.trim();
      if (part.length() > 0) {
        WattpadContent.Block b = new WattpadContent.Block(WattpadContent.TYPE_TEXT);
        b.text = part;
        out.addElement(b);
      }
      if (end < 0) break;
      start = end + 2;
    }
    if (out.size() == 0) {
      WattpadContent.Block b = new WattpadContent.Block(WattpadContent.TYPE_TEXT);
      b.text = t.trim();
      out.addElement(b);
    }
    return out;
  }

  private void saveCurrentPage() {
    String text = getCurrentPageText();
    if (text == null || text.trim().length() == 0) {
      navigator.showAlert(Lang.tr("wattpad.empty"), AlertType.INFO);
      return;
    }
    String suffix = pageCount > 1 ? " - " + Lang.tr("wattpad.page") + " " + (page + 1) + "/" + pageCount : "";
    navigator.forward(new TextSaveScreen(navigator, this, chapterTitle + suffix, text));
  }

  private String getCurrentPageText() {
    int start = page * BLOCKS_PER_PAGE;
    int end = start + BLOCKS_PER_PAGE;
    if (end > blocks.size()) end = blocks.size();
    StringBuffer sb = new StringBuffer();
    for (int i = start; i < end; i++) {
      Object o = blocks.elementAt(i);
      if (!(o instanceof WattpadContent.Block)) continue;
      WattpadContent.Block b = (WattpadContent.Block) o;
      if (b.type == WattpadContent.TYPE_TEXT && b.text != null) {
        if (sb.length() > 0) sb.append("\n\n");
        sb.append(b.text);
      } else if (b.type == WattpadContent.TYPE_IMAGE) {
        if (sb.length() > 0) sb.append("\n");
        sb.append("[image]");
      }
    }
    return sb.toString();
  }

  private void promptChapter() {
    final Form form = new Form(Lang.tr("wattpad.go_to_chapter"));
    final TextField field = new TextField(Lang.tr("wattpad.chapter_number"), Integer.toString(index + 1), 5, TextField.NUMERIC);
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
          navigator.popTo(WattpadReaderScreen.this);
          openChapter(target, 0);
        }
      }
    });
    navigator.forward(form);
  }

  private static int parseChapter(String value) {
    try { return Integer.parseInt(value.trim()) - 1; } catch (Exception e) { return -1; }
  }

  private void listenChapter(final boolean download) {
    final String text = fullText;
    if (text == null || text.trim().length() == 0) {
      navigator.showAlert(Lang.tr("wattpad.listen_empty"), AlertType.INFO);
      return;
    }
    navigator.showLoadingAlert(Lang.tr("wattpad.listen_loading"));
    MIDPlay.startOperation(new midplay.net.Text2VoiceOperation(
            chapterTitle + ".\n\n" + text, ttsLang(), new midplay.net.Text2VoiceOperation.Listener() {
              public void onSuccess(final String audioUrl) {
                navigator.callSerially(new Runnable() {
                  public void run() {
                    navigator.dismissAlert();
                    if (download) DownloadActions.downloadTrack(navigator, makeAudioTrack(audioUrl));
                    else PlayerNavHelper.playSingleTrack(chapterTitle, makeAudioTrack(audioUrl), navigator);
                  }
                });
              }
              public void onError(final Exception e) {
                navigator.callSerially(new Runnable() {
                  public void run() {
                    navigator.dismissAlert();
                    String msg = e == null ? "" : String.valueOf(e);
                    navigator.showAlert(Lang.tr("wattpad.listen_error") + "\n" + msg, AlertType.ERROR);
                  }
                });
              }
            }));
  }

  private midplay.model.Track makeAudioTrack(String audioUrl) {
    return new midplay.model.Track("tts:" + partId, chapterTitle + " (TTS)", audioUrl, 0, storyTitle, null);
  }

  private static String ttsLang() {
    String lang = SettingsManager.getInstance().getCurrentLanguage();
    if (lang == null || lang.length() == 0) return "pt";
    int dash = lang.indexOf('-');
    if (dash > 0) lang = lang.substring(0, dash);
    dash = lang.indexOf('_');
    if (dash > 0) lang = lang.substring(0, dash);
    return lang.toLowerCase();
  }

  private String chapterTitle(int partIndex) {
    return WattpadApi.chapterLabel(partIndex, ((String[]) parts.elementAt(partIndex))[WattpadApi.PART_TITLE]);
  }

  private static String buildTitle(Vector parts, int index) {
    String[] part = (String[]) parts.elementAt(index);
    return shorten(WattpadApi.chapterLabel(index, part[WattpadApi.PART_TITLE]));
  }

  private static String shorten(String title) {
    if (title == null || title.length() == 0) return Lang.tr("wattpad.title");
    if (title.length() <= TITLE_MAX) return title;
    return title.substring(0, TITLE_MAX - 3) + "...";
  }
}
