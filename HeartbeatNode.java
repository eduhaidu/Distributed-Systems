import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.*;

public class HeartbeatNode {
    // Mesaj format:
    // HEARTBEAT;<id>;<unicastPort>;<timestamp>
    // MSG;<fromId>;<toId>;<payload>  (opțional - nu folosim în multicast, folosim unicast)
    // LEAVE;<id>

    private static final int BUFFER = 1024;
    private final String id;
    private final InetAddress multicastGroup;
    private final int multicastPort;
    private final int unicastPort;
    private MulticastSocket multicastSocket;
    private DatagramSocket unicastSocket;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(3);
    private final ConcurrentMap<String, Long> lastSeen = new ConcurrentHashMap<>();
    private volatile boolean sendHeartbeat = true;
    private volatile boolean running = true;
    private final int heartbeatIntervalMs;
    private final int timeoutMs;

    public HeartbeatNode(String id,
                         String multicastIp,
                         int multicastPort,
                         int unicastPort,
                         int heartbeatIntervalMs,
                         int timeoutMs) throws IOException {
        this.id = id;
        this.multicastGroup = InetAddress.getByName(multicastIp);
        this.multicastPort = multicastPort;
        this.unicastPort = unicastPort;
        this.heartbeatIntervalMs = heartbeatIntervalMs;
        this.timeoutMs = timeoutMs;

        // Multicast socket (bind to multicast port so we receive group traffic)
        this.multicastSocket = new MulticastSocket(multicastPort);
        // Join the group on all interfaces (if necessary, can specify NetworkInterface)
        this.multicastSocket.joinGroup(new InetSocketAddress(multicastGroup, multicastPort), NetworkInterface.getByInetAddress(InetAddress.getLocalHost()));

        // Unicast socket for direct messages
        this.unicastSocket = new DatagramSocket(unicastPort);
    }

    public void start() {
        // 1. Start heartbeat sender
        scheduler.scheduleAtFixedRate(this::sendHeartbeat, 0, heartbeatIntervalMs, TimeUnit.MILLISECONDS);

        // 2. Start multicast listener (for heartbeats and leave)
        scheduler.submit(this::multicastListener);

        // 3. Start unicast listener (for direct messages)
        scheduler.submit(this::unicastListener);

        // 4. Start failure detection checker
        scheduler.scheduleAtFixedRate(this::detectFailures, timeoutMs, timeoutMs / 2, TimeUnit.MILLISECONDS);

        // 5. Start console input thread
        scheduler.submit(this::consoleLoop);

        System.out.println("[" + id + "] Started. Multicast: " + multicastGroup.getHostAddress() + ":" + multicastPort
                + " Unicast(port): " + unicastPort
                + " Heartbeat interval(ms): " + heartbeatIntervalMs
                + " Timeout(ms): " + timeoutMs);
    }

    private void sendHeartbeat() {
        if (!sendHeartbeat || !running) return;
        String msg = "HEARTBEAT;" + id + ";" + unicastPort + ";" + Instant.now().toEpochMilli();
        byte[] data = msg.getBytes(StandardCharsets.UTF_8);
        DatagramPacket packet = new DatagramPacket(data, data.length, multicastGroup, multicastPort);
        try {
            multicastSocket.send(packet);
            // optional: log sending
            // System.out.println("Sent heartbeat");
        } catch (IOException e) {
            System.err.println("[" + id + "] Error sending heartbeat: " + e.getMessage());
        }
    }

