package dk.mada.exploration;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.restore.java.Restore;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Test java-based restore script on local real data sets for exploration.
 */
@Disabled("Only used for manual exploration")
@EnabledIfEnvironmentVariable(named = "USER", matches = "jskov", disabledReason = "Test data only available locally")
public class JavaRestoreScriptTest {
    /** Test data. */
    Path testData = Paths.get("/var/home/jskov/git/_ebooks_backup_2026/ebooks.sh");

    @Test
    void cmdTesting() throws Exception {
        int res = Restore.mainReturn(new String[] {"info", "-b", testData.toString()});
        assertThat(res).isEqualTo(0);
    }

    @Test
    void cmdVerifyWorks() throws Exception {
        int res = Restore.mainReturn(new String[] {"verify", "-b", testData.toString()});
        //        int res = Restore.mainReturn(new String[] {"-b", "/home/jskov/git/_music_backup_2026/music.sh",
        // "verify"});
        assertThat(res).isEqualTo(0);
    }

    //    @Test
    //    void cmdVerifyFailExit() throws Exception {
    //        int res = Restore.mainReturn(
    //                new String[] {"-b", "/home/jskov/git/_ebooks_backup_2026/ebooks_broken.sh", "verify"});
    //        assertThat(res).isEqualTo(-1);
    //    }
}
