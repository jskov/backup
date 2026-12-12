package dk.mada.accept;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.fixture.InfoParser;
import dk.mada.fixture.InfoParser.Info;
import dk.mada.fixture.MakeBackup;
import dk.mada.fixture.MakeBackup.Backups;
import dk.mada.fixture.MakeRestore;
import dk.mada.fixture.TestCertificateInfo;
import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Makes a backup, checks info in backup.
 */
@Tag("accept")
class BackupInfoTest {
    /** The created backups. */
    private static Backups backups;

    @BeforeAll
    static void makeBackup() throws IOException, ArchiveException {
        backups = MakeBackup.makeNamedAndNumberedBackups(true);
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
        return MakeRestore.runScriptAndJavaRestore(backups, "info");
    }

    /**
     * Tests that the backup information for named crypted archives can be printed.
     *
     * Note that the crypted archives naming differs.
     *
     * Archive checksums are not stable, since there is a time-based element
     * to the encryption.
     */
    @ParameterizedTest
    @MethodSource("infoCryptNamedResults")
    void backupInfoCryptedNamed(Result res) {
        assertThat(res.exitValue()).isZero();

        List<Info> infos = new InfoParser().parse(res.output());

        assertThat(infos).first().satisfies(i -> {
            assertThat(i.filename()).isEqualTo("dir-a.crypt");
            assertThat(i.size()).isBetween(4000L, 5000L); // range since differs between Ubuntu and Fedora
        });
    }

    static Stream<Result> infoCryptNamedResults() {
        return MakeRestore.runNamedScriptAndJavaRestore(backups, "info", "-c");
    }

    /**
     * Tests that the backup information for numbered crypted archives can be printed.
     *
     * Note that the crypted archives naming differs.
     *
     * Archive checksums are not stable, since there is a time-based element
     * to the encryption.
     */
    @ParameterizedTest
    @MethodSource("infoCryptNumberedResults")
    void backupInfoCryptedNumbered(Result res) {
        assertThat(res.exitValue()).isZero();

        List<Info> infos = new InfoParser().parse(res.output());

        assertThat(infos).first().satisfies(i -> {
            assertThat(i.filename()).isEqualTo("test-01.crypt");
            assertThat(i.size()).isBetween(27000L, 29000L); // range since differs between Ubuntu and Fedora
        });
    }

    static Stream<Result> infoCryptNumberedResults() {
        return MakeRestore.runNumberedScriptAndJavaRestore(backups, "info", "-c");
    }

    /**
     * Tests that the backup information for tar archives can be printed.
     *
     * Also, importantly checks that the (middle) archive checksums should be unchanged
     * over time, as long as the input (backup) files are not touched. I.e.
     * wall clock time when the backup is made should not affect checksums.
     *
     * The entire backup checksum should be stable over time.
     *
     * The backup clears user/group information in the archives, which affects the checksums. This is how apache-commons
     * worked until version 1.21.
     *
     * BackupChecksumTest.java     */
    @ParameterizedTest
    @MethodSource("infoArchiveResults")
    void backupInfoTars(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains(
                        "dir-a.tar 9869af844d76a2db        2560",
                        "dir-b.tar 0ea598bbf9098835        2048",
                        "dir-c.tar da76d613f264ce2d        2560",
                        "dir-d with space.tar a63fea44fa74b2f5        1536",
                        "dir-deep.tar 6f41d839e51a4fe5        2048",
                        "dir-e.tar 448f9c1bd8c6073e        1536",
                        "dir-long-name-1234567890123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890.tar 732bc3c3aecb13cf        2560",
                        "dir-m-with-[brackets]-and-(parens)-dir.tar 43dccbcc5c9daa51        2560",
                        "file-root1.bin 2d06800538d394c2           0",
                        "file-root2 with space.bin 2d06800538d394c2           0");
    }

    static Stream<Result> infoArchiveResults() {
        return MakeRestore.runScriptAndJavaRestore(backups, "info", "-a");
    }

    /**
     * Tests that the backup information for the original files can be printed.
     */
    @ParameterizedTest
    @MethodSource("infoFilesResults")
    void backupInfoFiles(Result res) {
        assertThat(res.exitValue()).isZero();
        assertThat(res.output())
                .contains(
                        "dir-a/file-a1.bin 2d06800538d394c2           0",
                        "dir-e/file-e with space.bin 2d06800538d394c2           0");
    }

    static Stream<Result> infoFilesResults() {
        return MakeRestore.runScriptAndJavaRestore(backups, "info", "-f");
    }
}
