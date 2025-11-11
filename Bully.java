import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class Bully {
    public int id;
    public String host;
    public int port;
    public boolean isCoordinator;
    public int coordinatorId; // ID-ul coordonatorului curent
    public List<ProcessInfo> processes;
    private volatile CountDownLatch okLatch; // Reține răspunsurile OK
    private static final int ELECTION_TIMEOUT_MS = 3000; // 3 seconds timeout

    public Bully(int id, String host, int port, List<ProcessInfo> processes) {
        this.id = id;
        this.host = host;
        this.port = port;
        this.isCoordinator = false;
        this.coordinatorId = -1; // -1 inseamnă că nu există încă un coordonator
        this.processes = processes;
    }

    public void start() {
        new Thread(new Server(this)).start();
        try {
            Thread.sleep(2000); // Asteaptă serverul să pornească
        } catch (InterruptedException e) {
            e.printStackTrace();
}

    }
    public void initiateElection() {
        System.out.println("Process " + id + " is initiating an election.");
        
        // Numără câte procese superioare există
        int higherProcessCount = 0;
        for (ProcessInfo process : processes) {
            if (process.id > this.id) {
                higherProcessCount++;
            }
        }

        if (higherProcessCount == 0) {
            // Dacă nu există procese superioare, devine imediat coordonator
            becomeCoordinator();
            return;
        }
        
        // Initializearea latch-ului pentru a aștepta răspunsurile OK de la procesele superioare
        okLatch = new CountDownLatch(higherProcessCount);
        
        // Send ELECTION to all higher processes
        for (ProcessInfo process : processes) {
            if (process.id > this.id) {
                sendMessage(process.host, process.port, "ELECTION");
            }
        }
        
        // Asteapta răspunsurile OK cu timeout
        try {
            boolean receivedOK = okLatch.await(ELECTION_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            
            if (!receivedOK) {
                // Nu a primit OK de la niciun proces superior, devine coordonator
                System.out.println("Process " + id + " timeout waiting for higher processes. Becoming coordinator.");
                becomeCoordinator();
            } else {
                // A primit OK, așteaptă ca un proces superior să devină coordonator
                System.out.println("Process " + id + " received OK, waiting for higher process to become coordinator.");
            }
        } catch (InterruptedException e) {
            System.err.println("Election interrupted for Process " + id);
            Thread.currentThread().interrupt();
        }
    }

    public void becomeCoordinator() {
        this.isCoordinator = true;
        this.coordinatorId = this.id; // Setează propriul ID ca fiind cel al coordonatorului
        System.out.println("Process " + id + " has become the coordinator.");
        for (ProcessInfo process : processes) {
            if (process.id != this.id) {
                sendMessage(process.host, process.port, "COORDINATOR");
            }
        }
    }
    
    // Metodă pentru a număra latch-ul OK (apelată când se primește mesajul OK)
    public void receivedOK() {
        if (okLatch != null) {
            okLatch.countDown();
        }
    }

    public void sendMessage(String host, int port, String message) {
        try (Socket socket = new Socket(host, port);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {
            // Trimite mesajul în formatul "MESSAGE_TYPE:SENDER_ID"
            out.println(message + ":" + this.id);
        } catch (IOException e) {
            System.out.println("Failed to send message to " + host + ":" + port);
        }
    }

    public static void main(String[] args) {
        if (args.length < 4 || args.length % 3 != 1) {
            System.out.println("Usage: java Bully <id> <host> <port> [<id> <host> <port>]...");
            return;
        }

        int id = Integer.parseInt(args[0]);
        String host = args[1];
        int port = Integer.parseInt(args[2]);
        List<ProcessInfo> processes = new ArrayList<>();

        for (int i = 3; i < args.length; i += 3) {
            int pId = Integer.parseInt(args[i]);
            String pHost = args[i + 1];
            int pPort = Integer.parseInt(args[i + 2]);
            processes.add(new ProcessInfo(pId, pHost, pPort));
        }

        Bully bully = new Bully(id, host, port, processes);
        bully.start();

        // Simulatează inițierea unei alegeri după o întârziere
        try {
            Thread.sleep(5000); // Așteaptă înainte de a începe alegerile
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        bully.initiateElection();
    }}
class ProcessInfo {
    public int id;
    public String host;
    public int port;

    public ProcessInfo(int id, String host, int port) {
        this.id = id;
        this.host = host;
        this.port = port;
    }
}
class Server implements Runnable {
    private Bully bully;

    public Server(Bully bully) {
        this.bully = bully;
    }

    @Override
    public void run() {
        try (ServerSocket serverSocket = new ServerSocket(bully.port)) {
            System.out.println("Process " + bully.id + " listening on port " + bully.port);
            while (true) {
                Socket clientSocket = serverSocket.accept();
                new Thread(new ClientHandler(clientSocket, bully)).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
class ClientHandler implements Runnable {
    private Socket socket;
    private Bully bully;
    public ClientHandler(Socket socket, Bully bully) {
        this.socket = socket;
        this.bully = bully;
    }

    @Override
    public void run() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {
            String message;
            while ((message = in.readLine()) != null) {
                handleMessage(message);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void handleMessage(String message) {
        // Message format: "MESSAGE_TYPE:SENDER_ID"
        String[] parts = message.split(":");
        if (parts.length < 2) {
            System.out.println("Invalid message format: " + message);
            return;
        }
        
        String messageType = parts[0];
        int senderId = Integer.parseInt(parts[1]);
        
        switch (messageType) {
            case "ELECTION":
                System.out.println("Process " + bully.id + " received ELECTION from Process " + senderId);
                // Trimite OK înapoi expeditorului
                ProcessInfo sender = findProcessById(senderId);
                if (sender != null) {
                    bully.sendMessage(sender.host, sender.port, "OK");
                }
                // Inițiază propria alegere
                bully.initiateElection();
                break;
                
            case "OK":
                System.out.println("Process " + bully.id + " received OK from Process " + senderId);
                // Numără răspunsul OK
                bully.receivedOK();
                break;
                
            case "COORDINATOR":
                // Setează coordonatorul la ID-ul expeditorului
                System.out.println("Process " + bully.id + " received COORDINATOR from Process " + senderId);
                bully.isCoordinator = false;
                bully.coordinatorId = senderId;
                System.out.println("Process " + bully.id + " accepted Process " + senderId + " as coordinator.");
                break;
                
            default:
                System.out.println("Unknown message: " + message);
        }
    }
    
    // Găsește un proces după ID
    private ProcessInfo findProcessById(int id) {
        for (ProcessInfo p : bully.processes) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }
}