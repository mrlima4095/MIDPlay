package midplay.ui.screen;

import java.util.Vector;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import midplay.MIDPlay;
import midplay.net.HttpTextOperation;
import midplay.net.PinterestApi;
import midplay.ui.BaseList;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;
import midplay.util.Pager;

/** Comments of one Pinterest pin. */
public final class PinterestCommentsScreen extends BaseList {
  private final String[] pin;
  private final Command reloadCommand;
  private final Command moreCommand;
  private final Command openAuthorCommand;
  private Vector items = new Vector();
  private String bookmark = "";
  private boolean loading = false;
  private boolean hasMore = false;

  public PinterestCommentsScreen(Navigator navigator, String[] pin) {
    super(Lang.tr("pinterest.comments"), navigator);
    this.pin = pin == null ? new String[PinterestApi.PIN_SIZE] : pin;
    this.reloadCommand = new Command(Lang.tr("pinterest.reload"), Command.ITEM, 2);
    this.moreCommand = new Command(Lang.tr("pinterest.more"), Command.ITEM, 3);
    this.openAuthorCommand = new Command(Lang.tr("pinterest.open_author"), Command.ITEM, 4);
    addCommand(reloadCommand);
    addCommand(openAuthorCommand);
    load(false);
  }

  public void commandAction(Command c, Displayable d) {
    if (c == Commands.back()) {
      navigator.back();
      return;
    }
    if (c == Commands.playerNowPlaying()) {
      PlayerNavHelper.showNowPlaying(navigator);
      return;
    }
    if (c == List.SELECT_COMMAND) {
      handleSelection();
      return;
    }
    handleCommand(c, d);
  }

  protected void populateItems() {
    if (items.isEmpty()) {
      append(Lang.tr("pinterest.no_comments"), null);
    } else {
      for (int i = 0; i < items.size(); i++) {
        String[] c = (String[]) items.elementAt(i);
        append(Pager.truncate(PinterestApi.commentLabel(c), 96), null);
      }
    }
  }

  protected void handleSelection() {
    String[] c = selectedComment();
    if (c == null) {
      return;
    }
    new CommentView(c).open();
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == reloadCommand) {
      load(true);
      return;
    }
    if (c == openAuthorCommand) {
      openSelectedAuthor();
      return;
    }
    if (c == moreCommand) {
      load(false);
    }
  }

  private void load(final boolean reload) {
    if (loading) {
      return;
    }
    loading = true;
    if (reload) {
      bookmark = "";
      hasMore = false;
      items.removeAllElements();
      refresh();
    }
    final String requestBookmark = bookmark;
    navigator.showLoadingAlert(
        Lang.tr("pinterest.loading_comments"),
        new Runnable() {
          public void run() {
            loading = false;
          }
        });
    String url = PinterestApi.commentsUrl(pin[PinterestApi.PIN_ID], requestBookmark);
    MIDPlay.startOperation(
        new HttpTextOperation(
            url,
            new HttpTextOperation.Listener() {
              public void onText(final String response) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        loading = false;
                        navigator.dismissAlert();
                        String error = PinterestApi.parseError(response);
                        if (error.length() > 0) {
                          showError(error);
                          return;
                        }
                        Vector page = PinterestApi.parseComments(response);
                        if (reload) {
                          items.removeAllElements();
                        }
                        for (int i = 0; i < page.size(); i++) {
                          items.addElement(page.elementAt(i));
                        }
                        bookmark = PinterestApi.parseBookmark(response);
                        hasMore = bookmark.length() > 0;
                        updateMoreCommand();
                        setTitle(Lang.tr("pinterest.comments") + " (" + items.size() + ")");
                        refresh();
                      }
                    });
              }

              public void onError(final Exception e) {
                navigator.callSerially(
                    new Runnable() {
                      public void run() {
                        loading = false;
                        navigator.dismissAlert();
                        showError(e.toString());
                      }
                    });
              }
            }));
  }

  private void updateMoreCommand() {
    removeCommand(moreCommand);
    if (hasMore) {
      addCommand(moreCommand);
    }
  }

  private void openSelectedAuthor() {
    String[] c = selectedComment();
    if (c == null) {
      return;
    }
    String username = c[PinterestApi.COMMENT_USER];
    if (username == null || username.length() == 0) {
      navigator.showAlert(Lang.tr("pinterest.no_author"), AlertType.WARNING);
      return;
    }
    navigator.forward(new PinterestUserScreen(navigator, username));
  }

  private String[] selectedComment() {
    int idx = getSelectedIndex();
    if (idx < 0 || idx >= items.size()) {
      return null;
    }
    Object o = items.elementAt(idx);
    return o instanceof String[] ? (String[]) o : null;
  }

  private void showError(String text) {
    navigator.showAlert(text, AlertType.ERROR);
    if (items.isEmpty()) {
      refresh();
    }
  }

  private final class CommentView implements CommandListener {
    private final Form form = new Form(Lang.tr("pinterest.comment"));
    private final String[] comment;
    private final Command authorCommand;

    CommentView(String[] comment) {
      this.comment = comment;
      form.append(new StringItem(null, PinterestApi.commentDetails(comment)));
      form.addCommand(Commands.back());
      form.addCommand(Commands.playerNowPlaying());
      String username = comment[PinterestApi.COMMENT_USER];
      if (username != null && username.length() > 0) {
        authorCommand = new Command(Lang.tr("pinterest.open_author"), Command.SCREEN, 1);
        form.addCommand(authorCommand);
      } else {
        authorCommand = null;
      }
      form.setCommandListener(this);
    }

    void open() {
      navigator.forward(form);
    }

    public void commandAction(Command c, Displayable d) {
      if (c == Commands.back()) {
        navigator.back();
      } else if (c == Commands.playerNowPlaying()) {
        PlayerNavHelper.showNowPlaying(navigator, form, null);
      } else if (c == authorCommand) {
        navigator.forward(
            new PinterestUserScreen(navigator, comment[PinterestApi.COMMENT_USER]));
      }
    }
  }
}
