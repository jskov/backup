package dk.mada.backup.restore.cmds;

import com.dynatrace.hash4j.hashing.HashStream64;
import com.dynatrace.hash4j.hashing.Hashing;
import dk.mada.backup.restore.java.BackupSet.Archive;
import dk.mada.backup.restore.java.BackupSet.Crypt;
import dk.mada.backup.restore.java.BackupSet.IndexedArchives;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.backup.restore.java.Restore.BaseArgs;
import dk.mada.backup.types.Xxh3;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

/**
 * Verify command.
 *
 * Verifies the backup set's content.
 */
@Command(name = "verify", description = "Verify the backup set")
public final class Verify implements Callable<Integer> {
    private static final Logger logger = LoggerFactory.getLogger(Verify.class);
    /** The buffer size to use when processing files. */
    private static final int FILE_READ_BUFFER_SIZE = 4 * 8192;

    /** Command base arguments. */
    @Mixin
    BaseArgs baseArgs;

    /** Option to verify encrypted archives in another directory. */
    @Option(names = {"-c", "--crypts"})
    Path optCryptsDir;

    /** Option to verify archives in the directory against checksums in this backup set. */
    @Option(names = {"-a", "--archives"})
    Path optArchivesDirArg;

    /** Option to verify original files in the directory against checksums in this backup set. */
    @Option(names = {"-f", "--files"})
    Path optFilesDirs;

    @Override
    public Integer call() {
        if (optCryptsDir != null) {
            return verifyEncryptedArchives(optCryptsDir);
        } else if (optArchivesDirArg != null) {
            return verifyArchives(baseArgs.backupSetMetadata(), optArchivesDirArg);
        } else if (optFilesDirs != null) {
            return verifyFiles(optFilesDirs);
        }

        Path targetDir = baseArgs.backupSetDataDir();
        return verifyEncryptedArchives(targetDir);
    }

    private Integer verifyFiles(Path filesDir) {
        // TODO Auto-generated method stub
        return filesDir != null ? 0 : 1;
    }

    public static Integer verifyArchives(LocalBackupSet backup, Path archivesDir) {
        logger.info("Verifying integrity of archives in '{}'...", archivesDir);
        Instant start = Instant.now();
        return processAndVerifyArchives(backup, archivesDir, start, Verify::verifyInnerArchive);
    }

    private Integer verifyEncryptedArchives(Path targetDir) {
        logger.info("Verifying integrity of encrypted archives in '{}'...", targetDir);
        Instant start = Instant.now();
        return processAndVerifyArchives(baseArgs.backupSetMetadata(), targetDir, start, Verify::verifyCryptArchive);
    }

    private static Integer processAndVerifyArchives(
            LocalBackupSet backup, Path targetDir, Instant start, BiFunction<Path, IndexedArchives, IndexedLine> op) {
        List<IndexedArchives> indexedArchives = backup.backupSetData().indexedArchives();

        List<IndexedLine> verificationResult = indexedArchives.parallelStream()
                .map(ac -> op.apply(targetDir, ac))
                .toList();

        String output = verificationResult.stream()
                .sorted((a, b) -> Integer.compare(a.ix, b.ix))
                .map(il -> il.line())
                .collect(Collectors.joining("\n"));
        logger.info("{}", output);
        logger.info("Completed in {}", Duration.between(start, Instant.now()));

        return verificationResult.stream().anyMatch(IndexedLine::failedCheck) ? 1 : 0;
    }

    private static IndexedLine verifyInnerArchive(Path targetDir, IndexedArchives ia) {
        Archive a = ia.a();

        String name = a.name();
        Xxh3 expectedXxh = a.xxh();
        long expectedSize = a.size();
        FileStatus fileState = probeFile(targetDir, name);

        return compare(ia, name, fileState, expectedXxh, expectedSize);
    }

    private static IndexedLine compare(
            IndexedArchives ia, String name, FileStatus fileState, Xxh3 expectedXxh, long expectedSize) {
        String failMsg = "";
        boolean failed = false;
        if (fileState.actualSize != expectedSize) {
            failed = true;
            failMsg = "expected size " + expectedSize + " but was " + fileState.actualSize;
        }
        if (!fileState.actualXxh().equals(expectedXxh)) {
            if (failed) {
                failMsg += ", ";
            }
            failed = true;
            failMsg += "expected xxh " + expectedXxh.hex() + " but was "
                    + fileState.actualXxh().hex();
        }
        String stateMsg = failed ? ("BAD [" + failMsg + "]") : "ok";
        return new IndexedLine(ia.ix(), failed, " - (" + ia.ix() + "/" + ia.total() + ") " + name + "... " + stateMsg);
    }

    private static IndexedLine verifyCryptArchive(Path targetDir, IndexedArchives ia) {
        Crypt c = ia.c();

        String name = c.name();
        Xxh3 expectedXxh = c.xxh();
        long expectedSize = c.size();
        FileStatus fileState = probeFile(targetDir, name);

        return compare(ia, name, fileState, expectedXxh, expectedSize);
    }

    record FileStatus(String name, long actualSize, Xxh3 actualXxh) {}

    private static FileStatus probeFile(Path dir, String name) {
        Path file = dir.resolve(name);
        return new FileStatus(name, fileLength(file), xxhSum(file));
    }

    /**
     * Indexed output line.
     *
     * @param ix the index
     * @param failedCheck true if the corresponding crypt did not match
     * @param line the text line to print out
     */
    record IndexedLine(int ix, boolean failedCheck, String line) {}

    private static long fileLength(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to get length of " + file, e);
        }
    }

    private static Xxh3 xxhSum(Path file) {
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
