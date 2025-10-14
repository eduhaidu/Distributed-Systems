import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;

/**
 * A UDP client that sends packets of various sizes to a server to estimate the
 * round-trip time (RTT).
 */
public class UDPClient {
    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Syntax: UDPClient <hostname> <port>");
            return;
        }

        String hostname = args[0];
        int port = Integer.parseInt(args[1]);
        int[] packetSizes = { 128, 512, 1024 }; // Packet sizes to test in bytes

        try (DatagramSocket socket = new DatagramSocket()) {
            InetAddress address = InetAddress.getByName(hostname);
            // Set a timeout in case the server doesn't respond. 5 seconds.
            socket.setSoTimeout(5000);

            System.out.println("Testing RTT for server at " + hostname + ":" + port);

            for (int size : packetSizes) {
                try {
                    // Prepare packet to send
                    byte[] sendBuffer = new byte[size];
                    DatagramPacket request = new DatagramPacket(sendBuffer, sendBuffer.length, address, port);

                    // Record start time and send packet
                    long startTime = System.nanoTime();
                    socket.send(request);
                    System.out.println("Sent packet of size " + size + " bytes.");

                    // Prepare to receive the echo
                    byte[] receiveBuffer = new byte[size];
                    DatagramPacket response = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                    socket.receive(response);

                    // Record end time and calculate RTT
                    long endTime = System.nanoTime();
                    long rtt = endTime - startTime;

                    System.out.println("Received echo for packet size " + size + " bytes.");
                    System.out.println("  Round-Trip Time: " + TimeUnit.NANOSECONDS.toMillis(rtt) + " ms (" + rtt
                            + " ns)");
                    System.out.println();

                } catch (SocketTimeoutException ex) {
                    System.err.println("Timeout error for packet size " + size + " bytes: " + ex.getMessage());
                } catch (IOException ex) {
                    System.err.println("Client error for packet size " + size + " bytes: " + ex.getMessage());
                    ex.printStackTrace();
                }
                // Pause briefly between tests
                Thread.sleep(1000);
            }

        } catch (IOException | InterruptedException ex) {
            System.err.println("Client error: " + ex.getMessage());
            ex.printStackTrace();
        }
    }
}