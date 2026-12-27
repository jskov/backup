package dk.mada.fixture;

import dk.mada.backup.impl.output.DirectoryDeleter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.ArchiveException;
import org.apache.commons.compress.archivers.examples.Expander;

/**
 * Prepares test data.
 *
 * Test data is in an archive, because Git does not retain empty directories. Test data files are reset to a (arbitrary)
 * static date so that test results do not change over time.
 */
public final class TestDataPrepper {
    /** Time used for data time to ensure stability in tests. */
    private static final FileTime ARBITRARY_KNOWN_TIME = FileTime.fromMillis(1561574109070L);
    /** The destination directory for test backups. */
    public static final Path BACKUP_DEST_DIR = Paths.get("build/backup-dest").toAbsolutePath();
    /** Separate destination directories for named backups. */
    public static final Path BACKUP_NAMED_DEST_DIR =
            Paths.get("build/backup-dest-named").toAbsolutePath();
    /** Separate destination directories for numbered backups. */
    public static final Path BACKUP_NUMBERED_DEST_DIR =
            Paths.get("build/backup-dest-numbered").toAbsolutePath();
    /** Variable marker used to replace named/numbered restore location in arguments. */
    public static final String RESTORE_DIR_VARIABLE = "@RESTORE_DIR@";
    /** Separate destination directories for restored named backups. */
    public static final Path RESTORE_NAMED_DEST_DIR =
            Paths.get("build/restore-dest-named").toAbsolutePath();
    /** Separate destination directories for restored numbered backups. */
    public static final Path RESTORE_NUMBERED_DEST_DIR =
            Paths.get("build/restore-dest-numbered").toAbsolutePath();

    private TestDataPrepper() {
        // empty
    }

    /**
     * Replaces variable marker in arguments with directory suitable for numbered/named operations.
     *
     * @param dir the desired restore directory for the operation
     * @param args the restore arguments (one may be the marker to be replaced)
     * @return the expanded arguments
     */
    public static List<String> replaceRestoreDir(Path dir, String... args) {
        return Stream.of(args)
                .map(arg -> {
                    if (RESTORE_DIR_VARIABLE.equals(arg)) {
                        return dir.toString();
                    } else {
                        return arg;
                    }
                })
                .toList();
    }

    /**
     * Prepares a directory with known contents.
     *
     * @param name the test set name
     * @return a prepared build folder containing the extracted test set with file times set
     */
    public static Path prepareTestInputTree(String name) throws IOException, ArchiveException {
        Path srcDir = Paths.get("build/backup-src").toAbsolutePath();
        Files.createDirectories(srcDir);

        Path testSetDir = srcDir.resolve(name);
        DirectoryDeleter.delete(testSetDir);

        Path tar = Paths.get("src/test/data").resolve(name + ".tar");
        new Expander().expand(tar.toFile(), srcDir.toFile());
        setTimeOfTestFiles(srcDir);

        return testSetDir;
    }

    private static void setTimeOfTestFiles(Path srcDir) throws IOException {
        try (Stream<Path> files = Files.walk(srcDir)) {
            files.forEach(p -> {
                try {
                    Files.setLastModifiedTime(p, ARBITRARY_KNOWN_TIME);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }
}
