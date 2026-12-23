package midplay.ui.screen;

import java.util.Timer;
import java.util.TimerTask;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import midplay.MIDPlay;
import midplay.model.Playlist;
import midplay.model.Track;
import midplay.model.Tracks;
import midplay.player.PlayerScreen;
import midplay.store.Configuration;
import midplay.store.FavoritesManager;
import midplay.store.SettingsManager;
import midplay.ui.BaseList;
import midplay.ui.Commands;
import midplay.ui.DownloadActions;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.ui.ListReorder;
import midplay.util.Lang;
import midplay.util.Utils;

public class TrackListScreen extends BaseList {
  private static final String NOW_PLAYING_MARKER = "[*] ";

  Tracks items;
  final String title;
  final Playlist playlist;
  Track[] tracks;
  String[] rowTexts;
  private int nowPlayingIndex = -1;
  private Timer markerTimer;
  private final Command reorderTracksCommand;
  private final Command selectMultipleCommand;
  private boolean reorderMode;
  private int reorderPick = -1;
  private Track[] reorderTracks;
  private int page = 0;
  private Track[] pageTracks = new Track[0];
  private int[] pageIndices = new int[0];
  private final Command nextPageCommand = new Command(Lang.tr("page.next"), Command.SCREEN, 11);
  private final Command prevPageCommand = new Command(Lang.tr("page.prev"), Command.SCREEN, 10);

  public TrackListScreen(String title, Tracks items, Navigator navigator) {
    this(title, items, navigator, null);
  }

  public TrackListScreen(String title, Tracks items, Navigator navigator, Playlist playlist) {
    super(title, navigator);
    this.items = items;
    this.title = title;
    this.playlist = playlist;
    reorderTracksCommand = new Command(Lang.tr("playlist.reorder_tracks"), Command.SCREEN, 5);
    selectMultipleCommand = new Command(Lang.tr("action.select"), Command.SCREEN, 9);
    addCommand(Commands.addToQueue());
    addCommand(Commands.playerAddToPlaylist());
    addCommand(Commands.download());
    addCommand(Commands.details());
    if (playlist != null && playlist.isCustom()) {
      addCommand(Commands.playlistRemove());
      addCommand(reorderTracksCommand);
    }
    addCommand(selectMultipleCommand);
    removeCommand(Commands.playerNowPlaying());
    addCommand(prevPageCommand);
    addCommand(nextPageCommand);
    addCommand(Commands.playerNowPlaying());
    populateItems();
  }

  protected void populateItems() {
    tracks = items.getTracks();
    nowPlayingIndex = findNowPlayingIndex();
    recomputeRowTexts();
    applyPagination();
    renderPage();
  }

  private void applyPagination() {
    int total = tracks == null ? 0 : tracks.length;
    int pageSize = reorderMode ? 0 : SettingsManager.getInstance().getListPageSize();
    if (pageSize <= 0 || total <= pageSize) {
      page = 0;
      pageTracks = tracks == null ? new Track[0] : tracks;
      pageIndices = new int[pageTracks.length];
      for (int i = 0; i < pageIndices.length; i++) pageIndices[i] = i;
      return;
    }
    int maxPage = (total - 1) / pageSize;
    if (page < 0) page = 0;
    if (page > maxPage) page = maxPage;
    int start = page * pageSize;
    int end = start + pageSize;
    if (end > total) end = total;
    pageTracks = new Track[end - start];
    pageIndices = new int[end - start];
    for (int i = start; i < end; i++) {
      pageTracks[i - start] = tracks[i];
      pageIndices[i - start] = i;
    }
  }

  private void renderPage() {
    this.deleteAll();
    if (pageTracks == null) pageTracks = new Track[0];
    String[] artUrls = new String[pageTracks.length];
    for (int i = 0; i < pageTracks.length; i++) {
      int idx = pageIndices[i];
      this.append(rowTexts[idx], Configuration.musicIcon);
      artUrls[i] = Utils.withArtType(pageTracks[i].getImageUrl(), 1);
    }
    loadArt(artUrls);
    updateTitle();
  }

  private void updateTitle() {
    String t = title == null ? "" : title;
    int total = tracks == null ? 0 : tracks.length;
    int pageSize = reorderMode ? 0 : SettingsManager.getInstance().getListPageSize();
    if (pageSize > 0 && total > pageSize) {
      int maxPage = (total - 1) / pageSize;
      t = t + " " + (page + 1) + "/" + (maxPage + 1);
    }
    setTitle(t);
  }

