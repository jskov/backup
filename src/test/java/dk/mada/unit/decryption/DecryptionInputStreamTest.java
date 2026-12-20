package dk.mada.unit.decryption;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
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

import dk.mada.backup.gpg.GpgDecryptedInputStream;
import dk.mada.fixture.TestCertificateInfo;

/**
 * Tests that GPG stream decryption works.
 */
class DecryptionInputStreamTest {
    private static final Logger logger = LoggerFactory.getLogger(DecryptionInputStreamTest.class);
    /** Max seconds to wait for GPG. */
    private static final int MAX_GPG_WAIT_TIME_SECONDS = 5;
    /** System path of GPG. */
    private static final String USR_BIN_GPG = "/usr/bin/gpg";
    /** Temporary output directory. */
    private @TempDir Path dir;

    /**
     * Tests that decryption works by encrypting a file, the decrypting it and verifying that the output matches the original input.
     */
    @Test
    void defaultDecryptionWorks() throws IOException, InterruptedException {
        Files.createDirectories(dir);
        Path originFile = Paths.get("src/test/data/simple-input-tree.tar");
        Path cryptedFile = dir.resolve("crypted.tar");
        Path decryptedFile = dir.resolve("decrypted.tar");

        Process p = encryptFile(originFile, cryptedFile);
        System.out.println("DUN");
//        printProcessOutput(p);

        try (InputStream os = Files.newInputStream(cryptedFile);
                BufferedInputStream bis = new BufferedInputStream(os);
                GpgDecryptedInputStream sutInputStream =
                        new GpgDecryptedInputStream(bis, TestCertificateInfo.TEST_GPG_INFO)) {
            Files.copy(sutInputStream, decryptedFile);
        } catch (Exception e) {
            logger.warn("Failed", e);
            throw e;
        }

        assertThat(decryptedFile).hasSameTextualContentAs(originFile);

        assertThat(p.exitValue()).isZero();
    }

    private void printProcessOutput(Process p) throws IOException {
        System.out.println(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    private Process encryptFile(Path orifinalFile, Path encryptedFile) throws IOException, InterruptedException {
        Files.deleteIfExists(encryptedFile);
        List<String> encryptCmd = List.of(
                USR_BIN_GPG,
                "--homedir",
                TestCertificateInfo.ABS_TEST_GNUPG_HOME,
                "-q",
                "--no-permission-warning",
                "--compress-algo",
                "none",
                "--with-colons",
                "--cipher-algo",
                "AES256",
                "--batch",
                "--no-tty",
                "--recipient",
                TestCertificateInfo.TEST_GPG_INFO.recipientKeyId().id(),
                "--output",
                encryptedFile.toString(),
                "--encrypt",
                orifinalFile.toString());
        
        System.out.println("DO " + encryptCmd);
        
        Process p = new ProcessBuilder(encryptCmd).redirectErrorStream(true).start();
        p.waitFor(MAX_GPG_WAIT_TIME_SECONDS, TimeUnit.SECONDS);
        return p;
    }
}
