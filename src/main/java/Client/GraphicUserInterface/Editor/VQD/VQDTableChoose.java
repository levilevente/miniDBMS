package Client.GraphicUserInterface.Editor.VQD;

import Client.GraphicUserInterface.GUI;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import Client.TCPClient.Connection;
import Client.TCPClient.ConnectionController;

public class VQDTableChoose extends JPanel {
    private JButton submit;
    private JTable table;
    private DefaultTableModel tableModel;
    private GUI gui;
    private String actualDB;

    public VQDTableChoose(GUI gui) {
        this.gui = gui;
        this.setLayout(new BorderLayout());
        this.setPreferredSize(new Dimension(500, 500));
        submit = new JButton("Submit");
        submit.addActionListener(new ActionListener() {

            @Override
            public void actionPerformed(ActionEvent e) {

                List <String> wantedTableNames = new ArrayList<>();

                List <Integer> selectedRows = new ArrayList<Integer>();

                for (int i = 0; i < table.getRowCount(); i++) {
                    if ((Boolean) table.getValueAt(i, 1)) {
                        selectedRows.add(i);
                    }

                }

                // Iterate over the selected rows and get the table names
                for (int rowIndex : selectedRows) {
                    String tableName = (String) table.getValueAt(rowIndex, 0); // Assuming the table name is in the first column
                    wantedTableNames.add(tableName);
                }

                System.out.println(wantedTableNames.toString());

                gui.setVisualQueryDesignerPanel(actualDB, wantedTableNames);
                gui.setVisualQueryDesignerPanelVisible();
            }
        });

        tableModel = new DefaultTableModel(null, new Object[]{"Table Name", "Select"}) {
            @Override
            public boolean isCellEditable(int row, int column) {
                // Allow editing only for the last column (checkbox column)
                return column == 1;
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                // Return Boolean class for checkbox column
                if (columnIndex == 1) {
                    return Boolean.class;
                }
                return super.getColumnClass(columnIndex);
            }
        };        table = new JTable(tableModel);
        JScrollPane scrollPane = new JScrollPane(table);
        this.add(scrollPane, BorderLayout.CENTER);
        this.add(submit, BorderLayout.SOUTH);
    }


    public void getDatabaseInfoSetPanel(String databaseName) {
        this.actualDB = databaseName;
        tableModel.setRowCount(0);

        String response = sendToServer("VQD " + databaseName);
        //System.out.println(response);
        String[] lines = response.split("\n");
        String[] remainingLines = Arrays.copyOfRange(lines, 1, lines.length);

        List<String> tableNames = new ArrayList<>();
        for (String line : remainingLines) {
            tableNames.add(line.split(":")[0]);
            Object[] row = new Object[]{line.split(":")[0], false};
            tableModel.addRow(row);
        }

    }

    private String sendToServer(String text) {
        Connection connection = new Connection("localhost", 8000, text, null);
        ConnectionController controller = new ConnectionController(connection);
        Thread thread = new Thread(controller);
        thread.start();

        try {
            thread.join(1000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return connection.getResponse();
    }

}
