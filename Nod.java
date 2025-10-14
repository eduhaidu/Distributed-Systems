
import java.io.*;
import java.net.*;
import java.util.Scanner;

public class Nod {

    public static int portCurent; //Portul pe care ruleaza procesul
    public static int PortUrmator; //Portul procesului spre care se va trimite mesajul

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        System.out.println("Introduceti portul pe care sa ruleze procesul: ");
        portCurent = Integer.parseInt(scanner.nextLine());
        System.out.println("Introduceti portul urmatorului proces: ");
        PortUrmator = Integer.parseInt(scanner.nextLine());

        //Procesul va rula pe un nou fir de executie
        new Thread(() -> runServer(portCurent, PortUrmator)).start();

        // Thread pentru citirea input-ului de la consola
        new Thread(() -> readConsoleInput()).start();
    }

    public static void runServer(int portCurent, int portUrmator) {
        try (ServerSocket serverSocket = new ServerSocket(portCurent)) { //Socketul pe care procesul va primi mesaje
            System.out.println("Procesul ruleaza pe portul: " + portCurent);

            Socket socket = serverSocket.accept(); //Socketul prin care se vor trimite mesaje catre urmatorul proces
            System.out.println("Un alt proces s-a conectat!");

            BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream())); //Se preia mesajul text primit de la procesul anterior

            String mesaj;
            while ((mesaj = input.readLine()) != null) { //Ruleaza cat timp se primesc mesaje
                System.out.println("Am primit mesajul: " + mesaj);

                // Verifica daca mesajul a revenit la originea sa
                if (mesaj.contains("[origin:" + portCurent + "]")) {
                    System.out.println("Mesajul a completat inelul si a revenit la origine!");
                } else {
                    //Mesajul se trimite mai departe catre urmatorul proces
                    try (Socket next = new Socket("193.231.17.46", portUrmator)) {
                        PrintWriter output = new PrintWriter(next.getOutputStream(), true);
                        output.println(mesaj);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void readConsoleInput() {
        Scanner scanner = new Scanner(System.in);
        System.out.println("Tastati mesaje pentru a le trimite prin inel (sau 'exit' pentru a iesi):");

        String input;
        while (!(input = scanner.nextLine()).equals("exit")) {
            if (!input.trim().isEmpty()) {
                sendMessage(input + " [origin:" + portCurent + "]");
            }
        }
        System.exit(0);
    }

    public static void sendMessage(String mesaj) {
        try (Socket socket = new Socket("localhost", PortUrmator)) {
            PrintWriter output = new PrintWriter(socket.getOutputStream(), true);
            output.println(mesaj);
            System.out.println("Mesaj trimis: " + mesaj);
        } catch (Exception e) {
            System.out.println("Eroare la trimiterea mesajului: " + e.getMessage());
        }
    }
}
