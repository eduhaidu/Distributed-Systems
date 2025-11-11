import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * Nod student pentru sistemul distribuit
 * Implementare completa: Registru + P2P + Algoritm Bully
 */
public class StudentNode {
    private String serverIp;
    private int serverPort;
    private String nodeId;
    private int nodePort;
    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("HH:mm:ss");
    private volatile boolean running = true;
    
    // P2P - informatii despre alte noduri
    private static class PeerInfo {
        String id;
        String ip;
        int port;
        long lastHeartbeat;
        
        PeerInfo(String id, String ip, int port) {
            this.id = id;
            this.ip = ip;
            this.port = port;
            this.lastHeartbeat = System.currentTimeMillis();
        }
    }
    
    private final Map<String, PeerInfo> peers = new ConcurrentHashMap<>();
    private String currentLeader = null;
    private volatile boolean electionInProgress = false;
    private final Set<String> okResponses = ConcurrentHashMap.newKeySet();
    
    private static final int HEARTBEAT_INTERVAL = 3000; // 3 secunde
    private static final int HEARTBEAT_TIMEOUT = 10000; // 10 secunde
    private static final int ELECTION_TIMEOUT = 5000; // 5 secunde
    
    public StudentNode(String serverIp, int serverPort, String nodeId, int nodePort) {
        this.serverIp = serverIp;
        this.serverPort = serverPort;
        this.nodeId = nodeId;
        this.nodePort = nodePort;
    }
    
    private void log(String message) {
        String timestamp = dateFormat.format(new Date());
        System.out.println("[" + timestamp + "] [Node-" + nodeId + "] " + message);
    }
    
