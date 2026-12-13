package midplay.ui.screen;

import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextField;
import javax.microedition.rms.RecordStoreException;
import midplay.store.Configuration;
import midplay.store.SettingsManager;
import midplay.ui.BaseForm;
import midplay.ui.Commands;
import midplay.ui.Navigator;
import midplay.ui.PlayerNavHelper;
import midplay.util.Lang;

/**
 * YouTube settings: the search country plus the NokiaTube video endpoint, playback mode and the
 * encoder profile used when the automatic device detection is disabled.
 */
public final class YoutubeSettingsScreen extends BaseForm {
  private final SettingsManager settings = SettingsManager.getInstance();
  private final String[] regionCodes = Configuration.YOUTUBE_REGION_CODES;
  private final ChoiceGroup regionGroup;
  private final TextField nokiaTubeField;
  private final ChoiceGroup videoModeGroup;
  private final ChoiceGroup profileGroup;
  private final TextField widthField;
  private final TextField heightField;
  private final TextField fpsField;
  private final TextField videoKbpsField;
  private final TextField audioKbpsField;
  private final TextField audioRateField;

  private final String savedRegion;
  private final String savedNokiaTube;
  private final int savedVideoMode;
  private final int savedProfileMode;
  private final int savedWidth;
  private final int savedHeight;
  private final int savedFps;
  private final int savedVideoKbps;
  private final int savedAudioKbps;
  private final int savedAudioRate;

  public YoutubeSettingsScreen(Navigator navigator) {
    super(Lang.tr("youtube.settings_title"), navigator);
    savedRegion = settings.getYoutubeRegion();
    savedNokiaTube = settings.getNokiaTubeUrl();
    savedVideoMode = settings.getYoutubeVideoMode();
    savedProfileMode = settings.getYoutubeProfileMode();
    savedWidth = settings.getYoutubeVideoWidth();
    savedHeight = settings.getYoutubeVideoHeight();
    savedFps = settings.getYoutubeVideoFps();
    savedVideoKbps = settings.getYoutubeVideoKbps();
    savedAudioKbps = settings.getYoutubeAudioKbps();
    savedAudioRate = settings.getYoutubeAudioRate();

    regionGroup = new ChoiceGroup(Lang.tr("youtube.region"), ChoiceGroup.POPUP);
    regionGroup.append(Lang.tr("youtube.region_auto"), null);
    for (int i = 1; i < regionCodes.length; i++) {
      regionGroup.append(
          Configuration.YOUTUBE_REGION_NAMES[i] + " (" + regionCodes[i] + ")", null);
    }
    regionGroup.setSelectedIndex(regionIndex(savedRegion), true);
    append(regionGroup);

    nokiaTubeField =
        new TextField(Lang.tr("youtube.settings_nokiatube"), savedNokiaTube, 256, TextField.URL);
    append(nokiaTubeField);

    videoModeGroup = new ChoiceGroup(Lang.tr("youtube.settings_video_mode"), ChoiceGroup.POPUP);
    videoModeGroup.append(Lang.tr("youtube.video_mode_ask"), null);
    videoModeGroup.append(Lang.tr("youtube.video_mode_3gp"), null);
    videoModeGroup.append(Lang.tr("youtube.video_mode_mp4"), null);
    videoModeGroup.append(Lang.tr("youtube.video_mode_mjpeg"), null);
    videoModeGroup.setSelectedIndex(videoModeIndex(savedVideoMode), true);
    append(videoModeGroup);

    profileGroup = new ChoiceGroup(Lang.tr("youtube.settings_profile"), ChoiceGroup.POPUP);
    profileGroup.append(Lang.tr("youtube.profile_auto"), null);
    profileGroup.append(Lang.tr("youtube.profile_custom"), null);
    profileGroup.setSelectedIndex(
        savedProfileMode == Configuration.YOUTUBE_PROFILE_CUSTOM ? 1 : 0, true);
    append(profileGroup);

    widthField =
        new TextField(
            Lang.tr("youtube.settings_width"),
            Integer.toString(savedWidth),
            3,
            TextField.NUMERIC);
    append(widthField);
    heightField =
        new TextField(
            Lang.tr("youtube.settings_height"),
            Integer.toString(savedHeight),
            3,
            TextField.NUMERIC);
    append(heightField);
    fpsField =
        new TextField(
            Lang.tr("youtube.settings_fps"),
            Integer.toString(savedFps),
            2,
            TextField.NUMERIC);
    append(fpsField);
    videoKbpsField =
        new TextField(
            Lang.tr("youtube.settings_video_kbps"),
            Integer.toString(savedVideoKbps),
            4,
            TextField.NUMERIC);
    append(videoKbpsField);
    audioKbpsField =
        new TextField(
            Lang.tr("youtube.settings_audio_kbps"),
            Integer.toString(savedAudioKbps),
            3,
            TextField.NUMERIC);
    append(audioKbpsField);
    audioRateField =
        new TextField(
            Lang.tr("youtube.settings_audio_rate"),
            Integer.toString(savedAudioRate),
            5,
            TextField.NUMERIC);
    append(audioRateField);
    append(new StringItem(null, Lang.tr("youtube.settings_video_hint")));

    addCommand(Commands.formSave());
    addCommand(Commands.playerNowPlaying());
  }

