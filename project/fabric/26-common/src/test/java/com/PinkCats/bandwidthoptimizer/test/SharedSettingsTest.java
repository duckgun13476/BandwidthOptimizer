package com.PinkCats.bandwidthoptimizer.test;

import com.PinkCats.bandwidthoptimizer.PlaySettingsRegressionMain;
import com.PinkCats.bandwidthoptimizer.chat.ChatSessionRegressionMain;
import org.junit.Test;

public final class SharedSettingsTest {
    @Test
    public void upgradeAndApplySettings() throws Exception {
        PlaySettingsRegressionMain.main(new String[0]);
    }

    @Test
    public void authenticatedChat() throws Exception {
        ChatSessionRegressionMain.main(new String[0]);
    }
}
