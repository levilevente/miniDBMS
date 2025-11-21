package Client.GraphicUserInterface.Editor.VQD;

import Client.GraphicUserInterface.Editor.VQD.Algorithms.Pair;
import Client.GraphicUserInterface.Editor.VQD.Algorithms.PanelGraph;
import Client.TCPClient.Connection;
import Client.TCPClient.ConnectionController;

import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.event.TableModelListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.*;
import java.util.List;


public class VQDTableContainer extends JPanel {
    private Database database;
    private List<TablePanel> tablePanels;
    private List<Pair<String, String>> connectedPanels;
    private VisualQueryDesignerPanel visualQueryDesignerPanel;
    private List<Pair<String, String>> connectedTablesByAttributes;

    public VQDTableContainer(VisualQueryDesignerPanel visualQueryDesignerPanel) {
        this.setLayout(new FlowLayout(FlowLayout.LEFT, 40, 40)); // Use FlowLayout
        this.setPreferredSize(new Dimension(800, 300));
        this.visualQueryDesignerPanel = visualQueryDesignerPanel;
        connectedTablesByAttributes = new ArrayList<Pair<String, String>>();
    }

    public String getDatabaseName() {
        return database.name;
    }

    public void setDatabase(Database database) {
        this.database = database;
    }

    public List<TablePanel> getTables() {
        return tablePanels;
    }

    public void setTables(List<TablePanel> tablePanels) {
        this.tablePanels = tablePanels;
    }

    public List<Pair<String, String>> getConnectedPanels() {
        return connectedPanels;
    }

    public void setConnectedPanels(List<Pair<String, String>> connectedPanels) {
        this.connectedPanels = connectedPanels;
    }

