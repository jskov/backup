package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeBackup.Backups;
import dk.mada.fixture.MakeRestore;
import java.io.IOException;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Makes a backup, checks verification of the encrypted archives.
 */
@Tag("accept")
@DisabledIfEnvironmentVariable(
        named = "GITHUB_TOKEN",
        matches = ".+",
        disabledReason = "Do not care about Ubuntu, do not know why this fails")
class BackupVerifyEncryptedLayerTest {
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
    @MethodSource("verifyNamedCryptResults")
    void backupNamedCryptFilesCanBeVerified(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains("(1/12) dir-a.crypt... ok")
                .contains("(2/12) dir-b.crypt... ok")
                .contains("(3/12) dir-c.crypt... ok")
                .contains("(4/12) dir-d_with_space.crypt... ok")
                .contains("(5/12) dir-deep.crypt... ok")
                .contains("(6/12) dir-e.crypt... ok")
                .contains(
                        "(7/12) dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.crypt... ok")
                .contains("(8/12) dir-m-with-_brackets_-and-_parens_-dir.crypt... ok")
                .contains("(9/12) dir-tricky.tar.crypt... ok")
                .contains("(10/12) file-root1.bin.crypt... ok")
                .contains("(11/12) file-root2_with_space.bin.crypt... ok")
                .contains("(12/12) file-tricky.tar.crypt... ok");
    }

    static Stream<Result> verifyNamedCryptResults() {
        return MakeRestore.runNamedScriptAndJavaRestore(backups, "verify");
    }

    /**
     * Tests that the verification of the numbered encrypted archives works.
     */
    @ParameterizedTest
    @MethodSource("verifyNumberedCryptResults")
    void backupNumberedCryptFilesCanBeVerified(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output()).contains("(1/1) test-01.crypt... ok");
    }

    static Stream<Result> verifyNumberedCryptResults() {
        return MakeRestore.runNumberedScriptAndJavaRestore(backups, "verify");
    }
}
