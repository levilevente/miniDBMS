package Client.TCPClient;
import Client.GraphicUserInterface.GUI;

import java.io.*;
import java.net.*;

public class Connection{
    private String serverName;
    private int serverPort;
    private String sentText;
    private String responseText;
    private GUI gui;

    public Connection(String serverName, int serverPort, String sentText, GUI gui) {
        this.serverPort = serverPort;
        this.serverName = serverName;
        this.sentText = sentText;
        this.gui = gui;
    }

    public String sendReceiveMessage(){
        try{

            Socket clientSocket = new Socket(serverName, serverPort);

            DataOutputStream outToServer = new DataOutputStream(clientSocket.getOutputStream());
            BufferedReader inFromServer = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));

            // sending multiple lines to the server
            sentText = sentText.replaceAll("\\n+", "\n");
            outToServer.writeBytes(sentText + '\n');
            outToServer.writeBytes("\n\n");

            System.out.println("Send to server: " + sentText);
            // receiving the modified text from the server
            StringBuilder replyFromServer = new StringBuilder();
            String line;
            while ((line = inFromServer.readLine()) != null && !line.isEmpty()) {
                replyFromServer.append(line).append("\n");
            }

            System.out.println("Reply from server: " + replyFromServer.toString());
            clientSocket.close();
            return replyFromServer.toString();
        }
        catch (IOException e){
            return "Error: Server is not responding..";
        }
    }

    public void setResponse(String response){
        if (response.contains("GETDATABASETREE")){
            this.responseText = response;
        }else {
            this.responseText = response;
            if (gui != null){
                gui.setMessageWindowPanelText(response);
            }
        }
    }

    public String getResponse() {
        return responseText;
    }
}