  protected void handleCommand(Command c, Displayable d) {
    if (c == Commands.formSave()) {
      save();
    } else if (c == Commands.playerNowPlaying()) {
      PlayerNavHelper.showNowPlaying(navigator);
    }
  }

  protected boolean onBackPressed() {
    if (!isDirty()) {
      return false;
    }
    navigator.showConfirmationAlert(
        Lang.tr("confirm.discard_changes"),
        new Runnable() {
          public void run() {
            navigator.back();
          }
        },
        AlertType.WARNING);
    return true;
  }

  private boolean isDirty() {
    return !savedRegion.equals(selectedRegion())
        || !savedNokiaTube.equals(nokiaTubeField.getString().trim())
        || savedVideoMode != selectedVideoMode()
        || savedProfileMode != selectedProfileMode()
        || savedWidth != selectedWidth()
        || savedHeight != selectedHeight()
        || savedFps != selectedFps()
        || savedVideoKbps != selectedVideoKbps()
        || savedAudioKbps != selectedAudioKbps()
        || savedAudioRate != selectedAudioRate();
  }

  private int regionIndex(String code) {
    for (int i = 0; i < regionCodes.length; i++) {
      if (regionCodes[i].equals(code)) {
        return i;
      }
    }
    return 0;
  }

  private String selectedRegion() {
    int index = regionGroup.getSelectedIndex();
    if (index < 0 || index >= regionCodes.length) {
      return Configuration.DEFAULT_YOUTUBE_REGION;
    }
    return regionCodes[index];
  }

  private int selectedVideoMode() {
    int index = videoModeGroup.getSelectedIndex();
    if (index < 0 || index > 3) {
      return Configuration.YOUTUBE_VIDEO_ASK;
    }
    return index;
  }

  private static int videoModeIndex(int mode) {
    if (mode < Configuration.YOUTUBE_VIDEO_ASK || mode > Configuration.YOUTUBE_VIDEO_MJPEG) {
      return Configuration.YOUTUBE_VIDEO_ASK;
    }
    return mode;
  }

  private int selectedProfileMode() {
    return profileGroup.getSelectedIndex() == 1
        ? Configuration.YOUTUBE_PROFILE_CUSTOM
        : Configuration.YOUTUBE_PROFILE_AUTO;
  }

  private int selectedWidth() {
    return parse(widthField, Configuration.DEFAULT_YOUTUBE_VIDEO_WIDTH);
  }

  private int selectedHeight() {
    return parse(heightField, Configuration.DEFAULT_YOUTUBE_VIDEO_HEIGHT);
  }

  private int selectedFps() {
    return parse(fpsField, Configuration.DEFAULT_YOUTUBE_VIDEO_FPS);
  }

  private int selectedVideoKbps() {
    return parse(videoKbpsField, Configuration.DEFAULT_YOUTUBE_VIDEO_KBPS);
  }

  private int selectedAudioKbps() {
    return parse(audioKbpsField, Configuration.DEFAULT_YOUTUBE_AUDIO_KBPS);
  }

  private int selectedAudioRate() {
    return parse(audioRateField, Configuration.DEFAULT_YOUTUBE_AUDIO_RATE);
  }

  private static int parse(TextField field, int fallback) {
    try {
      return Integer.parseInt(field.getString().trim());
    } catch (Exception e) {
      return fallback;
    }
  }

  private void save() {
    try {
      settings.beginBatch();
      if (!savedRegion.equals(selectedRegion())) {
        settings.saveYoutubeRegion(selectedRegion());
      }
      if (!savedNokiaTube.equals(nokiaTubeField.getString().trim())) {
        settings.saveNokiaTubeUrl(nokiaTubeField.getString());
      }
      if (savedVideoMode != selectedVideoMode()) {
        settings.saveYoutubeVideoMode(selectedVideoMode());
      }
      if (savedProfileMode != selectedProfileMode()) {
        settings.saveYoutubeProfileMode(selectedProfileMode());
      }
      if (savedWidth != selectedWidth()) {
        settings.saveYoutubeVideoWidth(selectedWidth());
      }
      if (savedHeight != selectedHeight()) {
        settings.saveYoutubeVideoHeight(selectedHeight());
      }
      if (savedFps != selectedFps()) {
        settings.saveYoutubeVideoFps(selectedFps());
      }
      if (savedVideoKbps != selectedVideoKbps()) {
        settings.saveYoutubeVideoKbps(selectedVideoKbps());
      }
      if (savedAudioKbps != selectedAudioKbps()) {
        settings.saveYoutubeAudioKbps(selectedAudioKbps());
      }
      if (savedAudioRate != selectedAudioRate()) {
        settings.saveYoutubeAudioRate(selectedAudioRate());
      }
      settings.endBatch();
      navigator.back();
    } catch (RecordStoreException e) {
      try {
        settings.endBatch();
      } catch (RecordStoreException ignored) {
      }
      navigator.showAlert(Lang.tr("settings.error.save_failed"), AlertType.ERROR);
    }
  }
}
