import java.io.File;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);
        String cwd = System.getProperty("user.dir");

        while (true) {
            System.out.print("$ ");

            String input = sc.nextLine().trim();
            if (input.isEmpty()) continue;

            String[] parts = input.split("\\s+");
            String cmd = parts[0];

            if (cmd.equals("exit")) {
                break;
            }

            if (cmd.equals("echo")) {
                for (int i = 1; i < parts.length; i++) {
                    System.out.print(parts[i]);
                    if (i < parts.length - 1) System.out.print(" ");
                }
                System.out.println();
                continue;
            }

            if (cmd.equals("pwd")) {
                System.out.println(cwd);
                continue;
            }

            if (cmd.equals("cd")) {
                if (parts.length < 2) continue;

                String target = parts[1];
                File dir = target.startsWith("/")
                        ? new File(target)
                        : new File(cwd, target);

                if (dir.exists() && dir.isDirectory()) {
                    cwd = dir.getCanonicalPath();
                } else {
                    System.out.println("cd: " + target + ": No such file or directory");
                }
                continue;
            }

            if (cmd.equals("type")) {
                if (parts.length < 2) continue;

                String name = parts[1];

                if (name.equals("echo") || name.equals("exit") || name.equals("type")
                        || name.equals("pwd") || name.equals("cd")) {
                    System.out.println(name + " is a shell builtin");
                    continue;
                }

                String pathEnv = System.getenv("PATH");
                if (pathEnv == null) pathEnv = "";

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
            if (pathEnv == null) pathEnv = "";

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
                command.add(executablePath);

                for (int i = 1; i < parts.length; i++) {
                    command.add(parts[i]);
                }

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(new File(cwd));
                pb.inheritIO();

                Process process = pb.start();
                process.waitFor();

            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}