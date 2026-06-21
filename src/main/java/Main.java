import java.io.File;
import java.util.Scanner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

public class Main {

    private static File currentDirectory = new File(System.getProperty("user.dir"));

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            String[] tokens = parseCommand(input);
            List<String> commandList = new ArrayList<>();

            File stdoutFile = null;
            File stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;

            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].equals(">") || tokens[i].equals("1>")) {
                    if (i + 1 < tokens.length) {
                        stdoutFile = new File(tokens[i + 1]);
                        appendStdout = false;
                        i++;
                    }
                } else if (tokens[i].equals(">>") || tokens[i].equals("1>>")) {
                    if (i + 1 < tokens.length) {
                        stdoutFile = new File(tokens[i + 1]);
                        appendStdout = true;
                        i++;
                    }
                } else if (tokens[i].equals("2>")) {
                    if (i + 1 < tokens.length) {
                        stderrFile = new File(tokens[i + 1]);
                        appendStderr = false;
                        i++;
                    }
                } else if (tokens[i].equals("2>>")) {
                    if (i + 1 < tokens.length) {
                        stderrFile = new File(tokens[i + 1]);
                        appendStderr = true;
                        i++;
                    }
                } else {
                    commandList.add(tokens[i]);
                }
            }

            if (commandList.isEmpty()) {
                continue;
            }

            String command = commandList.get(0);
            String[] cmdArgs = commandList.subList(1, commandList.size()).toArray(new String[0]);

            if (command.equals("exit")) {
                System.exit(0);

            } else if (command.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());

            } else if (command.equals("cd")) {
                handleCd(cmdArgs);

            } else if (command.equals("echo")) {
                String output = String.join(" ", cmdArgs);

                if (stderrFile != null) {
                    try {
                        if (!stderrFile.isAbsolute()) {
                            stderrFile = new File(currentDirectory, stderrFile.getPath());
                        }
                        
                        if (appendStderr) {
                            if (!stderrFile.exists()) {
                                Files.write(stderrFile.toPath(), new byte[0], StandardOpenOption.CREATE);
                            }
                        } else {
                            Files.write(stderrFile.toPath(), new byte[0]);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                if (stdoutFile != null) {
                    try {
                        if (!stdoutFile.isAbsolute()) {
                            stdoutFile = new File(currentDirectory, stdoutFile.getPath());
                        }

                        if (appendStdout) {
                            Files.write(
                                    stdoutFile.toPath(),
                                    (output + System.lineSeparator()).getBytes(),
                                    StandardOpenOption.CREATE,
                                    StandardOpenOption.APPEND
                            );
                        } else {
                            Files.write(
                                    stdoutFile.toPath(),
                                    (output + System.lineSeparator()).getBytes()
                            );
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                } else {
                    System.out.println(output);
                }

            } else if (command.equals("type")) {
                handleType(cmdArgs);

            } else {
                String exePath = findExecutable(command);

                if (exePath != null) {
                    try {
                        List<String> fullCmd = new ArrayList<>();
                        fullCmd.add(command);
                        fullCmd.addAll(Arrays.asList(cmdArgs));

                        ProcessBuilder pb = new ProcessBuilder(fullCmd);
                        pb.directory(currentDirectory);

                        if (stdoutFile != null) {
                            if (!stdoutFile.isAbsolute()) {
                                stdoutFile = new File(currentDirectory, stdoutFile.getPath());
                            }
                            if (appendStdout) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutFile));
                            } else {
                                pb.redirectOutput(stdoutFile);
                            }
                        }

                        if (stderrFile != null) {
                            if (!stderrFile.isAbsolute()) {
                                stderrFile = new File(currentDirectory, stderrFile.getPath());
                            }
                            if (appendStderr) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(stderrFile));
                            } else {
                                pb.redirectError(stderrFile);
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (stdoutFile == null) {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        Process process = pb.start();
                        process.waitFor();

                    } catch (Exception e) {
                        System.out.println(command + ": command not found");
                    }
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }

    private static void handleCd(String[] args) {
        if (args.length == 0) {
            return;
        }

        File target;

        if (args[0].equals("~")) {
            target = new File(System.getenv("HOME"));
        } else if (new File(args[0]).isAbsolute()) {
            target = new File(args[0]);
        } else {
            target = new File(currentDirectory, args[0]);
        }

        try {
            target = target.getCanonicalFile();

            if (target.exists() && target.isDirectory()) {
                currentDirectory = target;
            } else {
                System.out.println("cd: " + args[0] + ": No such file or directory");
            }
        } catch (Exception e) {
            System.out.println("cd: " + args[0] + ": No such file or directory");
        }
    }

    private static void handleType(String[] args) {
        if (args.length == 0) {
            return;
        }

        String cmd = args[0];

        if (Arrays.asList("echo", "exit", "type", "pwd", "cd").contains(cmd)) {
            System.out.println(cmd + " is a shell builtin");
        } else {
            String path = findExecutable(cmd);
            if (path != null) {
                System.out.println(cmd + " is " + path);
            } else {
                System.out.println(cmd + ": not found");
            }
        }
    }

    private static String findExecutable(String cmd) {
        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            File file = new File(dir, cmd);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    private static String[] parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
            } else if (inDoubleQuote) {
                if (c == '\\' && i + 1 < input.length()) {
                    char next = input.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }
                }
                if (c == '"') {
                    inDoubleQuote = false;
                } else {
                    current.append(c);
                }
            } else if (c == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            } else if (c == '\'') {
                inSingleQuote = true;
            } else if (c == '"') {
                inDoubleQuote = true;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                String sub = input.substring(i);
                
                if (sub.startsWith("1>>") || sub.startsWith("2>>")) {
                    if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
                    tokens.add(sub.substring(0, 3));
                    i += 2; 
                } else if (sub.startsWith(">>")) {
                    if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
                    tokens.add(">>");
                    i += 1;
                } else if (sub.startsWith("1>") || sub.startsWith("2>")) {
                    if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
                    tokens.add(sub.substring(0, 2));
                    i += 1; 
                } else if (sub.startsWith(">")) {
                    if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
                    tokens.add(">");
                } else {
                    current.append(c);
                }
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }
}