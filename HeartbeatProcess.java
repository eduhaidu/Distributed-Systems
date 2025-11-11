import java.io.*;
import java.net.*;
public class HeartbeatProcess {
    
    private int portCurent; // Portul pe care ruleaza procesul
    private int portUrmator; // Portul procesului spre care se va trimite heartbeat-ul
    private static final int HEARTBEAT_INTERVAL = 5000; // Intervalul de timp intre heartbeat-uri in milisecunde

    public HeartbeatProcess(int portCurent, int portUrmator) {
        this.portCurent = portCurent;
        this.portUrmator = portUrmator;
    }

    public void start() {
        new Thread(this::runServer).start();
        new Thread(this::sendHeartbeats).start();
    }

    private void runServer() {
        try (ServerSocket serverSocket = new ServerSocket(portCurent)) {
            System.out.println("Heartbeat process running on port: " + portCurent);

            while (true) {
                try (Socket clientSocket = serverSocket.accept();
                     BufferedReader input = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()))) {

                    String message;
                    while ((message = input.readLine()) != null) {
                        System.out.println("Received heartbeat: " + message);
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            System.exit(1);}
        }

    private void sendHeartbeats() {
        try {
            while (true) {
                Thread.sleep(HEARTBEAT_INTERVAL);
                sendHeartbeat();
            }
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    private void sendHeartbeat() {
        try (Socket socket = new Socket("localhost", portUrmator);
             PrintWriter output = new PrintWriter(socket.getOutputStream(), true)) {
            output.println("Heartbeat from port: " + portCurent);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void main(String[] args) {
        if (args.length != 2) {
            System.out.println("Usage: java HeartbeatProcess <portCurent> <portUrmator>");
            return;
        }

        int portCurent = Integer.parseInt(args[0]);
        int portUrmator = Integer.parseInt(args[1]);

        HeartbeatProcess heartbeatProcess = new HeartbeatProcess(portCurent, portUrmator);
        heartbeatProcess.start();
    }
    

}