package dk.mada.unit.encryption;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.gpg.GpgDecryptedInputStream;
import dk.mada.backup.gpg.GpgEncryptedOutputStream;
import dk.mada.fixture.TestCertificateInfo;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test GPG streaming implementations (encryption and decryption).
 */
class GpgStreamingTest {
    private static final Logger logger = LoggerFactory.getLogger(GpgStreamingTest.class);
    /** Max seconds to wait for GPG. */
    private static final int MAX_GPG_WAIT_TIME_SECONDS = 5;
    /** System path of GPG. */
    private static final String USR_BIN_GPG = "/usr/bin/gpg";
    /** Temporary output directory. */
    private @TempDir Path dir;

    /**
     * Tests that encrypted works by encrypting an output stream and verifying (with direct GPG invocation) that decrypting again results in a file like
     * the input.
     */
    @Test
    void streamEncryptionWorks() throws IOException, InterruptedException {
        Files.createDirectories(dir);
        Path originFile = Paths.get("src/test/data/simple-input-tree.tar");
        Path cryptedFile = dir.resolve("crypted.tar");
        Path decryptedFile = dir.resolve("decrypted.tar");

        try (OutputStream os = Files.newOutputStream(cryptedFile);
                BufferedOutputStream bos = new BufferedOutputStream(os);
                GpgEncryptedOutputStream sutOutputStream =
                        new GpgEncryptedOutputStream(bos, TestCertificateInfo.TEST_GPG_ENCRYPTION_INFO)) {
            Files.copy(originFile, sutOutputStream);
        } catch (Exception e) {
            logger.warn("Failed", e);
            throw e;
        }

        Process p = directDecryptFile(cryptedFile, decryptedFile);
        printProcessOutput(p);

        assertThat(decryptedFile).hasSameTextualContentAs(originFile);

        assertThat(p.exitValue()).isZero();
    }

    /**
     * Tests that decrypted bytes read from the GPG stream match the original input.
     */
    @Test
    void streamDecryptionWorks() throws IOException {
        Files.createDirectories(dir);
        Path originFile = Paths.get("src/test/data/simple-input-tree.tar");
        Path cryptedFile = dir.resolve("crypted.tar");
        Path decryptedFile = dir.resolve("decrypted.tar");

        // Make an encrypted file for testing the decryption. If encryption implementation
        // fails, it will also make this test fail. But simpler than setting up another
        // external invocation.
        try (OutputStream os = Files.newOutputStream(cryptedFile);
                BufferedOutputStream bos = new BufferedOutputStream(os);
                GpgEncryptedOutputStream encryptedOutput =
                        new GpgEncryptedOutputStream(bos, TestCertificateInfo.TEST_GPG_ENCRYPTION_INFO)) {
            Files.copy(originFile, encryptedOutput);
        }

        try (InputStream encryptedInput = Files.newInputStream(cryptedFile);
                GpgDecryptedInputStream decryptedInput =
                        new GpgDecryptedInputStream(encryptedInput, TestCertificateInfo.TEST_GPG_DECRYPTION_INFO)) {
            Files.copy(decryptedInput, decryptedFile);
        }

        assertThat(decryptedFile).hasSameTextualContentAs(originFile);
    }

    private void printProcessOutput(Process p) throws IOException {
        System.out.println(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    private Process directDecryptFile(Path cryptedFile, Path decryptedFile) throws IOException, InterruptedException {
        Files.deleteIfExists(decryptedFile);
        List<String> unpackCmd = List.of(
                USR_BIN_GPG,
                "--homedir",
                TestCertificateInfo.ABS_TEST_GNUPG_HOME,
                "-o",
                decryptedFile.toString(),
                "-d",
                cryptedFile.toString());
        Process p = new ProcessBuilder(unpackCmd).redirectErrorStream(true).start();
        p.waitFor(MAX_GPG_WAIT_TIME_SECONDS, TimeUnit.SECONDS);
        return p;
    }
}
