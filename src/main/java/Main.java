import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();
            
            // Check if the command starts with "exit"
            if (input.startsWith("exit")) {
                System.exit(0);
            } else if (input.isEmpty()) {
                continue; // Do nothing if the user just pressed enter
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}