  protected int badgeAt(int row) {
    return BADGE_MUSIC;
  }

  protected void refresh() {
    if (playlist == null || !playlist.isCustom()) {
      return;
    }
    items = FavoritesManager.getInstance().getCustomPlaylistTracks(playlist);
    if (items == null) {
      items = new Tracks();
    }
    super.refresh();
  }

  protected void showNotify() {
    super.showNotify();
    if (!reorderMode) {
      refreshView();
      startMarkerRefresh();
    }
  }

  protected void hideNotify() {
    super.hideNotify();
    stopMarkerRefresh();
  }

  private void startMarkerRefresh() {
    stopMarkerRefresh();
    markerTimer = new Timer();
    markerTimer.schedule(
        new TimerTask() {
          public void run() {
            navigator.callSerially(
                new Runnable() {
                  public void run() {
                    refreshView();
                  }
                });
          }
        },
        1500L,
        1500L);
  }

  private void stopMarkerRefresh() {
    if (markerTimer != null) {
      markerTimer.cancel();
      markerTimer = null;
    }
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
    PlayerNavHelper.playTrackFromList(title, items, pageIndices[index], 0L, navigator);
  }

  protected void handleCommand(Command c, Displayable d) {
    if (reorderMode) {
      if (c == Commands.formSave()) saveReorder();
      else if (c == Commands.formCancel()) cancelReorder();
      return;
    }
    if (c == Commands.addToQueue()) {
      addToQueueSelected();
    } else if (c == Commands.playerAddToPlaylist()) {
      addToPlaylist();
    } else if (c == Commands.playlistRemove()) {
      removeFromPlaylist();
    } else if (c == Commands.details()) {
      showTrackDetails();
    } else if (c == Commands.download()) {
      downloadSelected();
    } else if (c == reorderTracksCommand) {
      startReorder();
    } else if (c == selectMultipleCommand) {
      int source = playlist != null && playlist.isCustom()
          ? MultiTrackSelectScreen.SOURCE_PLAYLIST : MultiTrackSelectScreen.SOURCE_TRACKS;
      navigator.forward(new MultiTrackSelectScreen(navigator, title, tracks, source, playlist, this));
    } else if (c == nextPageCommand) {
      changePage(1);
    } else if (c == prevPageCommand) {
      changePage(-1);
    }
  }

  private void changePage(int delta) {
    int pageSize = SettingsManager.getInstance().getListPageSize();
    int total = tracks == null ? 0 : tracks.length;
    if (pageSize <= 0 || total <= pageSize) return;
    int maxPage = (total - 1) / pageSize;
    int next = page + delta;
    if (next < 0) next = maxPage;
    if (next > maxPage) next = 0;
    page = next;
    applyPagination();
    renderPage();
    Utils.clampAndSelect(this, 0);
  }

  private void startReorder() {
    if (playlist == null || !playlist.isCustom() || tracks == null) return;
    reorderMode = true;
    reorderPick = -1;
    reorderTracks = new Track[tracks.length];
    System.arraycopy(tracks, 0, reorderTracks, 0, tracks.length);
    page = 0;
    applyPagination();
    renderPage();
    removeCommand(reorderTracksCommand);
    removeCommand(Commands.playlistRemove());
    removeCommand(Commands.back());
    removeCommand(Commands.playerNowPlaying());
    removeCommand(Commands.addToQueue());
    removeCommand(Commands.playerAddToPlaylist());
    removeCommand(Commands.download());
    removeCommand(Commands.details());
    removeCommand(selectMultipleCommand);
    removeCommand(nextPageCommand);
    removeCommand(prevPageCommand);
    addCommand(Commands.formSave());
    addCommand(Commands.formCancel());
    navigator.showAlert(Lang.tr("settings.reorder.instructions"), AlertType.INFO);
  }

