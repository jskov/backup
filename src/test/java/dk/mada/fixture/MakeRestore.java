package dk.mada.fixture;

import dk.mada.backup.restore.RestoreExecutor;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.backup.restore.java.Restore;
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

    /** Prevents instantiation. */
    private MakeRestore() {
        // empty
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
        logger.trace("--- Script ({})---\n{}", scriptResult.exitValue(), scriptResult.output());
        logger.trace("--- Java ({})---\n{}", javaResult.exitValue(), javaResult.output());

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
