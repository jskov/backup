package dk.mada.backup.restore.java;

import com.dynatrace.hash4j.hashing.HashStream64;
import com.dynatrace.hash4j.hashing.Hashing;
import dk.mada.backup.BackupCreator;
import dk.mada.backup.restore.cmds.Info;
import dk.mada.backup.restore.java.BackupSet.Crypt;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.backup.types.Xxh3;
import dk.mada.logging.LoggerConfig;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;

@Command(
        name = "restore",
        mixinStandardHelpOptions = true,
        version = "@@VERSION@@",
        description = "Restore (or verify) mada backup set.",
        scope = ScopeType.INHERIT,
        subcommands = {Info.class, dk.mada.backup.restore.java.Restore.Verify.class})
public final class Restore implements Callable<Integer> {
    private static final Logger logger = LoggerFactory.getLogger(BackupCreator.class);
    /** File reading buffer size. */
    //    private static final int FILE_READ_BUFFER_SIZE = 8192; / 1m4s
    //  private static final int FILE_READ_BUFFER_SIZE = 2*8192; // 58s
    private static final int FILE_READ_BUFFER_SIZE = 4 * 8192; // 55s
    //    private static final int FILE_READ_BUFFER_SIZE = 16*8192; // 55s
    // parallelStreams: 27

    @Deprecated
    @Nullable LocalBackupSet data;

    //    @Mixin BaseArgs baseArgs;

    //    @Option(
    //            names = {"-b", "--backup-set"},
    //            required = true,
    //            description = "Define the location of the backup set")
    //    private Path argBackupSet;

    @Override
    public Integer call() throws Exception { // your business logic goes here...
        return 0;
    }

    /** Restore operation base arguments. */
    public static final class BaseArgs {
        /** Location of the backup set (script). */
        @Option(
                names = {"-b", "--backup-set"},
                required = true,
                description = "Define the location of the backup set")
        private Path argBackupSet;

        /** Target directory for restore (may not be required by all commands). */
        @Option(
                names = {"-d", "--target-directory"},
                description = "Define the target directory for restore/verification")
        @Nullable private Path argDirectory;

        /** FIXME: Urrg, not happy with this one - will eat baby at some time. */
        Path targetDirWithFallbackToBackupDir() {
            if (argDirectory != null) {
                return argDirectory;
            }

            return Objects.requireNonNull(argBackupSet.getParent());
        }

        /** {@return metadata from the backup set} */
        public LocalBackupSet backupSetMetadata() {
            return LocalBackupSet.newFromRestoreScript(argBackupSet);
        }
    }

    @Command(name = "verify")
    public static class Verify implements Runnable {
        @Mixin
        BaseArgs a;

        public Verify() {}

        @Override
        public void run() {
            logger.info("TODO: implement");
        }
    }

    @Command(name = "archives", description = "Verification of backup set archives")
    int verifySet(@Mixin BaseArgs baseArgs) {
        Path target = baseArgs.targetDirWithFallbackToBackupDir();
        LocalBackupSet backup = baseArgs.backupSetMetadata();
        logger.info("Verify encryped files of backup set {} at {}", backup.restoreScript(), target);

        Instant start = Instant.now();
        AtomicBoolean failed = new AtomicBoolean(false);
        String output = backup.backupSetData().crypts().parallelStream()
                .map(c -> {
                    Xxh3 sum = xxhSum(target.resolve(c.name()));
                    boolean status = c.xxh().equals(sum);
                    failed.compareAndSet(false, !status);
                    return " - " + c.name() + "... "
                            + (status ? "ok" : ("BAD [expected " + c.xxh() + " was " + sum + "]"));
                })
                .sorted()
                .collect(Collectors.joining("\n"));
        System.out.println(output);
        logger.info("Completed in {}", Duration.between(start, Instant.now()));
        return failed.get() ? -1 : 0;
    }

    @SuppressWarnings("unused")
    void cmdVerifyJotta(BackupSet backupSet, String path) {
        logger.info("Checking backup files at Jotta cloud path {}" + path);

        String out = runExternalCmd(List.of("jotta-cli", "ls", "-l", "-a", path));

        int nameIx = out.indexOf("Name");
        int nameEndIx = out.indexOf("Size");
        int md5sumIx = out.indexOf("Checksum");

        String ok = " \u2713";
        String bad = " \u274c";

        Map<String, String> jottaData = out.lines()
                .skip(2) // Skip header
                .collect(Collectors.toMap(
                        l -> l.substring(nameIx, nameEndIx).trim(), l -> l.substring(md5sumIx, md5sumIx + 32)));

        int foundBadChecksum = 0;
        for (Crypt c : backupSet.crypts()) {
            String name = c.name();
            String jottaMd5sum = jottaData.get(name);
            if (jottaMd5sum == null) {
                foundBadChecksum++;
                logger.info("{}{} [missing]", name, bad);
                // FIXME below
            } else if (jottaMd5sum.equals(c.md5().hex())) {
                logger.info("{}{}", name, ok);
            } else {
                foundBadChecksum++;
                logger.info("{}{}", name, bad);
            }
        }

        boolean failed = foundBadChecksum != 0;
        if (failed) {
            logger.warn("Jotta backup has {} bad files", foundBadChecksum);
            exitFail();
        } else {
            logger.info("Jotta backup matches!");
            exitSuccess();
        }
    }

    @SuppressWarnings("unused")
    private void usage() {
        logger.info("""
                Usage:
                 restore [cmd]

                With cmd being one of:

                  info               information about backup
                  info parsed        data as parsed

                  unpack dir         unpacks all files to dir
                  unpack -a dir      unpacks (only) archives to dir

                  verify             verifies crypted backup files (locally)
                  verify -c dir      verifies crypted backup files in dir
                  verify -a dir      verifies decrypted archive files in dir
                  verify -f dir      verifies decrypted and unpacked files in dir
                  verify -s          decrypts and verifies files via streaming - prompts password
                  verify -j path     verifies MD5 checksum of backup files at Jotta path""");
        exitFail();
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

    @SuppressWarnings("unused")
    private String md5Sum(Path f) {
        String out = runExternalCmd(List.of("md5sum", f.toAbsolutePath().toString()));
        return out.substring(0, 31);
    }

    private String runExternalCmd(List<String> cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            return p.inputReader().lines().collect(Collectors.joining(System.lineSeparator()));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed running cmd: " + cmd, e);
        }
    }

    public static void main(String... args) {
        System.exit(mainReturn(args));
    }

    public static int mainReturn(String... args) {
        LoggerConfig.loadConfig();
        return new CommandLine(new Restore()).execute(args);
    }

    private void exitSuccess() {
        System.exit(0);
    }

    private void exitFail() {
        System.exit(1);
    }
}
