import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;

public class Main {

    static class Token {
        String text;
        boolean quoted;

        Token(String text, boolean quoted) {
            this.text = text;
            this.quoted = quoted;
        }
    }

    static class ParsedLine {
        List<String> tokens;
        File stdoutRedirectFile;
        File stderrRedirectFile;
        boolean stdoutAppend;
        boolean stderrAppend;
        boolean background;

        ParsedLine(
                List<String> tokens,
                File stdoutRedirectFile,
                File stderrRedirectFile,
                boolean stdoutAppend,
                boolean stderrAppend,
                boolean background
        ) {
            this.tokens = tokens;
            this.stdoutRedirectFile = stdoutRedirectFile;
            this.stderrRedirectFile = stderrRedirectFile;
            this.stdoutAppend = stdoutAppend;
            this.stderrAppend = stderrAppend;
            this.background = background;
        }
    }

    static class BackgroundJob {
        int jobNumber;
        Process process;
        String command;

        BackgroundJob(int jobNumber, Process process, String command) {
            this.jobNumber = jobNumber;
            this.process = process;
            this.command = command;
        }
    }

    private static final List<BackgroundJob> backgroundJobs = new ArrayList<>();

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("jobs");
    }

    public static List<Token> parseInput(String input) {
        List<Token> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuote = false;
        boolean insideDoubleQuote = false;
        boolean tokenStarted = false;
        boolean tokenQuoted = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (insideSingleQuote) {
                if (ch == '\'') {
                    insideSingleQuote = false;
                } else {
                    current.append(ch);
                }

                tokenStarted = true;
                tokenQuoted = true;
            }

            else if (insideDoubleQuote) {
                if (ch == '"') {
                    insideDoubleQuote = false;
                }

                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append(ch);
                        }
                    } else {
                        current.append(ch);
                    }
                }

                else {
                    current.append(ch);
                }

                tokenStarted = true;
                tokenQuoted = true;
            }

            else {
                if (ch == '\'') {
                    insideSingleQuote = true;
                    tokenStarted = true;
                    tokenQuoted = true;
                }

                else if (ch == '"') {
                    insideDoubleQuote = true;
                    tokenStarted = true;
                    tokenQuoted = true;
                }

                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    } else {
                        current.append(ch);
                    }

                    tokenStarted = true;
                }

                else if (Character.isWhitespace(ch)) {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }
                }

                else if (!tokenStarted
                        && (ch == '1' || ch == '2')
                        && i + 1 < input.length()
                        && input.charAt(i + 1) == '>') {

                    if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                        tokens.add(new Token(ch + ">>", false));
                        i += 2;
                    } else {
                        tokens.add(new Token(ch + ">", false));
                        i++;
                    }
                }

                else if (ch == '>') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        tokens.add(new Token(">>", false));
                        i++;
                    } else {
                        tokens.add(new Token(">", false));
                    }
                }

                else if (ch == '|') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    tokens.add(new Token("|", false));
                }

                else {
                    current.append(ch);
                    tokenStarted = true;
                }
            }
        }

        if (tokenStarted) {
            tokens.add(new Token(current.toString(), tokenQuoted));
        }

        return tokens;
    }

    public static File resolveFilePath(String path, File currentDirectory) throws Exception {
        File file = new File(path);

        if (!file.isAbsolute()) {
            file = new File(currentDirectory, path);
        }

        return file.getCanonicalFile();
    }

    public static ParsedLine handleRedirection(List<Token> parsedTokens, File currentDirectory) throws Exception {
        List<String> commandTokens = new ArrayList<>();

        File stdoutRedirectFile = null;
        File stderrRedirectFile = null;

        boolean stdoutAppend = false;
        boolean stderrAppend = false;
        boolean background = false;

        for (int i = 0; i < parsedTokens.size(); i++) {
            Token token = parsedTokens.get(i);
            String text = token.text;

            if (!token.quoted && text.equals("&") && i == parsedTokens.size() - 1) {
                background = true;
            }

            else if (!token.quoted && (text.equals(">") || text.equals("1>"))) {
                if (i + 1 < parsedTokens.size()) {
                    stdoutRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stdoutAppend = false;
                    i++;
                }
            }

            else if (!token.quoted && (text.equals(">>") || text.equals("1>>"))) {
                if (i + 1 < parsedTokens.size()) {
                    stdoutRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stdoutAppend = true;
                    i++;
                }
            }

            else if (!token.quoted && text.equals("2>")) {
                if (i + 1 < parsedTokens.size()) {
                    stderrRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stderrAppend = false;
                    i++;
                }
            }

            else if (!token.quoted && text.equals("2>>")) {
                if (i + 1 < parsedTokens.size()) {
                    stderrRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stderrAppend = true;
                    i++;
                }
            }

            else {
                commandTokens.add(text);
            }
        }

        return new ParsedLine(
                commandTokens,
                stdoutRedirectFile,
                stderrRedirectFile,
                stdoutAppend,
                stderrAppend,
                background
        );
    }

    public static void prepareRedirectFile(File file, boolean append) throws Exception {
        if (file == null) {
            return;
        }

        if (append) {
            file.createNewFile();
        } else {
            new FileOutputStream(file, false).close();
        }
    }

    public static void printStdout(String text, File stdoutRedirectFile) throws Exception {
        if (stdoutRedirectFile == null) {
            System.out.println(text);
        } else {
            FileWriter writer = new FileWriter(stdoutRedirectFile, true);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    public static void printStderr(String text, File stderrRedirectFile) throws Exception {
        if (stderrRedirectFile == null) {
            System.err.println(text);
        } else {
            FileWriter writer = new FileWriter(stderrRedirectFile, true);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    public static String findExecutable(String command) {
        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

        String[] directories = path.split(File.pathSeparator);

        for (String directory : directories) {
            File file = new File(directory, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    public static boolean canExecuteCommand(String command, File currentDirectory) {
        if (command.contains("/")) {
            File file = new File(command);

            if (!file.isAbsolute()) {
                file = new File(currentDirectory, command);
            }

            return file.exists() && file.isFile() && file.canExecute();
        }

        return findExecutable(command) != null;
    }

    public static void runExternalProgram(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile,
            boolean stdoutAppend,
            boolean stderrAppend,
            boolean background
    ) throws Exception {
        String command = tokens.get(0);
        String commandLine = String.join(" ", tokens);

        if (!canExecuteCommand(command, currentDirectory)) {
            printStderr(command + ": command not found", stderrRedirectFile);
            return;
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);
        processBuilder.directory(currentDirectory);
        processBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);

        if (stdoutRedirectFile != null) {
            if (stdoutAppend) {
                processBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutRedirectFile));
            } else {
                processBuilder.redirectOutput(stdoutRedirectFile);
            }
        } else {
            processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (stderrRedirectFile != null) {
            if (stderrAppend) {
                processBuilder.redirectError(ProcessBuilder.Redirect.appendTo(stderrRedirectFile));
            } else {
                processBuilder.redirectError(stderrRedirectFile);
            }
        } else {
            processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = processBuilder.start();

        if (background) {
            int jobNumber = getNextJobNumber();
            backgroundJobs.add(new BackgroundJob(jobNumber, process, commandLine));
            System.out.println("[" + jobNumber + "] " + process.pid());
        } else {
            process.waitFor();
        }
    }

    public static int findPipeIndex(List<String> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equals("|")) {
                return i;
            }
        }

        return -1;
    }

    public static List<List<String>> splitPipelineCommands(List<String> tokens) {
        List<List<String>> commands = new ArrayList<>();
        List<String> currentCommand = new ArrayList<>();

        for (String token : tokens) {
            if (token.equals("|")) {
                commands.add(currentCommand);
                currentCommand = new ArrayList<>();
            } else {
                currentCommand.add(token);
            }
        }

        commands.add(currentCommand);
        return commands;
    }

    public static boolean pipelineHasBuiltin(List<List<String>> commands) {
        for (List<String> command : commands) {
            if (!command.isEmpty() && isBuiltin(command.get(0))) {
                return true;
            }
        }

        return false;
    }

    public static void writeLine(OutputStream output, String text) throws Exception {
        output.write(text.getBytes());
        output.write(System.lineSeparator().getBytes());
        output.flush();
    }

    public static void runBuiltinForPipeline(
            List<String> tokens,
            File currentDirectory,
            OutputStream stdout,
            File stderrRedirectFile
    ) throws Exception {
        String command = tokens.get(0);

        if (command.equals("echo")) {
            List<String> echoArgs = new ArrayList<>();

            for (int i = 1; i < tokens.size(); i++) {
                echoArgs.add(tokens.get(i));
            }

            writeLine(stdout, String.join(" ", echoArgs));
        }

        else if (command.equals("type")) {
            if (tokens.size() < 2) {
                return;
            }

            String argument = tokens.get(1);

            if (isBuiltin(argument)) {
                writeLine(stdout, argument + " is a shell builtin");
            } else {
                String executablePath = findExecutable(argument);

                if (executablePath != null) {
                    writeLine(stdout, argument + " is " + executablePath);
                } else {
                    writeLine(stdout, argument + ": not found");
                }
            }
        }

        else if (command.equals("pwd")) {
            writeLine(stdout, currentDirectory.getAbsolutePath());
        }

        else if (command.equals("cd")) {
            String path;

            if (tokens.size() < 2) {
                path = "~";
            } else {
                path = tokens.get(1);
            }

            File newDirectory = resolveCdPath(path, currentDirectory);

            if (!newDirectory.exists() || !newDirectory.isDirectory()) {
                printStderr("cd: " + path + ": No such file or directory", stderrRedirectFile);
            }
        }

        else if (command.equals("jobs")) {
            List<BackgroundJob> completedJobs = new ArrayList<>();

            for (int i = 0; i < backgroundJobs.size(); i++) {
                BackgroundJob job = backgroundJobs.get(i);
                String marker = getJobMarker(i, backgroundJobs.size());
                boolean finished = job.process.waitFor(100, TimeUnit.MILLISECONDS);
                String status = finished ? "Done" : "Running";
                String jobCommand = finished ? job.command : job.command + " &";

                if (finished) {
                    completedJobs.add(job);
                }

                writeLine(
                        stdout,
                        "[" + job.jobNumber + "]" + marker + "  " + String.format("%-24s", status) + jobCommand
                );
            }

            backgroundJobs.removeAll(completedJobs);
        }
    }

    public static byte[] runExternalForPipeline(
            List<String> tokens,
            File currentDirectory,
            byte[] stdin,
            OutputStream stdout,
            File stderrRedirectFile
    ) throws Exception {
        String command = tokens.get(0);

        if (!canExecuteCommand(command, currentDirectory)) {
            printStderr(command + ": command not found", stderrRedirectFile);
            return new byte[0];
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);
        processBuilder.directory(currentDirectory);

        if (stdin == null) {
            processBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);
        } else {
            processBuilder.redirectInput(ProcessBuilder.Redirect.PIPE);
        }

        processBuilder.redirectOutput(ProcessBuilder.Redirect.PIPE);

        if (stderrRedirectFile != null) {
            processBuilder.redirectError(ProcessBuilder.Redirect.appendTo(stderrRedirectFile));
        } else {
            processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = processBuilder.start();

        Thread inputThread = null;
        if (stdin != null) {
            inputThread = new Thread(() -> {
                try (OutputStream processInput = process.getOutputStream()) {
                    processInput.write(stdin);
                } catch (Exception ignored) {
                }
            });
            inputThread.start();
        }

        ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
        Thread outputThread = new Thread(() -> {
            try {
                process.getInputStream().transferTo(stdout);
            } catch (Exception ignored) {
            }
        });
        Thread captureThread = new Thread(() -> {
            try {
                process.getInputStream().transferTo(capturedOutput);
            } catch (Exception ignored) {
            }
        });

        if (stdout == null) {
            captureThread.start();
        } else {
            outputThread.start();
        }

        process.waitFor();

        if (inputThread != null) {
            inputThread.join();
        }

        if (stdout == null) {
            captureThread.join();
            return capturedOutput.toByteArray();
        } else {
            outputThread.join();
            stdout.flush();
            return new byte[0];
        }
    }

    public static void runMixedPipeline(
            List<List<String>> commands,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile
    ) throws Exception {
        byte[] stdin = null;

        for (int i = 0; i < commands.size(); i++) {
            List<String> commandTokens = commands.get(i);
            boolean lastCommand = i == commands.size() - 1;
            OutputStream stdout = null;

            if (commandTokens.isEmpty()) {
                return;
            }

            if (!lastCommand && isBuiltin(commands.get(i + 1).get(0))) {
                if (!isBuiltin(commandTokens.get(0))
                        && !canExecuteCommand(commandTokens.get(0), currentDirectory)) {
                    printStderr(commandTokens.get(0) + ": command not found", stderrRedirectFile);
                }

                stdin = new byte[0];
                continue;
            }

            if (lastCommand) {
                if (stdoutRedirectFile == null) {
                    stdout = System.out;
                } else {
                    stdout = new FileOutputStream(stdoutRedirectFile, true);
                }
            }

            try {
                if (isBuiltin(commandTokens.get(0))) {
                    ByteArrayOutputStream builtinOutput = lastCommand ? null : new ByteArrayOutputStream();
                    OutputStream targetOutput = lastCommand ? stdout : builtinOutput;

                    runBuiltinForPipeline(commandTokens, currentDirectory, targetOutput, stderrRedirectFile);
                    if (!lastCommand) {
                        stdin = builtinOutput.toByteArray();
                    }
                } else {
                    if (lastCommand) {
                        runExternalForPipeline(commandTokens, currentDirectory, stdin, stdout, stderrRedirectFile);
                    } else {
                        stdin = runExternalForPipeline(commandTokens, currentDirectory, stdin, null, stderrRedirectFile);
                    }
                }
            } finally {
                if (stdoutRedirectFile != null && stdout != null) {
                    stdout.close();
                }
            }
        }
    }

    public static void runPipeline(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile,
            boolean stdoutAppend
    ) throws Exception {
        List<List<String>> commands = splitPipelineCommands(tokens);

        for (List<String> command : commands) {
            if (command.isEmpty()) {
                return;
            }
        }

        if (pipelineHasBuiltin(commands)) {
            runMixedPipeline(commands, currentDirectory, stdoutRedirectFile, stderrRedirectFile);
            return;
        }

        List<ProcessBuilder> processBuilders = new ArrayList<>();

        for (int i = 0; i < commands.size(); i++) {
            List<String> commandTokens = commands.get(i);
            String command = commandTokens.get(0);
            boolean firstCommand = i == 0;
            boolean lastCommand = i == commands.size() - 1;

            if (!canExecuteCommand(command, currentDirectory)) {
                printStderr(command + ": command not found", stderrRedirectFile);
                return;
            }

            ProcessBuilder processBuilder = new ProcessBuilder(commandTokens);
            processBuilder.directory(currentDirectory);

            if (firstCommand) {
                processBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);
            } else {
                processBuilder.redirectInput(ProcessBuilder.Redirect.PIPE);
            }

            if (lastCommand) {
                if (stdoutRedirectFile != null) {
                    if (stdoutAppend) {
                        processBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutRedirectFile));
                    } else {
                        processBuilder.redirectOutput(stdoutRedirectFile);
                    }
                } else {
                    processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }
            } else {
                processBuilder.redirectOutput(ProcessBuilder.Redirect.PIPE);
            }

            if (stderrRedirectFile != null) {
                processBuilder.redirectError(ProcessBuilder.Redirect.appendTo(stderrRedirectFile));
            } else {
                processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            processBuilders.add(processBuilder);
        }

        List<Process> processes = ProcessBuilder.startPipeline(processBuilders);
        Process lastProcess = processes.get(processes.size() - 1);

        lastProcess.waitFor();

        for (int i = 0; i < processes.size() - 1; i++) {
            Process process = processes.get(i);

            if (process.isAlive()) {
                process.destroy();
                if (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    process.waitFor();
                }
            } else {
                process.waitFor();
            }
        }
    }

    public static int getNextJobNumber() {
        int maxJobNumber = 0;

        for (BackgroundJob job : backgroundJobs) {
            if (job.jobNumber > maxJobNumber) {
                maxJobNumber = job.jobNumber;
            }
        }

        return maxJobNumber + 1;
    }

    public static void printJobs(File stdoutRedirectFile) throws Exception {
        List<BackgroundJob> completedJobs = new ArrayList<>();

        for (int i = 0; i < backgroundJobs.size(); i++) {
            BackgroundJob job = backgroundJobs.get(i);
            String marker = getJobMarker(i, backgroundJobs.size());
            boolean finished = job.process.waitFor(100, TimeUnit.MILLISECONDS);
            String status = finished ? "Done" : "Running";
            String command = finished ? job.command : job.command + " &";

            if (finished) {
                completedJobs.add(job);
            }

            printStdout(
                    "[" + job.jobNumber + "]" + marker + "  " + String.format("%-24s", status) + command,
                    stdoutRedirectFile
            );
        }

        backgroundJobs.removeAll(completedJobs);
    }

    public static void reapCompletedJobs(File stdoutRedirectFile) throws Exception {
        List<BackgroundJob> completedJobs = new ArrayList<>();

        for (int i = 0; i < backgroundJobs.size(); i++) {
            BackgroundJob job = backgroundJobs.get(i);
            String marker = getJobMarker(i, backgroundJobs.size());
            boolean finished = job.process.waitFor(100, TimeUnit.MILLISECONDS);

            if (finished) {
                completedJobs.add(job);
                printStdout(
                        "[" + job.jobNumber + "]" + marker + "  " + String.format("%-24s", "Done") + job.command,
                        stdoutRedirectFile
                );
            }
        }

        backgroundJobs.removeAll(completedJobs);
    }

    public static String getJobMarker(int index, int size) {
        if (index == size - 1) {
            return "+";
        }

        if (index == size - 2) {
            return "-";
        }

        return " ";
    }

    public static File resolveCdPath(String path, File currentDirectory) throws Exception {
        String home = System.getenv("HOME");

        if (path.equals("~")) {
            return new File(home).getCanonicalFile();
        }

        if (path.startsWith("~/")) {
            return new File(home + path.substring(1)).getCanonicalFile();
        }

        File newDirectory = new File(path);

        if (!newDirectory.isAbsolute()) {
            newDirectory = new File(currentDirectory, path);
        }

        return newDirectory.getCanonicalFile();
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapCompletedJobs(null);
            System.out.print("$ ");

            String input = sc.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            List<Token> parsedTokens = parseInput(input);
            ParsedLine parsedLine = handleRedirection(parsedTokens, currentDirectory);

            List<String> tokens = parsedLine.tokens;

            File stdoutRedirectFile = parsedLine.stdoutRedirectFile;
            File stderrRedirectFile = parsedLine.stderrRedirectFile;

            boolean stdoutAppend = parsedLine.stdoutAppend;
            boolean stderrAppend = parsedLine.stderrAppend;
            boolean background = parsedLine.background;

            if (tokens.isEmpty()) {
                continue;
            }

            prepareRedirectFile(stdoutRedirectFile, stdoutAppend);
            prepareRedirectFile(stderrRedirectFile, stderrAppend);

            if (findPipeIndex(tokens) != -1) {
                runPipeline(
                        tokens,
                        currentDirectory,
                        stdoutRedirectFile,
                        stderrRedirectFile,
                        stdoutAppend
                );
                continue;
            }

            String command = tokens.get(0);

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                List<String> echoArgs = new ArrayList<>();

                for (int i = 1; i < tokens.size(); i++) {
                    echoArgs.add(tokens.get(i));
                }

                printStdout(String.join(" ", echoArgs), stdoutRedirectFile);
            }

            else if (command.equals("type")) {
                if (tokens.size() < 2) {
                    continue;
                }

                String argument = tokens.get(1);

                if (isBuiltin(argument)) {
                    printStdout(argument + " is a shell builtin", stdoutRedirectFile);
                } else {
                    String executablePath = findExecutable(argument);

                    if (executablePath != null) {
                        printStdout(argument + " is " + executablePath, stdoutRedirectFile);
                    } else {
                        printStdout(argument + ": not found", stdoutRedirectFile);
                    }
                }
            }

            else if (command.equals("pwd")) {
                printStdout(currentDirectory.getAbsolutePath(), stdoutRedirectFile);
            }

            else if (command.equals("cd")) {
                String path;

                if (tokens.size() < 2) {
                    path = "~";
                } else {
                    path = tokens.get(1);
                }

                File newDirectory = resolveCdPath(path, currentDirectory);

                if (newDirectory.exists() && newDirectory.isDirectory()) {
                    currentDirectory = newDirectory;
                } else {
                    printStderr(
                            "cd: " + path + ": No such file or directory",
                            stderrRedirectFile
                    );
                }
            }

            else if (command.equals("jobs")) {
                printJobs(stdoutRedirectFile);
            }

            else {
                runExternalProgram(
                        tokens,
                        currentDirectory,
                        stdoutRedirectFile,
                        stderrRedirectFile,
                        stdoutAppend,
                        stderrAppend,
                        background
                );
            }
        }

        sc.close();
    }
}
