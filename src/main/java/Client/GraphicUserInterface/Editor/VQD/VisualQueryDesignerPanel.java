package Client.GraphicUserInterface.Editor.VQD;

import javax.swing.*;
import java.awt.*;
import java.util.List;


public class VisualQueryDesignerPanel extends JPanel {

    private VQDTableContainer vqdTableContainer;
    private JScrollPane vqdTableScrollPane;
    private JTextArea vqdTextArea;

    public VisualQueryDesignerPanel() {
        this.setLayout(new BorderLayout());
        this.setPreferredSize(new Dimension(800, 500));
        vqdTableContainer = new VQDTableContainer(this);
        vqdTableScrollPane = new JScrollPane(vqdTableContainer);
        vqdTextArea = new JTextArea();
        vqdTextArea.setEditable(false);
        vqdTextArea.setPreferredSize(new Dimension(800, 200));

        this.add(vqdTextArea, BorderLayout.SOUTH); // Corrected line
        this.add(vqdTableScrollPane, BorderLayout.CENTER);
    }


    public void getDatabaseInfoSetPanel(String databaseName,  List <String> wantedTables){
        vqdTableContainer.getDatabaseInfoSetPanel(databaseName, wantedTables);
    }

    public void setVqdTextArea(String text) {
        vqdTextArea.setText(text);
    }

    public String getVqdTextAreaForServer() {
        StringBuilder text = new StringBuilder();
        text.append("USE ").append(vqdTableContainer.getDatabaseName()).append(";\n");
        text.append(vqdTextArea.getText());
        return text.toString();
    }
}

