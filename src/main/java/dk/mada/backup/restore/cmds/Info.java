package dk.mada.backup.restore.cmds;

import dk.mada.backup.cli.HumanByteCount;
import dk.mada.backup.restore.java.BackupSet;
import dk.mada.backup.restore.java.BackupSet.Archive;
import dk.mada.backup.restore.java.BackupSet.BackupMetadata;
import dk.mada.backup.restore.java.BackupSet.Crypt;
import dk.mada.backup.restore.java.BackupSet.DataFile;
import dk.mada.backup.restore.java.BackupSet.LocalBackupSet;
import dk.mada.backup.restore.java.Restore.BaseArgs;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

/**
 * Information command.
 *
 * Prints information about the backup set's content.
 */
@Command(name = "info", description = "Print information about backup set")
public final class Info implements Runnable {
    private static final Logger logger = LoggerFactory.getLogger(Info.class);

    /** Command base arguments. */
    @Mixin
    BaseArgs baseArgs;

    /** Option to show information about the encrypted archives. */
    @Option(names = {"-c", "--crypts"})
    boolean crypts;

    /** Option to show information about the (inner) tar archives. */
    @Option(names = {"-a", "--archives"})
    boolean archives;

    /** Option to show information about the (original) files. */
    @Option(names = {"-f", "--files"})
    boolean files;

    @Override
    public void run() {
        LocalBackupSet backup = baseArgs.backupSetMetadata();
        BackupSet bsData = backup.backupSetData();
        BackupMetadata md = bsData.backupMetadata();

        if (crypts) {
            logger.info("{}", bsData.crypts().stream().map(Crypt::asInfo).collect(Collectors.joining("\n")));
        }

        if (archives) {
            logger.info("{}", bsData.archives().stream().map(Archive::asInfo).collect(Collectors.joining("\n")));
        }

        if (files) {
            logger.info("{}", bsData.files().stream().map(DataFile::asInfo).collect(Collectors.joining("\n")));
        }

        if (!crypts && !archives && !files) {
            long originalSize =
                    bsData.files().stream().mapToLong(df -> df.size()).sum();
            logger.info("Backup '{}'", md.name());
            logger.info(" made with backup version {}", md.version());
            logger.info(" created on {}", md.time().format(DateTimeFormatter.ofPattern("yyyy.MM.dd-HHmm")));
            logger.info(" original size {}", HumanByteCount.humanReadableByteCount(originalSize));
            logger.info(" encrypted with key id {}", md.gpgKeyId());
            logger.info(
                    " {} crypted archive(s) contains {} files in {} nested archives",
                    +bsData.crypts().size(),
                    bsData.files().size(),
                    bsData.archives().size());
        }
    }
}