    public void start() {
        try {
            // Porneste serverul P2P pentru a primi conexiuni de la alte noduri
            startP2PServer();
            
            // Conectare la serverul de registru
            log("Conectare la serverul de registru " + serverIp + ":" + serverPort);
            socket = new Socket(serverIp, serverPort);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);
            
            log("Conexiune stabilita!");
            
            // Inregistrare cu ID-ul ales
            log("Trimit REGISTER cu ID=" + nodeId + ", Port=" + nodePort);
            out.println("REGISTER " + nodeId + " " + nodePort);
            
            // Porneste thread pentru citirea mesajelor de la server
            Thread readerThread = new Thread(this::readServerMessages);
            readerThread.start();
            
            // Porneste thread pentru monitorizarea heartbeat-urilor
            Thread heartbeatMonitor = new Thread(this::monitorHeartbeats);
            heartbeatMonitor.setDaemon(true);
            heartbeatMonitor.start();
            
            // Comenzi de la utilizator
            handleUserInput();
            
        } catch (IOException e) {
            log("Eroare la conectare: " + e.getMessage());
            System.exit(1);
        }
    }
    
    private void readServerMessages() {
        try {
            String message;
            while (running && (message = in.readLine()) != null) {
                String[] parts = message.split(" ");
                String command = parts[0];
                
                switch (command) {
                    case "ERROR":
                        log("EROARE: " + message);
                        if (message.contains("ID_ALREADY_USED")) {
                            log("ID-ul " + nodeId + " este deja folosit!");
                            log("Programul se opreste...");
                            System.exit(1);
                        }
                        break;
                        
                    case "NODES":
                        log("Lista noduri active primita:");
                        if (parts.length > 1) {
                            for (int i = 1; i < parts.length; i++) {
                                String[] nodeInfo = parts[i].split(":");
                                if (nodeInfo.length == 3) {
                                    String peerId = nodeInfo[0];
                                    String peerIp = nodeInfo[1];
                                    int peerPort = Integer.parseInt(nodeInfo[2]);
                                    
                                    peers.put(peerId, new PeerInfo(peerId, peerIp, peerPort));
                                    log("   - Nod ID=" + peerId + ", IP=" + peerIp + ", Port=" + peerPort);
                                }
                            }
                        } else {
                            log("   (Nu exista alte noduri active)");
                        }
                        break;
                        
                    case "CURRENT_LEADER":
                        if (parts.length >= 2) {
                            currentLeader = parts[1];
                            log("Lider curent: " + currentLeader);
                        }
                        break;
                        
                    case "PING":
                        // Raspunde automat la PING cu PONG
                        out.println("PONG " + nodeId);
                        log("PING primit, raspuns cu PONG");
                        break;
                        
                    default:
                        log("Mesaj primit: " + message);
                }
            }
        } catch (IOException e) {
            if (running) {
                log("Conexiune pierdută cu serverul: " + e.getMessage());
            }
        } finally {
            cleanup();
        }
    }
    
    private void handleUserInput() {
        Scanner scanner = new Scanner(System.in);
        log("\n=== Comenzi disponibile ===");
        log("  E - Porneste alegeri (Bully)");
        log("  L - Afiseaza liderul curent");
        log("  P - Afiseaza peers");
        log("  Q - Iesire din program");
        log("===========================\n");
        
        while (running) {
            System.out.print("> ");
            String input = scanner.nextLine().trim();
            
            if (input.isEmpty()) {
                continue;
            }
            
            String command = input.toUpperCase();
            
            switch (command) {
                case "E":
                    log("Pornesc alegeri Bully...");
                    startElection();
                    break;
                    
                case "L":
                    if (currentLeader != null) {
                        log("Lider curent: " + currentLeader);
                    } else {
                        log("Nu exista lider momentan");
                    }
                    break;
                    
                case "P":
                    log("Peers conectati:");
                    if (peers.isEmpty()) {
                        log("  (Niciun peer)");
                    } else {
                        for (PeerInfo peer : peers.values()) {
                            log("  - ID=" + peer.id + ", IP=" + peer.ip + ", Port=" + peer.port);
                        }
                    }
                    break;
                    
                case "Q":
                    log("Oprire nod...");
                    running = false;
                    cleanup();
                    System.exit(0);
                    break;
                    
                default:
                    log("Comanda necunoscuta: " + command);
            }
        }
        
        scanner.close();
    }
    
    // ========== PARTEA 2: SERVER P2P ==========
    
    private void startP2PServer() {
        Thread serverThread = new Thread(() -> {
            try (ServerSocket serverSocket = new ServerSocket(nodePort)) {
                log("Server P2P pornit pe portul " + nodePort);
                
                while (running) {
                    Socket peerSocket = serverSocket.accept();
                    new Thread(() -> handlePeerConnection(peerSocket)).start();
                }
            } catch (IOException e) {
                if (running) {
                    log("Eroare server P2P: " + e.getMessage());
                }
            }
        });
        serverThread.setDaemon(true);
        serverThread.start();
    }
    
    private void handlePeerConnection(Socket peerSocket) {
        try {
            BufferedReader peerIn = new BufferedReader(new InputStreamReader(peerSocket.getInputStream()));
            PrintWriter peerOut = new PrintWriter(peerSocket.getOutputStream(), true);
            
            String message;
            while ((message = peerIn.readLine()) != null) {
                String[] parts = message.split(" ");
                String command = parts[0];
                
                switch (command) {
                    case "HEARTBEAT":
                        // Liderul trimite heartbeat
                        if (parts.length >= 2) {
                            String leaderId = parts[1];
                            PeerInfo peer = peers.get(leaderId);
                            if (peer != null) {
                                peer.lastHeartbeat = System.currentTimeMillis();
                            }
                        }
                        peerOut.println("HEARTBEAT_ACK");
                        break;
                        
                    case "ELECTION":
                        // Primesc mesaj de alegere de la un nod cu ID mai mic
                        if (parts.length >= 2) {
                            String senderId = parts[1];
                            log("Primit ELECTION de la " + senderId);
                            peerOut.println("OK");
                            
                            // Pornesc propria mea alegere
                            if (!electionInProgress) {
                                new Thread(this::startElection).start();
                            }
                        }
                        break;
                        
                    case "COORDINATOR":
                        // Un nod anunta ca este liderul
                        if (parts.length >= 2) {
                            String newLeader = parts[1];
                            currentLeader = newLeader;
                            electionInProgress = false;
                            log("* NOU LIDER: " + newLeader + " *");
                            peerOut.println("COORDINATOR_ACK");
                        }
                        break;
                        
                    default:
                        log("Mesaj P2P necunoscut: " + message);
                }
            }
        } catch (IOException e) {
            // Conexiune inchisa
        }
    }
    
    // ========== PARTEA 3 & 4: ALGORITM BULLY ==========
    
    private void startElection() {
        if (electionInProgress) {
            log("Alegeri deja in desfasurare...");
            return;
        }
        
        electionInProgress = true;
        okResponses.clear();
        log("=== PORNESC ALEGERI BULLY ===");
        
        // Gasesc nodurile cu ID mai mare decat al meu
        List<PeerInfo> higherNodes = new ArrayList<>();
        for (PeerInfo peer : peers.values()) {
            if (Integer.parseInt(peer.id) > Integer.parseInt(nodeId)) {
                higherNodes.add(peer);
            }
        }
        
        if (higherNodes.isEmpty()) {
            // Sunt cel mai mare ID, devin lider
            becomeLeader();
            return;
        }
        
        // Trimit ELECTION la toate nodurile cu ID mai mare
        log("Trimit ELECTION la " + higherNodes.size() + " noduri cu ID mai mare");
        for (PeerInfo peer : higherNodes) {
            sendElectionMessage(peer);
        }
        
        // Astept raspunsuri OK
        try {
            Thread.sleep(ELECTION_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        // Daca nu am primit niciun OK, devin lider
        if (okResponses.isEmpty()) {
            log("Nu am primit raspunsuri OK, devin lider");
            becomeLeader();
        } else {
            log("Am primit " + okResponses.size() + " raspunsuri OK, astept coordonatorul");
            electionInProgress = false;
        }
    }
    
    private void sendElectionMessage(PeerInfo peer) {
        try (Socket peerSocket = new Socket(peer.ip, peer.port);
             PrintWriter peerOut = new PrintWriter(peerSocket.getOutputStream(), true);
             BufferedReader peerIn = new BufferedReader(new InputStreamReader(peerSocket.getInputStream()))) {
            
            peerOut.println("ELECTION " + nodeId);
            
            // Astept raspuns OK cu timeout
            peerSocket.setSoTimeout(2000);
            String response = peerIn.readLine();
            if (response != null && response.equals("OK")) {
                okResponses.add(peer.id);
                log("Primit OK de la " + peer.id);
            }
        } catch (IOException e) {
            // Nodul nu raspunde, posibil cazut
            log("Nod " + peer.id + " nu raspunde la ELECTION");
        }
    }
    
    private void becomeLeader() {
        currentLeader = nodeId;
        electionInProgress = false;
        log("* SUNT LIDERUL: " + nodeId + " *");
        
        // Anunt serverul
        if (out != null) {
            out.println("LEADER " + nodeId);
            log("Trimis LEADER la server");
        }
        
        // Trimit COORDINATOR la toate nodurile
        for (PeerInfo peer : peers.values()) {
            sendCoordinatorMessage(peer);
        }
        
        // Pornesc trimiterea heartbeat-urilor
        startSendingHeartbeats();
    }
    
    private void sendCoordinatorMessage(PeerInfo peer) {
        try (Socket peerSocket = new Socket(peer.ip, peer.port);
             PrintWriter peerOut = new PrintWriter(peerSocket.getOutputStream(), true)) {
            
            peerOut.println("COORDINATOR " + nodeId);
            log("Trimis COORDINATOR la " + peer.id);
        } catch (IOException e) {
            log("Eroare trimitere COORDINATOR la " + peer.id + ": " + e.getMessage());
        }
    }
    
    // ========== PARTEA 4: HEARTBEAT & MONITORIZARE ==========
    
    private void startSendingHeartbeats() {
        Thread heartbeatThread = new Thread(() -> {
            while (running && nodeId.equals(currentLeader)) {
                try {
                    Thread.sleep(HEARTBEAT_INTERVAL);
                    
                    // Trimit heartbeat la toate nodurile
                    for (PeerInfo peer : peers.values()) {
                        sendHeartbeat(peer);
                    }
                } catch (InterruptedException e) {
                    break;
                }
            }
        });
        heartbeatThread.setDaemon(true);
        heartbeatThread.start();
        log("Heartbeat pornit (interval: " + HEARTBEAT_INTERVAL + "ms)");
    }
    
    private void sendHeartbeat(PeerInfo peer) {
        try (Socket peerSocket = new Socket(peer.ip, peer.port);
             PrintWriter peerOut = new PrintWriter(peerSocket.getOutputStream(), true)) {
            
            peerSocket.setSoTimeout(1000);
            peerOut.println("HEARTBEAT " + nodeId);
        } catch (IOException e) {
            // Ignoram erorile de heartbeat
        }
    }
    
    private void monitorHeartbeats() {
        while (running) {
            try {
                Thread.sleep(HEARTBEAT_INTERVAL);
                
                // Verific daca liderul inca trimite heartbeat
                if (currentLeader != null && !currentLeader.equals(nodeId)) {
                    PeerInfo leaderPeer = peers.get(currentLeader);
                    if (leaderPeer != null) {
                        long timeSinceLastHeartbeat = System.currentTimeMillis() - leaderPeer.lastHeartbeat;
                        
                        if (timeSinceLastHeartbeat > HEARTBEAT_TIMEOUT) {
                            log("!!! LIDERUL " + currentLeader + " NU MAI RASPUNDE !!!");
                            log("Timp de la ultimul heartbeat: " + timeSinceLastHeartbeat + "ms");
                            currentLeader = null;
                            
                            // Pornesc alegeri noi
                            log("Declanșez alegeri noi...");
                            new Thread(this::startElection).start();
                        }
                    }
                }
            } catch (InterruptedException e) {
                break;
            }
        }
    }
    
    private void cleanup() {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
                log("Conexiune inchisa");
            }
        } catch (IOException e) {
            // Ignora
        }
    }
    
    public static void main(String[] args) {
        // Verificare argumente
        if (args.length < 4) {
            System.out.println("Utilizare: java StudentNode <IP_SERVER> <PORT_SERVER> <ID_NOD> <PORT_LOCAL>");
            System.out.println("Exemplu: java StudentNode 192.168.37.233 5000 4501 6501");
            System.out.println("\nID_NOD trebuie să fie între 1234 și 5678");
            System.exit(1);
        }
        
        String serverIp = args[0];
        int serverPort = Integer.parseInt(args[1]);
        String nodeId = args[2];
        int nodePort = Integer.parseInt(args[3]);
        
        // Validare ID
        int id = Integer.parseInt(nodeId);
        if (id < 1234 || id > 5678) {
            System.out.println("Eroare: ID-ul trebuie sa fie intre 1234 si 5678");
            System.out.println("ID primit: " + id);
            System.exit(1);
        }
        
        // Afisare informatii
        System.out.println("========================================");
        System.out.println("     STUDENT NODE - Partea 1");
        System.out.println("========================================");
        System.out.println("Server: " + serverIp + ":" + serverPort);
        System.out.println("ID Nod: " + nodeId);
        System.out.println("Port Local: " + nodePort);
        System.out.println("========================================\n");
        
        // Pornește nodul
        StudentNode node = new StudentNode(serverIp, serverPort, nodeId, nodePort);
        node.start();
    }
}