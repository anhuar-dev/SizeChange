package dev.anhuar.db;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import dev.anhuar.model.AttributeModifierData;
import dev.anhuar.model.PlayerData;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

// The driver is downloaded by SizeChangeLoader, only when setting.yml selects it.
public class MongoDB implements Database {

    private static final ReplaceOptions UPSERT = new ReplaceOptions().upsert(true);

    private final Logger logger;
    private final String uri;
    private final String databaseName;
    private final String collectionName;
    private final String attributesCollectionName;

    private final DatabaseThreads threads = new DatabaseThreads("MongoDB", 4);

    private volatile MongoClient client;
    private volatile MongoCollection<Document> players;
    private volatile MongoCollection<Document> attributes;

    public MongoDB(Logger logger, String uri, String databaseName, String collectionName,
                   String attributesCollectionName) {
        this.logger = logger;
        this.uri = uri;
        this.databaseName = databaseName;
        this.collectionName = collectionName;
        this.attributesCollectionName = attributesCollectionName;
    }

    @Override
    public CompletableFuture<Boolean> connect() {
        return threads.submit(() -> {
            try {
                client = MongoClients.create(uri);
                MongoDatabase database = client.getDatabase(databaseName);
                players = database.getCollection(collectionName);
                attributes = database.getCollection(attributesCollectionName);
                database.listCollectionNames().first(); // fails here if unreachable

                logger.info("MongoDB connected. Database: " + databaseName + " | Collection: " + collectionName);
                return true;
            } catch (Exception e) {
                logger.severe("Error connecting to MongoDB: " + e.getMessage());
                return false;
            }
        });
    }

    @Override
    public void disconnect() {
        if (!threads.shutdown()) {
            logger.warning("MongoDB did not finish its pending writes in time");
        }
        if (client != null) {
            client.close();
            logger.info("MongoDB database disconnected");
        }
    }

    @Override
    public CompletableFuture<PlayerData> loadPlayer(UUID uuid) {
        return threads.submit(uuid, () -> {
            Document doc = players.find(Filters.eq("_id", uuid.toString())).first();
            if (doc == null) {
                return null;
            }
            PlayerData data = new PlayerData(uuid, doc.getString("name"), number(doc, "size").doubleValue());
            data.setLastUpdate(number(doc, "lastUpdate").longValue());
            if (doc.get("temporarySize") != null && doc.get("temporaryExpiration") != null) {
                data.setTemporarySize(number(doc, "temporarySize").doubleValue(),
                        number(doc, "temporaryExpiration").longValue());
            }
            return data;
        });
    }

    @Override
    public CompletableFuture<Void> savePlayer(PlayerData data) {
        return threads.submit(data.getUuid(), () -> {
            Document doc = new Document("_id", data.getUuid().toString())
                    .append("name", data.getName())
                    .append("size", data.getSize())
                    .append("lastUpdate", data.getLastUpdate());
            if (data.getTemporarySize() != null && data.getTemporaryExpiration() != null) {
                doc.append("temporarySize", data.getTemporarySize())
                        .append("temporaryExpiration", data.getTemporaryExpiration());
            }
            replace(players, doc);
            return null;
        });
    }

    @Override
    public CompletableFuture<List<AttributeModifierData>> loadAttributes(UUID uuid) {
        return threads.submit(uuid, () -> {
            Document doc = attributes.find(Filters.eq("_id", uuid.toString())).first();
            List<Document> stored = doc != null ? doc.getList("modifiers", Document.class) : null;
            if (stored == null) {
                return List.of();
            }
            List<AttributeModifierData> result = new ArrayList<>(stored.size());
            for (Document modifier : stored) {
                result.add(new AttributeModifierData(
                        modifier.getString("attribute"),
                        number(modifier, "amount").doubleValue(),
                        modifier.getString("operation"),
                        modifier.get("expiration") != null ? number(modifier, "expiration").longValue() : null));
            }
            return result;
        });
    }

    @Override
    public CompletableFuture<Void> saveAttributes(UUID uuid, String name, List<AttributeModifierData> modifiers) {
        List<AttributeModifierData> snapshot = List.copyOf(modifiers);
        return threads.submit(uuid, () -> {
            List<Document> serialised = new ArrayList<>(snapshot.size());
            for (AttributeModifierData modifier : snapshot) {
                Document doc = new Document("attribute", modifier.getAttribute())
                        .append("amount", modifier.getAmount())
                        .append("operation", modifier.getOperation());
                if (modifier.getExpiration() != null) {
                    doc.append("expiration", modifier.getExpiration());
                }
                serialised.add(doc);
            }
            replace(attributes, new Document("_id", uuid.toString())
                    .append("name", name)
                    .append("modifiers", serialised)
                    .append("lastUpdate", System.currentTimeMillis()));
            return null;
        });
    }

    private static void replace(MongoCollection<Document> collection, Document doc) {
        collection.replaceOne(Filters.eq("_id", doc.getString("_id")), doc, UPSERT);
    }

    // Hand-edited documents may hold an int where a double or long is expected.
    private static Number number(Document doc, String key) {
        return (Number) doc.get(key);
    }
}
