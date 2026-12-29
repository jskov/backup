package dk.mada.backup.restore.cmds;

import dk.mada.backup.gpg.GpgDecryptedInputStream;
import dk.mada.backup.restore.java.BackupSet;
import dk.mada.backup.restore.java.BackupSet.Archive;
import dk.mada.backup.restore.java.BackupSet.Crypt;
import dk.mada.backup.restore.java.BackupSet.IndexedArchives;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.backup.restore.java.Restore.BaseArgs;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * Unpack command.
 *
 * Unpacks files or (inner) archives from the backup set.
 */
@Command(name = "unpack", description = "Unpack the backup set")
public final class Unpack implements Callable<Integer> {
    private static final Logger logger = LoggerFactory.getLogger(Unpack.class);

    /** Command base arguments. */
    @Mixin
    BaseArgs baseArgs;

    /** Option to unpack archives in the backup set to the directory. */
    @Option(names = {"-a", "--archives"})
    boolean onlyArchives;

    @Parameters(arity = "1")
    @Nullable Path targetDirectoryOpt;

    @Override
    public Integer call() {
        Instant start = Instant.now();

        LocalBackupSet backup = baseArgs.backupSetMetadata();

        Path targetDirectory = Objects.requireNonNull(targetDirectoryOpt, "target directory not specified");
        if (Files.exists(targetDirectory)) {
            logger.error("Will not unpack to existing folder {}", targetDirectory);
            return 1;
        }
        try {
            Files.createDirectories(targetDirectory);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create " + targetDirectory, e);
        }

        BackupSet bData = backup.backupSetData();
        List<Crypt> crypts = bData.crypts();
        List<Archive> archives = bData.archives();
        int cryptCount = crypts.size();
        if (cryptCount != archives.size()) {
            throw new IllegalArgumentException("Crypts and archives should match count?!");
        }

        List<IndexedArchives> indexed = bData.indexedArchives();

        if (onlyArchives) {
            logger.info("Unpacking directory archives...");
            indexed.forEach(ia -> unpackArchive(targetDirectory, ia));

            return Verify.verifyArchives(backup, targetDirectory);
        } else {
            logger.info("Unpacking ...");
        }
        return 0; // FIXME
    }

    /**
     * Decrypts archive layer file and stores it to disk.
     *
     * TODO: this could compute checksums directly and just pass
     * the result for verification (instead of processing all
     * bytes again in verification).
     *
     * @param ic the indexed file information
     */
    private void unpackArchive(Path targetDirectory, IndexedArchives ia) {
        Crypt crypt = ia.c();
        Archive archive = ia.a();
        logger.trace(" {} {} {}", ia.ix(), crypt, archive);

        Path cryptedFile = baseArgs.backupSetDataDir().resolve(crypt.name());
        Path archiveFile = targetDirectory.resolve(archive.name());
        logger.info("Decrypt {} to {}", cryptedFile, archiveFile);

        try (InputStream is = Files.newInputStream(cryptedFile);
                BufferedInputStream bis = new BufferedInputStream(is);
                GpgDecryptedInputStream gis = new GpgDecryptedInputStream(bis, baseArgs.decryptionInfo())) {
            Files.copy(gis, archiveFile);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to unpack " + cryptedFile + " to " + archiveFile, e);
        }
    }
}
