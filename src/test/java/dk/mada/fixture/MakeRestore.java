package dk.mada.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import dk.mada.backup.restore.RestoreExecutor;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.backup.restore.java.Restore;
import dk.mada.fixture.MakeBackup.Backups;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs restore of a backup, both as script and java.
 */
public final class MakeRestore {
    private static final Logger logger = LoggerFactory.getLogger(MakeRestore.class);
    /** Switch to assert equal output from the two restore operations. */
    private static final boolean ASSERT_EXACT_STRING_OUTPUT = false;

    /** Prevents instantiation. */
    private MakeRestore() {
        // empty
    }

    /**
     * Run restore command with both bash script and java on both backup types.
     *
     * @param backups the backups to restore
     * @param args   the restore arguments
     * @return a stream with results from script and java operation
     */
    public static Stream<Result> runScriptAndJavaRestore(Backups backups, String... args) {
        return Stream.concat(
                runNamedScriptAndJavaRestore(backups, args), runNumberedScriptAndJavaRestore(backups, args));
    }

    /**
     * Run restore command with both bash script and java on named backup types.
     *
     * @param backups the backups to restore
     * @param args   the restore arguments
     * @return a stream with results from script and java operation
     */
    public static Stream<Result> runNamedScriptAndJavaRestore(Backups backups, String... args) {
        Result namedScriptResult = runRestoreCmd(backups.namedBackup(), args);
        Result namedJavaResult = runJavaRestoreCmd(backups.namedBackup(), args);
        if (ASSERT_EXACT_STRING_OUTPUT) {
            logger.info("--- Script named ({})---\n{}", namedScriptResult.exitValue(), namedScriptResult.output());
            logger.info("--- Java named ({})---\n{}", namedJavaResult.exitValue(), namedJavaResult.output());
            assertThat(namedScriptResult.output()).isEqualTo(namedJavaResult.output());
        }

        return Stream.of(namedScriptResult, namedJavaResult);
    }

    /**
     * Run restore command with both bash script and java on numbered backup types.
     *
     * @param backups the backups to restore
     * @param args   the restore arguments
     * @return a stream with results from script and java operation
     */
    public static Stream<Result> runNumberedScriptAndJavaRestore(Backups backups, String... args) {
        Result numberedScriptResult = runRestoreCmd(backups.numberedBackup(), args);
        Result numberedJavaResult = runJavaRestoreCmd(backups.numberedBackup(), args);
        if (ASSERT_EXACT_STRING_OUTPUT) {
            logger.info(
                    "--- Script numbered ({})---\n{}", numberedScriptResult.exitValue(), numberedScriptResult.output());
            logger.info("--- Java numbered ({})---\n{}", numberedJavaResult.exitValue(), numberedJavaResult.output());
            assertThat(numberedScriptResult.output()).isEqualTo(numberedJavaResult.output());
        }

        return Stream.of(numberedScriptResult, numberedJavaResult);
    }

    /**
     * Run restore command with both bash script and java.
     *
     * @param script the script (in the backup set) to run
     * @param args   the restore arguments
     * @return a stream with results from script and java operation
     */
    public static Stream<Result> runScriptAndJavaRestore(Path script, String... args) {
        Result scriptResult = runRestoreCmd(script, args);
        Result javaResult = runJavaRestoreCmd(script, args);
        if (ASSERT_EXACT_STRING_OUTPUT) {
            logger.info("--- Script ({})---\n{}", scriptResult.exitValue(), scriptResult.output());
            logger.info("--- Java ({})---\n{}", javaResult.exitValue(), javaResult.output());

            assertThat(scriptResult.output()).isEqualTo(javaResult.output());
        }

        return Stream.of(scriptResult, javaResult);
    }

    /**
     * Run the bash restore script.
     *
     * @param script the script to run
     * @param args   the restore arguments
     * @return the restore result
     */
    public static Result runRestoreCmd(Path script, String... args) {
        return RestoreExecutor.runRestoreScript(script, TestCertificateInfo.TEST_KEY_ENVIRONMENT_OVERRIDES, args);
    }

    /**
     * Run the java restore.
     *
     * @param script the script (of the backup set) to restore
     * @param args   the restore arguments
     * @return the restore result
     */
    private static Result runJavaRestoreCmd(Path script, String... args) {
        List<String> combined = new ArrayList<>();
        combined.addAll(List.of(args));
        combined.add("-b");
        combined.add(script.toString());

        LoggerCapture.clear();
        int res = Restore.mainReturn(combined.toArray(new String[combined.size()]));
        return new Result(res, LoggerCapture.getCaptured());
    }
}
