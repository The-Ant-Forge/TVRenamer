package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.*;

import java.beans.PropertyChangeListener;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.tvrenamer.model.EpisodeDataProviderType;
import org.tvrenamer.model.TitleLanguage;
import org.tvrenamer.model.UserPreference;
import org.tvrenamer.model.UserPreferences;

/**
 * Switching to TheTVDB and entering its key in one Save: lookups start from
 * the provider change event, so the key and language must already be set
 * (Code Review Round 5 #15).
 */
public class ProviderSaveOrderTest {

    @Test
    void keyAndLanguageAreInPlaceWhenTheProviderSwitchFires() {
        UserPreferences prefs = UserPreferences.getInstance();
        EpisodeDataProviderType oldProvider = prefs.getEpisodeDataProvider();
        String oldKey = prefs.getTvdbV4ApiKey();
        TitleLanguage oldLang = prefs.getTitleLanguage();
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVMAZE);
        prefs.setTvdbV4ApiKey("");
        prefs.setTitleLanguage(TitleLanguage.ENGLISH);

        AtomicReference<String> keyAtSwitch = new AtomicReference<>();
        AtomicReference<TitleLanguage> langAtSwitch = new AtomicReference<>();
        PropertyChangeListener l = evt -> {
            if (evt.getNewValue() == UserPreference.EPISODE_DATA_PROVIDER) {
                keyAtSwitch.set(prefs.getTvdbV4ApiKey());
                langAtSwitch.set(prefs.getTitleLanguage());
            }
        };
        prefs.addPropertyChangeListener(l);
        try {
            TitleLanguage other = TitleLanguage.values()[TitleLanguage.values().length - 1];
            PreferencesDialog.saveProviderSettings(prefs,
                EpisodeDataProviderType.TVDB_V4.toString(), "first-time-key", other.toString());
            assertEquals("first-time-key", keyAtSwitch.get());
            assertEquals(other, langAtSwitch.get());
        } finally {
            prefs.removePropertyChangeListener(l);
            prefs.setEpisodeDataProvider(oldProvider);
            prefs.setTvdbV4ApiKey(oldKey);
            prefs.setTitleLanguage(oldLang);
        }
    }
}
