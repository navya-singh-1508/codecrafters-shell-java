import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();
            
            if (input.equals("exit 0") || input.equals("exit")) {
                System.exit(0);
            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else if (input.startsWith("type ")) {
                String cmdToFind = input.substring(5);
                if (cmdToFind.equals("echo") || cmdToFind.equals("exit") || cmdToFind.equals("type")) {
                    System.out.println(cmdToFind + " is a shell builtin");
                } else {
                    System.out.println(cmdToFind + ": not found");
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}