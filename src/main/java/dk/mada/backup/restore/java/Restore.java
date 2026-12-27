package dk.mada.backup.restore.java;

import dk.mada.backup.restore.cmds.Info;
import dk.mada.backup.restore.cmds.Unpack;
import dk.mada.backup.restore.cmds.Verify;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.logging.LoggerConfig;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;

/**
 * Restore main command.
 */
@Command(
        name = "restore",
        mixinStandardHelpOptions = true,
        version = "@@VERSION@@",
        description = "Restore (or verify) mada backup set.",
        scope = ScopeType.INHERIT,
        subcommands = {Info.class, Unpack.class, Verify.class})
public final class Restore implements Callable<Integer> {
    @Override
    public Integer call() throws Exception {
        return 0;
    }

    /** Restore operation base arguments. */
    public static final class BaseArgs {
        /** The backup set location (restore script location). */
        @Option(
                names = {"-b", "--backup-set"},
                required = true,
                description = "Define the location of the backup set")
        private Path argBackupSet;

        /** {@return the directory holding the backup set files} */
        public Path backupSetDataDir() {
            return Objects.requireNonNull(argBackupSet.getParent());
        }

        /** {@return local backup set metadata read from the specified directory} */
        public LocalBackupSet backupSetMetadata() {
            return LocalBackupSet.newFromRestoreScript(argBackupSet);
        }
    }

    /**
     * Main CLI entry point.
     *
     * @param args the command line arguments
     */
    public static void main(String... args) {
        System.exit(mainReturn(args));
    }

    /**
     * Main entry point, also used for tests,
     *
     * @param args the command line arguments
     * @return the command result
     */
    public static int mainReturn(String... args) {
        LoggerConfig.loadConfig();
        return new CommandLine(new Restore()).execute(args);
    }
}
