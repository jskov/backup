package dk.mada.backup.restore.cmds;

import com.dynatrace.hash4j.hashing.HashStream64;
import com.dynatrace.hash4j.hashing.Hashing;

import dk.mada.backup.gpg.GpgDecryptedInputStream;
import dk.mada.backup.restore.java.BackupSet;
import dk.mada.backup.restore.java.BackupSet.Archive;
import dk.mada.backup.restore.java.BackupSet.Crypt;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.backup.restore.java.Restore.BaseArgs;
import dk.mada.backup.types.Xxh3;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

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
    /** The buffer size to use when processing files. */
    private static final int FILE_READ_BUFFER_SIZE = 4 * 8192;

    /** Command base arguments. */
    @Mixin
    BaseArgs baseArgs;

    /** Option to unpack archives in the backup set to the directory. */
    @Option(names = {"-a", "--archives"})
    boolean onlyArchives;

    @Parameters(arity = "1")
    Path targetDirectory;

    @Override
    public Integer call() {
        Instant start = Instant.now();

        LocalBackupSet backup = baseArgs.backupSetMetadata();
        AtomicInteger counter = new AtomicInteger(0);
        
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
        
        List<IndexedCryptArchive> indexed = IntStream.range(0, cryptCount)
            .mapToObj(ix -> new IndexedCryptArchive(ix, crypts.get(ix), archives.get(ix)))
            .toList();
            
        if (onlyArchives) {
            logger.info("Unpacking directory archives...");
            indexed.forEach(ica -> unpackArchive(ica));
            return 0;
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
    private void unpackArchive(IndexedCryptArchive ic) {
        Crypt crypt = ic.c();
        Archive archive = ic.a();
        logger.info(" {} {} {}", ic.ix(), crypt, archive);
        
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

    record FileStatus(String name, long actualSize, Xxh3 actualXxh) {}

    private FileStatus probeFile(Path dir, String name) {
        Path file = dir.resolve(name);
        return new FileStatus(name, fileLength(file), xxhSum(file));
    }

    /**
     * Crypt and archive information entries indexed by location in backup set.
     *
     * @param ix the index
     * @param c the crypt data
     * @param a the archive data
     **/
    record IndexedCryptArchive(int ix, Crypt c, Archive a) {}

    /**
     * Indexed output line.
     *
     * @param ix the index
     * @param failedCheck true if the corresponding crypt did not match
     * @param line the text line to print out
     */
    record IndexedLine(int ix, boolean failedCheck, String line) {}

    private long fileLength(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to get length of " + file, e);
        }
    }

    private Xxh3 xxhSum(Path file) {
        byte[] buffer = new byte[FILE_READ_BUFFER_SIZE];

        try (InputStream is = Files.newInputStream(file);
                BufferedInputStream bis = new BufferedInputStream(is)) {
            HashStream64 hashStream = Hashing.xxh3_64().hashStream();
            int read;
            while ((read = bis.read(buffer)) > 0) {
                hashStream.putBytes(buffer, 0, read);
            }
            return Xxh3.of(hashStream.getAsLong());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to compute xxh3 for " + file, e);
        }
    }
}
