package Client.GraphicUserInterface.MessageWindow;

import javax.swing.*;
import java.awt.*;
import Client.GraphicUserInterface.GUI;

public class CardPanelForMessage extends JPanel {
    private MessageWindowPanel messageWindowPanel;
    private TableMessageWindow tableMessageWindow;
    private GUI gui;
    private JPanel headerPanel;
    private JLabel tableLabel;
    private JLabel messageLabel;

    public CardPanelForMessage(GUI gui, TableMessageWindow tableMessageWindow, MessageWindowPanel messageWindowPanel) {
        this.tableMessageWindow = tableMessageWindow;
        this.messageWindowPanel = messageWindowPanel;
        this.gui = gui;
        this.setLayout(new BorderLayout());

        // Create header panel
        headerPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        tableLabel = createHeaderLabel("Table");
        messageLabel = createHeaderLabel("Message");
        headerPanel.add(tableLabel);
        headerPanel.add(messageLabel);
        this.add(headerPanel, BorderLayout.NORTH);

        // Add panels with CardLayout
        JPanel cardPanel = new JPanel(new CardLayout());
        cardPanel.add(tableMessageWindow, "tableMessageWindow");
        cardPanel.add(messageWindowPanel, "messageWindowPanel");
        this.add(cardPanel, BorderLayout.CENTER);

        // Initial panel to show
        showPanel("tableMessageWindow");
    }

    private JLabel createHeaderLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(new Color(0,0,0));
        label.setBackground(new Color(129, 129, 129));
        label.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (label == tableLabel) {
                    showPanel("tableMessageWindow");
                } else if (label == messageLabel) {
                    showPanel("messageWindowPanel");
                }
            }
        });
        return label;
    }

    public void showPanel(String panelRef) {
        CardLayout cardLayout = (CardLayout) ((JPanel) this.getComponent(1)).getLayout();
        cardLayout.show((JPanel) this.getComponent(1), panelRef);
    }
}