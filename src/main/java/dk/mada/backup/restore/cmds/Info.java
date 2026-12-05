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

@Command(name = "info", description = "Print information about backup set")
public class Info implements Runnable {
    private static final Logger logger = LoggerFactory.getLogger(Info.class);

    @Mixin
    BaseArgs baseArgs;

    @Option(names = "--full")
    boolean full;

    @Override
    public void run() {
        LocalBackupSet backup = baseArgs.readAndParseData();
        BackupSet bsData = backup.backupSetData();
        BackupMetadata md = bsData.backupMetadata();

        long originalSize = bsData.files().stream().mapToLong(df -> df.size()).sum();
        logger.info("Backup '{}'", md.name());
        logger.info(" made with backup version {}", md.version());
        logger.info(" created on {}", md.time().format(DateTimeFormatter.ofPattern("yyyy.MM.d-HHmm")));
        logger.info(" original size {}", HumanByteCount.humanReadableByteCount(originalSize));
        logger.info(" encrypted with key id {}", md.gpgKeyId());

        if (!full) {
            logger.info(
                    " {} crypted archive(s) contains {} files in {} nested archives",
                    +bsData.crypts().size(),
                    bsData.files().size(),
                    bsData.archives().size());
        } else {
            logger.info("Crypts ({})", bsData.crypts().size());
            logger.info(" {}", bsData.crypts().stream().map(Crypt::asInfo).collect(Collectors.joining("\n ")));
            logger.info("Archives ({})", bsData.archives().size());
            logger.info(" {}", bsData.archives().stream().map(Archive::asInfo).collect(Collectors.joining("\n ")));
            logger.info("Files ({})", bsData.files().size());
            logger.info(" {}", bsData.files().stream().map(DataFile::asInfo).collect(Collectors.joining("\n ")));
        }
    }
}
