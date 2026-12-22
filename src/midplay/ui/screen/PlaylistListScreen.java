package midplay.ui.screen;

import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import midplay.MIDPlay;
import midplay.model.JsonListResult;
import midplay.model.Playlist;
import midplay.model.Playlists;
import midplay.net.JsonOperation;
import midplay.store.Configuration;
import midplay.store.FavoritesManager;
import midplay.store.RecentManager;
import midplay.store.SettingsManager;
import midplay.ui.BaseList;
import midplay.ui.Commands;
import midplay.ui.FavoritesActions;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;
import midplay.util.Utils;

public final class PlaylistListScreen extends BaseList {
  private Playlists items;
  private final FavoritesManager favoritesManager;
  private int currentPage = 1;
  private final String keyword;
  private final String searchType;
  private int loadMoreIndex = -1;
  private int localPage = 0;
  private final String baseTitle;
  private final Command nextPageCommand = new Command(Lang.tr("page.next"), Command.SCREEN, 10);
  private final Command prevPageCommand = new Command(Lang.tr("page.prev"), Command.SCREEN, 11);

  public PlaylistListScreen(String title, Playlists items, Navigator navigator) {
    this(title, items, navigator, null, null);
  }

  public PlaylistListScreen(
      String title, Playlists items, Navigator navigator, String keyword, String searchType) {
    super(title, navigator);
    this.items = items;
    this.favoritesManager = FavoritesManager.getInstance();
    this.keyword = keyword;
    this.searchType = searchType;
    this.baseTitle = title;
    addCommand(Commands.playlistAdd());
    addCommand(Commands.addAllToQueue());
    addCommand(Commands.details());
    addCommand(prevPageCommand);
    addCommand(nextPageCommand);
    populateItems();
  }

  protected void populateItems() {
    loadMoreIndex = -1;
    Playlist[] playlists = items.getPlaylists();
    int pageSize = SettingsManager.getInstance().getListPageSize();
    int total = playlists == null ? 0 : playlists.length;
    int start = 0;
    int end = total;
    if (pageSize > 0 && total > pageSize) {
      int maxPage = (total - 1) / pageSize;
      if (localPage < 0) localPage = 0;
      if (localPage > maxPage) localPage = maxPage;
      start = localPage * pageSize;
      end = start + pageSize;
      if (end > total) end = total;
    } else {
      localPage = 0;
    }
    for (int i = start; i < end; i++) {
      this.append(playlists[i].getDisplayTitle(), Configuration.folderIcon);
    }
    // show load more only on last local page
    if (pageSize <= 0 || total <= pageSize || end >= total) {
      addLoadMoreIfNeeded();
    }
    loadPlaylistArt(start, end);
    updateTitle();
  }

  private void updateTitle() {
    String t = baseTitle == null ? getTitle() : baseTitle;
    Playlist[] playlists = items == null ? null : items.getPlaylists();
    int total = playlists == null ? 0 : playlists.length;
    int pageSize = SettingsManager.getInstance().getListPageSize();
    if (pageSize > 0 && total > pageSize) {
      int maxPage = (total - 1) / pageSize;
      t = t + " " + (localPage + 1) + "/" + (maxPage + 1);
    }
    setTitle(t);
  }

  protected int badgeAt(int row) {
    return BADGE_FOLDER;
  }

  private void loadPlaylistArt(int start, int end) {
    Playlist[] playlists = items.getPlaylists();
    int count = end - start;
    if (count < 0) count = 0;
    String[] artUrls = new String[count];
    for (int i = 0; i < count; i++) {
      artUrls[i] = Utils.withArtType(playlists[start + i].getImageUrl(), 0);
    }
    loadArt(artUrls);
  }

  protected void handleSelection() {
    int selectedIndex = getSelectedIndex();
    if (isLoadMoreItem(selectedIndex)) {
      loadMore();
      return;
    }
    int actual = toActualIndex(selectedIndex);
    if (actual < 0 || !isValidSelection(actual, items.getPlaylists().length)) {
      return;
    }
    final Playlist selectedPlaylist = items.getPlaylists()[actual];
    RecentManager.getInstance().recordFolder(selectedPlaylist);
    navigator.showLoadingAlert(Lang.tr("status.loading"));
    PlayerNavHelper.loadRemotePlaylistTracks(
        navigator, selectedPlaylist.getKey(), selectedPlaylist.getName());
  }

