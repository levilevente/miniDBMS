package Server;

import Client.GraphicUserInterface.Editor.VQD.Algorithms.Pair;
import Interpreter.*;
import Server.DataStructures.Attribute;
import Server.DataStructures.Database;
import Server.DataStructures.Index;
import Server.DataStructures.Table;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.FindIterable;
import org.bson.Document;

import javax.sound.midi.Soundbank;
import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.*;

public class Server extends Thread {
    private boolean running;
    private final Interpreter interpreter;
    private MongoManager mongoManager;
    private final HashMap<String, Database> dbs;
    private List<Index> indexes;
    private String activeDb;
    private File indexFile;

    private ObjectMapper objectMapper;

    public Server() {
        super();
        running = true;
        interpreter = new Interpreter();
        try {
            mongoManager = new MongoManager();
        } catch (Exception e) {
            System.out.println("Error");
        }
        dbs = new HashMap<>();
        indexes = new ArrayList<>(0);
        activeDb = "master";
        loadData();
    }

    /**
     * Script execution function
     */
    public String scriptReceived(String script) {
        ArrayList<Command> commands = interpreter.interpret(script);
        boolean errorOccurred = false;
        objectMapper = new ObjectMapper();
        //String exitMessage = "";
        StringBuilder exitMessage = new StringBuilder();
        String path = "miniABKR_Server/src/main/java/Data/";
        Command cmd = null;
        for (int k = 0; k < commands.size(); ++k) {
            cmd = commands.get(k);
            switch (cmd.getType()) {

                case "SELECT":
                    // 1. Kivesszuk a base tablat es lemasoljuk (sablont)
                    // 2. Hozzafuzzuk a joinolt tablakat egyenkent, Nem most joinolunk
                    // Ket tablabol mindig egy ujabb tabla lesz
                    // 3. Lekerjuk az adatokat a mongoDB-bol
                    // 4. Alkalmazzuk a filtereket
                    // 5. Kivalasszuk a megfelelo oszlopokat

                    /*
                        SELECT attributum2
                        FROM tabla
                        WHERE attributum1 = 'Bukott diak!!!'

                        - a base tablat ugy olvassuk ki, hogy megnezzuk ha a where zaradekban szereplo elemekre van-e letrehozva index file. Ha van akkor ezt hasznaljuk arra, hogy az elemeket kiolvassuk.
                        - ha nincs letrehozva index akkor rendre vesszuk a megszoritasokat a wher-bol es az elsore ha van index letrehozva akkor arra meg alkalmazhatjuk de tovabb mar nem.

                    */


                    Select select = (Select) cmd;

                    Table baseTable = dbs.get(activeDb).getTable(select.getTable());
                    if (baseTable == null) {
                        errorOccurred = true;
                        exitMessage.append("Error: Table ").append(select.getTable()).append(" doesn't exist\n");
                        break;
                    }

                    boolean isStar = select.getFields().getFirst().getAttrName().equals("*");
                    if (isStar) {
                        ArrayList<Select.Field> fields = select.getFields();
                        fields.clear();
                        // Join eseten a tobbi attr is
                        for (Attribute attr : baseTable.getAttributes()) {
                            fields.add(new Select.Field(attr.getName(), baseTable.getName(), "", ""));
                        }

                        for (String joinTable : select.getJoinedTables()) {
                            Table table = dbs.get(activeDb).getTable(joinTable.split("#")[0]);
                            for (Attribute attr : table.getAttributes()) {
                                fields.add(new Select.Field(attr.getName(), table.getName(), "", ""));
                            }
                        }
                    }

                    findMyParent(select.getFields(), select.getTable(), select.getJoinedTables());
                    for (Select.Field field : select.getFields()) {
                        // check if every attribute has parent
                        if (field.getParentTable().isEmpty()) {
                            errorOccurred = true;
                            exitMessage.append("Error: Ambiguous usage of attribute ").append(field.getAttrName()).append("\n");
                            break;
                        }
                    }

                    if (errorOccurred) {
                        break;
                    }

                    StringBuilder selectResult = new StringBuilder();
                    selectResult.append("SELECTRESULT\n");

                    // JOIN => table

                    Table mergedTable = new Table("mergedTables", new ArrayList<>(baseTable.getAttributes()));

                    ArrayList<Table> mergedTables = new ArrayList<>();

                    ArrayList<Pair<Select.Field, Select.Field>> joinFilters = new ArrayList<>();

                    for (String join : select.getJoinedTables()) {
                        Table table = dbs.get(activeDb).getTable(join.split("#")[0]);
                        if (table == null) {
                            errorOccurred = true;
                            exitMessage.append("Error: No such table was found: '").append(join.split("#")[0]).append("'\n");
                            break;
                        }
                        Select.Field leftField = Select.Field.getField(join.split("#")[1]);
                        if (leftField == null || !leftField.getAlias().isEmpty() || !leftField.getAggregateFun().isEmpty()) {
                            errorOccurred = true;
                            exitMessage.append("Error: Cannot interpret field: '").append(join.split("#")[1]).append("'\n");
                            break;
                        }
                        Select.Field rightField = Select.Field.getField(join.split("#")[2]);
                        if (rightField == null || !rightField.getAlias().isEmpty() || !rightField.getAggregateFun().isEmpty()) {
                            errorOccurred = true;
                            exitMessage.append("Error: Cannot interpret field: '").append(join.split("#")[2]).append("'\n");
                            break;
                        }
                        ArrayList<Select.Field> joinFields = new ArrayList<>();
                        joinFields.add(leftField);
                        joinFields.add(rightField);
                        findMyParent(joinFields, baseTable.getName(), select.getJoinedTables());

                        for (Select.Field field : joinFields) {
                            // check if every attribute has parent
                            if (field.getParentTable().isEmpty()) {
                                errorOccurred = true;
                                exitMessage.append("Error: Ambiguous usage of attribute ").append(field.getAttrName()).append("\n");
                                break;
                            }
                            System.out.println(STR."JOIN:\{field.getAttrName()} from \{field.getParentTable()}");
                        }
                        if (errorOccurred) {
                            break;
                        }

                        Attribute baseAttr;
                        Attribute joinAttr;

                        // Deciding which attribute is from the new table

                        if (mergedTables.contains(dbs.get(activeDb).getTable(leftField.getParentTable())) || baseTable.getName().equals(leftField.getParentTable())) {
                            baseAttr = mergedTable.getAttribute(leftField.getAttrName());
                            joinAttr = table.getAttribute(rightField.getAttrName());
                            joinFilters.add(new Pair<>(leftField, rightField));
                        } else {
                            baseAttr = mergedTable.getAttribute(rightField.getAttrName());
                            joinAttr = table.getAttribute(leftField.getAttrName());
                            joinFilters.add(new Pair<>(rightField, leftField));
                        }

//                        if(baseAttr.getType().equals(joinAttr.getType())){
//                            errorOccurred = true;
//                            exitMessage.append("Error: Type mismatch when joining '").append(table.getName()).append("'\n");
//                            break;
//                        }

                        mergedTables.add(table);
                    }
                    if (errorOccurred) {
                        break;
                    }

                    // mergedTable: every attribute from each joined table
                    // mergedTables: a list of original tables from the join clauses, baseTable excluded

                    boolean mightyIsTableJoined = !select.getJoinedTables().isEmpty();

                    ArrayList<String> indexAttributes = new ArrayList<>();
                    //for (Select.Filter filter : select.getFilters()) {
                    for (int i = 0; i < select.getFilters().size(); i++) {

                        Select.Filter filter = select.getFilters().get(i);
                        if (Objects.equals(filter.getLeftType(), "ATTR") && !Objects.equals(filter.getRightType(), "ATTR")) {
                            // the left filter attribute is an attribute and the right one is not an attribute
                            if (filter.getLeftTable().isEmpty()) {
                                Table refTable = findRefTable(filter.getLeft(), select.getJoinedTables(), baseTable.getName());
                                if (refTable == null) {
                                    errorOccurred = true;
                                    exitMessage.append("Error: Attribute ").append(filter.getLeft()).append(" has no reference to a table\n");
                                    break;
                                } else {
                                    filter.setLeftTable(refTable.getName());
                                    indexAttributes.add(filter.getLeft());
                                }
                            }
                        }
                        if (!Objects.equals(filter.getRightType(), "ATTR") && Objects.equals(filter.getRightType(), "ATTR")) {
                            // the left filter attribute is not an attribute and the right one is an attribute
                            if (filter.getRightTable().isEmpty()) {
                                Table refTable = findRefTable(filter.getRight(), select.getJoinedTables(), baseTable.getName());
                                if (refTable == null) {
                                    errorOccurred = true;
                                    exitMessage.append("Error: Attribute ").append(filter.getRight()).append(" has no reference to a table\n");
                                    break;
                                } else {
                                    filter.setRightTable(refTable.getName());
                                    indexAttributes.add(filter.getRight());
                                }
                            }
                        }
                        if (Objects.equals(filter.getLeftType(), "ATTR") && Objects.equals(filter.getRightType(), "ATTR")) {
                            // the left filter attribute is an attribute and the right one is an attribute
                            if (filter.getRightTable().isEmpty()) {
                                Table refTable = findRefTable(filter.getRight(), select.getJoinedTables(), baseTable.getName());
                                if (refTable == null) {
                                    errorOccurred = true;
                                    exitMessage.append("Error: Attribute ").append(filter.getRight()).append(" has no reference to a table\n");
                                    break;
                                } else {
                                    filter.setRightTable(refTable.getName());
                                }
                            }
                            if (filter.getLeftTable().isEmpty()) {
                                Table refTable = findRefTable(filter.getLeft(), select.getJoinedTables(), baseTable.getName());
                                if (refTable == null) {
                                    errorOccurred = true;
                                    exitMessage.append("Error: Attribute ").append(filter.getLeft()).append(" has no reference to a table\n");
                                    break;
                                } else {
                                    filter.setLeftTable(refTable.getName());
                                    indexAttributes.add(filter.getLeft());
                                    indexAttributes.add(filter.getRight());
                                }
                            }
                        }
                        if (!Objects.equals(filter.getLeftType(), "ATTR") && !Objects.equals(filter.getRightType(), "ATTR")) {
                            // the left filter attribute is not an attribute and the right one is not an attribute
                            if ((Objects.equals(filter.getLeftType(), "STRING") && !Objects.equals(filter.getRightType(), "STRING")) ||
                                    (!Objects.equals(filter.getLeftType(), "STRING") && Objects.equals(filter.getRightType(), "STRING"))) {
                                errorOccurred = true;
                                exitMessage.append("Error: Type mismatch\n");
                                break;
                            }

                            if (filter.compare(filter.getLeft(), filter.getRight())) {
                                select.getFilters().remove(filter);
                            } else {
                                // Elkuldjuk az ures headert
                            }
                        }
                    }
                    ArrayList<HashMap<String, String>> finalCollection;

                    if (mightyIsTableJoined) {
                        finalCollection = insertIDIntoDocument(mongoManager.getObjects(activeDb, baseTable.getName()), baseTable);

                        for (Table joinTable : mergedTables) {
                            Pair<Select.Field, Select.Field> filter = joinFilters.get(mergedTables.indexOf(joinTable));
                            String mightyResponse2 = scriptReceived(STR."CREATE INDEX autojoin\{filter.getSecond().getParentTable()} ON \{filter.getSecond().getParentTable()} (\{filter.getSecond().getAttrName()});");
                            if (mightyResponse2.contains("Error")) {
                                // System.out.println("Create auto join index error: " + mightyResponse2);
                            }

                            // Finding index for right value
                            String indexNameRight = null;
                            boolean isRightPK = false;
                            if (!joinTable.getAttribute(filter.getSecond().getAttrName()).getPK().isEmpty() && joinTable.getAttributes().stream().filter(a -> !a.getPK().isEmpty()).count() == 1) {
                                indexNameRight = joinTable.getName();
                                isRightPK = true;
                            } else {
                                for (Index index : indexes) {
                                    if (index.getRefDb().equals(activeDb) && index.getRefTable().equals(joinTable.getName()) && index.getRefAttr().size() == 1 && index.getRefAttr().getFirst().equals(filter.getSecond().getAttrName())) {
                                        indexNameRight = STR."index#\{index.getName()}#\{index.getRefTable()}#\{index.getRefAttr().getFirst()}";
                                    }
                                }
                            }

                            FindIterable<Document> indexCollection = mongoManager.getObjects(activeDb, indexNameRight);

                            if (isRightPK) {
                                // indexCollection is a master table, not an index collection
                                int n = finalCollection.size();
                                ArrayList<HashMap<String, String>> matchedLines = new ArrayList<>();
                                for (Document rightJoinLine : indexCollection) {
                                    String id = rightJoinLine.getString("_id");
                                    for (int i = 0; i < n; i++) {
                                        HashMap<String, String> masterDocument = getDocumentAsHashMap(rightJoinLine, joinTable);
                                        if (!rightJoinLine.getString("_id").equals(finalCollection.get(i).get(filter.getFirst().getParentTable() + "." + filter.getFirst().getAttrName()))) {
//                                            finalCollection.get(i).remove(finalCollection.get(i));
//                                            i--;
//                                            break;
                                        } else {
                                            matchedLines.add(finalCollection.get(i));
                                            if (finalCollection.get(i).containsKey(filter.getSecond().getParentTable() + "." + filter.getSecond().getAttrName())) {
                                                finalCollection.add(new HashMap<>(finalCollection.get(i)));
                                                finalCollection.getLast().putAll(masterDocument);
                                                matchedLines.add(finalCollection.getLast());
                                            } else {
                                                //
                                                finalCollection.get(i).putAll(masterDocument);
                                            }
                                        }
                                    }
                                }
                                for (int i = 0; i < finalCollection.size(); i++) {
                                    HashMap<String, String> m = finalCollection.get(i);
                                    if (!matchedLines.contains(m)) {
                                        finalCollection.remove(m);
                                        --i;
                                    }
                                }
                            } else {
                                // indexCollection is an index created on filter.getSecond()
                                int n = finalCollection.size();
                                ArrayList<HashMap<String, String>> matchedLines = new ArrayList<>();
                                for (Document rightJoinLine : indexCollection) {
                                    String[] ids = rightJoinLine.getString("value").split("#");
                                    for (String id : ids) {
                                        for (int i = 0; i < n; i++) {
                                            HashMap<String, String> masterDocument = getDocumentAsHashMap(mongoManager.getDocument(activeDb, joinTable.getName(), id), joinTable);
                                            if (!masterDocument.get(filter.getSecond().getParentTable() + "." + filter.getSecond().getAttrName()).equals(finalCollection.get(i).get(filter.getFirst().getParentTable() + "." + filter.getFirst().getAttrName()))) {
//                                            finalCollection.get(i).remove(finalCollection.get(i));
//                                            i--;
//                                            break;
                                            } else {
                                                matchedLines.add(finalCollection.get(i));
                                                if (finalCollection.get(i).containsKey(filter.getSecond().getParentTable() + "." + filter.getSecond().getAttrName())) {
                                                    finalCollection.add(new HashMap<>(finalCollection.get(i)));
                                                    finalCollection.getLast().putAll(masterDocument);
                                                    matchedLines.add(finalCollection.getLast());
                                                } else {
                                                    //
                                                    finalCollection.get(i).putAll(masterDocument);
                                                }
                                            }
                                        }
                                    }
                                }
                                for (int i = 0; i < finalCollection.size(); i++) {
                                    HashMap<String, String> m = finalCollection.get(i);
                                    if (!matchedLines.contains(m)) {
                                        finalCollection.remove(m);
                                        --i;
                                    }
                                }
                            }
                            mergedTable.getAttributes().addAll(joinTable.getAttributes());
                        }

                        // itt volt egy kis gebasz
                    } else {

                        Table finalTable = baseTable;

                        // vegigmegyunk a where-nek a megszoritasain es megnezzuk ha van-e az osszes attributumra EGY index letrehozva;
                        Index selectIndex = null;
                        for (Index indexIter : indexes) {
                            if (!indexIter.getRefTable().equals(baseTable.getName()) || indexAttributes.size() != indexIter.getRefAttr().size()) {
                                continue;
                            }
                            boolean indexFound = true;
                            for (String attr : indexAttributes) {
                                if (!indexIter.getRefAttr().contains(attr)) {
                                    indexFound = false;
                                    break;
                                }
                            }
                            if (indexFound) {
                                selectIndex = indexIter;
                            }
                        }

                        if (selectIndex != null) {
                            FindIterable<Document> indexItems = mongoManager.getValuesFromIndex(activeDb, selectIndex);
                            if (indexItems == null) {
                                errorOccurred = true;
                                exitMessage.append("Error: Index file exists, but could not be found in MongoDB\n");
                                break;
                            }

                            ArrayList<Document> items = new ArrayList<Document>();
                            indexItems.forEach(items::add);
                            // Applying filters on the data

                            ArrayList<String> attributeNames = (ArrayList<String>) selectIndex.getRefAttr();
                            for (int i = 0; i < items.size(); i++) {

                                ArrayList<String> ids = new ArrayList<>(); //(ArrayList<String>) Arrays.asList(items.get(i).getString("_id").split(";"));
                                String[] fields = items.get(i).getString("_id").split(";");
                                for (int j = 0; j < fields.length; j++) {
                                    ids.add(fields[j]);
                                }
                                int filtersApproved = 0;
                                for (Select.Filter filter : select.getFilters()) {
                                    String leftValue, rightValue;
                                    if (filter.getLeftType().equals("ATTR")) {
                                        leftValue = ids.get(attributeNames.indexOf(filter.getLeft()));
                                    } else {
                                        leftValue = filter.getLeft();
                                    }
                                    if (filter.getRightTable().equals("ATTR")) {
                                        rightValue = ids.get(attributeNames.indexOf(filter.getRight()));
                                    } else {
                                        rightValue = filter.getRight();
                                    }

                                    if (filter.compare(leftValue, rightValue)) {
                                        filtersApproved++;
                                    } else {
                                        break;
                                    }
                                }
                                // if the line doesn't respect all filters we remove it and in the end the items will contain only the wanted lines
                                if (filtersApproved != select.getFilters().size()) {
                                    items.remove(i);
                                    --i;
                                }
                            }
                            finalCollection = insertIDIntoDocument(items, baseTable);

                            /*// count the numbers of the primary keys, to know how much do we need to know how much do we need to decrease
                            // when we calculate the position of the attributes from selection
                            int primaryKeyCount = 0;
                            HashMap<String, Integer> primaryKeysForHELP = new HashMap<String, Integer>();
                            for (Attribute attribute : baseTable.getAttributes()) {
                                if (!attribute.getPK().isEmpty()) {
                                    primaryKeysForHELP.put(attribute.getName(), primaryKeyCount);
                                    primaryKeyCount++;
                                }
                            }


                            // now whe have the lines from the fields which correspond to the given filters
                            // we need to search in the master collection to take out the columns which are given in the selection SHALALLED



                            ArrayList<Integer> selectedColumns = new ArrayList<>();
                            LinkedList<String> idColumns = new LinkedList<String>();
                            for (Select.Field field : select.getFields()) {
                                for (Attribute attr : baseTable.getAttributes()) {
                                    if (attr.getName().equals(field.getAttrName())) {
                                        if (!attr.getPK().isEmpty()) {
                                            // if the added attribute is the primary key, we add the primary key to the result as a -1 so we can
                                            // handle it in the next for loop
                                            selectResult.append(field.getAlias().isEmpty() ? attr.getName() : field.getAlias()).append(";");
                                            selectedColumns.add(-1);
                                            idColumns.add(attr.getName());
                                        } else {
                                            selectResult.append(field.getAlias().isEmpty() ? attr.getName() : field.getAlias()).append(";");
                                            selectedColumns.add(baseTable.getAttributes().indexOf(attr) - primaryKeyCount);
                                        }
                                    }
                                }
                            }

                            selectResult.append("\n");
                            for (Document document : items) {
                                String[] ids = document.getString("value").split("#");
                                for (String id : ids) {
                                    String[] row = mongoManager.getValue(activeDb, baseTable.getName(), id).split(";");
                                    LinkedList<String> idColumnsCopy = new LinkedList<>(idColumns);
                                    for (Integer selectedColumn : selectedColumns) {
                                        if (selectedColumn == -1) {
                                            selectResult.append(id.split(";")[primaryKeysForHELP.get(idColumnsCopy.pop())]).append(";");
                                        } else {
                                            selectResult.append(row[selectedColumn]).append(";");
                                        }
                                    }
                                    selectResult.append("\n");
                                }
                            }*/

                        } else {

                            Index selectPartialIndex = null;
                            int maxAttrCount = 0;
                            for (Index indexIter : indexes) {
                                if (!indexIter.getRefTable().equals(baseTable.getName()) || indexAttributes.size() <= indexIter.getRefAttr().size()) {
                                    continue;
                                }
                                int attrMatchCount = 0;
                                for (String attr : indexAttributes) {
                                    if (indexIter.getRefAttr().contains(attr)) {
                                        ++attrMatchCount;
                                    }
                                }
                                if (attrMatchCount == indexIter.getRefAttr().size() && attrMatchCount > maxAttrCount) {
                                    selectPartialIndex = indexIter;
                                    maxAttrCount = attrMatchCount;
                                }
                            }


                            ArrayList<Document> masterRows = null;
                            if (selectPartialIndex != null) {
                                FindIterable<Document> indexItems = mongoManager.getValuesFromIndex(activeDb, selectPartialIndex);
                                if (indexItems == null) {
                                    errorOccurred = true;
                                    exitMessage.append("Error: Partial index file exists, but could not be found in MongoDB\n");
                                    break;
                                }


                                ArrayList<Document> items = new ArrayList<Document>();
                                indexItems.forEach(items::add);
                                // Applying filters on the data

                                ArrayList<String> attributeNames = (ArrayList<String>) selectPartialIndex.getRefAttr();
                                for (int f = 0; f < select.getFilters().size(); ++f) {
                                    Select.Filter filter = select.getFilters().get(f);
                                    if ((filter.getLeftType().equals("ATTR") && !selectPartialIndex.getRefAttr().contains(filter.getLeft())) ||
                                            (filter.getRightType().equals("ATTR") && !selectPartialIndex.getRefAttr().contains(filter.getRight()))) {
                                        continue;
                                    }
                                    int filtersApproved = 0;
                                    for (int i = 0; i < items.size(); i++) {
                                        String leftValue, rightValue;
                                        ArrayList<String> ids = new ArrayList<>(); //(ArrayList<String>) Arrays.asList(items.get(i).getString("_id").split(";"));
                                        String[] fields = items.get(i).getString("_id").split(";");
                                        for (int j = 0; j < fields.length; j++) {
                                            ids.add(fields[j]);
                                        }
                                        if (filter.getLeftType().equals("ATTR")) {
                                            leftValue = ids.get(attributeNames.indexOf(filter.getLeft()));
                                        } else {
                                            leftValue = filter.getLeft();
                                        }
                                        if (filter.getRightType().equals("ATTR")) {
                                            rightValue = ids.get(attributeNames.indexOf(filter.getRight()));
                                        } else {
                                            rightValue = filter.getRight();
                                        }

                                        if (!filter.compare(leftValue, rightValue)) {
                                            items.remove(i);
                                            --i;
                                        }
                                    }

                                    select.getFilters().remove(f);
                                    --f;
                                }

                                masterRows = new ArrayList<>();
                                for (Document document : items) {
                                    String[] ids = document.getString("value").split("#");
                                    for (String id : ids) {
                                        Document originalDocument = mongoManager.getDocument(activeDb, baseTable.getName(), id);
                                        masterRows.add(originalDocument);
                                    }
                                }
                            }

                            if (masterRows == null) {
                                FindIterable<Document> allDocs = mongoManager.getObjects(activeDb, baseTable.getName());
                                masterRows = new ArrayList<>();
                                allDocs.forEach(masterRows::add);
                            }

                            // count the numbers of the primary keys, to know how much do we need to know how much do we need to decrease
                            // when we calculate the position of the attributes from selection
                            int primaryKeyCount = 0;
                            HashMap<String, Integer> primaryKeysForHELP = new HashMap<String, Integer>();
                            for (Attribute attribute : baseTable.getAttributes()) {
                                if (!attribute.getPK().isEmpty()) {
                                    primaryKeysForHELP.put(attribute.getName(), primaryKeyCount);
                                    primaryKeyCount++;
                                }
                            }

                            for (int i = 0; i < masterRows.size(); ++i) {
                                Document document = masterRows.get(i);
                                for (Select.Filter filter : select.getFilters()) {
                                    String leftValue, rightValue;
                                    if (filter.getLeftType().equals("ATTR")) {
                                        if (!baseTable.getAttribute(filter.getLeft()).getPK().isEmpty()) {
                                            // left value is a primary key
                                            leftValue = document.getString("_id").split(";")[primaryKeysForHELP.get(filter.getLeft())];
                                        } else {
                                            // left value is not a primary key
                                            leftValue = document.getString("value").split(";")[baseTable.getAttributes().indexOf(baseTable.getAttribute(filter.getLeft())) - primaryKeyCount];
                                        }
                                    } else {
                                        leftValue = filter.getLeft();
                                    }

                                    if (filter.getRightType().equals("ATTR")) {
                                        if (!baseTable.getAttribute(filter.getRight()).getPK().isEmpty()) {
                                            // right value is a primary key
                                            rightValue = document.getString("_id").split(";")[primaryKeysForHELP.get(filter.getRight())];
                                        } else {
                                            // right value is not a primary key
                                            rightValue = document.getString("value").split(";")[baseTable.getAttributes().indexOf(baseTable.getAttribute(filter.getRight())) - primaryKeyCount];
                                        }
                                    } else {
                                        rightValue = filter.getRight();
                                    }

                                    if (!filter.compare(leftValue, rightValue)) {
                                        masterRows.remove(i);
                                        --i;
                                        break;
                                    }
                                }
                            }
                            finalCollection = insertIDIntoDocument(masterRows, baseTable);
                        }


                            /*
                            // now whe have the lines from the fields which correspond to the given filters
                            // we need to search in the master collection to take out the columns which are given in the selection SHALALLED

                            ArrayList<Integer> selectedColumns = new ArrayList<>();
                            LinkedList<String> idColumns = new LinkedList<String>();
                            for (Select.Field field : select.getFields()) {
                                for (Attribute attr : baseTable.getAttributes()) {
                                    if (attr.getName().equals(field.getAttrName())) {
                                        if (!attr.getPK().isEmpty()) {
                                            // if the added attribute is the primary key, we add the primary key to the result as a -1 so we can
                                            // handle it in the next for loop
                                            selectResult.append(field.getAlias().isEmpty() ? attr.getName() : field.getAlias()).append(";");
                                            selectedColumns.add(-1);
                                            idColumns.add(attr.getName());
                                        } else {
                                            selectResult.append(field.getAlias().isEmpty() ? attr.getName() : field.getAlias()).append(";");
                                            selectedColumns.add(baseTable.getAttributes().indexOf(attr) - primaryKeyCount);
                                        }
                                    }
                                }
                            }

                            selectResult.append("\n");
                            for (Document document : masterRows) {
                                String[] ids = document.getString("_id").split("#");
                                for (String id : ids) {
                                    String[] row = document.getString("value").split(";");
                                    LinkedList<String> idColumnsCopy = new LinkedList<>(idColumns);
                                    for (Integer selectedColumn : selectedColumns) {
                                        if (selectedColumn == -1) {
                                            selectResult.append(id.split(";")[primaryKeysForHELP.get(idColumnsCopy.pop())]).append(";");
                                        } else {
                                            selectResult.append(row[selectedColumn]).append(";");
                                        }
                                    }
                                    selectResult.append("\n");
                                }
                            }
                        }
                    }
                    // GROUP BY
                    if(!select.getGroupByFields().isEmpty()) {
                        findMyParent(select.getGroupByFields(), baseTable.getName(), select.getJoinedTables());

                        ArrayList<String> sortOrder = new ArrayList<>();

                        for (Select.Field field : select.getGroupByFields()) {
                            if (field.getParentTable().isEmpty()) {
                                errorOccurred = true;
                                exitMessage.append("Error: Attribute ").append(field.getAttrName()).append(" doesn't have a parrent table");
                                break;
                            }
                            sortOrder.add(field.getParentTable() + "." + field.getAttrName());
                        }
                        if (errorOccurred) {
                            break;
                        }

                        for (String AttrInOrder : sortOrder) {
                            finalCollection.sort(new HashMapComparator(AttrInOrder));
                        }


                        int beginIndex = 0;
                        int endIndex = 0;
                        for (int i = 1; i <= finalCollection.size(); i++) {
                            boolean sameRows = true;
                            for (Select.Field field : select.getFields()) {
                                if (!field.getAggregateFun().isEmpty()) {
                                    continue;
                                }
                                if (!finalCollection.get(beginIndex).get(field.getParentTable() + "." + field.getAttrName()).equals(finalCollection.get(i - 1).get(field.getParentTable() + "." + field.getAttrName()))) {
                                    sameRows = false;
                                }
                            }
                            if (sameRows) {
                                if(i != finalCollection.size()){
                                    continue;
                                }
                                i++;
                            }
                            endIndex = i - 1;
                            HashMap<String, String> currentLine = new HashMap<>(finalCollection.get(beginIndex));
                            for (Select.Field aggregateFunction : select.getFields()) {
                                if (!aggregateFunction.getAggregateFun().isEmpty()) {
                                    String result = applyAggregateFunction(finalCollection, aggregateFunction.getAggregateFun(), aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName(), beginIndex, endIndex - 1);
                                    currentLine.put(aggregateFunction.getAggregateFun() + "(" + aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName() + ")", result);
                                    // finalCollection.add(beginIndex, currentLine);
                                } else if (!sortOrder.contains(aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName())) {
                                    // if the group by does not contain the attribute, neither an aggregate function
                                    errorOccurred = true;
                                    exitMessage.append("Error: Column ").append(aggregateFunction.getParentTable()).append(".").append(aggregateFunction.getAttrName()).append(" is invalid in the select list because it is not contained in either an aggregate function or the GROUP BY clause\n");
                                    break;
                                }
                            }
                            if (errorOccurred) {
                                break;
                            }
                            // itt nekunk a current line-ba benne lesz az aggregalt functionos eredmeny egy hasmapbe. most ki kell torolni a tobbit
                            if(endIndex - beginIndex > 1){
                                finalCollection.removeAll(finalCollection.subList(beginIndex, endIndex));
                                finalCollection.add(beginIndex, currentLine);
                            } else {
                                finalCollection.set(beginIndex, currentLine);
                            }
                            beginIndex++;
                            i = beginIndex;
                        }
                        */
                    }
/*
                    // select header
                    for (Select.Field field : select.getFields()) {
                        selectResult.append(field.getAlias().isEmpty() ? field.getParentTable() + "." + field.getAttrName() : field.getAlias()).append(";");
                    }
                    selectResult.append("\n");
                    // where
                    for (int i = 0; i < finalCollection.size(); i++) {
                        int filtersApproved = 0;
                        for (Select.Filter filter : select.getFilters()) {
                            String leftValue, rightValue;
                            if (filter.getLeftType().equals("ATTR")) {
                                leftValue = finalCollection.get(i).get(filter.getLeftTable() + "." + filter.getLeft());
                            } else {
                                leftValue = filter.getLeft();
                            }
                            if (filter.getRightTable().equals("ATTR")) {
                                rightValue = finalCollection.get(i).get(filter.getRightTable() + "." + filter.getRight());
                            } else {
                                rightValue = filter.getRight();
                            }

                            if (filter.compare(leftValue, rightValue)) {
                                filtersApproved++;
                            } else {
                                break;
                            }
                        }
                        if (filtersApproved != select.getFilters().size()) {
                            finalCollection.remove(i);
                            i--;
                            continue;
                        }
                        // select
                        for (Select.Field field : select.getFields()) {
                            if(field.getAggregateFun().isEmpty()){
                                selectResult.append(finalCollection.get(i).get(field.getParentTable() + "." + field.getAttrName())).append(";");
                            }else{
                                selectResult.append(finalCollection.get(i).get(field.getAggregateFun() + "(" + field.getParentTable() + "." + field.getAttrName() + ")")).append(";");
                            }

                        }
                        selectResult.append("\n");
                    }*/

                    // GROUP BY
                    if(!select.getGroupByFields().isEmpty()) {
                        findMyParent(select.getGroupByFields(), baseTable.getName(), select.getJoinedTables());

                        ArrayList<String> sortOrder = new ArrayList<>();

                        for (Select.Field field : select.getGroupByFields()) {
                            if (field.getParentTable().isEmpty()) {
                                errorOccurred = true;
                                exitMessage.append("Error: Attribute ").append(field.getAttrName()).append(" doesn't have a parrent table");
                                break;
                            }
                            sortOrder.add(field.getParentTable() + "." + field.getAttrName());
                        }
                        if (errorOccurred) {
                            break;
                        }

                        for (String AttrInOrder : sortOrder) {
                            finalCollection.sort(new HashMapComparator(AttrInOrder));
                        }


                        int beginIndex = 0;
                        int endIndex = 0;
                        for (int i = 1; i <= finalCollection.size(); i++) {
                            boolean sameRows = true;
                            for (Select.Field field : select.getFields()) {
                                if (!field.getAggregateFun().isEmpty()) {
                                    continue;
                                }
                                if (!finalCollection.get(beginIndex).get(field.getParentTable() + "." + field.getAttrName()).equals(finalCollection.get(i - 1).get(field.getParentTable() + "." + field.getAttrName()))) {
                                    sameRows = false;
                                }
                            }
                            if (sameRows) {
                                if(i != finalCollection.size()){
                                    continue;
                                }
                                i++;
                            }
                            endIndex = i - 1;
                            HashMap<String, String> currentLine = new HashMap<>(finalCollection.get(beginIndex));
                            for (Select.Field aggregateFunction : select.getFields()) {
                                if (!aggregateFunction.getAggregateFun().isEmpty()) {
                                    String result = applyAggregateFunction(finalCollection, aggregateFunction.getAggregateFun(), aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName(), beginIndex, endIndex - 1);
                                    currentLine.put(aggregateFunction.getAggregateFun() + "(" + aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName() + ")", result);
                                    // finalCollection.add(beginIndex, currentLine);
                                } else if (!sortOrder.contains(aggregateFunction.getParentTable() + "." + aggregateFunction.getAttrName())) {
                                    // if the group by does not contain the attribute, neither an aggregate function
                                    errorOccurred = true;
                                    exitMessage.append("Error: Column ").append(aggregateFunction.getParentTable()).append(".").append(aggregateFunction.getAttrName()).append(" is invalid in the select list because it is not contained in either an aggregate function or the GROUP BY clause\n");
                                    break;
                                }
                            }
                            if (errorOccurred) {
                                break;
                            }
                            // itt nekunk a current line-ba benne lesz az aggregalt functionos eredmeny egy hasmapbe. most ki kell torolni a tobbit
                            if(endIndex - beginIndex > 1){
                                finalCollection.removeAll(finalCollection.subList(beginIndex, endIndex));
                                finalCollection.add(beginIndex, currentLine);
                            } else {
                                finalCollection.set(beginIndex, currentLine);
                            }
                            beginIndex++;
                            i = beginIndex;
                        }
                    }

                    // select header
                    boolean isAggregateFunctionApplied = false;
                    for (Select.Field field : select.getFields()) {
                        selectResult.append(field.getAlias().isEmpty() ? field.getParentTable() + "." + field.getAttrName() : field.getAlias()).append(";");
                        if(isAggregateFunctionApplied && field.getAggregateFun().isEmpty()){
                            errorOccurred = true;
                            exitMessage.append("Error: Each field must contain aggregate function\n");
                            break;
                        }
                        if(!field.getAggregateFun().isEmpty() && !mightyIsTableJoined){
                            isAggregateFunctionApplied = true;
                        }
                    }
                    selectResult.append("\n");
                    // where
                    for (int i = 0; i < finalCollection.size(); i++) {
                        int filtersApproved = 0;
                        for (Select.Filter filter : select.getFilters()) {
                            String leftValue, rightValue;
                            if (filter.getLeftType().equals("ATTR")) {
                                leftValue = finalCollection.get(i).get(filter.getLeftTable() + "." + filter.getLeft());
                            } else {
                                leftValue = filter.getLeft();
                            }
                            if (filter.getRightTable().equals("ATTR")) {
                                rightValue = finalCollection.get(i).get(filter.getRightTable() + "." + filter.getRight());
                            } else {
                                rightValue = filter.getRight();
                            }

                            if (filter.compare(leftValue, rightValue)) {
                                filtersApproved++;
                            } else {
                                break;
                            }
                        }
                        if (filtersApproved != select.getFilters().size()) {
                            finalCollection.remove(i);
                            i--;
                            continue;
                        }
                    }

                    if(isAggregateFunctionApplied){
                        HashMap<String, String> row = new HashMap<>();
                        for (Select.Field field : select.getFields()) {
                            row.put(field.getAggregateFun() + "(" + field.getParentTable() + "." + field.getAttrName() + ")", applyAggregateFunction(finalCollection, field.getAggregateFun(), field.getParentTable() + "." + field.getAttrName(), 0, finalCollection.size() - 1));
                        }
                        finalCollection.clear();
                        finalCollection.add(row);
                    }

                    for (HashMap<String, String> stringStringHashMap : finalCollection) {
                        // select
                        for (Select.Field field : select.getFields()) {
                            if (field.getAggregateFun().isEmpty()) {
                                selectResult.append(stringStringHashMap.get(field.getParentTable() + "." + field.getAttrName())).append(";");
                            } else {
                                selectResult.append(stringStringHashMap.get(field.getAggregateFun() + "(" + field.getParentTable() + "." + field.getAttrName() + ")")).append(";");
                            }

                        }
                        selectResult.append("\n");
                    }
                    selectResult.append("SELECTRESULT\n");
                    exitMessage.append(selectResult);
                    break;

                case "CREATE DATABASE":
                    if (!dbs.containsKey(cmd.getName().toLowerCase())) {
                        Database db = new Database(cmd.getName().toLowerCase());
                        dbs.put(cmd.getName().toLowerCase(), db);
                        ObjectMapper objectMapper = new ObjectMapper();
                        try {
                            File outputFile = new File(path + cmd.getName().toLowerCase() + ".json");
                            objectMapper.writeValue(outputFile, db);
                            String mongoOutputCreateDb = mongoManager.createDatabase(cmd.getName().toLowerCase());
                            if (mongoOutputCreateDb.contains("Error")) {
                                exitMessage.append(mongoOutputCreateDb).append("After this, please solve the inconsistency\n");
                                errorOccurred = true;

                            } else {
                                exitMessage.append("Database '").append(cmd.getName().toLowerCase()).append("' successfully created\n");
                            }
                        } catch (IOException e) {
                            exitMessage.append("Error: Could not create json file\n");
                            errorOccurred = true;
                        }
                    } else {
                        exitMessage.append("Error: The '").append(cmd.getName().toLowerCase()).append("' database already exists\n");
                        errorOccurred = true;
                    }
                    break;

                case "DROP DATABASE":
                    if (!dbs.containsKey(cmd.getName().toLowerCase())) {
                        exitMessage.append("Database '").append(cmd.getName().toLowerCase()).append("' does not exists; could not drop\n");
                        errorOccurred = true;
                    }
                    dbs.remove(cmd.getName().toLowerCase());

                    if (!(new File(path + cmd.getName().toLowerCase() + ".json")).delete()) {
                        exitMessage.append("Error: Could not delete json file\n");
                        errorOccurred = true;
                    }
                    String mongoOutputDropDb = mongoManager.dropDatabase(cmd.getName().toLowerCase());
                    if (mongoOutputDropDb.contains("Error")) {
                        exitMessage.append(mongoOutputDropDb).append("After this, please solve the inconsistency\n");
                        errorOccurred = true;
                    } else {
                        exitMessage.append("Database '").append(cmd.getName().toLowerCase()).append("' dropped\n");
                    }

                    int p = 0;
                    while (p < indexes.size() && !errorOccurred) {
                        if (indexes.get(p).getRefDb().equals(cmd.getName().toLowerCase())) {
                            indexes.remove(indexes.get(p));
                        } else {
                            ++p;
                        }
                    }
                    try {
                        objectMapper.writeValue(indexFile, indexes);
                    } catch (Exception ex) {
                        errorOccurred = true;
                        exitMessage.append("Error: Could not drop index\n");
                    }

                    break;

                case "CREATE TABLE":
                    ArrayList<Table> tables = (ArrayList<Table>) dbs.get(activeDb).getTables();
                    boolean contains = false;
                    for (Table t : tables) {
                        if (t.getName().equals(cmd.getName().toLowerCase())) {
                            contains = true;
                            break;
                        }
                    }
                    if (!contains) {
                        Table table = new Table(cmd.getName().toLowerCase());
                        CreateTable t = (CreateTable) cmd;
                        ArrayList<String> attrName = t.getAttributeName();
                        ArrayList<String> attrType = t.getAttributeType();
                        ArrayList<String> refTable = t.getRefTable();
                        ArrayList<String> refAttr = t.getRefAttr();
                        ArrayList<Boolean> isUnique = t.getIsUnique();
                        for (int i = 0; i < attrName.size(); ++i) {
                            switch (attrType.get(i)) {
                                case "PRIMARY KEY":
                                    boolean PKexists;
                                    String[] fields = refAttr.get(i).toLowerCase().split(" ");

                                    for (String field : fields) {
                                        PKexists = false;
                                        for (Attribute attribute : table.getAttributes()) {
                                            if (attribute.getName().equals(field)) {
                                                PKexists = true;
                                                attribute.setPK(attrName.get(i).toLowerCase());
                                            }
                                        }
                                        if (!PKexists) {
                                            exitMessage.append("Error: ").append(field).append(" doesn't exists!\n");
                                            errorOccurred = true;
                                            break;
                                        }
                                    }
                                    break;

                                case "FOREIGN KEY":
                                    String srcName = attrName.get(i).toLowerCase().split(" ")[1];

                                    boolean FKexists = false;
                                    for (Attribute attribute : table.getAttributes()) {
                                        if (attribute.getName().equals(srcName)) {
                                            FKexists = true;
                                            attribute.setFK(attrName.get(i).split(" ")[0].toLowerCase());
                                            attribute.setRefCol(refAttr.get(i).toLowerCase());
                                            attribute.setRefTable(refTable.get(i).toLowerCase());
                                            // commands.add(interpreter.interpret("CREATE INDEX autoFK" + t.getName().toLowerCase() + attrName.get(i).toLowerCase() + " ON " + t.getName().toLowerCase() + "(" + attrName.get(i).toLowerCase() + ");").getFirst());
                                            commands.add(k + 1, interpreter.interpret("CREATE INDEX autofk" + t.getName().toLowerCase() + srcName + " ON " + t.getName().toLowerCase() + "(" + srcName + ");").getFirst());
                                        }
                                    }
                                    if (!FKexists) {
                                        exitMessage.append("Error: ").append(srcName).append(" doesn't exists!\n");
                                        errorOccurred = true;
                                        break;
                                    }
                                    break;

                                default:
                                    Attribute a = new Attribute(attrName.get(i).toLowerCase(), "", "", attrType.get(i).toUpperCase(), refTable.get(i).toLowerCase(), refAttr.get(i).toLowerCase(), isUnique.get(i), new ArrayList<>(0));
                                    table.getAttributes().add(a);
                                    if (a.isUnique()) {
                                        commands.add(k + 1, interpreter.interpret("CREATE INDEX autoUnique" + t.getName().toLowerCase() + attrName.get(i).toLowerCase() + " ON " + t.getName() + "(" + attrName.get(i).toLowerCase() + ");").getFirst());

                                    }
                            }


                        }

                        dbs.get(activeDb).getTables().add(table);
                        objectMapper = new ObjectMapper();
                        try {
                            objectMapper.writeValue(new File(path + activeDb + ".json"), dbs.get(activeDb));
                            String mongoOutputCreateTb = mongoManager.createTable(activeDb, cmd.getName().toLowerCase());
                            if (mongoOutputCreateTb.contains("Error")) {
                                exitMessage.append(mongoOutputCreateTb).append("After this, please solve the inconsistency\n");
                                errorOccurred = true;
                            } else {
                                exitMessage.append("Table '").append(cmd.getName().toLowerCase()).append("' successfully created\n");
                            }
                        } catch (Exception ex) {
                            exitMessage.append("Error: Could not not write modifications to json file\n");
                            errorOccurred = true;
                        }
                    } else {
                        exitMessage.append("Error: Table '").append(cmd.getName().toLowerCase()).append("' does already exist in database ").append(activeDb).append("\n");
                        errorOccurred = true;
                    }
                    break;

                case "DROP TABLE":
                    ArrayList<Table> tb = (ArrayList<Table>) dbs.get(activeDb).getTables();
                    boolean containsTable = false;
                    for (Table t : tb) {
                        if (t.getName().equals(cmd.getName().toLowerCase())) {
                            containsTable = true;
                        }
                        ArrayList<Attribute> attributes = (ArrayList<Attribute>) t.getAttributes();
                        for (Attribute attr : attributes) {
                            if (attr.getRefTable().equals(cmd.getName().toLowerCase())) {
                                exitMessage.append("Error: Could not drop table ").append(t.getName()).append(" because it references to another table.");
                                errorOccurred = true;
                            }
                            // Team work makes the dream work <3
                            // :*
                        }
                    }

                    if (containsTable && !errorOccurred) {


                        Command finalCmd = cmd;
                        tb.removeIf(table -> table.getName().equals(finalCmd.getName().toLowerCase()));

                        objectMapper = new ObjectMapper();
                        try {
                            // Write the modified database structure back to the JSON file
                            objectMapper.writeValue(new File(path + activeDb + ".json"), dbs.get(activeDb));
                            String mongoOutputDropTb = mongoManager.dropTable(activeDb, cmd.getName().toLowerCase());
                            if (mongoOutputDropTb.contains("Error")) {
                                exitMessage.append(mongoOutputDropTb).append("After this, please solve the inconsistency\n");
                                errorOccurred = true;
                            } else {
                                exitMessage.append("Table '").append(cmd.getName().toLowerCase()).append("' successfully dropped\n");
                            }
                        } catch (IOException ex) {
                            exitMessage.append("Error: Could not write modifications to JSON file\n");
                            errorOccurred = true;
                        }

                        p = 0;
                        while (p < indexes.size() && !errorOccurred) {
                            if (indexes.get(p).getRefTable().equals(cmd.getName().toLowerCase())) {
                                indexes.remove(indexes.get(p));
                            } else {
                                ++p;
                            }
                        }

                        try {
                            objectMapper.writeValue(indexFile, indexes);
                        } catch (Exception ex) {
                            errorOccurred = true;
                            exitMessage.append("Error: Could not drop index\n");
                        }
                    } else {
                        if (!containsTable) {
                            exitMessage.append("Error: Table '").append(cmd.getName().toLowerCase()).append("' does not exists in database ").append(activeDb).append("\n");
                            errorOccurred = true;
                        }
                    }
                    break;

                case "CREATE INDEX":
                    CreateIndex i = (CreateIndex) cmd;
                    Table refTable = null;
                    for (Table table : dbs.get(activeDb).getTables()) {
                        if (table.getName().equals(i.getName().split(" ")[1])) {
                            refTable = table;
                            break;
                        }
                    }

                    ArrayList<String> refAttr = new ArrayList<>(0);
                    if (refTable == null) {
                        exitMessage.append("Error: Table ").append(i.getName().split(" ")[1]).append(" was not found\n");
                        errorOccurred = true;
                        break;
                    }

                    for (Attribute attribute : refTable.getAttributes()) {
                        for (String attrName : i.getAttributeName()) {
                            if (attribute.getName().equals(attrName)) {
                                refAttr.add(attribute.getName());
                            }
                        }
                    }

                    int pkCountTable = 0;
                    int matchCount = 0;

                    for (Attribute a : refTable.getAttributes()) {
                        if (!a.getPK().isEmpty()) {
                            ++pkCountTable;
                            for (String refA : refAttr) {
                                if (a.getName().equals(refA)) {
                                    ++matchCount;
                                    break;
                                }
                            }
                        }
                    }
                    if (pkCountTable == matchCount && matchCount == refAttr.size()) {
                        exitMessage.append("Error: Cannot create index on primary key(s) on table '").append(refTable.getName()).append("' \n");
                        errorOccurred = true;
                        break;
                    }


                    for (Index index : indexes) {
                        if (index.getName().equals(i.getName().split(" ")[0].toLowerCase())) {
                            exitMessage = new StringBuilder("Error: Can't create index '" + i.getName().split(" ")[0] + "' because index named '" + i.getName().split(" ")[0] + "' already exists.");
                            errorOccurred = true;
                            break;
                        } else if (index.getRefTable().equals(refTable.getName()) && index.getRefDb().equals(activeDb)) {
                            int matches = 0;
                            for (String attrName : index.getRefAttr()) {
                                if (refAttr.contains(attrName)) {
                                    matches++;
                                }
                            }

                            // All attributes are the same
                            if (matches == index.getRefAttr().size() && matches == refAttr.size()) {
                                errorOccurred = true;
                                exitMessage = new StringBuilder("Error: Can't create index '" + i.getName().split(" ")[0] + "' because index named '" + i.getName().split(" ")[0] + "' refers to the same attributes another index.");
                                break;
                            }
                        }
                    }

                    if (errorOccurred) {
                        break;
                    }

                    StringBuilder attrNameCreateIndex = new StringBuilder();
                    for (String attrName : refAttr) {
                        attrNameCreateIndex.append("#").append(attrName);
                    }
                    String mongoOutputCreateIndex;
                    mongoOutputCreateIndex = mongoManager.createIndex(activeDb, refTable.getName(), attrNameCreateIndex.toString(), i.getName().split(" ")[0].toLowerCase());

                    if (mongoOutputCreateIndex.contains("Error")) {
                        errorOccurred = true;
                        exitMessage.append(mongoOutputCreateIndex);
                    } else {
                        indexes.add(new Index(i.getName().split(" ")[0].toLowerCase(), refTable.getName(), refAttr, activeDb, i.getAttributeModifier()));
                    }


                    indexing(activeDb, refTable.getName(), refAttr, i.getName().split(" ")[0].toLowerCase());

                    objectMapper = new ObjectMapper();
                    try {
                        List<Attribute> attributes = dbs.get(activeDb).getTable(refTable.getName()).getAttributes();
                        for (Attribute a : attributes) {
                            if (refAttr.contains(a.getName())) {
                                List<String> newInd = a.getIndex();
                                newInd.add(i.getName().split(" ")[0].toLowerCase());
                                a.setIndex(newInd);
                            }
                        }
                        objectMapper.writeValue(new File("miniABKR_Server/src/main/java/Data/" + activeDb + ".json"), dbs.get(activeDb));
                        objectMapper.writeValue(indexFile, indexes);

                        exitMessage.append("Index '").append(i.getName().split(" ")[0]).append("' successfully created\n");
                    } catch (Exception ex) {
                        exitMessage.append("Error: Could not not write modifications to json file\n");
                        errorOccurred = true;
                    }
                    break;

                case "USE":
                    if (dbs.containsKey(cmd.getName().toLowerCase())) {
                        activeDb = cmd.getName().toLowerCase();
                        exitMessage.append("Using ").append(cmd.getName().toLowerCase()).append("\n");
                    } else {
                        activeDb = "master";
                        exitMessage.append("Error: Database " + "'").append(cmd.getName().toLowerCase()).append("'").append("does not exists\n");
                        errorOccurred = true;
                    }
                    break;

                case "INSERT INTO":
                    Insert insert = (Insert) cmd;
                    ArrayList<String> attr = insert.getAttributes();
                    ArrayList<String> values = insert.getValues();

                    StringBuilder id = new StringBuilder();
                    StringBuilder value = new StringBuilder();
                    Table table = dbs.get(activeDb).getTable(insert.getName().toLowerCase());
                    ArrayList<Attribute> attributes = (ArrayList<Attribute>) table.getAttributes();
                    int pkCount = 0;
                    for (Attribute attribute : attributes) {
                        int j = 0;
                        while (j < attr.size() && !errorOccurred) {
                            if (attribute.getName().equals(attr.get(j).toLowerCase())) {
                                if (!attribute.getPK().isEmpty()) {
                                    id.append(pkCount != 0 ? ";" : "").append(values.get(j));
                                    ++pkCount;
                                } else {
                                    // Check for foreign key value's existence in refTable's attributes
                                    if (!attribute.getRefTable().equals("")) {
                                        Table t = dbs.get(activeDb).getTable(attribute.getRefTable());
                                        Attribute refAttrIndex = null;
                                        for (Attribute a : t.getAttributes()) {
                                            if (a.getName().equals(attribute.getRefCol())) {
                                                refAttrIndex = a;
                                            }
                                        }
                                        String indexFileName = "";
                                        if (!refAttrIndex.getPK().isEmpty()) {
                                            indexFileName = t.getName();
                                            System.out.println("Simple file when check foreign key insertion: " + indexFileName);
                                            if (!mongoManager.checkIfUniqueInCollection(activeDb, indexFileName, values.get(j))) {
                                                errorOccurred = true;
                                                exitMessage.append("Error: Foreign key ").append(values.get(j)).append(" does not exists in ").append(t.getName()).append("\n");
                                                break;
                                            }
                                        } else {
                                            indexFileName = "index#autofk" + t.getName() + attribute.getRefCol() + "#" + t.getName() + attribute.getRefCol().replace(";", "#");
                                            System.out.println("Index file when check foreign key insertion: " + indexFileName);
                                            if (!mongoManager.checkIfUniqueInCollection(activeDb, indexFileName, values.get(j) + ";")) {
                                                errorOccurred = true;
                                                exitMessage.append("Error: Foreign key ").append(values.get(j)).append(" does not exists in ").append(t.getName()).append("\n");
                                                break;
                                            }
                                        }
                                    }

                                    if (attribute.isUnique()) {
                                        // ellenorizni kell ha a beszuras engedelyezett
                                        // kivetel kell
                                        // biztosan van index hozzaja
                                        // index # autoUnique + tabla + attr # tabla # attr
                                        String indexFileName = "index#autounique" + table.getName() + attribute.getName() + "#" + table.getName() + "#" + attribute.getName();
                                        if (!mongoManager.checkIfUniqueInCollection(activeDb, indexFileName, values.get(j) + ";")) {
                                            value.append(values.get(j)).append(";");
                                        } else {
                                            errorOccurred = true;
                                            exitMessage.append("Error: Can't insert in table ").append(table.getName()).append(" Value: ").append(values.get(j)).append(" already exists.");
                                        }
                                    } else {
                                        value.append(values.get(j)).append(";");
                                    }
                                }
                                break;
                            }
                            j++;
                        }
                        if (j == attr.size()) {
                            value.append("null;");
                        }
                    }
                    String mongoOutputInsert = "";

                    if (!errorOccurred) {
                        mongoOutputInsert = mongoManager.insert(activeDb, table.getName(), id.toString(), value.toString());
                        // fuggveny ami id.toString(), value.toString()
                        checkIndex(activeDb, table.getName(), attr, values, id.toString());
                    }

                    if (mongoOutputInsert.contains("Error")) {
                        errorOccurred = true;
                    }
                    exitMessage.append(mongoOutputInsert);
                    break;

                case "DELETE":
                    Delete delete = (Delete) cmd;
                    // mielott mi tenyleg torlunk meg kell nezni hogy ha van e hivatkozas ra,
                    // mint attributum es ha igen akkor van egy konkret hivatkozas
                    // 1. van e kapcsolat a tablak kozott
                    // 2. ha van csak akkor torolhetunk ha senki nem refferal reaja
                    Table activeTable = dbs.get(activeDb).getTable(delete.getName().toLowerCase());
                    boolean successfulDelete = false;
                    for (Table t : dbs.get(activeDb).getTables()) {
                        if (t.getName().equals(activeTable.getName())) {
                            continue;
                        }
                        for (Attribute a : t.getAttributes()) {
                            if (a.getRefTable().equals(delete.getName().toLowerCase())) {
                                for (Attribute activeAttr : activeTable.getAttributes()) {
                                    if (a.getRefCol().equals(activeAttr.getName())) {
                                        // index#autofk + t.getName() + a.getName()#t.getName()#a.getName()
                                        String indexFileName = "index#autofk" + t.getName() + a.getName() + "#" + t.getName() + "#" + a.getName();
                                        // !!! We added ";" to delete.getValue()
                                        if (mongoManager.getValue(activeDb, indexFileName, delete.getValue() + ";") != null) {
                                            if (mongoManager.checkIfUniqueInCollection(activeDb, indexFileName, mongoManager.getValue(activeDb, indexFileName, delete.getValue() + ";").split(";")[activeTable.getAttributes().indexOf(activeAttr)])) {
                                                //torles
                                                String mongoOutputDelete = mongoManager.delete(activeDb, delete.getName().toLowerCase(), delete.getValue());
                                                if (mongoOutputDelete.contains("Error")) {
                                                    errorOccurred = true;
                                                } else {
                                                    successfulDelete = true;
                                                }
                                                exitMessage.append(mongoOutputDelete);
                                            } else {
                                                errorOccurred = true;
                                                exitMessage.append("Error: Can't delete from table '").append(delete.getName()).append("' because it have unhandled references.");
                                            }
                                        }
                                    }
                                }
                                //errorOccurred = true;
                                //exitMessage.append("Error: Can't delete element because '").append(delete.getName()).append("' has a refere to table '").append(t.getName()).append("'.");
                            }
                        }
                    }

                    if (!successfulDelete) {
                        String mongoOutputDelete = mongoManager.delete(activeDb, delete.getName().toLowerCase(), delete.getValue());
                        if (mongoOutputDelete.contains("Error")) {
                            errorOccurred = true;
                        }
                        exitMessage.append(mongoOutputDelete);
                    }

                    break;

                case "INVALID":
                    exitMessage.append("Error: Invalid statement: '").append(cmd.getName().toLowerCase()).append("'\n");
                    errorOccurred = true;
            }
            if (errorOccurred) {
                break;
            }
        }
        return exitMessage.toString();
    }

