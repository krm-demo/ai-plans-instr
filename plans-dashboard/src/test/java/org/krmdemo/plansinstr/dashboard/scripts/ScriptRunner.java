package org.krmdemo.plansinstr.dashboard.scripts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the bash scripts of the repository ({@code scripts/*.sh}) the way a person does, and returns what they printed.
 * Tests that use it are skipped (not failed) where bash, curl or jq are missing.
 */
final class ScriptRunner {

    /** What a script printed (stdout and stderr together) and its exit code. */
    record Result(int exitCode, String output) {

        /** The output, indented, for an assertion message. */
        String shown() {
            return "exit code " + exitCode + ", output:\n    " + output.strip().replace("\n", "\n    ");
        }
    }

    /** The folder {@code scripts/} of the repository (the tests run in {@code plans-dashboard/}). */
    static final Path SCRIPTS = Path.of("..", "scripts").toAbsolutePath().normalize();

    private ScriptRunner() {
    }

    /** Skips the test unless these commands are on the PATH. */
    static void assumeCommands(String... commands) {
        for (String command : commands) {
            assumeTrue(onPath(command), command + " is not installed: the script test is skipped");
        }
        assumeTrue(Files.isDirectory(SCRIPTS), "no folder " + SCRIPTS);
    }

    /** Runs {@code scripts/<script>} with these arguments and extra environment variables, for at most a minute. */
    static Result run(String script, Map<String, String> env, String... args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("bash", SCRIPTS.resolve(script).toString()));
        command.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true).directory(SCRIPTS.getParent().toFile());
        pb.environment().putAll(env);
        Process p = pb.start();
        p.getOutputStream().close();
        byte[] out = p.getInputStream().readAllBytes();
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IllegalStateException(script + " did not end within a minute");
        }
        Result result = new Result(p.exitValue(), new String(out, StandardCharsets.UTF_8));
        // the report of the test shows what the script printed
        System.out.println("$ scripts/" + script + " " + String.join(" ", args) + "\n" + result.output());
        return result;
    }

    private static boolean onPath(String command) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (Files.isExecutable(Path.of(dir, command))) {
                return true;
            }
        }
        return false;
    }
}
