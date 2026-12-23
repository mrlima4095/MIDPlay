package midplay.ui.screen;

import java.util.Vector;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import midplay.model.Track;
import midplay.model.Tracks;
import midplay.store.Configuration;
import midplay.store.DownloadManager;
import midplay.store.SettingsManager;
import midplay.ui.BaseList;
import midplay.ui.Commands;
import midplay.ui.ListReorder;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;
import midplay.util.Utils;

public final class DownloadsScreen extends BaseList {
  private final DownloadManager downloadManager = DownloadManager.getInstance();
  private Track[] tracks = new Track[0];
  private Track[] allTracks = new Track[0];
  private String searchQuery = "";
  private boolean loadFailed;
  private int loadKey = 0;
  private int page = 0;
  private Track[] pageTracks = new Track[0];
  private int pageStart = 0;
  private final Command nextPageCommand = new Command(Lang.tr("page.next"), Command.SCREEN, 11);
  private final Command prevPageCommand = new Command(Lang.tr("page.prev"), Command.SCREEN, 12);
  private final Command selectMultipleCommand =
      new Command(Lang.tr("action.select"), Command.SCREEN, 1);
  private final Command lyricsCommand = Commands.playerLyrics();
  private final Command inProgressCommand =
      new Command(Lang.tr("download.queue"), Command.SCREEN, 7);
  private final Command reorderCommand =
      new Command(Lang.tr("download.reorder"), Command.SCREEN, 8);
  private final Command searchCommand =
      new Command(Lang.tr("download.search"), Command.SCREEN, 9);
  private final Command clearSearchCommand =
      new Command(Lang.tr("download.clear_search"), Command.SCREEN, 10);
  private boolean reorderMode;
  private int reorderPick = -1;
  private Track[] reorderTracks;

  public DownloadsScreen(Navigator navigator) {
    super(Lang.tr("menu.downloads"), navigator);
    addCommand(Commands.downloadPlay());
    addCommand(Commands.downloadDelete());
    addCommand(Commands.downloadDeleteAll());
    addCommand(Commands.downloadRefresh());
    addCommand(Commands.downloadLink());
    addCommand(lyricsCommand);
    addCommand(selectMultipleCommand);
    addCommand(inProgressCommand);
    addCommand(reorderCommand);
    addCommand(searchCommand);
    addCommand(clearSearchCommand);
    removeCommand(Commands.playerNowPlaying());
    addCommand(prevPageCommand);
    addCommand(nextPageCommand);
    addCommand(Commands.playerNowPlaying());
    populateItems();
  }

  protected void populateItems() {
    startLoad(getSelectedIndex());
  }

  protected void refresh() {
    if (reorderMode) {
      return;
    }
    startLoad(getSelectedIndex());
  }

  private void startLoad(final int restoreIndex) {
    final int key = ++loadKey;
    this.deleteAll();
    this.append(Lang.tr("status.loading"), null);
    new Thread(
        new Runnable() {
          public void run() {
            Track[] data = new Track[0];
            boolean failed = false;
            try {
              data = downloadManager.refreshDownloadedTracks();
            } catch (Throwable t) {
              failed = true;
            }
            final Track[] result = data;
            final boolean failure = failed;
            navigator.callSerially(
                new Runnable() {
                  public void run() {
                    if (key != loadKey) {
                      return;
                    }
                    allTracks = result;
                    loadFailed = failure;
                    renderList(restoreIndex);
                  }
                });
          }
        })
        .start();
  }

  private String buildTrackLabel(Track track) {
    String base = track.getName() != null && track.getName().length() > 0
        ? track.getName()
        : Lang.tr("details.unknown_artist");
    String artist = track.getArtist();
    if (artist != null && artist.length() > 0) {
      base = base + "\n" + artist;
    }
    return base;
  }

  private void renderList(int restoreIndex) {
    applySearch();
    applyPagination();
    this.deleteAll();
    populateTrackItems();
    if (loadFailed) {
      this.append(Lang.tr("status.error"), null);
    }
    Utils.clampAndSelect(this, restoreIndex);
    updateTitle();
  }

  private void applyPagination() {
    int pageSize = reorderMode ? 0 : SettingsManager.getInstance().getListPageSize();
    int total = tracks == null ? 0 : tracks.length;
    if (pageSize <= 0 || total <= pageSize) {
      page = 0;
      pageStart = 0;
      pageTracks = tracks == null ? new Track[0] : tracks;
      return;
    }
    int maxPage = (total - 1) / pageSize;
    if (page < 0) page = 0;
    if (page > maxPage) page = maxPage;
    pageStart = page * pageSize;
    int end = pageStart + pageSize;
    if (end > total) end = total;
    pageTracks = new Track[end - pageStart];
    for (int i = pageStart; i < end; i++) {
      pageTracks[i - pageStart] = tracks[i];
    }
  }

