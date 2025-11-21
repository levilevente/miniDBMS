package Client.GraphicUserInterface.MessageWindow;

import Client.TCPClient.Connection;
import Client.TCPClient.ConnectionController;
import org.apache.logging.log4j.message.Message;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.Arrays;

public class TableMessageWindow extends JPanel {
    private JTable table;
    private JScrollPane scrollPane;
    private String[] columnHeaders;
    private DefaultTableModel model;

    public TableMessageWindow() {
        this.columnHeaders = new String[]{"A ()", "B ()", "C ()"};
        model = new DefaultTableModel(0, columnHeaders.length);
        model.setColumnIdentifiers(columnHeaders);
        this.setLayout(new BorderLayout());

        this.table = new JTable(model);
        this.scrollPane = new JScrollPane(table);

        this.add(scrollPane, BorderLayout.CENTER);
    }

    public void sendVQDToServer(String text){
        sendToServer(text);
    }

    private void sendToServer(String text) {
        Connection connection = new Connection("localhost", 8000, text, null);
        ConnectionController controller = new ConnectionController(connection);
        Thread thread = new Thread(controller);
        thread.start();

        try {
            thread.join(1000);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }

        String response = connection.getResponse();

        if (response.isEmpty()) {
            response = "Error: Server returned null";
            System.out.println(response);
            return;
        }

        processSelectOutput(response);
    }

    public void addData(Object[] rowData) {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.addRow(rowData);

        setScrollPanePreferredSize(model.getRowCount());
    }
    private void setScrollPanePreferredSize(int numRows) {
        Dimension preferredSize = table.getPreferredSize();
        preferredSize.height = numRows * table.getRowHeight();

        scrollPane.setPreferredSize(preferredSize);
    }

    public void setColumnHeaders(String[] columnHeaders) {
        System.out.println("column header set");
        this.columnHeaders = columnHeaders;
    }

    public void processSelectOutput(String text) {
        String[] lines = text.split("\n");
        int started = 0;
        for (String line : lines) {

            if (line.equals("SELECTRESULT") && started == 0) {
                started++;
                continue;
            }

            if (started == 0) {
                continue;
            }
            if (line.equals("SELECTRESULT")) {
                break;
            }

            if (started == 1) {
                setColumnHeaders(line.split(";"));
                model.setColumnCount(0);
                model.setRowCount(0);

                for (String header : columnHeaders) {
                    model.addColumn(header);
                }
                started++;
                continue;
            }

            String[] rowData = line.split(";");
            addData(rowData);
        }
    }
}