    private void multicastListener() {
        byte[] buf = new byte[BUFFER];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        while (running) {
            try {
                multicastSocket.receive(packet);
                String received = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8).trim();
                handleMulticastMessage(received, packet.getAddress());
            } catch (IOException e) {
                if (running) System.err.println("[" + id + "] Multicast receive error: " + e.getMessage());
            }
        }
    }

    private void handleMulticastMessage(String msg, InetAddress sourceAddr) {
        if (msg.startsWith("HEARTBEAT;")) {
            String[] parts = msg.split(";", 4);
            if (parts.length >= 4) {
                String senderId = parts[1];
                int senderUnicastPort;
                long ts;
                try {
                    senderUnicastPort = Integer.parseInt(parts[2]);
                    ts = Long.parseLong(parts[3]);
                } catch (NumberFormatException e) {
                    return;
                }

                if (!senderId.equals(this.id)) {
                    lastSeen.put(senderId, System.currentTimeMillis());
                    // Optional: store also mapping id -> ip:port if you want to send by id
                    System.out.println("[" + id + "] HEARTBEAT from " + senderId + " (" + sourceAddr.getHostAddress() + ":" + senderUnicastPort + ")");
                }
            }
        } else if (msg.startsWith("LEAVE;")) {
            String[] parts = msg.split(";", 2);
            if (parts.length >= 2) {
                String leaver = parts[1];
                lastSeen.remove(leaver);
                System.out.println("[" + id + "] " + leaver + " left gracefully.");
            }
        } else {
            // Other multicast messages can be handled
            System.out.println("[" + id + "] Multicast msg: " + msg);
        }
    }

    private void unicastListener() {
        byte[] buf = new byte[BUFFER];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        while (running) {
            try {
                unicastSocket.receive(packet);
                String received = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8).trim();
                System.out.println("[" + id + "] MSG from " + packet.getAddress().getHostAddress() + ":" + packet.getPort() + " => " + received);
            } catch (IOException e) {
                if (running) System.err.println("[" + id + "] Unicast receive error: " + e.getMessage());
            }
        }
    }

    private void detectFailures() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : lastSeen.entrySet()) {
            String pid = e.getKey();
            long last = e.getValue();
            if (now - last > timeoutMs) {
                // Considered failed - remove and notify
                if (lastSeen.remove(pid, last)) {
                    System.out.println("[" + id + "] DETECTED FAILURE: " + pid + " (last seen " + (now - last) + "ms ago)");
                }
            }
        }
    }

    private void consoleLoop() {
        Scanner sc = new Scanner(System.in);
        printHelp();
        while (running) {
            try {
                String line = sc.nextLine();
                if (line == null) continue;
                String[] parts = line.trim().split(" ", 2);
                String cmd = parts[0].toLowerCase();
                if ("help".equals(cmd)) {
                    printHelp();
                } else if ("send".equals(cmd)) {
                    // send <ip> <port> <message>
                    String[] args = parts.length > 1 ? parts[1].split(" ", 3) : new String[0];
                    if (args.length < 3) {
                        System.out.println("Usage: send <ip> <port> <message>");
                        continue;
                    }
                    String ip = args[0];
                    int port = Integer.parseInt(args[1]);
                    String msg = args[2];
                    sendUnicastMessage(ip, port, "MSG;" + id + ";" + msg);
                } else if ("fail".equals(cmd)) {
                    // Simulate failure: stop sending heartbeats
                    sendHeartbeat = false;
                    System.out.println("[" + id + "] Simulating failure: heartbeats stopped.");
                } else if ("recover".equals(cmd)) {
                    sendHeartbeat = true;
                    System.out.println("[" + id + "] Recovered: heartbeats resumed.");
                } else if ("list".equals(cmd)) {
                    System.out.println("Known nodes (last seen ms ago):");
                    long now = System.currentTimeMillis();
                    for (Map.Entry<String, Long> e : lastSeen.entrySet()) {
                        System.out.println("  " + e.getKey() + " -> " + (now - e.getValue()) + " ms");
                    }
                } else if ("exit".equals(cmd)) {
                    gracefulShutdown();
                    break;
                } else {
                    System.out.println("Unknown command. type 'help' for commands.");
                }
            } catch (Exception ex) {
                System.err.println("Console loop error: " + ex.getMessage());
            }
        }
        sc.close();
    }

    private void sendUnicastMessage(String ip, int port, String msg) {
        try {
            byte[] data = msg.getBytes(StandardCharsets.UTF_8);
            DatagramPacket packet = new DatagramPacket(data, data.length, InetAddress.getByName(ip), port);
            unicastSocket.send(packet);
            System.out.println("[" + id + "] Sent unicast to " + ip + ":" + port);
        } catch (IOException e) {
            System.err.println("[" + id + "] Error sending unicast: " + e.getMessage());
        }
    }

    private void gracefulShutdown() {
        System.out.println("[" + id + "] Sending LEAVE and shutting down...");
        // send LEAVE multicast
        try {
            String leaveMsg = "LEAVE;" + id;
            byte[] data = leaveMsg.getBytes(StandardCharsets.UTF_8);
            DatagramPacket packet = new DatagramPacket(data, data.length, multicastGroup, multicastPort);
            multicastSocket.send(packet);
        } catch (IOException e) {
            System.err.println("[" + id + "] Error sending LEAVE: " + e.getMessage());
        }

        running = false;
        scheduler.shutdownNow();
        try {
            multicastSocket.leaveGroup(new InetSocketAddress(multicastGroup, multicastPort), NetworkInterface.getByInetAddress(InetAddress.getLocalHost()));
        } catch (Exception ignored) {}
        multicastSocket.close();
        unicastSocket.close();
        System.out.println("[" + id + "] Exited.");
    }

    private void printHelp() {
        System.out.println("Commands:");
        System.out.println("  send <ip> <port> <message>   - send unicast message to ip:port");
        System.out.println("  fail                         - simulate failure (stop sending heartbeats)");
        System.out.println("  recover                      - resume sending heartbeats");
        System.out.println("  list                         - show known nodes and last seen times");
        System.out.println("  exit                         - send LEAVE and exit");
        System.out.println("  help                         - this help");
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 6) {
            System.out.println("Usage: java HeartbeatNode <ID> <multicastIP> <multicastPort> <unicastPort> <heartbeatIntervalMs> <timeoutMs>");
            System.out.println("Example: java HeartbeatNode P1 230.0.0.0 4446 5001 2000 6000");
            System.exit(1);
        }
        String id = args[0];
        String mcast = args[1];
        int mport = Integer.parseInt(args[2]);
        int uport = Integer.parseInt(args[3]);
        int hInterval = Integer.parseInt(args[4]);
        int timeout = Integer.parseInt(args[5]);

        HeartbeatNode node = new HeartbeatNode(id, mcast, mport, uport, hInterval, timeout);
        node.start();
        // main thread can wait until shutdown
        while (node.running) {
            Thread.sleep(1000);
        }
    }
}