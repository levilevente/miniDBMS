package Client.GraphicUserInterface.Editor;
import Client.GraphicUserInterface.Editor.VQD.VQDTableChoose;
import Client.GraphicUserInterface.Editor.VQD.VisualQueryDesignerPanel;
import Client.GraphicUserInterface.GUI;

import javax.swing.*;
import java.awt.*;

public class CardPanel extends JPanel {
    private EditorPanel editorPanel;
    private InsertDeletePanel insertDeletePanel;
    private VisualQueryDesignerPanel visualQueryDesignerPanel;
    private VQDTableChoose vqdTableChoose;
    private GUI gui;

    public CardPanel(GUI gui, EditorPanel editorPanel, InsertDeletePanel insertDeletePanel, VisualQueryDesignerPanel visualQueryDesignerPanel, VQDTableChoose vqdTableChoose) {
        this.setLayout(new CardLayout());
        this.gui = gui;
        this.editorPanel = editorPanel;
        this.insertDeletePanel = insertDeletePanel;
        this.visualQueryDesignerPanel = visualQueryDesignerPanel;
        this.vqdTableChoose = vqdTableChoose;

        this.add(editorPanel, "EditorPanel");
        this.add(insertDeletePanel, "InsertDeletePanel");
        this.add(visualQueryDesignerPanel, "VisualQueryDesignerPanel");
        this.add(vqdTableChoose, "vqdTableChoose");
    }

    public void showPanel(String panelref){
        if (panelref.equals("VisualQueryDesignerPanel")){
            gui.setVQDRunButton(true);
        } else {
            gui.setVQDRunButton(false);
        }
        CardLayout cardLayout = (CardLayout) this.getLayout();
        cardLayout.show(this, panelref);
    }
}
