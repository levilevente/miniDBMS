package Client.GraphicUserInterface.Editor;

import Client.GraphicUserInterface.GUI;
import Client.TCPClient.Connection;
import Client.TCPClient.ConnectionController;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class InsertDeletePanel extends JPanel {
    private JTable table;
    private JScrollPane scrollPane;
    private String refDatabase;
    private String refTable;
    private DefaultTableModel model;
    private String[] columnHeaders;
    private String[] types;
    private GUI gui;

    public InsertDeletePanel(int initialRows, String refDatabase, String refTable, GUI gui) {
        this.setPreferredSize(new Dimension(800, 500));
        this.gui = gui;
        this.refDatabase = refDatabase;
        this.refTable = refTable;
        this.columnHeaders = new String[]{"A ()", "B ()", "C ()"};
        model = new DefaultTableModel(initialRows, columnHeaders.length);
        model.setColumnIdentifiers(columnHeaders);
        this.setLayout(new BorderLayout());
        this.types = new String[]{"()", "()", "()"};

        table = new JTable(model);
        scrollPane = new JScrollPane(table);
        add(scrollPane, BorderLayout.CENTER);

        JPanel buttonPanel = new JPanel(new FlowLayout());

        JButton addButton = new JButton("Add Data");
        addButton.addActionListener(e -> insertRows());

        JButton deleteButton = new JButton("Delete Selected Row");
        deleteButton.addActionListener(e -> deleteSelectedRows());

        buttonPanel.add(addButton);
        buttonPanel.add(deleteButton);

        add(buttonPanel, BorderLayout.SOUTH);
    }



    public void addData(Object[] rowData) {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.addRow(rowData);

        setScrollPanePreferredSize(model.getRowCount());
    }

    public void removeData(int rowIndex) {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.removeRow(rowIndex);

        setScrollPanePreferredSize(model.getRowCount());
    }

    private void setScrollPanePreferredSize(int numRows) {
        Dimension preferredSize = table.getPreferredSize();
        preferredSize.height = numRows * table.getRowHeight();

        scrollPane.setPreferredSize(preferredSize);
    }


    /**
     * Deletes the selected row by client
     */
    private void deleteSelectedRows() {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        int[] selectedRows = table.getSelectedRows();


        for (int i = selectedRows.length - 1; i >= 0; i--) {
            Object[] rowData = new Object[model.getColumnCount()];
            for (int j = 0; j < model.getColumnCount(); j++) {
                rowData[j] = model.getValueAt(selectedRows[i], j);
            }
            String deleteRows = "USE " + getRefDatabase() + ";\n" + "DELETE " + refTable + " WHERE " + columnHeaders[0].split(" ")[0] + " = " + rowData[0] + ";\n";
            System.out.println(deleteRows);
            sendToServer(deleteRows, true);
            model.removeRow(selectedRows[i]);
        }
    }

    /**
     * Inserts rows by given by client
     */
    private void insertRows(){
        String[] currentHeaders = columnHeaders;        // updating the column header

        String[] rowData = new String[currentHeaders.length];

        JPanel inputPanel = new JPanel(new GridLayout(currentHeaders.length, 2));

        for (int i = 0; i < currentHeaders.length; i++) {       // adding text fields to inserted inputs
            inputPanel.add(new JLabel(currentHeaders[i]));
            JTextField textField = new JTextField();
            inputPanel.add(textField);
        }

        int result = JOptionPane.showConfirmDialog(null, inputPanel, "Enter Data", JOptionPane.OK_CANCEL_OPTION);

        if (result == JOptionPane.OK_OPTION) {
            boolean typeMismatch = false;
            for (int i = 0; i < currentHeaders.length; i++) {
                rowData[i] = ((JTextField) inputPanel.getComponent(i * 2 + 1)).getText(); // get text from text field
                if (checkTypeMismatch(rowData[i], types[i])){
                    typeMismatch = true;
                    break;
                }
            }

            if (typeMismatch){
                gui.setMessageWindowPanelText("Type Mismatch!");
                return;
            }

            addData(rowData);
            StringBuilder insertRows = new StringBuilder("USE " + getRefDatabase() + ";\n");
            insertRows.append("INSERT INTO ").append(getRefTable()).append(" (");
            for (int j = 0; j < currentHeaders.length; j++) {
                if (j == currentHeaders.length - 1) {
                    insertRows.append(currentHeaders[j].split(" ")[0]);
                }else {
                    insertRows.append(currentHeaders[j].split(" ")[0]).append(", ");
                }
            }
            insertRows.append(") VALUES (").append(java.util.Arrays.toString(rowData).split("\\[")[1].split("]")[0]).append(");\n");
            System.out.println(insertRows);
            sendToServer(insertRows.toString(), true);
        }
    }

    boolean checkTypeMismatch(String data, String type){

        if (data.isEmpty()){
            return true;
        }

        if (type.contains("INT") || type.contains("int")){
            try{
                int d = Integer.parseInt(data);
            }
            catch (NumberFormatException e){
                return true;
            }
        }else if (type.contains("FLOAT") || type.contains("float")){
            try{
                double d = Double.parseDouble(data);
            }catch (NumberFormatException e){
                return true;
            }
        }else if (type.contains("BIT") || type.contains("bit")){
            try{
                int d = Integer.parseInt(data);
                return d == 1 || d == 0;
            }catch (NumberFormatException e){
                return true;
            }

        }else if (type.contains("DATETIME") || type.contains("datetime")){
            String regex = "^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$";
            Pattern pattern = Pattern.compile(regex);

            Matcher matcher = pattern.matcher(data);
            return !matcher.matches();
        }else if (type.contains("VARCHAR") || type.contains("varchar")){
            int dataSize = data.length();

            int requiredSize = Integer.parseInt(type.split("\\(")[2].split("\\)")[0]);

            return !(dataSize <= requiredSize);
        }
        return false;
    }

    public String getRefDatabase() {
        return refDatabase;
    }

    public void setRefDatabase(String refDatabase) {
        this.refDatabase = refDatabase;
    }

    public String getRefTable() {
        return refTable;
    }

    public void setRefTable(String refTable) {
        this.refTable = refTable;
    }

    public void setColumnHeaders(String[] columnHeaders) {
        System.out.println("column header set");
        this.columnHeaders = columnHeaders;
        this.types = new String[columnHeaders.length];
        for (int i = 0; i < columnHeaders.length; i++) {
            types[i] = columnHeaders[i].split(" ")[1];
            System.out.println("T: " + types[i]);
        }
    }

    /**
     * Updates the Table with the new selected Database and Table
     */
    public void clearTable() {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.setRowCount(0); // Remove all rows from the table model

        sendToServer("GETVALUES " + refDatabase + " " + refTable, false);

        System.out.println("NEW\nRefTable: " + refTable + "\n" + "RefDatabase: " + refDatabase);
    }

    public String[] getColumnHeaders() {
        return columnHeaders;
    }


    private void sendToServer(String text, boolean insertORdelete) {
        Connection connection = new Connection("localhost", 8000, text, null);
        ConnectionController controller = new ConnectionController(connection);
        Thread thread = new Thread(controller);
        thread.start();

        try{
            thread.join(1000);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }

        String response = connection.getResponse();

        if (response == null) {
            response = "Error: Server returned null";
            gui.setMessageWindowPanelText(response);
        } else if (insertORdelete && response.contains("Error")) {
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            model.setRowCount(0); // Remove all rows from the table model

            sendToServer("GETVALUES " + refDatabase + " " + refTable, false);
            gui.setMessageWindowPanelText(response);
            return;
        }

        String firstLine = response.split("\n")[0];
        if (firstLine != null) {
            System.out.println(firstLine);
            if (!insertORdelete) {    // needed because of the two different sends: GETVALUE and INSERT OR DELETE
                setColumnHeaders(firstLine.split(";"));
                model.setColumnCount(0);

                for (String header : columnHeaders) {
                    model.addColumn(header);
                }
            }
        }
        String[] remainingLines = Arrays.copyOfRange(response.split("\n"), 1, response.split("\n").length);
        for (String dat : remainingLines) {
            String[] rowData = dat.split(";");
            if (!insertORdelete) {        // needed because of the two different sends: GETVALUE and INSERT OR DELETE
                addData(rowData);
            }
        }
        if (!insertORdelete) {
            response = "Message";
        }
        gui.setMessageWindowPanelText(response);
    }
}