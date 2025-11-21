package Client.TCPClient;

public class ConnectionController implements Runnable{
    private Connection connection;

    public ConnectionController(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void run() {
        String response = connection.sendReceiveMessage();
        connection.setResponse(response);
    }
}
