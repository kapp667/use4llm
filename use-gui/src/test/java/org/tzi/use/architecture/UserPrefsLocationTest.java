package org.tzi.use.architecture;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;
import org.tzi.use.config.Options;

/**
 * A build must leave no file outside its target/ folder. USE keeps its recent files in the Java
 * user preferences, so a test JVM has to keep that store under the module's target/ folder and not
 * in the home folder of the user, which every JVM of the machine shares.
 */
public class UserPrefsLocationTest {

    @Test
    public void recentFilesAreStoredUnderTarget() throws Exception {
        String marker = "user-prefs-location-" + System.nanoTime();
        File prefs = new File(System.getProperty("java.util.prefs.userRoot", "target"), ".java/.userPrefs/org/tzi/use/main/prefs.xml");

        Options.getRecentFiles().push(marker);
        try {
            // The module use.gui does not read java.prefs, so the preferences are reached by reflection.
            Class<?> preferences = Class.forName("java.util.prefs.Preferences");
            preferences.getMethod("flush").invoke(preferences.getMethod("userRoot").invoke(null));

            assertTrue("the recent files are not stored in " + prefs.getAbsolutePath(), prefs.isFile());
            String content = new String(Files.readAllBytes(prefs.toPath()), StandardCharsets.UTF_8);
            assertTrue("the recent files in " + prefs.getAbsolutePath() + " do not hold the pushed item",
                    content.contains(marker));
        } finally {
            Options.getRecentFiles().remove(marker);
        }
    }
}