  private void updateTitle() {
    String t = Lang.tr("menu.downloads");
    if (searchQuery.length() > 0) {
      t = t + "  [" + searchQuery + "]";
    }
    int pageSize = reorderMode ? 0 : SettingsManager.getInstance().getListPageSize();
    int total = tracks == null ? 0 : tracks.length;
    if (pageSize > 0 && total > pageSize) {
      int maxPage = (total - 1) / pageSize;
      t = t + " " + (page + 1) + "/" + (maxPage + 1);
    }
    setTitle(t);
  }

  private void applySearch() {
    if (searchQuery.length() == 0) {
      tracks = allTracks;
      return;
    }
    String query = searchQuery.toLowerCase();
    Vector found = new Vector();
    for (int i = 0; i < allTracks.length; i++) {
      Track track = allTracks[i];
      if (matchesSearch(track.getName(), query) || matchesSearch(track.getArtist(), query)) {
        found.addElement(track);
      }
    }
    tracks = new Track[found.size()];
    for (int i = 0; i < tracks.length; i++) {
      tracks[i] = (Track) found.elementAt(i);
    }
  }

  private static boolean matchesSearch(String value, String query) {
    return value != null && value.toLowerCase().indexOf(query) >= 0;
  }

  private void promptSearch() {
    final TextBox box = new TextBox(Lang.tr("download.search"), searchQuery, 100, TextField.ANY);
    box.addCommand(Commands.ok());
    box.addCommand(Commands.cancel());
    box.setCommandListener(
        new CommandListener() {
          public void commandAction(Command command, Displayable displayable) {
            if (command == Commands.ok()) {
              String value = box.getString();
              searchQuery = value == null ? "" : value.trim();
              page = 0;
              navigator.back();
              renderList(0);
            } else if (command == Commands.cancel()) {
              navigator.back();
            }
          }
        });
    navigator.forward(box);
  }

  /**
   * While a search is active, Back first clears the filter and shows every download instead of
   * leaving to the MIDPlay menu. A second Back then exits as usual.
   */
  public void commandAction(Command c, Displayable d) {
    if (!reorderMode && c == Commands.back() && searchQuery.length() > 0) {
      searchQuery = "";
      page = 0;
      renderList(0);
      return;
    }
    super.commandAction(c, d);
  }

  protected void handleSelection() {
    if (reorderMode) {
      reorderSelection(getSelectedIndex());
      return;
    }
    int index = getSelectedIndex();
    if (!isValidSelection(index, pageTracks.length)) {
      return;
    }
    playFrom(index);
  }

  protected void handleCommand(Command c, Displayable d) {
    if (reorderMode) {
      if (c == Commands.formSave()) {
        saveReorder();
      } else if (c == Commands.formCancel()) {
        cancelReorder();
      }
      return;
    }
    int selected = getSelectedIndex();
    if (c == Commands.downloadPlay()) {
      if (isValidSelection(selected, pageTracks.length)) {
        playFrom(selected);
      }
    } else if (c == Commands.downloadDelete()) {
      if (isValidSelection(selected, pageTracks.length)) {
        deleteSelected(pageStart + selected);
      }
    } else if (c == Commands.downloadDeleteAll()) {
      confirmClearAll();
    } else if (c == Commands.downloadRefresh()) {
      refresh();
    } else if (c == Commands.downloadLink()) {
      navigator.forward(new LocalFileLinkScreen(navigator));
    } else if (c == lyricsCommand) {
      if (isValidSelection(selected, pageTracks.length)) {
        LyricsScreen.open(navigator, pageTracks[selected]);
      }
    } else if (c == selectMultipleCommand) {
      navigator.forward(
          new MultiTrackSelectScreen(
              navigator, Lang.tr("menu.downloads"), tracks,
              MultiTrackSelectScreen.SOURCE_DOWNLOADS, null, this));
    } else if (c == inProgressCommand) {
      navigator.forward(new DownloadQueueScreen(navigator));
    } else if (c == reorderCommand) {
      startReorder();
    } else if (c == searchCommand) {
      promptSearch();
    } else if (c == clearSearchCommand) {
      if (searchQuery.length() > 0) {
        searchQuery = "";
        page = 0;
        renderList(0);
      }
    } else if (c == nextPageCommand) {
      changePage(1);
    } else if (c == prevPageCommand) {
      changePage(-1);
    }
  }

  private void changePage(int delta) {
    int pageSize = SettingsManager.getInstance().getListPageSize();
    int total = tracks == null ? 0 : tracks.length;
    if (pageSize <= 0 || total <= pageSize) {
      return;
    }
    int maxPage = (total - 1) / pageSize;
    int next = page + delta;
    if (next < 0) next = maxPage;
    if (next > maxPage) next = 0;
    page = next;
    renderList(0);
  }

