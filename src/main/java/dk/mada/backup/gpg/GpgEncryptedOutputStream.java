package dk.mada.backup.gpg;

import dk.mada.backup.api.BackupException;
import dk.mada.backup.api.BackupTargetExistsException;
import dk.mada.backup.types.GpgId;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FilterOutputStream;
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
 * OutputStream filter that GPG-encrypts the outgoing stream.
 *
 * Writes to this stream instance are passed on to the stdin of an external GPG process. The stdout from the GPG process
 * is passed to the super output stream of this instance.
 *
 * Stderr from the GPG process is captured separately.
 *
 * When this instance is closed it closes the GPG stdin stream and waits for the GPG process to complete.
 *
 * <pre>
 * Plaintext writer
 *        |
 *        | write()/flush()
 *        v
 * GpgEncryptedOutputStream
 *        |
 *        | GPG process stdin
 *        v
 * +---------------------+
 * | /usr/bin/gpg        |
 * | --encrypt           |
 * +----------+----------+
 *            |
 *     +------+------+
 *     |             |
 *     v             v
 * stdout        stderr
 *     |             |
 *     | ciphertext  | diagnostics
 *     v             v
 * super/out     captured and logged
 * </pre>
 */
public final class GpgEncryptedOutputStream extends FilterOutputStream {
    private static final Logger logger = LoggerFactory.getLogger(GpgEncryptedOutputStream.class);
    /** The max wait time in seconds for GPG output to be consumed after the process ends. */
    private static final int GPG_BACKGROUND_MAX_WAIT_SECONDS = 60;
    /** The max wait time in seconds for the GPG stderr output to be consumed after the process ends. */
    private static final int GPG_STDERR_MAX_WAIT_SECONDS = 5;

    /** GPG information. */
    private final GpgEncryptionInfo gpgInfo;
    /** Latch signaling completion of the (stdout) GPG process. */
    private final CountDownLatch gpgStdoutDone = new CountDownLatch(1);
    /** Latch signaling completed capture of the stderr from the GPG process. */
    private final CountDownLatch gpgStderrDone = new CountDownLatch(1);
    /** Error message captured from GPG (or empty). */
    private final AtomicReference<String> stderrMessageRef = new AtomicReference<>();
    /** Exception captured when writing to the external GPG process (or empty). */
    private final AtomicReference<IOException> sinkException = new AtomicReference<>();
    /** The output stream (sink) connecting to the GPG process's stdin. */
    private OutputStream gpgSink;
    /** Exception captured in thread copying GPG stdout (the crypted data), or null. */
    @Nullable private Exception stdoutException;
    /** Exception captured in thread copying GPG stderr, or null. */
    @Nullable private Exception stderrException;

    /**
     * Creates new instance.
     *
     * @param out     the stream to write the encoded data to
     * @param gpgInfo the information needed to run GPG
     *
     * @throws GpgProcessException if the GPG process fails
     */
    public GpgEncryptedOutputStream(OutputStream out, GpgEncryptionInfo gpgInfo) throws GpgProcessException {
        super(out);
        this.gpgInfo = gpgInfo;

        gpgSink = startGpgBackgroundProcess();
    }

    /**
     * The information to make a GPG encrypted stream.
     *
     * @param recipientKeyId  the key id
     * @param gpgEnvOverrides environment overrides
     */
    public record GpgEncryptionInfo(GpgId recipientKeyId, Map<String, String> gpgEnvOverrides) {}

    @Override
    public void write(int b) throws IOException {
        try {
            gpgSink.write(b);
        } catch (IOException e) {
            sinkException.set(e);
            throw e;
        }
    }

    @Override
    public void write(byte[] b) throws IOException {
        try {
            gpgSink.write(b, 0, b.length);
        } catch (IOException e) {
            sinkException.set(e);
            throw e;
        }
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
        try {
            gpgSink.write(b, off, len);
        } catch (IOException e) {
            sinkException.set(e);
            throw e;
        }
    }

    @Override
    public void flush() throws IOException {
        try {
            gpgSink.flush();
        } catch (IOException e) {
            sinkException.set(e);
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        // Do not close sink if it already failed
        if (sinkException.get() == null) {
            gpgSink.close();
        }

        logger.debug("Waiting for GPG background process to complete");
        awaitLatch(gpgStdoutDone, GPG_BACKGROUND_MAX_WAIT_SECONDS, "GPG background process");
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
     * Starts an external GPG process and two threads to copy data from its stdout and stderr.
     *
     * @return output stream connected to GPG process's stdin
     *
     * @throws GpgProcessException if creation of process or threads failed
     */
    private OutputStream startGpgBackgroundProcess() throws GpgProcessException {
        try {
            List<String> cmd = List.of(
                    "/usr/bin/gpg",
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
                    gpgInfo.recipientKeyId().id(),
                    "--encrypt");
            ProcessBuilder pb = new ProcessBuilder().command(cmd).redirectErrorStream(false);

            pb.environment().putAll(gpgInfo.gpgEnvOverrides());

            logger.debug("Starting gpg background process: {}", cmd);
            logger.debug("Env: {}", gpgInfo.gpgEnvOverrides());

            Process p = pb.start();

            new Thread(() -> copyErrMessage(p.getErrorStream())).start();
            new Thread(() -> copyToUnderlyingStream(p.getInputStream())).start();

            return new BufferedOutputStream(p.getOutputStream());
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

    private void copyToUnderlyingStream(InputStream is) {
        try (BufferedInputStream bis = new BufferedInputStream(is)) {
            bis.transferTo(super.out);
            logger.debug("Gpg backend copier ending");
        } catch (BackupException e) {
            stdoutException = e;
        } catch (Exception e) {
            stdoutException = new GpgProcessException("Failed to copy data from GPG to output stream", e);
        } finally {
            gpgStdoutDone.countDown();
        }
    }
}
