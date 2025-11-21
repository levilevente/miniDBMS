package Server;

import Server.DataStructures.Index;
import com.mongodb.client.*;
import com.mongodb.client.model.Updates;
import org.bson.Document;

import javax.print.Doc;
import java.util.ArrayList;

import static com.mongodb.client.model.Filters.eq;


public class MongoManager {
    private MongoClient mongoClient;

    public MongoManager() throws Exception {
        try {
            mongoClient = (MongoClient) MongoClients.create("mongodb://localhost:27017");
        } catch (Exception ex) {
            System.out.println("Cannot connect to mongodb://localhost:27017");
        }
    }

    public String createDatabase(String name) {
        try {
            mongoClient.getDatabase(name);
        } catch (Exception e) {
            return "[MongoDB] Error: Could not create database'\n";
        }
        return "[MongoDB] Database " + name + " created successfully\n";
    }

    public String dropDatabase(String name) {
        MongoDatabase db;
        try {
            db = mongoClient.getDatabase(name);
            db.drop();
        } catch (Exception e) {
            return "[MongoDB] Error: Could not drop database " + name + "\n";
        }
        return "Database " + name + " dropped successfully\n";
    }

    public String createTable(String databaseName, String tableName) {
        MongoDatabase db;
        try {
            db = mongoClient.getDatabase(databaseName);
            db.createCollection(tableName);
        } catch (Exception e) {
            return "[MongoDB] Error: Could not create table " + tableName + "\n";
        }
        return "Table created successfully\n";
    }

    public String dropTable(String databaseName, String tableName) {
        MongoDatabase db;
        MongoCollection<Document> collection;
        try {
            db = mongoClient.getDatabase(databaseName);
            collection = db.getCollection(tableName);
            collection.drop();
        } catch (Exception e) {
            return "[MongoDB] Error: Could not drop table " + tableName + "\n";
        }
        return "Table dropped successfully\n";
    }

    public String insert(String databaseName, String tableName, String primaryKey, String value) {
        MongoDatabase db;
        MongoCollection<Document> collection;
        try {
            db = mongoClient.getDatabase(databaseName);
            collection = db.getCollection(tableName);
            collection.insertOne(new Document("_id", primaryKey).append("value", value));
        } catch (Exception e) {
            return "[MongoDB] Error: Could not insert into " + tableName + "\n";
        }
        return "Value inserted successfully\n";
    }

    public String delete(String databaseName, String tableName, String primaryKey) {
        MongoDatabase db;
        MongoCollection<Document> collection;
        try {
            db = mongoClient.getDatabase(databaseName);
            collection = db.getCollection(tableName);
            collection.deleteOne(eq("_id", primaryKey));
        } catch (Exception e) {
            return "[MongoDB] Error: Could not delete from " + tableName + "\n";
        }
        return "Value deleted successfully\n";
    }

    public ArrayList<String> getTableContent(String databaseName, String tableName) {
        MongoDatabase db;
        MongoCollection<Document> collection;
        ArrayList<String> lines = new ArrayList<>(0);
        try {
            db = mongoClient.getDatabase(databaseName);
            collection = db.getCollection(tableName);
            MongoCursor<Document> cursor = collection.find().iterator();
            while (cursor.hasNext()) {
                Document d = cursor.next();
                lines.add(d.getString("_id") + ";" + d.getString("value"));
            }
            cursor.close();
        } catch (Exception e) {
            return null;
        }
        return lines;
    }

    public String createIndex(String databaseName, String tableName, String attribute, String indexName) {
        MongoDatabase db;
        try {
            db = mongoClient.getDatabase(databaseName);
            db.createCollection("index#" + indexName + "#" + tableName + attribute);

        } catch (Exception e) {
            return "[MongoDB] Error: Could not create index " + "index#" + tableName + "#" + attribute + "\n";
        }
        return "Index created successfully\n";
    }

    public FindIterable<Document> getObjects(String database, String tableName) {
        MongoDatabase db = mongoClient.getDatabase(database);
        MongoCollection<Document> collection = db.getCollection(tableName);
        return collection.find();
    }

    public void insertIntoIndex(String dbName, String indexCollection, String idForIndex, String valueForIndex) {
        MongoDatabase db = mongoClient.getDatabase(dbName);
        MongoCollection<Document> collection = db.getCollection(indexCollection);

        Document existing = collection.find(eq("_id", idForIndex)).first();
        if (existing != null) {
            // Document already exists, update its value
            collection.updateOne(eq("_id", idForIndex), Updates.set("value", existing.get("value").toString() + "#" + valueForIndex));
        } else {
            Document newDocument = new Document("_id", idForIndex).append("value", valueForIndex);
            collection.insertOne(newDocument);
        }
    }

    public boolean checkIfUniqueInCollection(String databaseName, String collectionName, String idForIndex) {
        MongoDatabase db = mongoClient.getDatabase(databaseName);
        MongoCollection<Document> collection = db.getCollection(collectionName);

        Document existing = collection.find(eq("_id", idForIndex)).first();
        if (existing != null) {
            return true;
        } else {
            return false;
        }
    }

    public String getValue(String databaseName, String collectionName, String id) {
        MongoDatabase db = mongoClient.getDatabase(databaseName);
        MongoCollection<Document> collection = db.getCollection(collectionName);

        Document existing = collection.find(eq("_id", id)).first();
        if (existing != null) {
            return existing.get("value").toString();
        } else {
            return null;
        }
    }

    public Document getDocument(String databaseName, String collectionName, String id) {
        MongoDatabase db = mongoClient.getDatabase(databaseName);
        MongoCollection<Document> collection = db.getCollection(collectionName);

        Document existing = collection.find(eq("_id", id)).first();
        if (existing != null) {
            return existing;
        } else {
            return null;
        }
    }

    public ListCollectionNamesIterable getTables(String database) {
        MongoDatabase db = mongoClient.getDatabase(database);
        return db.listCollectionNames();
    }

    public FindIterable<Document> getValuesFromIndex(String database, Index index){
        String indexCollectionName = STR."index#\{index.getName()}#\{index.getRefTable()}";
        ListCollectionNamesIterable collectionNames = getTables(database);
        for (String collectionName : collectionNames){
            if (collectionName.startsWith(indexCollectionName)) {
                return getObjects(database, collectionName);
            }
        }
        return null;
    }
}