    /**
     * Everything here is executed before the Server thread runs
     */
    public void startServer() {
        super.start();
    }

    /**
     * Load databases from file
     */
    private void loadData() {
        File parentDirectory = new File("miniABKR_Server/src/main/java/Data");

        indexFile = new File("miniABKR_Server/src/main/java/Data/index.json");

        ObjectMapper objectMapper = new ObjectMapper();
        try {
            indexes = objectMapper.readValue(indexFile, new TypeReference<>() {
            });
        } catch (IOException ignored) {
        }

        File[] files = parentDirectory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().endsWith(".json") && !file.getName().equals("index.json")) {     // processing only json files
                    try {
                        Database database = objectMapper.readValue(file, Database.class);
                        dbs.put(database.getName(), database);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }


    /**
     * This is what the Server thread does
     */
    @Override
    public void run() {
        super.run();
        System.out.println("The server is running");

        int serverPort = 8000;
        ServerSocket serverSocket;

        try {
            serverSocket = new ServerSocket(serverPort);
            serverSocket.setSoTimeout(5);
        } catch (Exception e) {
            System.out.println("[Server] Error: Could not initialize server");
            return;
        }
        System.out.println("The server is ready to receive");

        while (running) {
            Socket connectionSocket;
            try {
                connectionSocket = serverSocket.accept();
            } catch (Exception ex) {
                continue;
            }

            BufferedReader inFromClient;
            DataOutputStream outToClient;

            try {
                inFromClient = new BufferedReader(new InputStreamReader(connectionSocket.getInputStream()));
                outToClient = new DataOutputStream(connectionSocket.getOutputStream());
            } catch (Exception ex) {
                System.out.println("[Server] Error: TCP communication error");
                return;
            }
            String sentence;
            StringBuilder receivedText = new StringBuilder();

            // eredeti while ciklus: while ((sentence = inFromClient.readLine()) != null && !sentence.isEmpty())
            // Azert kellett a valtoztatas hogy az ures sorral kezdodo szkriptet is lehessen fogadni
            try {
                while ((sentence = inFromClient.readLine()) != null && (!sentence.isEmpty() || receivedText.isEmpty())) {
                    receivedText.append(sentence).append(" ");
                }
            } catch (IOException ex) {
                System.out.println("[Server] Error: TCP communication error");
                return;
            }

            String exitMessage;

            if (receivedText.toString().startsWith("GETDATABASETREE")) {
                System.out.println(receivedText);
                exitMessage = getClientTreeField(receivedText.toString());
            } else if (receivedText.toString().startsWith("GETVALUES")) {
                System.out.println(receivedText);
                getTableContent(outToClient, receivedText.toString());
                exitMessage = "";
            } else if (receivedText.toString().startsWith("VQD")) {
                System.out.println(receivedText);
                exitMessage = getDatabaseVQD(receivedText.toString());
                System.out.println(exitMessage);
            } else {
                long start = System.nanoTime();
                exitMessage = scriptReceived(receivedText.toString());
                long finish = System.nanoTime();
                long timeElapsed = finish - start;
                // System.out.println(exitMessage);
                System.out.println("Exit messages suppressed due to time measurements, line 1520");
                System.out.println(STR."Elapsed time: \{timeElapsed / 1_000_000_000.0}");
            }

            if (!exitMessage.isEmpty()) {
                try {
                    outToClient.writeBytes(exitMessage);
                } catch (IOException ex) {
                    System.out.println("[Server] Error: TCP communication error");
                    return;
                }
            }


            try {
                connectionSocket.close();
            } catch (IOException e) {
                System.out.println("[Server] Error: Could not close the connection");
                return;
            }
        }
        try {
            serverSocket.close();
        } catch (IOException e) {
            System.out.println("[Server] Error: Could not close the socket");
            return;
        }
        System.out.println("[Server] The server is stopped");
    }

    public void stopServer() {
        running = false;
    }

    private String getDatabaseVQD(String task) {
        File data = new File("miniABKR_Server/src/main/java/Data");
        File dbFile = null;
        String fileName = task.split(" ")[1];
        for (File file : Objects.requireNonNull(data.listFiles())) {
            if (!file.getName().equals("index.json") && file.getName().split("\\.")[0].equals(fileName)) {
                dbFile = file;
                break;
            }
        }
        ObjectMapper objectMapper = new ObjectMapper();
        StringBuilder connectionsBetweenTablesResponse = new StringBuilder();
        StringBuilder response = new StringBuilder();
        try {
            Database database = objectMapper.readValue(dbFile, Database.class);
            for (Table table : database.getTables()) {
                response.append(table.getName()).append(":");
                for (Attribute attribute : table.getAttributes()) {
                    if (!attribute.getRefTable().isEmpty()) {
                        connectionsBetweenTablesResponse.append(attribute.getRefTable()).append("(").append(attribute.getRefCol()).append(")").append(",").append(table.getName()).append("(").append(attribute.getName()).append(")").append(";");
                    }
                    response.append(attribute.getName()).append(",").append(attribute.getType()).append(";");
                }

                response.append("\r\n");
            }
            connectionsBetweenTablesResponse.append("\r\n").append(response.toString());
        } catch (IOException e) {
            System.out.println(e.getMessage());
        }

        return connectionsBetweenTablesResponse.toString();
    }

    private String getClientTreeField(String task) {
        task = task.replaceAll("\s+", " ");
        String[] fields = task.split(" ");
        String dataStructure = fields[1];

        File data = new File("miniABKR_Server/src/main/java/Data");
        String response = "GETDATABASETREE";
        ObjectMapper objectMapper = new ObjectMapper();
        switch (dataStructure) {
            case "Databases":
                for (File file : data.listFiles()) {
                    if (!file.getName().equals("index.json")) {
                        response += (" " + file.getName().split("\\.")[0]);
                    }
                }
                break;
            case "Tables":
                String dataB = fields[2];
                dataB += ".json";
                for (File file : data.listFiles()) {
                    if (file.getName().equals(dataB)) {
                        try {
                            Database database = objectMapper.readValue(file, Database.class);
                            for (Table table : database.getTables()) {
                                response += (" " + table.getName());
                            }
                        } catch (IOException e) {
                            System.out.println(e.getMessage());
                        }
                    }
                }

                break;
            case "Attributes":
                dataB = fields[2];
                dataB += ".json";
                String dataT = fields[3];
                for (File file : data.listFiles()) {
                    if (file.getName().equals(dataB)) {
                        try {
                            Database database = objectMapper.readValue(file, Database.class);
                            for (Table table : database.getTables()) {
                                if (table.getName().equals(dataT)) {
                                    for (Attribute attribute : table.getAttributes()) {
                                        response += (" " + attribute.getName());
                                    }
                                }
                            }
                        } catch (IOException e) {
                            System.out.println(e.getMessage());
                        }
                    }
                }
                System.out.println("The attributes: " + response);
                break;
            case "Type":
                dataB = fields[3].split(",")[0];
                dataB += ".json";
                dataT = fields[4].split(",")[0];
                String DataA = fields[5].split("]")[0];
                for (File file : Objects.requireNonNull(data.listFiles())) {
                    if (file.getName().equals(dataB)) {
                        try {
                            Database database = objectMapper.readValue(file, Database.class);
                            for (Table table : database.getTables()) {
                                if (table.getName().equals(dataT)) {
                                    for (Attribute attribute : table.getAttributes()) {
                                        if (attribute.getName().equals(DataA)) {
                                            response += ("Name: " + attribute.getName());
                                            response += "\n";
                                            response += ("PK: " + attribute.getPK());
                                            response += "\n";
                                            response += ("FK: " + attribute.getFK());
                                            response += "\n";
                                            response += ("Type: " + attribute.getType());
                                            response += "\n";
                                            response += ("Index: " + attribute.getIndex());
                                            response += "\n";
                                            response += ("RefCol: " + attribute.getRefCol());
                                            response += "\n";
                                            response += ("RefTable: " + attribute.getRefTable());
                                        }
                                    }
                                }
                            }
                        } catch (IOException e) {
                            System.out.println(e.getMessage());
                        }
                    }
                }
                break;
        }
        return response;
    }


    private void getTableContent(DataOutputStream output, String text) {
        String refDatabase = text.split(" ")[1];
        String refTable = text.split(" ")[2];
        ArrayList<String> lines = mongoManager.getTableContent(refDatabase, refTable);
        Table t = dbs.get(refDatabase).getTable(refTable);

        StringBuilder headerLine = new StringBuilder();
        for (Attribute attribute : t.getAttributes()) {
            headerLine.append(attribute.getName()).append(" (").append(attribute.getType()).append(");");
        }
        headerLine.append("\n");

        try {
            output.writeBytes(headerLine.toString());
        } catch (IOException e) {
            System.out.println(e.getMessage());
        }

        for (String line : lines) {
            try {
                output.writeBytes(line + "\n");
            } catch (IOException ex) {
                System.out.println("[Server] Error: TCP communication error");
            }
        }
        try {
            output.writeBytes("\n");    // closing the Value writing in the socket
        } catch (IOException e) {
            System.out.println(e.getMessage());
        }
    }

    private void indexing(String databaseName, String tableName, ArrayList<String> attributes, String indexName) {

        FindIterable<Document> objects = mongoManager.getObjects(databaseName, tableName);
        Table table = dbs.get(activeDb).getTable(tableName);


        ArrayList<Integer> attributeIndex = new ArrayList<Integer>(0);

        for (Attribute attribute : table.getAttributes()) {
            for (String indexedAttribute : attributes) {
                if (indexedAttribute.equals(attribute.getName())) {
                    attributeIndex.add(table.getAttributes().indexOf(attribute));
                }
            }
        }

        HashMap<String, String> indexedValues = new HashMap<String, String>(0);

        for (Document document : objects) {
            String value = document.get("_id").toString();
            String v = value + ";" + document.get("value").toString();
            StringBuilder id = new StringBuilder();
            for (Integer i : attributeIndex) {
                id.append(v.split(";")[i]).append(";");
            }

            if (indexedValues.containsKey(id.toString())) {
                indexedValues.put(id.toString(), indexedValues.get(id.toString()) + "#" + value);
            } else {
                indexedValues.put(id.toString(), value);
            }
        }

        // Sort the entries of the HashMap by keys
        TreeMap<String, String> sortedValues = new TreeMap<>(new Comparator<String>() {
            @Override
            public int compare(String o1, String o2) {
                String s1 = o1.toLowerCase();
                String s2 = o2.toLowerCase();
                try {
                    if (Integer.parseInt(s1) > Integer.parseInt(s2)) {
                        return 1;
                    } else {
                        return -1;
                    }
                } catch (Exception e) {
                    try {
                        if (Double.parseDouble(s1) > Double.parseDouble(s2)) {
                            return 1;
                        } else {
                            return -1;
                        }
                    } catch (Exception ex) {
                        int minLength = Math.min(s1.length(), s2.length());

                        for (int i = 0; i < minLength; i++) {
                            if (s1.charAt(i) != s2.charAt(i)) {
                                if (s1.charAt(i) > s2.charAt(i)) {
                                    return 1;
                                } else {
                                    return -1;
                                }
                            }
                        }

                        if (minLength == s2.length()) {
                            return 1;
                        } else {
                            return -1;
                        }
                    }
                }
            }
        });

        // Add all entries from the HashMap to the TreeMap
        sortedValues.putAll(indexedValues);

        Index i = indexes.getLast();

        StringBuilder mongodbIndexFileName = new StringBuilder("index#" + indexName + "#" + i.getRefTable());
        for (String s : i.getRefAttr()) {
            mongodbIndexFileName.append("#").append(s);
        }

        for (Map.Entry<String, String> entry : sortedValues.entrySet()) {
            mongoManager.insert(activeDb, mongodbIndexFileName.toString(), entry.getKey(), entry.getValue());
        }

    }

    private void checkIndex(String db, String table, ArrayList<String> attr, ArrayList<String> values, String pk) {
        Table t = dbs.get(db).getTable(table);

        for (Index i : indexes) {
            if (!i.getRefDb().equals(db) || !i.getRefTable().equals(table)) {
                continue;
            }


            StringBuilder idForIndex = new StringBuilder();

            StringBuilder indexCollectionName = new StringBuilder("index#");
            indexCollectionName.append(i.getName()).append("#").append(table);

            for (String indexAttr : i.getRefAttr()) {
                for (String tableAttr : attr) {
                    if (indexAttr.equals(tableAttr)) {
                        indexCollectionName.append("#").append(indexAttr);
                        idForIndex.append(values.get(attr.indexOf(tableAttr))).append(";");
                    }
                }
            }
            System.out.println("CHECKINDEX" + idForIndex);
            mongoManager.insertIntoIndex(db, indexCollectionName.toString(), idForIndex.toString(), pk);
        }
    }

    private void findMyParent(ArrayList<Select.Field> fields, String baseTable, ArrayList<String> joinedTables) {
        for (Select.Field f : fields) {
            if (f.getParentTable().isEmpty()) {
                // Checking base table
                Table table = dbs.get(activeDb).getTable(baseTable);
                for (Attribute a : table.getAttributes()) {
                    if (a.getName().equals(f.getAttrName())) {
                        f.setParentTable(table.getName());
                    }
                }

                // Checking joined tables
                for (String joinedTable : joinedTables) {
                    Table t = dbs.get(activeDb).getTable(joinedTable.split("#")[0]);
                    for (Attribute a : t.getAttributes()) {
                        if (a.getName().equals(f.getAttrName())) {
                            if (f.getParentTable().equals(t.getName())) {
                                f.setParentTable(t.getName());
                            } else {
                                f.setParentTable("");
                                return;
                            }
                        }
                    }
                }
                continue;
            }
            // if parentTable is provided, check if is a valid reference
            Table t = dbs.get(activeDb).getTable(f.getParentTable());
            if (t == null) {
                f.setParentTable("");
                return;
            }
            Attribute attr = t.getAttribute(f.getAttrName());
            if (attr == null) {
                f.setParentTable("");
                return;
            }
        }
    }

    private Table findRefTable(String attr, ArrayList<String> joinedTables, String baseTable) {
        int matchCount = 0;
        Table refTable = null;
        // count the matches of attr in base table
        if (dbs.get(activeDb).getTable(baseTable.split("#")[0]).getAttribute(attr) != null) {
            matchCount++;
            refTable = dbs.get(activeDb).getTable(baseTable);
        }

        for (String joinTable : joinedTables) {

            // if the table doesn't exist or the attr count is higher than 1
            if (dbs.get(activeDb).getTable(joinTable.split("#")[0]) == null
                    || matchCount > 1) {
                return null;
            }
            // count the matches of attr
            if (dbs.get(activeDb).getTable(joinTable.split("#")[0]).getAttribute(attr) != null) {
                matchCount++;
                refTable = dbs.get(activeDb).getTable(joinTable.split("#")[0]);
            }
        }

        if (matchCount != 1) {
            return null;
        } else {
            return refTable;    // refTéjbűl
        }
    }

    private ArrayList<HashMap<String, String>> insertIDIntoDocument(FindIterable<Document> input, Table table) {
        ArrayList<HashMap<String, String>> lines = new ArrayList<>();
        for (Document document : input) {
            HashMap<String, String> attrList = new HashMap<>();
            String id = document.getString("_id");
            String value = document.getString("value");
            for (Attribute attr : table.getAttributes()) {
                if (!attr.getPK().isEmpty()) {
                    // primary key found
                    attrList.put(STR."\{table.getName()}.\{attr.getName()}", id.split(";")[0]);
                    id = id.substring(id.indexOf(";") + 1);
                } else {
                    attrList.put(STR."\{table.getName()}.\{attr.getName()}", value.split(";")[0]);
                    value = value.substring(value.indexOf(";") + 1);
                }
            }
            lines.add(attrList);
        }
        return lines;
    }

    private ArrayList<HashMap<String, String>> insertIDIntoDocument(ArrayList<Document> input, Table table) {
        ArrayList<HashMap<String, String>> lines = new ArrayList<>();
        for (Document document : input) {
            HashMap<String, String> attrList = new HashMap<>();
            String id = document.getString("_id");
            String value = document.getString("value");
            for (Attribute attr : table.getAttributes()) {
                if (!attr.getPK().isEmpty()) {
                    // primary key found
                    attrList.put(STR."\{table.getName()}.\{attr.getName()}", id.split(";")[0]);
                    id = id.substring(id.indexOf(";") + 1);
                } else {
                    attrList.put(STR."\{table.getName()}.\{attr.getName()}", value.split(";")[0]);
                    value = value.substring(value.indexOf(";") + 1);
                }
            }
            lines.add(attrList);
        }
        return lines;
    }

    private HashMap<String, String> getDocumentAsHashMap(Document document, Table table) {
        HashMap<String, String> attrList = new HashMap<>();
        String id = document.getString("_id");
        String value = document.getString("value");
        for (Attribute attr : table.getAttributes()) {
            if (!attr.getPK().isEmpty()) {
                // primary key found
                attrList.put(table.getName() + "." + attr.getName(), id.split(";")[0]);
                id = id.substring(id.indexOf(";") + 1);
            } else {
                attrList.put(table.getName() + "." + attr.getName(), value.split(";")[0]);
                value = value.substring(value.indexOf(";") + 1);
            }
        }
        return attrList;
    }
    
    private String applyAggregateFunction(ArrayList<HashMap<String, String>> finalCollection, String function, String attrName, int beginIndex, int endIndex) {
        switch (function){
            case "COUNT":
                return Integer.toString(endIndex - beginIndex + 1);
            case "MAX":
                String max = finalCollection.get(beginIndex).get(attrName);
                for (int i = beginIndex + 1; i <= endIndex; i++){
                    if (Select.Filter.comparison(max, finalCollection.get(i).get(attrName)) == -1){
                        max = finalCollection.get(i).get(attrName);
                    }
                }
                return max;
            case "MIN":
                String min = finalCollection.get(beginIndex).get(attrName);
                for (int i = beginIndex + 1; i <= endIndex; i++){
                    if (Select.Filter.comparison(min, finalCollection.get(i).get(attrName)) == 1){
                        min = finalCollection.get(i).get(attrName);
                    }
                }
                return min;
            case "AVG":
                int n = endIndex - beginIndex + 1;
                double avg = 0;
                for (int i = beginIndex; i <= endIndex; i++) {
                    try{
                        double num = Double.parseDouble(finalCollection.get(i).get(attrName));
                        avg += (num / n);
                    }catch (Exception ex){
                        return null;
                    }
                }
                return Double.toString(avg);
            case "SUM":
                double sum = 0;
                for (int i = beginIndex; i <= endIndex; i++){
                    try{
                        sum += Double.parseDouble(finalCollection.get(i).get(attrName));
                    }catch (Exception e){
                        return null;
                    }
                }
                return Double.toString(sum);
        }
        return null;
    }

    class HashMapComparator implements Comparator<HashMap<String, String>>{
        private String sortOrder;
        public HashMapComparator(String sortOrder) {
            this.sortOrder = sortOrder;
        }
        @Override
        public int compare(HashMap<String, String> o1, HashMap<String, String> o2) {
            return Select.Filter.comparison(o1.get(sortOrder), o2.get(sortOrder));
        }
    }
}