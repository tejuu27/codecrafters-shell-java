import java.io.File;
import java.util.*;

public class Main {
    private static final List<Job> backgroundJobs = new ArrayList<>();

    private static class Job {
        int number;
        Process process;
        String command;

        Job(int number, Process process, String command) {
            this.number = number;
            this.process = process;
            this.command = command;
        }
    }

    private static int nextJobNumber() {
        if (backgroundJobs.isEmpty()) {
            return 1;
        }
        return backgroundJobs.stream()
                .mapToInt(j -> j.number)
                .max()
                .getAsInt() + 1;
    }

    private static void reapJobs() {
        List<Job> toRemove = new ArrayList<>();
        int last = backgroundJobs.size() - 1;

        for (int i = 0; i < backgroundJobs.size(); i++) {
            Job job = backgroundJobs.get(i);
            if (!job.process.isAlive()) {
                char marker = (i == last) ? '+' : (i == last - 1) ? '-' : ' ';
                System.out.printf("[%d]%c  %-24s%s%n", job.number, marker, "Done", job.command);
                toRemove.add(job);
            }
        }

        backgroundJobs.removeAll(toRemove);
    }

    private static List<String> parseInput(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }

            if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }

            if (ch == '\\') {

                if (!inSingleQuote && !inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    }
                    continue;
                }

                if (inSingleQuote) {
                    current.append('\\');
                    continue;
                }

                if (inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append('\\');
                        }
                    } else {
                        current.append('\\');
                    }
                    continue;
                }
            }

            if (Character.isWhitespace(ch) && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private static List<List<String>> splitOnPipe(List<String> parts) {
        List<List<String>> segments = new ArrayList<>();
        List<String> current = new ArrayList<>();

        for (String token : parts) {
            if (token.equals("|")) {
                if (!current.isEmpty()) {
                    segments.add(current);
                    current = new ArrayList<>();
                }
            } else {
                current.add(token);
            }
        }
        if (!current.isEmpty()) {
            segments.add(current);
        }
        return segments;
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("pwd") || cmd.equals("cd")
                || cmd.equals("type") || cmd.equals("exit") || cmd.equals("jobs");
    }

    private static void runBuiltinToStream(List<String> seg, java.io.PrintStream out, String cwd) {
        String cmd = seg.get(0);

        if (cmd.equals("echo")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < seg.size(); i++) {
                if (i > 1)
                    sb.append(" ");
                sb.append(seg.get(i));
            }
            out.println(sb);

        } else if (cmd.equals("pwd")) {
            out.println(cwd);

        } else if (cmd.equals("type")) {
            if (seg.size() < 2)
                return;
            String name = seg.get(1);
            if (isBuiltin(name)) {
                out.println(name + " is a shell builtin");
            } else {
                String pathEnv = System.getenv("PATH");
                if (pathEnv == null)
                    pathEnv = "";
                boolean found = false;
                for (String dir : pathEnv.split(File.pathSeparator)) {
                    File file = new File(dir, name);
                    if (file.exists() && file.canExecute()) {
                        out.println(name + " is " + file.getAbsolutePath());
                        found = true;
                        break;
                    }
                }
                if (!found)
                    out.println(name + ": not found");
            }
        }
    }

    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);
        String cwd = System.getProperty("user.dir");

        while (true) {
            reapJobs();
            System.out.print("$ ");

            String input = sc.nextLine().trim();
            if (input.isEmpty())
                continue;

            List<String> parts = parseInput(input);

            if (parts.isEmpty()) {
                continue;
            }

            boolean background = false;
            if (parts.get(parts.size() - 1).equals("&")) {
                background = true;
                parts.remove(parts.size() - 1);
            }

            if (parts.isEmpty()) {
                continue;
            }

            String redirectFile = null;
            String errorRedirectFile = null;
            boolean appendOutput = false;
            boolean appendError = false;

            for (int i = 0; i < parts.size(); i++) {

                if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
                    redirectFile = parts.get(i + 1);
                    appendOutput = false;

                    parts.remove(i + 1);
                    parts.remove(i);

                    break;
                }

                if (parts.get(i).equals(">>") || parts.get(i).equals("1>>")) {
                    redirectFile = parts.get(i + 1);
                    appendOutput = true;

                    parts.remove(i + 1);
                    parts.remove(i);

                    break;
                }

                if (parts.get(i).equals("2>")) {
                    errorRedirectFile = parts.get(i + 1);
                    appendError = false;

                    parts.remove(i + 1);
                    parts.remove(i);

                    break;
                }

                if (parts.get(i).equals("2>>")) {
                    errorRedirectFile = parts.get(i + 1);
                    appendError = true;

                    parts.remove(i + 1);
                    parts.remove(i);

                    break;
                }
            }
            List<List<String>> pipelineSegments = splitOnPipe(parts);

            if (pipelineSegments.size() > 1) {
                boolean hasBuiltin = pipelineSegments.stream()
                        .anyMatch(seg -> isBuiltin(seg.get(0)));

                if (!hasBuiltin) {
                    // All external — use OS-level startPipeline
                    List<ProcessBuilder> builders = new ArrayList<>();
                    for (int s = 0; s < pipelineSegments.size(); s++) {
                        List<String> segment = pipelineSegments.get(s);
                        boolean isFirst = (s == 0);
                        boolean isLast = (s == pipelineSegments.size() - 1);

                        ProcessBuilder pb = new ProcessBuilder(segment);
                        pb.directory(new File(cwd));
                        pb.redirectInput(isFirst ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                        pb.redirectOutput(!isLast ? ProcessBuilder.Redirect.PIPE
                                : (redirectFile != null
                                        ? (appendOutput
                                                ? ProcessBuilder.Redirect.appendTo(new File(redirectFile))
                                                : ProcessBuilder.Redirect.to(new File(redirectFile)))
                                        : ProcessBuilder.Redirect.INHERIT));
                        pb.redirectError(errorRedirectFile != null
                                ? (appendError
                                        ? ProcessBuilder.Redirect.appendTo(new File(errorRedirectFile))
                                        : ProcessBuilder.Redirect.to(new File(errorRedirectFile)))
                                : ProcessBuilder.Redirect.INHERIT);
                        builders.add(pb);
                    }
                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    processes.get(processes.size() - 1).waitFor();
                    for (int i = 0; i < processes.size() - 1; i++) {
                        if (processes.get(i).isAlive())
                            processes.get(i).destroyForcibly();
                        processes.get(i).waitFor();
                    }

                } else {
                    // Has builtins — manual thread approach
                    int n = pipelineSegments.size();
                    java.io.PipedInputStream[] readers = new java.io.PipedInputStream[n - 1];
                    java.io.PipedOutputStream[] writers = new java.io.PipedOutputStream[n - 1];
                    for (int i = 0; i < n - 1; i++) {
                        readers[i] = new java.io.PipedInputStream(65536);
                        writers[i] = new java.io.PipedOutputStream(readers[i]);
                    }

                    List<Thread> threads = new ArrayList<>();
                    List<Process> processes = new ArrayList<>();
                    final String finalCwd = cwd;

                    for (int s = 0; s < n; s++) {
                        List<String> seg = pipelineSegments.get(s);
                        boolean isFirst = (s == 0);
                        boolean isLast = (s == n - 1);
                        String segCmd = seg.get(0);

                        if (isBuiltin(segCmd)) {
                            final int fs = s;
                            final List<String> fseg = seg;
                            Thread t = new Thread(() -> {
                                try {
                                    java.io.OutputStream fout = isLast ? System.out : writers[fs];
                                    java.io.PrintStream ps = new java.io.PrintStream(fout);
                                    runBuiltinToStream(fseg, ps, finalCwd);
                                    ps.flush();
                                    if (!isLast)
                                        writers[fs].close();
                                } catch (Exception e) {
                                    /* ignore */ }
                            });
                            threads.add(t);
                            t.start();

                        } else {
                            ProcessBuilder pb = new ProcessBuilder(seg);
                            pb.directory(new File(cwd));
                            pb.redirectInput(isFirst ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                            pb.redirectOutput(!isLast ? ProcessBuilder.Redirect.PIPE
                                    : (redirectFile != null
                                            ? (appendOutput
                                                    ? ProcessBuilder.Redirect.appendTo(new File(redirectFile))
                                                    : ProcessBuilder.Redirect.to(new File(redirectFile)))
                                            : ProcessBuilder.Redirect.INHERIT));
                            pb.redirectError(errorRedirectFile != null
                                    ? (appendError
                                            ? ProcessBuilder.Redirect.appendTo(new File(errorRedirectFile))
                                            : ProcessBuilder.Redirect.to(new File(errorRedirectFile)))
                                    : ProcessBuilder.Redirect.INHERIT);

                            Process p = pb.start();
                            processes.add(p);

                            if (!isFirst) {
                                final java.io.InputStream src = readers[s - 1];
                                final java.io.OutputStream dst = p.getOutputStream();
                                Thread feeder = new Thread(() -> {
                                    try {
                                        src.transferTo(dst);
                                        dst.close();
                                    } catch (Exception e) {
                                        /* ignore */ }
                                });
                                feeder.setDaemon(true);
                                feeder.start();
                            }
                            if (!isLast) {
                                final java.io.InputStream src = p.getInputStream();
                                final java.io.OutputStream dst = writers[s];
                                Thread feeder = new Thread(() -> {
                                    try {
                                        src.transferTo(dst);
                                        dst.close();
                                    } catch (Exception e) {
                                        /* ignore */ }
                                });
                                feeder.setDaemon(true);
                                feeder.start();
                            }
                        }
                    }

                    for (Thread t : threads)
                        t.join();
                    if (!processes.isEmpty()) {
                        processes.get(processes.size() - 1).waitFor();
                        for (int i = 0; i < processes.size() - 1; i++) {
                            if (processes.get(i).isAlive())
                                processes.get(i).destroyForcibly();
                            processes.get(i).waitFor();
                        }
                    }
                }
                continue;
            }

            String cmd = parts.get(0);

            if (cmd.equals("exit")) {
                break;
            }

            if (cmd.equals("echo")) {

                StringBuilder output = new StringBuilder();

                for (int i = 1; i < parts.size(); i++) {
                    output.append(parts.get(i));

                    if (i < parts.size() - 1) {
                        output.append(" ");
                    }
                }

                if (redirectFile != null) {
                    if (appendOutput) {
                        java.nio.file.Files.writeString(
                                java.nio.file.Path.of(redirectFile),
                                output.toString() + "\n",
                                java.nio.file.StandardOpenOption.CREATE,
                                java.nio.file.StandardOpenOption.APPEND);
                    } else {
                        java.nio.file.Files.writeString(
                                java.nio.file.Path.of(redirectFile),
                                output.toString() + "\n");
                    }
                } else {
                    System.out.println(output);
                }

                if (errorRedirectFile != null) {
                    new File(errorRedirectFile).createNewFile();
                }
                continue;
            }

            if (cmd.equals("pwd")) {
                System.out.println(cwd);
                continue;
            }

            if (cmd.equals("cd")) {
                if (parts.size() < 2)
                    continue;

                String target = parts.get(1);

                if (target.equals("~")) {
                    target = System.getenv("HOME");
                }

                File dir;

                if (target.startsWith("/")) {
                    dir = new File(target);
                } else {
                    dir = new File(cwd, target);
                }

                if (dir.exists() && dir.isDirectory()) {
                    cwd = dir.getCanonicalPath();
                } else {
                    System.out.println("cd: " + parts.get(1) + ": No such file or directory");
                }

                continue;
            }
            if (cmd.equals("jobs")) {
                int last = backgroundJobs.size() - 1;
                List<Job> toRemove = new ArrayList<>();

                for (int i = 0; i < backgroundJobs.size(); i++) {
                    Job job = backgroundJobs.get(i);
                    char marker = (i == last) ? '+' : (i == last - 1) ? '-' : ' ';

                    if (!job.process.isAlive()) {
                        System.out.printf("[%d]%c  %-24s%s%n", job.number, marker, "Done", job.command);
                        toRemove.add(job);
                    } else {
                        System.out.printf("[%d]%c  %-24s%s &%n", job.number, marker, "Running", job.command);
                    }
                }

                backgroundJobs.removeAll(toRemove);
                continue;
            }
            if (cmd.equals("type")) {
                if (parts.size() < 2)
                    continue;

                String name = parts.get(1);

                if (name.equals("echo") || name.equals("exit") || name.equals("type")
                        || name.equals("pwd") || name.equals("cd") || name.equals("jobs")) {
                    System.out.println(name + " is a shell builtin");
                    continue;
                }

                String pathEnv = System.getenv("PATH");
                if (pathEnv == null)
                    pathEnv = "";

                String[] paths = pathEnv.split(File.pathSeparator);

                boolean found = false;

                for (String dir : paths) {
                    File file = new File(dir, name);
                    if (file.exists() && file.canExecute()) {
                        System.out.println(name + " is " + file.getAbsolutePath());
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    System.out.println(name + ": not found");
                }
                continue;
            }

            String pathEnv = System.getenv("PATH");
            if (pathEnv == null)
                pathEnv = "";

            String[] paths = pathEnv.split(File.pathSeparator);

            String executablePath = null;

            for (String dir : paths) {
                File file = new File(dir, cmd);
                if (file.exists() && file.canExecute()) {
                    executablePath = file.getAbsolutePath();
                    break;
                }
            }

            if (executablePath != null) {

                List<String> command = new ArrayList<>();
                command.add(cmd);

                for (int i = 1; i < parts.size(); i++) {
                    command.add(parts.get(i));
                }

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(new File(cwd));

                pb.redirectOutput(redirectFile != null
                        ? (appendOutput
                                ? ProcessBuilder.Redirect.appendTo(new File(redirectFile))
                                : ProcessBuilder.Redirect.to(new File(redirectFile)))
                        : ProcessBuilder.Redirect.INHERIT);

                pb.redirectError(errorRedirectFile != null
                        ? (appendError
                                ? ProcessBuilder.Redirect.appendTo(new File(errorRedirectFile))
                                : ProcessBuilder.Redirect.to(new File(errorRedirectFile)))
                        : ProcessBuilder.Redirect.INHERIT);

                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                Process process = pb.start();

                if (background) {
                    int jobNumber = nextJobNumber();
                    backgroundJobs.add(new Job(jobNumber, process, String.join(" ", command)));
                    System.out.println("[" + jobNumber + "] " + process.pid());
                } else {
                    process.waitFor();
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}