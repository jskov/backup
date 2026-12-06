package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.api.BackupOutputType;
import dk.mada.backup.restore.RestoreExecutor;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.InfoParser;
import dk.mada.fixture.InfoParser.Info;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeRestore;
import dk.mada.fixture.TestCertificateInfo;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Makes a backup, checks info in backup.
 */
@Tag("accept")
class BackupInfoNamedTest {
    /** Restore script for created backup. */
    private static Path restoreScript;

    @BeforeAll
    static void makeBackup() throws IOException, ArchiveException {
        restoreScript = MakeBackup.makeBackup(BackupOutputType.NAMED, true);
    }

    /**
     * Tests that the backup information is included in the restore script.
     */
    @ParameterizedTest
    @MethodSource("infoResults")
    void backupContainsInfo(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains(
                        "Backup 'test'",
                        "made with backup version",
                        "created on 20",
                        "original size 71 B",
                        "encrypted with key id " + TestCertificateInfo.TEST_RECIPIEND_KEY_ID.id());
    }

    static Stream<Result> infoResults() {
        return MakeRestore.runScriptAndJavaRestore(restoreScript, "info");
    }

    /**
     * Tests that the backup information for crypted archives can be printed.
     *
     * Size is checked to be within a range since crypted data on Ubuntu (GitHub actions) seems to differ from data crypted
     * on Fedora (my dev box).
     */
    @ParameterizedTest
    @MethodSource("infoCryptResults")
    void backupInfoCrypted(Result res) {
        assertThat(res.exitValue()).isZero();

        List<Info> infos = new InfoParser().parse(res.output());

        assertThat(infos).first().satisfies(i -> {
            assertThat(i.filename()).isEqualTo("dir-a.crypt");
            assertThat(i.size()).isBetween(4000L, 5000L);
        });
    }

    static Stream<Result> infoCryptResults() {
        return MakeRestore.runScriptAndJavaRestore(restoreScript, "info", "-c");
    }

    /**
     * Tests that the backup information for tar archives can be printed.
     */
    @Test
    void backupInfoTars() {
        Result res = runRestoreCmd("info", "-a");

        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .containsPattern("dir-a.tar [0-9a-f]{16}        2560")
                .containsPattern("dir-deep.tar [0-9a-f]{16}        2048")
                .containsPattern("dir-m-with-.brackets.-and-.parens.-dir.tar [0-9a-f]{16}        2560");
    }

    /**
     * Tests that the backup information for the original files can be printed.
     */
    @Test
    void backupInfoFiles() {
        Result res = runRestoreCmd("info", "-f");

        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains(
                        "dir-a/file-a1.bin 2d06800538d394c2           0",
                        "dir-e/file-e with space.bin 2d06800538d394c2           0");
    }

    private static Result runRestoreCmd(String... args) {
        return runRestoreCmd(restoreScript, args);
    }

    private static Result runRestoreCmd(Path script, String... args) {
        return RestoreExecutor.runRestoreScript(script, TestCertificateInfo.TEST_KEY_ENVIRONMENT_OVERRIDES, args);
    }
}