    public void displayTables() {
        // Remove all existing TablePanel instances from the panel
        removeAll();
        revalidate();
        repaint();

        // Add new TablePanel instances to the panel
        for (TablePanel tablePanel : tablePanels) {
            add(tablePanel);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        // Draw lines between connected panels
        for (Pair<String, String> connection : connectedPanels) {
            String panelName1 = connection.getFirst();
            String panelName2 = connection.getSecond();
            TablePanel panel1 = null;
            TablePanel panel2 = null;
            // Find panels with the given names
            for (TablePanel tablePanel : tablePanels) {
                if (tablePanel.getTableName().equals(panelName1)) {
                    panel1 = tablePanel;
                }
                if (tablePanel.getTableName().equals(panelName2)) {
                    panel2 = tablePanel;
                }
            }
            // If both panels are found, draw a line between them
            if (panel1 != null && panel2 != null) {
                Graphics2D g2d = (Graphics2D) g;
                g2d.setStroke(new BasicStroke(5.0f));
                g2d.setColor(Color.BLUE);
                g2d.drawLine(panel1.getX() + panel1.getWidth() / 2, panel1.getY() + panel1.getHeight() / 2,
                        panel2.getX() + panel2.getWidth() / 2, panel2.getY() + panel2.getHeight() / 2);
            }
        }
    }


    public void getDatabaseInfoSetPanel(String databaseName, List<String> wantedTables) {

        String response = sendToServer("VQD " + databaseName);
        visualQueryDesignerPanel.setVqdTextArea("");        // for the next table change it needs to clear the textArea

        String[] lines = response.split("\n");
        String firstLine = lines[0];
        String[] remainingLines = Arrays.copyOfRange(lines, 1, lines.length);
        List<Table> tables = new ArrayList<>();

        List<Pair<String, String>> connectedPanels = new ArrayList<>();
        List<Pair<String, String>> connectedTablesByAttributes = new ArrayList<>();
        for (String connection : firstLine.split(";")) {

            String table1 = connection.split(",")[0].split("\\(")[0];
            String table2 = connection.split(",")[1].split("\\(")[0];
            connectedTablesByAttributes.add(new Pair<>(connection.split(",")[0], connection.split(",")[1]));
            if (wantedTables.contains(table1) && wantedTables.contains(table2)) {
                connectedPanels.add(new Pair<>(table1, table2));
            }

        }

        for (String line : remainingLines) {

            if (!wantedTables.contains(line.split(":")[0])) {
                continue;
            }
            String tableName = line.split(":")[0];
            String[] attrs = line.split(":")[1].split(";");
            List<Attribute> attributes = new ArrayList<>();
            for (String attr : attrs) {
                Attribute attribute = new Attribute(attr.split(",")[0], attr.split(",")[1]);
                attributes.add(attribute);
            }
            Table table = new Table(tableName, attributes);
            tables.add(table);
        }

        Database db = new Database(databaseName, tables);
        this.setDatabase(db);

        List<TablePanel> tablePanels = new ArrayList<>();
        int x = 10, y = 10;
        for (Table table : tables) {
            if (x > 300) {
                x = 10;
                y += 100;
            }
            TablePanel tablePanel = new TablePanel(table.name, table.attributes, x, y);
            x += 70;
            tablePanels.add(tablePanel);
        }
        this.setConnectedPanels(connectedPanels);
        //this.setPanelGraph(new PanelGraph(connectedPanels));
        this.setTables(tablePanels);
        this.setConnectedTablesByAttributes(connectedTablesByAttributes);
        this.displayTables();
    }

    public List<Pair<String, String>> getConnectedTablesByAttributes() {
        return connectedTablesByAttributes;
    }

    public void setConnectedTablesByAttributes(List<Pair<String, String>> connectedTablesByAttributes) {
        this.connectedTablesByAttributes = connectedTablesByAttributes;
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


    class TablePanel extends JPanel {
        private int dragStartX, dragStartY;
        private int posX, posY;
        private JTable table;
        private JScrollPane scrollPane;
        private JLabel headerLabel;

        public TablePanel(String tableName, List<Attribute> attributes, int x, int y) {
            setBackground(Color.WHITE);
            setBorder(BorderFactory.createLineBorder(Color.BLACK));
            setLayout(new BorderLayout());

            // Create data for the table
            Object[][] data = new Object[attributes.size()][3];
            for (int i = 0; i < attributes.size(); i++) {
                Attribute attribute = attributes.get(i);
                data[i][0] = attribute.getName();
                data[i][1] = attribute.getType();
                data[i][2] = false; // Initial value for checkbox
            }

            // Create a table model
            DefaultTableModel model = new DefaultTableModel(data, new Object[]{"Attribute Name", "Type", "Select"}) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    // Allow editing only for the last column (checkbox column)
                    return column == 2;
                }

                @Override
                public Class<?> getColumnClass(int columnIndex) {
                    // Return Boolean class for checkbox column
                    if (columnIndex == 2) {
                        return Boolean.class;
                    }
                    return super.getColumnClass(columnIndex);
                }
            };

            // Create the table using the table model
            table = new JTable(model);
            table.getColumnModel().getColumn(0).setPreferredWidth(100);
            table.getColumnModel().getColumn(1).setPreferredWidth(100);
            table.getColumnModel().getColumn(2).setPreferredWidth(10);

            // Add the table to a scroll pane
            scrollPane = new JScrollPane(table);
            add(scrollPane, BorderLayout.CENTER);

            // Set the size of the panel
            setPreferredSize(new Dimension(250, 100));

            setLocation(x, y);
            posX = x;
            posY = y;

            // Add mouse listeners for dragging the panel
            addMouseListener(new java.awt.event.MouseAdapter() {
                public void mousePressed(java.awt.event.MouseEvent evt) {
                    dragStartX = evt.getX();
                    dragStartY = evt.getY();
                    posX = evt.getX();
                    posY = evt.getY();
                }
            });

            addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                public void mouseDragged(java.awt.event.MouseEvent evt) {
                    int deltaX = evt.getX() - dragStartX;
                    int deltaY = evt.getY() - dragStartY;
                    setLocation(getLocation().x + deltaX, getLocation().y + deltaY);
                    posX += getLocation().x + deltaX;
                    posY += getLocation().y + deltaY;
                }
            });

