package Client.GraphicUserInterface.Editor.VQD.Algorithms;
import java.util.*;

public class PanelGraph {

    private Map<String, List<String>> graph;

    public PanelGraph(List<Pair<String, String>> connectedPanels) {
        buildGraph(connectedPanels);
    }

    private void buildGraph(List<Pair<String, String>> connectedPanels) {
        graph = new HashMap<>();
        for (Pair<String, String> connection : connectedPanels) {
            String panel1 = connection.getFirst();
            String panel2 = connection.getSecond();
            graph.putIfAbsent(panel1, new ArrayList<>());
            graph.putIfAbsent(panel2, new ArrayList<>());
            graph.get(panel1).add(panel2);
            graph.get(panel2).add(panel1); // Assuming bidirectional connection
        }
    }

    public String shortestPath(String source, String destination) {
        Map<String, String> parentMap = new HashMap<>();
        Queue<String> queue = new LinkedList<>();
        Set<String> visited = new HashSet<>();

        queue.offer(source);
        visited.add(source);
        boolean found = false;

        while (!queue.isEmpty()) {
            String currentPanel = queue.poll();
            if (currentPanel.equals(destination)) {
                found = true;
                break;
            }
            for (String neighbor : graph.getOrDefault(currentPanel, Collections.emptyList())) {
                if (!visited.contains(neighbor)) {
                    queue.offer(neighbor);
                    visited.add(neighbor);
                    parentMap.put(neighbor, currentPanel);
                }
            }
        }

        if (!found) {
            return "No path found";
        }

        // Reconstruct the path from destination to source
        StringBuilder pathBuilder = new StringBuilder(destination);
        String parent = parentMap.get(destination);
        while (parent != null) {
            pathBuilder.insert(0, ";").insert(0, parent);
            parent = parentMap.get(parent);
        }

        return pathBuilder.toString();
    }

    public boolean contains(String path, String panel) {
        String[] p = path.split(";");
        for (String s : p){
            if (s.equals(panel)){
                return true;
            }
        }
        return false;
    }
}