  private void startReorder() {
    if (tracks == null || tracks.length < 2) {
      navigator.showAlert(Lang.tr("status.no_data"), AlertType.INFO);
      return;
    }
    reorderMode = true;
    reorderPick = -1;
    reorderTracks = new Track[tracks.length];
    System.arraycopy(tracks, 0, reorderTracks, 0, tracks.length);
    // show all items while reordering
    page = 0;
    renderList(0);
    removeCommand(Commands.downloadPlay());
    removeCommand(Commands.downloadDelete());
    removeCommand(Commands.downloadDeleteAll());
    removeCommand(Commands.downloadRefresh());
    removeCommand(Commands.downloadLink());
    removeCommand(lyricsCommand);
    removeCommand(selectMultipleCommand);
    removeCommand(inProgressCommand);
    removeCommand(reorderCommand);
    removeCommand(searchCommand);
    removeCommand(clearSearchCommand);
    removeCommand(nextPageCommand);
    removeCommand(prevPageCommand);
    removeCommand(Commands.back());
    removeCommand(Commands.playerNowPlaying());
    addCommand(Commands.formSave());
    addCommand(Commands.formCancel());
    navigator.showAlert(Lang.tr("settings.reorder.instructions"), AlertType.INFO);
  }

  private void reorderSelection(int index) {
    if (reorderTracks == null || index < 0 || index >= reorderTracks.length) {
      return;
    }
    if (reorderPick < 0) {
      reorderPick = index;
      ListReorder.toggleMarker(this, index, Configuration.SORT_ICON, true);
    } else {
      if (reorderPick != index) {
        ListReorder.swapRows(this, reorderPick, index, Configuration.SORT_ICON);
        Track temp = reorderTracks[reorderPick];
        reorderTracks[reorderPick] = reorderTracks[index];
        reorderTracks[index] = temp;
      } else {
        ListReorder.toggleMarker(this, reorderPick, Configuration.SORT_ICON, false);
      }
      reorderPick = -1;
    }
  }

  private void saveReorder() {
    if (downloadManager.reorderDownloads(reorderTracks)) {
      endReorder();
      navigator.showAlert(Lang.tr("settings.reorder.saved"), AlertType.CONFIRMATION);
      refresh();
    } else {
      navigator.showAlert(Lang.tr("download.error"), AlertType.ERROR);
    }
  }

  private void cancelReorder() {
    endReorder();
    refresh();
  }

  private void endReorder() {
    reorderMode = false;
    reorderPick = -1;
    reorderTracks = null;
    removeCommand(Commands.formSave());
    removeCommand(Commands.formCancel());
    addCommand(Commands.downloadPlay());
    addCommand(Commands.downloadDelete());
    addCommand(Commands.downloadDeleteAll());
    addCommand(Commands.downloadRefresh());
    addCommand(Commands.downloadLink());
    addCommand(lyricsCommand);
    addCommand(selectMultipleCommand);
    addCommand(inProgressCommand);
    addCommand(reorderCommand);
    addCommand(searchCommand);
    addCommand(clearSearchCommand);
    addCommand(Commands.back());
    addCommand(prevPageCommand);
    addCommand(nextPageCommand);
    addCommand(Commands.playerNowPlaying());
  }

  private void playFrom(int index) {
    Tracks all = new Tracks();
    all.setTracks(tracks);
    PlayerNavHelper.playTrackFromList(
        Lang.tr("menu.downloads"), all, pageStart + index, 0L, navigator);
  }

  private void deleteSelected(final int index) {
    navigator.showConfirmationAlert(
        Lang.tr("download.confirm.delete"),
        new Runnable() {
          public void run() {
            performDelete(index);
          }
        },
        AlertType.WARNING);
  }

  private void performDelete(int index) {
    Track track = tracks[index];
    if (downloadManager.removeDownload(track)) {
      navigator.showAlert(Lang.tr("download.status.deleted"), AlertType.CONFIRMATION);
      refresh();
    } else {
      navigator.showAlert(Lang.tr("download.error"), AlertType.ERROR);
    }
  }

  private void confirmClearAll() {
    if (allTracks == null || allTracks.length == 0) {
      return;
    }
    navigator.showConfirmationAlert(
        Lang.tr("download.confirm.clear"),
        new Runnable() {
          public void run() {
            downloadManager.clearAllDownloads();
            navigator.showAlert(Lang.tr("download.status.cleared"), AlertType.CONFIRMATION);
            refresh();
          }
        },
        AlertType.WARNING);
  }

  private void populateTrackItems() {
    if (pageTracks == null) {
      pageTracks = new Track[0];
    }
    if (pageTracks.length == 0) {
      this.append(
          Lang.tr(searchQuery.length() == 0 ? "status.no_data" : "download.no_results"), null);
      return;
    }
    String[] artUrls = new String[pageTracks.length];
    for (int i = 0; i < pageTracks.length; i++) {
      this.append(buildTrackLabel(pageTracks[i]), Configuration.musicIcon);
      artUrls[i] = Utils.withArtType(pageTracks[i].getImageUrl(), 1);
    }
    loadArt(artUrls);
  }

  protected int badgeAt(int row) {
    return BADGE_MUSIC;
  }

  protected void showNotify() {
    super.showNotify();
    if (!reorderMode) {
      refresh();
    }
  }
}