  private int toActualIndex(int selectedIndex) {
    int pageSize = SettingsManager.getInstance().getListPageSize();
    int total = items == null || items.getPlaylists() == null ? 0 : items.getPlaylists().length;
    int start = 0;
    if (pageSize > 0 && total > pageSize) start = localPage * pageSize;
    return start + selectedIndex;
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == Commands.playlistAdd()) {
      addToFavorites();
    } else if (c == Commands.addAllToQueue()) {
      addAllToQueue();
    } else if (c == Commands.details()) {
      showPlaylistDetails();
    } else if (c == nextPageCommand) {
      changePage(1);
    } else if (c == prevPageCommand) {
      changePage(-1);
    }
  }

  private void changePage(int delta) {
    Playlist[] playlists = items == null ? null : items.getPlaylists();
    int total = playlists == null ? 0 : playlists.length;
    int pageSize = SettingsManager.getInstance().getListPageSize();
    if (pageSize <= 0 || total <= pageSize) return;
    int maxPage = (total - 1) / pageSize;
    int next = localPage + delta;
    if (next < 0 || next > maxPage) return;
    localPage = next;
    this.deleteAll();
    populateItems();
  }

  private void addAllToQueue() {
    int selectedIndex = getSelectedIndex();
    int actual = toActualIndex(selectedIndex);
    if (isLoadMoreItem(selectedIndex)
        || actual < 0 || !isValidSelection(actual, items.getPlaylists().length)) {
      return;
    }
    final Playlist selectedPlaylist = items.getPlaylists()[actual];
    navigator.showLoadingAlert(Lang.tr("status.loading"));
    PlayerNavHelper.loadRemotePlaylistToQueue(
        navigator, selectedPlaylist.getKey(), selectedPlaylist.getName());
  }

  private void loadMore() {
    final int nextPage = currentPage + 1;
    final boolean shouldRestoreLoadMore = items.hasMore();
    removeLoadMoreItem();
    navigator.showLoadingAlert(Lang.tr("status.loading"));
    MIDPlay.startOperation(
        createLoadMoreOperation(
            nextPage,
            shouldRestoreLoadMore,
            new JsonOperation.JsonListListener() {
              public void onDataReceived(JsonListResult result) {
                Playlists newItems = (Playlists) result;
                currentPage = nextPage;
                onLoadMoreSuccess(newItems);
                if (!Utils.isJ2MELoader()) {
                  navigator.dismissAlert();
                }
              }

              public void onNoData() {
                restoreLoadMoreItem(shouldRestoreLoadMore);
                navigator.showAlert(Lang.tr("status.no_data"), AlertType.INFO);
              }

              public void onError(Exception e) {
                restoreLoadMoreItem(shouldRestoreLoadMore);
                navigator.showAlert(e.toString(), AlertType.ERROR);
              }
            }));
  }

  private JsonOperation createLoadMoreOperation(
      int nextPage, boolean shouldRestoreLoadMore, JsonOperation.JsonListListener listener) {
    if (keyword != null && searchType != null) {
      return JsonOperation.searchPlaylists(keyword, searchType, nextPage, listener);
    }
    return JsonOperation.getHotPlaylists(nextPage, listener);
  }

  private void onLoadMoreSuccess(Playlists newItems) {
    int offset = items.getPlaylists().length;
    items.add(newItems);
    Playlist[] newPlaylists = newItems.getPlaylists();
    addNewItems(newPlaylists);
    addLoadMoreIfNeeded();
    String[] newUrls = new String[newPlaylists.length];
    for (int i = 0; i < newPlaylists.length; i++) {
      newUrls[i] = Utils.withArtType(newPlaylists[i].getImageUrl(), 0);
    }
    loadArtMore(offset, newUrls);
  }

  private void restoreLoadMoreItem(boolean shouldRestore) {
    if (shouldRestore && loadMoreIndex < 0) {
      appendLoadMoreItem();
    }
  }

  private void appendLoadMoreItem() {
    this.append(Lang.tr("status.load_more"), Configuration.folderIcon);
    loadMoreIndex = this.size() - 1;
  }

  private void addToFavorites() {
    int selectedIndex = getSelectedIndex();
    int actual = toActualIndex(selectedIndex);
    if (isLoadMoreItem(selectedIndex)
        || actual < 0 || !isValidSelection(actual, items.getPlaylists().length)) {
      return;
    }
    Playlist selectedPlaylist = items.getPlaylists()[actual];
    FavoritesActions.showAddPlaylistResult(
        navigator, favoritesManager.addPlaylist(selectedPlaylist));
  }

  private void showPlaylistDetails() {
    int selectedIndex = getSelectedIndex();
    int actual = toActualIndex(selectedIndex);
    if (isLoadMoreItem(selectedIndex)
        || actual < 0 || !isValidSelection(actual, items.getPlaylists().length)) {
      return;
    }
    Playlist selectedPlaylist = items.getPlaylists()[actual];
    PlaylistDetailScreen detailScreen = new PlaylistDetailScreen(selectedPlaylist, navigator);
    navigator.forward(detailScreen);
  }

  private boolean isLoadMoreItem(int selectedIndex) {
    return loadMoreIndex >= 0 && selectedIndex == loadMoreIndex;
  }

  private void removeLoadMoreItem() {
    if (loadMoreIndex >= 0) {
      this.delete(loadMoreIndex);
      loadMoreIndex = -1;
    }
  }

  private void addNewItems(Playlist[] newPlaylists) {
    for (int i = 0; i < newPlaylists.length; i++) {
      this.append(newPlaylists[i].getDisplayTitle(), Configuration.folderIcon);
    }
  }

  private void addLoadMoreIfNeeded() {
    if (items.hasMore()) {
      appendLoadMoreItem();
    }
  }
}
