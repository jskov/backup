package dk.mada.backup.gpg;

import dk.mada.backup.api.BackupException;
import dk.mada.backup.api.BackupTargetExistsException;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * InputStream filter that GPG-decrypts the incoming stream.
 *
 * The input of this stream is fed to an external GPG process for decryption.
 * The GPG stdout is passed to the reader of this stream.
 *
 * Stderr from the GPG process is captured separately.
 *
 * When this instance is closed it closes the GPG stdin stream and waits for the GPG process to complete.
 *
 * <pre>
 * Ciphertext source
 *        |
 *        | encrypted bytes
 *        v
 * GPG process stdin
 *        |
 *        v
 * +---------------------+
 * | /usr/bin/gpg        |
 * | --decrypt           |
 * +----------+----------+
 *            |
 *     +------+------+
 *     |             |
 *     v             v
 * stdout        stderr
 *     |             |
 *     | plaintext   | diagnostics
 *     v             v
 * GpgDecryptedInputStream
 *        |
 *        | read()
 *        v
 * Plaintext reader
 * </pre>
 */
public final class GpgDecryptedInputStream extends FilterInputStream {
    private static final Logger logger = LoggerFactory.getLogger(GpgDecryptedInputStream.class);
    /** The max wait time in seconds for the GPG stderr output to be consumed after the process ends. */
    private static final int GPG_STDERR_MAX_WAIT_SECONDS = 5;

    /** GPG information. */
    private final GpgDecryptionInfo gpgInfo;
    /** Latch signaling completion of the (stdout) GPG process. */
    private final CountDownLatch gpgStdinDone = new CountDownLatch(1);
    /** Latch signaling completed capture of the stderr from the GPG process. */
    private final CountDownLatch gpgStderrDone = new CountDownLatch(1);
    /** Error message captured from GPG (or empty). */
    private final AtomicReference<String> stderrMessageRef = new AtomicReference<>();
    /** Exception captured when writing to the external GPG process (or empty). */
    private final AtomicReference<IOException> sourceException = new AtomicReference<>();
    /** The input stream (source) connecting to the GPG process's stdout. */
    private InputStream gpgSource;
    /** Exception captured in thread copying GPG stdout (the crypted data), or null. */
    @Nullable private Exception stdoutException;
    /** Exception captured in thread copying GPG stderr, or null. */
    @Nullable private Exception stderrException;

    /**
     * Creates new instance.
     *
     * @param in     the stream to write the encoded data to
     * @param gpgInfo the information needed to run GPG
     *
     * @throws GpgProcessException if the GPG process fails
     */
    public GpgDecryptedInputStream(InputStream in, GpgDecryptionInfo gpgInfo) throws GpgProcessException {
        super(in);
        this.gpgInfo = gpgInfo;

        gpgSource = startGpgBackgroundProcess();
    }

    /**
     * The information to decrypt a GPG stream.
     *
     * @param gpgEnvOverrides environment overrides
     */
    public record GpgDecryptionInfo(Map<String, String> gpgEnvOverrides) {}

    @Override
    public int read() throws IOException {
        try {
            return gpgSource.read();
        } catch (IOException e) {
            sourceException.set(e);
            throw e;
        }
    }

    @Override
    public int read(byte[] b) throws IOException {
        try {
            return gpgSource.read(b);
        } catch (IOException e) {
            sourceException.set(e);
            throw e;
        }
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        try {
            return gpgSource.read(b, off, len);
        } catch (IOException e) {
            sourceException.set(e);
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        // Do not close sink if it already failed
        if (sourceException.get() == null) {
            gpgSource.close();
        }

        logger.debug("Waiting for GPG background process to complete");
        awaitLatch(gpgStderrDone, GPG_STDERR_MAX_WAIT_SECONDS, "GPG stderr output");

        @Nullable String stderrMessage = stderrMessageRef.get();
        if (stderrMessage != null && !stderrMessage.isEmpty()) {
            logger.warn("GPG error message: {}", stderrMessage);
        }

        throwOnFailure(stdoutException);
        throwOnFailure(stderrException);

        logger.debug("GPG background process completed");
    }

    private void awaitLatch(CountDownLatch latch, long timeout, String operationDescription) throws IOException {
        try {
            if (!latch.await(timeout, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        operationDescription + " failed to complete in " + timeout + " seconds!");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Got timeout while waiting for " + operationDescription, e);
        }
    }

    private void throwOnFailure(@Nullable Exception e) throws GpgProcessException {
        if (e != null) {
            // Let specific exception through - but do not rethrow, as this causes problem with JDK
            // FIXME: Test on Java 20
            if (e instanceof BackupTargetExistsException) {
                throw new BackupTargetExistsException(e.getMessage(), e);
            }
            throw new GpgProcessException("GPG IO failed", e);
        }
    }

    /**
     * Starts an external GPG process and two threads to copy data from (super's) input stream to stdin and stderr.
     *
     * @return input stream connected to GPG process's stdout
     *
     * @throws GpgProcessException if creation of process or threads failed
     */
    private InputStream startGpgBackgroundProcess() throws GpgProcessException {
        try {
            List<String> cmd =
                    List.of("/usr/bin/gpg", "-q", "--no-permission-warning", "--batch", "--no-tty", "--decrypt");
            ProcessBuilder pb = new ProcessBuilder().command(cmd).redirectErrorStream(false);

            pb.environment().putAll(gpgInfo.gpgEnvOverrides());

            logger.info("Starting gpg background process: {}", cmd);
            logger.info("Env: {}", gpgInfo.gpgEnvOverrides());

            Process p = pb.start();

            new Thread(() -> copyErrMessage(p.getErrorStream())).start();
            new Thread(() -> copyToUnderlyingStream(p.getOutputStream())).start();

            return new BufferedInputStream(p.getInputStream());
        } catch (IOException e) {
            throw new GpgProcessException("Failed to create background gpg process", e);
        }
    }

    private void copyErrMessage(InputStream errorStream) {
        try (BufferedInputStream bis = new BufferedInputStream(errorStream)) {
            String msg = new String(bis.readAllBytes(), StandardCharsets.UTF_8);
            stderrMessageRef.set(msg);
            if (!msg.isEmpty()) {
                logger.warn("GPG error:\n{}", msg);
            }
        } catch (BackupException e) {
            stderrException = e;
        } catch (IOException e) {
            stderrException = new IOException("Failed to read GPG error output", e);
        } finally {
            gpgStderrDone.countDown();
        }
    }

    private void copyToUnderlyingStream(OutputStream os) {
        try (BufferedOutputStream bos = new BufferedOutputStream(os)) {
            super.in.transferTo(bos);
            logger.debug("Gpg backend copier ending");
        } catch (BackupException e) {
            stdoutException = e;
        } catch (Exception e) {
            stdoutException = new GpgProcessException("Failed to copy data from input stream to GPG", e);
        } finally {
            gpgStdinDone.countDown();
        }
    }
}
