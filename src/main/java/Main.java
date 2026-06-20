import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            
            // Logic to handle commands
            if (input.equals("exit 0")) {
                System.exit(0);
            } else if (input.startsWith("echo ")) {
                // We will handle 'echo' later, for now just print the rest
                System.out.println(input.substring(5));
            } else {
                // If it's not a recognized command, print the "command not found" message
                System.out.println(input + ": command not found");
            }
        }
    }
}