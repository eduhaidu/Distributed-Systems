import java.io.*;
import java.net.*;

public class ChatClient {

    public static void main(String[] args) throws Exception {
        Socket socket = new Socket("192.168.37.244", 4040);

        new Thread(() -> {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {
                String message;
                while ((message = input.readLine()) != null) {
                    System.out.println(message);
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();

        try (PrintWriter output = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader clientInput = new BufferedReader(new InputStreamReader(System.in))) {
            String message;
            while ((message = clientInput.readLine()) != null) {
                output.println(message);
            }
        }
    }
}