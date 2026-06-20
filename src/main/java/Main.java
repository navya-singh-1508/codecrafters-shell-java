import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();
            
            // Check for exit FIRST
            if (input.equals("exit 0")) {
                System.exit(0);
            } else if (input.equals("exit")) { // Also handle bare 'exit'
                System.exit(0);
            } 
            // Then check for echo
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } 
            // Finally, handle unknowns
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}