            // Add the table name as the header
            headerLabel = new JLabel(tableName);
            headerLabel.setHorizontalAlignment(JLabel.CENTER);
            add(headerLabel, BorderLayout.NORTH);
            addCheckboxActionListener();
        }

        private void addCheckboxActionListener() {
            DefaultTableModel model = (DefaultTableModel) table.getModel();

            for (int row = 0; row < model.getRowCount(); row++) {
                final int rowIndex = row;

                // Add action listener to the table model's boolean value
                model.addTableModelListener(new TableModelListener() {
                    @Override
                    public void tableChanged(TableModelEvent e) {
                        if (e.getColumn() == 2 && e.getFirstRow() == rowIndex) {
                            // Handle checkbox action here
                            boolean isSelected = (boolean) model.getValueAt(rowIndex, 2);
                            String attributeName = (String) model.getValueAt(rowIndex, 0);
                            String attributeType = (String) model.getValueAt(rowIndex, 1);

                            // Example action:
                            System.out.println("Checkbox for attribute '" + attributeName + "' selected: " + isSelected);
                            visualQueryDesignerPanel.setVqdTextArea("");
                            StringBuilder vqdText = new StringBuilder("SELECT ");
                            boolean usedVQD = false;
                            boolean errorConnectingTables = false;
                            Set<String> selectedTablesFromVQD = new HashSet<>();
                            int commaCount = 0;

                            for (TablePanel tablePanel : tablePanels) {
                                DefaultTableModel tm = (DefaultTableModel) tablePanel.getTable().getModel();

                                for (int rowtm = 0; rowtm < tm.getRowCount(); rowtm++) {
                                    if ((boolean) tm.getValueAt(rowtm, 2)) {
                                        if (commaCount != 0) {
                                            vqdText.append(", ");
                                            vqdText.append(tablePanel.getTableName()).append(".").append(tm.getValueAt(rowtm, 0));
                                            selectedTablesFromVQD.add(tablePanel.getTableName());
                                        } else {
                                            usedVQD = true;
                                            vqdText.append(tablePanel.getTableName()).append(".").append(tm.getValueAt(rowtm, 0));
                                            selectedTablesFromVQD.add(tablePanel.getTableName());
                                        }
                                        commaCount++;
                                    }
                                }
                            }

                            vqdText.append("\nFROM ");
                            int vqdJointCount = 0;
                            HashSet<String> connectedTablesPairs = new HashSet<String>();
                            String fromTable = "";
                            for (String tableName : selectedTablesFromVQD) {
                                if (vqdJointCount == 0) {
                                    vqdText.append(tableName).append("\n");
                                    fromTable = tableName;
                                } else {
                                    PanelGraph panelGraph = new PanelGraph(connectedPanels);
                                    String path = panelGraph.shortestPath(fromTable, tableName);
                                    if (path.equals("No path found")) {
                                        vqdText = new StringBuilder("Can't connect the tables. Please select more tables to use the Visual Query Designer properly!").append("\n");
                                        errorConnectingTables = true;
                                        break;
                                    }
                                    String table1 = "";
                                    for (String table : path.split(";")) {
                                        if (table1.isEmpty()) {
                                            table1 = table;
                                        } else {
                                            if (!connectedTablesPairs.contains(table1 + ";" + table))
                                                connectedTablesPairs.add(table1 + ";" + table);
                                            table1 = table;
                                        }

                                    }
                                }
                                vqdJointCount++;
                            }
                            ArrayList<Pair<String, String>> joinTables = new ArrayList<>();
                            if (!errorConnectingTables) {
                                for (String connections : connectedTablesPairs) {
                                    String table1 = connections.split(";")[0];
                                    String table2 = connections.split(";")[1];
                                    joinTables.add(new Pair(table1, table2));
                                }
                                System.out.println("from table:" + fromTable);
                                if (!usedVQD){
                                    vqdText = new StringBuilder();
                                }
                            }
                            Set<String> discoveredTables = new HashSet<>();
                            discoveredTables.add(fromTable);
                            for (int i = 0; i < joinTables.size(); i++) {
                                Pair<String, String> tableDOTAttributePair = getTableNameAndAttributesName(joinTables.get(i).getFirst(), joinTables.get(i).getSecond());
                                if (discoveredTables.contains(joinTables.get(i).getFirst())) {
                                    vqdText.append("\tJOIN ").append(joinTables.get(i).getSecond()).append(" ON ").append(tableDOTAttributePair.getFirst()).append(" = ").append(tableDOTAttributePair.getSecond()).append("\n");
                                    discoveredTables.add(joinTables.get(i).getSecond());
                                    joinTables.remove(i);
                                    i = -1;
                                } else if (discoveredTables.contains(joinTables.get(i).getSecond())) {
                                    vqdText.append("\tJOIN ").append(joinTables.get(i).getFirst()).append(" ON ").append(tableDOTAttributePair.getSecond()).append(" = ").append(tableDOTAttributePair.getFirst()).append("\n");
                                    discoveredTables.add(joinTables.get(i).getFirst());
                                    joinTables.remove(i);
                                    i = -1;
                                }

                            }
                            visualQueryDesignerPanel.setVqdTextArea(vqdText.toString());


                        }
                    }
                });
            }
        }


        public List<Attribute> getSelectedAttributes() {
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            List<Attribute> selectedAttributes = new ArrayList<>();

            for (int i = 0; i < model.getRowCount(); i++) {
                boolean selected = (boolean) model.getValueAt(i, 2);
                if (selected) {
                    String name = (String) model.getValueAt(i, 0);
                    String type = (String) model.getValueAt(i, 1);
                    selectedAttributes.add(new Attribute(name, type));
                }
            }

            return selectedAttributes;
        }

        public void setTableName(String tableName) {
            headerLabel.setText(tableName);
        }

        private Pair<String, String> getTableNameAndAttributesName(String tableName1, String tableName2) {
            for (Pair<String, String> pair : connectedTablesByAttributes) {
                if (pair.getFirst().split("\\(")[0].equals(tableName1) && pair.getSecond().split("\\(")[0].equals(tableName2)) {
                    String first = pair.getFirst().split("\\(")[0] + "." + pair.getFirst().split("\\(")[1].split("\\)")[0];
                    String second = pair.getSecond().split("\\(")[0] + "." + pair.getSecond().split("\\(")[1].split("\\)")[0];
                    return new Pair(first, second);
                } else if (pair.getFirst().split("\\(")[0].equals(tableName2) && pair.getSecond().split("\\(")[0].equals(tableName1)) {
                    String second = pair.getFirst().split("\\(")[0] + "." + pair.getFirst().split("\\(")[1].split("\\)")[0];
                    String first = pair.getSecond().split("\\(")[0] + "." + pair.getSecond().split("\\(")[1].split("\\)")[0];
                    return new Pair(second, first);
                }
            }
            return null;
        }

        public void setTableAttributes(List<Attribute> attributes) {
            // Clear existing attributes from the table
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            model.setRowCount(0);

            // Add new attributes to the table
            for (Attribute attribute : attributes) {
                model.addRow(new Object[]{attribute.getName(), attribute.getType(), false});
            }
        }

        public String getTableName() {
            return headerLabel.getText();
        }


        public int getPosY() {
            return posY;
        }

        public void setPosY(int posY) {
            this.posY = posY;
        }

        public int getPosX() {
            return posX;
        }

        public void setPosX(int posX) {
            this.posX = posX;
        }

        public JTable getTable() {
            return table;
        }
    }

    class Database {
        private String name;
        private List<Table> tables;

        public Database(String name, List<Table> tables) {
            this.name = name;
            this.tables = tables;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public List<Table> getTables() {
            return tables;
        }

        public void setTables(List<Table> tables) {
            this.tables = tables;
        }
    }

    class Table {
        private String name;
        private List<Attribute> attributes;

        public Table(String name, List<Attribute> attributes) {
            this.name = name;
            this.attributes = attributes;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public List<Attribute> getAttributes() {
            return attributes;
        }

        public void setAttributes(List<Attribute> attributes) {
            this.attributes = attributes;
        }
    }

    class Attribute {
        private String name;
        private String type;

        public Attribute(String name, String type) {
            this.name = name;
            this.type = type;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }
    }
}