  private void reorderSelection(int index) {
    if (reorderTracks == null || index < 0 || index >= reorderTracks.length) return;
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
        ListReorder.toggleMarker(this, index, Configuration.SORT_ICON, false);
      }
      reorderPick = -1;
    }
  }

  private void saveReorder() {
    if (FavoritesManager.getInstance().reorderCustomPlaylistTracks(playlist, reorderTracks)) {
      endReorder();
      refresh();
      navigator.showAlert(Lang.tr("settings.reorder.saved"), AlertType.CONFIRMATION);
    } else {
      navigator.showAlert(Lang.tr("playlist.error.reorder_failed"), AlertType.ERROR);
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
    addCommand(Commands.back());
    addCommand(Commands.addToQueue());
    addCommand(Commands.playerAddToPlaylist());
    addCommand(Commands.download());
    addCommand(Commands.details());
    addCommand(selectMultipleCommand);
    if (playlist != null && playlist.isCustom()) {
      addCommand(Commands.playlistRemove());
      addCommand(reorderTracksCommand);
    }
    addCommand(prevPageCommand);
    addCommand(nextPageCommand);
    addCommand(Commands.playerNowPlaying());
  }

  private void downloadSelected() {
    int selectedIndex = getSelectedIndex();
    if (!isValidSelection(selectedIndex, pageTracks.length)) {
      return;
    }
    DownloadActions.downloadTrack(navigator, pageTracks[selectedIndex]);
  }

  private void addToQueueSelected() {
    int selectedIndex = getSelectedIndex();
    if (!isValidSelection(selectedIndex, pageTracks.length)) {
      return;
    }
    Track selectedTrack = pageTracks[selectedIndex];
    PlayerNavHelper.addToQueue(new Track[] {selectedTrack}, title, navigator);
  }

  private void addToPlaylist() {
    int selectedIndex = getSelectedIndex();
    if (!isValidSelection(selectedIndex, pageTracks.length)) {
      return;
    }
    Track selectedTrack = pageTracks[selectedIndex];
    PlaylistPickerScreen selectionScreen = new PlaylistPickerScreen(navigator, selectedTrack, this);
    navigator.forward(selectionScreen);
  }

  private void removeFromPlaylist() {
    if (playlist == null || !playlist.isCustom()) {
      return;
    }
    int selectedIndex = getSelectedIndex();
    if (!isValidSelection(selectedIndex, pageTracks.length)) {
      return;
    }
    Track selectedTrack = pageTracks[selectedIndex];
    FavoritesManager favoritesManager = FavoritesManager.getInstance();
    if (favoritesManager.removeTrackFromPlaylist(playlist, selectedTrack)) {
      navigator.showAlert(Lang.tr("playlist.status.track_removed"), AlertType.CONFIRMATION);
      refresh();
    } else {
      navigator.showAlert(Lang.tr("playlist.error.remove_track_failed"), AlertType.ERROR);
    }
  }

  private void showTrackDetails() {
    int selectedIndex = getSelectedIndex();
    if (!isValidSelection(selectedIndex, pageTracks.length)) {
      return;
    }
    Track selectedTrack = pageTracks[selectedIndex];
    TrackDetailScreen detailScreen = new TrackDetailScreen(selectedTrack, navigator);
    navigator.forward(detailScreen);
  }

  private void refreshView() {
    int newIndex = findNowPlayingIndex();
    if (newIndex != nowPlayingIndex) {
      nowPlayingIndex = newIndex;
      recomputeRowTexts();
      applyAllRowTexts();
    }
  }

  private int findNowPlayingIndex() {
    Track current = null;
    PlayerScreen playerScreen = MIDPlay.getPlayerScreen();
    if (playerScreen != null) {
      try {
        current = playerScreen.getPlayerGUI().getCurrentTrack();
      } catch (Exception e) {
      }
    }
    if (current == null || tracks == null) {
      return -1;
    }
    for (int i = 0; i < tracks.length; i++) {
      if (current.isSame(tracks[i])) {
        return i;
      }
    }
    return -1;
  }

  private void recomputeRowTexts() {
    if (tracks == null) {
      rowTexts = new String[0];
      return;
    }
    rowTexts = new String[tracks.length];
    for (int i = 0; i < tracks.length; i++) {
      String marker = (i == nowPlayingIndex) ? NOW_PLAYING_MARKER : "";
      rowTexts[i] = marker + buildTrackLabel(tracks[i]);
    }
  }

  private String buildTrackLabel(Track track) {
    String base = track.getDisplayTitle(Lang.tr("details.unknown_artist"));
    int duration = track.getDuration();
    if (duration > 0) {
      return base + "  " + Utils.formatTime(((long) duration) * 1000000L);
    }
    return base;
  }

  private void applyAllRowTexts() {
    if (rowTexts == null || pageIndices == null) {
      return;
    }
    int count = Math.min(pageIndices.length, this.size());
    for (int i = 0; i < count; i++) {
      int idx = pageIndices[i];
      if (idx >= 0 && idx < rowTexts.length) {
        this.set(i, rowTexts[idx], this.getImage(i));
      }
    }
  }
}
