package dk.mada.fixture;

import dk.mada.backup.restore.RestoreExecutor;
import dk.mada.backup.restore.RestoreExecutor.Result;
import dk.mada.backup.restore.java.Restore;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs restore of a backup, both as script and java.
 */
public final class MakeRestore {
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
    public static Stream<Result> runScriptAndJavaRestore(Path restoreScript, String... args) {
        return Stream.of(runRestoreCmd(restoreScript, args), runJavaRestoreCmd(restoreScript, args));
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

    private static Result runJavaRestoreCmd(Path restoreScript, String... args) {
        LoggerCapture.clear();
        List<String> combined = new ArrayList<>();
        combined.addAll(List.of(args));
        combined.add("-b");
        combined.add(restoreScript.toString());
        int res = Restore.mainReturn(combined.toArray(new String[combined.size()]));
        String txt = LoggerCapture.getCaptured();

        return new Result(res, txt);
    }
}
