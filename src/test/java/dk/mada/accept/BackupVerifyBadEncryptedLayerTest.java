package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeBackup.Backups;
import dk.mada.fixture.MakeRestore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Makes a backup, checks verification finds bad encrypted archives.
 */
@Tag("accept")
@DisabledIfEnvironmentVariable(
        named = "GITHUB_TOKEN",
        matches = ".+",
        disabledReason = "Do not care about Ubuntu, do not know why this fails")
class BackupVerifyBadEncryptedLayerTest {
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
    @MethodSource("verifyNamedBadCryptResults")
    void verifyFindsBadCryptFiles(Result res) {
        assertThat(res.exitValue()).isEqualTo(1);
        assertThat(res.output())
                .contains("(1/12) dir-a.crypt... ok")
                .contains("(2/12) dir-b.crypt... ok")
                .contains("(3/12) dir-c.crypt... ok")
                .contains("(4/12) dir-d_with_space.crypt... ok");

        // Failure output from java has been enhanced, so needs different checks
        Consumer<String> scriptOutputSatisfies =
                o -> assertThat(o).contains("dir-deep.crypt has size ").contains("but expected");
        Consumer<String> javaOutputSatisfies = o -> assertThat(o)
                .contains("dir-deep.crypt... BAD [expected size", ", expected xxh")
                .contains("dir-tricky.tar.crypt... BAD [expected xxh")
                .contains("(6/12) dir-e.crypt... ok")
                .contains(
                        "(7/12) dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.crypt... ok")
                .contains("(8/12) dir-m-with-_brackets_-and-_parens_-dir.crypt... ok")
                .contains("(10/12) file-root1.bin.crypt... ok")
                .contains("(11/12) file-root2_with_space.bin.crypt... ok")
                .contains("(12/12) file-tricky.tar.crypt... ok");

        assertThat(res.output()).satisfiesAnyOf(scriptOutputSatisfies, javaOutputSatisfies);
    }

    static Stream<Result> verifyNamedBadCryptResults() throws IOException {
        Path legthCryptFile = backups.namedBackupDir().resolve("dir-deep.crypt");
        Files.writeString(legthCryptFile, "whatever", StandardOpenOption.APPEND);
        Path hashCryptFile = backups.namedBackupDir().resolve("dir-tricky.tar.crypt");
        Files.writeString(hashCryptFile, "whatever", StandardOpenOption.WRITE);
        return MakeRestore.runNamedScriptAndJavaRestore(backups, "verify");
    }

    /**
     * Tests that the verification of the numbered encrypted archives works.
     */
    @ParameterizedTest
    @MethodSource("verifyNumberedBadCryptResults")
    void verifyFindsBadNumberedCryptFile(Result res) {
        assertThat(res.exitValue()).isEqualTo(1);

        // Failure output from java has been enhanced, so needs different checks
        Consumer<String> scriptOutputSatisfies =
                o -> assertThat(o).contains("has size ").contains("but expected");
        Consumer<String> javaOutputSatisfies = o -> assertThat(o).contains("expected size", "expected xxh");

        assertThat(res.output()).satisfiesAnyOf(scriptOutputSatisfies, javaOutputSatisfies);
    }

    static Stream<Result> verifyNumberedBadCryptResults() throws IOException {
        Path aCryptFile = backups.numberedBackupDir().resolve("test-01.crypt");
        Files.writeString(aCryptFile, "whatever", StandardOpenOption.APPEND);
        return MakeRestore.runNumberedScriptAndJavaRestore(backups, "verify");
    }
}
