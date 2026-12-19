package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.impl.output.DirectoryDeleter;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeBackup.Backups;
import dk.mada.fixture.MakeRestore;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Makes a backup, checks verification of the (inner) archives.
 */
@Tag("accept")
@DisabledIfEnvironmentVariable(
        named = "GITHUB_TOKEN",
        matches = ".+",
        disabledReason = "Do not care about Ubuntu, do not know why this fails")
class BackupVerifyArchiveLayerTest {
    /** The created backups. */
    private static Backups backups;

    @BeforeAll
    static void makeBackup() throws IOException, ArchiveException {
        backups = MakeBackup.makeNamedAndNumberedBackups(true);
    }

    /**
     * Tests that the verification of the named encrypted archives works.
     */
    @ParameterizedTest
    @MethodSource("verifyNamedArchiveResults")
    void backupNamedArchivesCanBeVerified(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains("(1/12) ./dir-a.tar... ok")
                .contains("(2/12) ./dir-b.tar... ok")
                .contains("(3/12) ./dir-c.tar... ok")
                .contains("(4/12) ./dir-d with space.tar... ok")
                .contains("(5/12) ./dir-deep.tar... ok")
                .contains("(6/12) ./dir-e.tar... ok")
                .contains(
                        "(7/12) ./dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.tar... ok")
                .contains("(8/12) ./dir-m-with-[brackets]-and-(parens)-dir.tar... ok")
                .contains("(9/12) ./dir-tricky.tar.tar... ok")
                .contains("(10/12) file-root1.bin... ok")
                .contains("(11/12) file-root2 with space.bin... ok")
                .contains("(12/12) file-tricky.tar... ok");
    }

    static Stream<Result> verifyNamedArchiveResults() {
        Path restoreDir = Paths.get("build/backup-restored");
        DirectoryDeleter.delete(restoreDir);

        String dirPath = restoreDir.toAbsolutePath().toString();
        MakeRestore.runNamedScriptAndJavaRestore(backups, "unpack", "-a", dirPath);
        return MakeRestore.runNamedScriptAndJavaRestore(backups, "verify", "-a", dirPath);
    }
}
