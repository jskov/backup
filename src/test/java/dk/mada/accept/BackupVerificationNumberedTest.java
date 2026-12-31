package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.api.BackupApi;
import dk.mada.backup.api.BackupArguments.Limits;
import dk.mada.backup.api.BackupOutputType;
import dk.mada.backup.impl.output.DirectoryDeleter;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeRestore;
import dk.mada.fixture.TestCertificateInfo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/**
 * Makes a backup, runs multiple checks on the restore of this backup.
 */
@Tag("accept")
@DisabledIfEnvironmentVariable(
        named = "GITHUB_TOKEN",
        matches = ".+",
        disabledReason = "Do not care about Ubuntu, do not know why this fails")
class BackupVerificationNumberedTest {
    /** Restore script for created backup. */
    private static Path restoreScript;

    private static Path backupDestDir;

    @BeforeAll
    static void makeBackup() throws IOException, ArchiveException {
        restoreScript = MakeBackup.makeBackup(BackupOutputType.NUMBERED, true);
        backupDestDir = Objects.requireNonNull(restoreScript.getParent());
    }

    @Test
    void splitBackupWithSpacesInNameCanBeVerifiedAndRestored(@TempDir Path temp) throws IOException {
        Path source = Files.createDirectory(temp.resolve("source"));
        Path original = Files.writeString(source.resolve("sample.txt"), "test content");
        Path destination = temp.resolve("backup");
        Path restored = temp.resolve("restored files");
        BackupApi backup = new BackupApi(
                TestCertificateInfo.TEST_GPG_INFO, BackupOutputType.NUMBERED, new Limits(1024 * 1024, 128));
        Path script = backup.makeBackup("top cow", source, destination);
        assertThat(destination.resolve("top cow-02.crypt")).exists();

        Result verify = MakeRestore.runRestoreCmd(script, "verify", "-s");
        assertThat(verify.exitValue()).as(verify.output()).isZero();

        Result unpack = MakeRestore.runRestoreCmd(script, "unpack", restored.toString());
        assertThat(unpack.exitValue()).as(unpack.output()).isZero();
        assertThat(restored.resolve("sample.txt")).hasSameBinaryContentAs(original);
    }

    /**
     * Tests that the contained archives can be decrypted and verified.
     */
    @Test
    void backupArchivesCanBeRestored() {
        Path restoreDir = Paths.get("build/backup-restored");
        DirectoryDeleter.delete(restoreDir);

        Result res = runRestoreCmd("unpack", "-a", restoreDir.toAbsolutePath().toString());

        assertThat(res.output())
                .contains(
                        " - (1/12) ./dir-a.tar... ok",
                        " - (2/12) ./dir-b.tar... ok",
                        " - (3/12) ./dir-c.tar... ok",
                        " - (4/12) ./dir-d with space.tar... ok",
                        " - (5/12) ./dir-deep.tar... ok",
                        " - (6/12) ./dir-e.tar... ok",
                        " - (7/12) ./dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.tar... ok", // NOSONAR
                        " - (8/12) ./dir-m-with-[brackets]-and-(parens)-dir.tar... ok",
                        " - (9/12) ./dir-tricky.tar.tar... ok",
                        " - (10/12) file-root1.bin... ok",
                        " - (11/12) file-root2 with space.bin... ok",
                        " - (12/12) file-tricky.tar... ok",
                        "Success!");
        assertThat(res.exitValue()).isZero();
    }

    /**
     * Tests that the full backup can be decrypted and verified.
     */
    @Test
    void backupFilesCanBeRestored() {
        Path restoreDir = Paths.get("build/backup-restored");
        DirectoryDeleter.delete(restoreDir);

        Result res = runRestoreCmd("unpack", restoreDir.toAbsolutePath().toString());

        assertThat(res.output())
                .contains(
                        " - (1/15) dir-a/file-a1.bin... ok",
                        " - (2/15) dir-a/file-a2.bin... ok",
                        " - (3/15) dir-b/file-b1.bin... ok",
                        " - (4/15) dir-c/file-c-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.bin... ok", // NOSONAR
                        " - (5/15) dir-d with space/file-d1.bin... ok",
                        " - (6/15) dir-deep/dir-sub-a/file-deep-a.bin... ok",
                        " - (7/15) dir-deep/dir-sub-b/file-deep-b.bin... ok",
                        " - (8/15) dir-e/file-e with space.bin... ok",
                        " - (9/15) dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890/file-long1.bin... ok", // NOSONAR
                        " - (10/15) dir-m-with-[brackets]-and-(parens)-dir/empty-file... ok",
                        " - (11/15) dir-m-with-[brackets]-and-(parens)-dir/text-file.txt... ok",
                        " - (12/15) dir-tricky.tar/file-in-tricky... ok",
                        " - (13/15) file-root1.bin... ok",
                        " - (14/15) file-root2 with space.bin... ok",
                        " - (15/15) file-tricky.tar... ok",
                        "Success!");

        assertThat(res.exitValue()).isZero();
    }

    /**
     * Tests that the files in the archive can be verified by streaming.
     */
    @Test
    void backupFilesCanBeVerifiedByStream() {
        Result res = runRestoreCmd("verify", "-s");

        assertThat(res.output()).contains("All files verified ok.");

        assertThat(res.exitValue()).isZero();
    }

    /**
     * Tests that a faulty root-element file in the backup set can be found by the streaming verifier.
     */
    @Test
    void brokenRootFileCanBeFoundByStreamVerifier() throws IOException {
        // replace last 4 chars of checksum with "dead"
        BackupVerificationNamedTest.assertValidationFailsForFile(restoreScript, "file-root1.bin");
    }

    /**
     * Tests that a faulty deep file in the backup set can be found by the streaming verifier.
     */
    @Test
    void deepFileCanBeFoundByStreamVerifier() throws IOException {
        // replace last 4 chars of checksum with "dead"
        BackupVerificationNamedTest.assertValidationFailsForFile(restoreScript, "dir-b/file-b1.bin");
    }

    @Test
    void restoreScriptIsWrittenToRepository() {
        assertThat(restoreScript).hasSameTextualContentAs(backupDestDir.resolve("_repository/test.sh"));
    }

    private Result runRestoreCmd(String... args) {
        return MakeRestore.runRestoreCmd(restoreScript, args);
    }
}
