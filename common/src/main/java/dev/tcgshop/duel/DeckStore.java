package dev.tcgshop.duel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

/**
 * Saved decks (1.5 final): any number per player, each with a name and a card list (card id -> copies). Stored in
 * {@code <world>/tcgshop_decks/<player-uuid>.json}, written to a temporary file first and then moved over the old one,
 * so a crash mid-save keeps the previous file. A file that cannot be read is renamed to {@code .bad} (never overwritten).
 */
public final class DeckStore {
    /** Longest deck name (characters, after trimming). */
    public static final int NAME_MAX = 40;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, Decks> CACHE = new HashMap<>();

    /** One saved deck. The id never changes, so a rename does not break a duel setup that points at it. */
    public static final class Deck {
        public final String id;
        public String name;
        public final Map<String, Integer> cards = new LinkedHashMap<>();

        Deck(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** All decks of one player, and which one the duel settings use. */
    public static final class Decks {
        public String active = "";
        public final List<Deck> list = new ArrayList<>();

        @Nullable
        public Deck find(String id) {
            for (Deck d : list) if (d.id.equals(id)) return d;
            return null;
        }
    }

    private DeckStore() {}

    // ------------------------------------------------------------------ reading

    /** The player's decks (loaded once, then kept in memory). */
    public static synchronized Decks of(MinecraftServer server, UUID player) {
        return CACHE.computeIfAbsent(player, p -> load(server, p));
    }

    /** Forgets the in-memory copy (call when a server stops, so the next world loads its own files). */
    public static synchronized void forgetAll() {
        CACHE.clear();
    }

    /** The cards of the active saved deck, one entry per copy (what a duel plays). Empty if there is none. */
    public static synchronized List<String> activeCards(MinecraftServer server, UUID player) {
        Decks ds = of(server, player);
        Deck d = ds.find(ds.active);
        return d == null ? List.of() : expand(d);
    }

    /** One entry per copy, the form the duel engine takes. */
    public static List<String> expand(Deck d) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : d.cards.entrySet())
            for (int i = 0; i < e.getValue(); i++) out.add(e.getKey());
        return out;
    }

    // ------------------------------------------------------------------ changing (each one saves at once)

    /** A new empty deck. Returns null if the name is empty or too long. */
    public static synchronized @Nullable Deck create(MinecraftServer server, UUID player, String name) {
        String n = cleanName(name);
        if (n == null) return null;
        Decks ds = of(server, player);
        Deck d = new Deck(UUID.randomUUID().toString(), n);
        ds.list.add(d);
        if (ds.find(ds.active) == null) ds.active = d.id;
        save(server, player, ds);
        return d;
    }

    /** Renames a deck. False if it does not exist or the name is not valid. */
    public static synchronized boolean rename(MinecraftServer server, UUID player, String id, String name) {
        String n = cleanName(name);
        Decks ds = of(server, player);
        Deck d = ds.find(id);
        if (n == null || d == null) return false;
        d.name = n;
        save(server, player, ds);
        return true;
    }

    /** A copy of a deck with the same cards, named "<name> (copy)". Null if the deck does not exist. */
    public static synchronized @Nullable Deck copy(MinecraftServer server, UUID player, String id) {
        Decks ds = of(server, player);
        Deck src = ds.find(id);
        if (src == null) return null;
        String base = src.name.length() > NAME_MAX - 7 ? src.name.substring(0, NAME_MAX - 7) : src.name;
        Deck d = new Deck(UUID.randomUUID().toString(), base + " (copy)");
        d.cards.putAll(src.cards);
        ds.list.add(d);
        save(server, player, ds);
        return d;
    }

    /** Deletes a deck. If it was the active one, another deck (or none) becomes active. */
    public static synchronized boolean delete(MinecraftServer server, UUID player, String id) {
        Decks ds = of(server, player);
        Deck d = ds.find(id);
        if (d == null) return false;
        ds.list.remove(d);
        if (id.equals(ds.active)) ds.active = ds.list.isEmpty() ? "" : ds.list.get(0).id;
        save(server, player, ds);
        return true;
    }

    /** Replaces the card list of a deck. Entries with no copies are dropped. */
    public static synchronized boolean setCards(MinecraftServer server, UUID player, String id, Map<String, Integer> cards) {
        Decks ds = of(server, player);
        Deck d = ds.find(id);
        if (d == null) return false;
        d.cards.clear();
        for (Map.Entry<String, Integer> e : cards.entrySet())
            if (e.getKey() != null && !e.getKey().isEmpty() && e.getValue() != null && e.getValue() > 0)
                d.cards.put(e.getKey(), e.getValue());
        save(server, player, ds);
        return true;
    }

    /**
     * The league deck editor keeps working on the active saved deck: this writes its copies there. If there is no saved
     * deck yet, one is created (named "Deck 1").
     */
    public static synchronized void setActiveCards(MinecraftServer server, UUID player, List<String> copies) {
        Decks ds = of(server, player);
        Deck d = ds.find(ds.active);
        if (d == null) {
            d = new Deck(UUID.randomUUID().toString(), "Deck 1");
            ds.list.add(d);
            ds.active = d.id;
        }
        d.cards.clear();
        for (String c : copies) d.cards.merge(c, 1, Integer::sum);
        save(server, player, ds);
    }

    /** Chooses the deck the duel settings use. */
    public static synchronized boolean setActive(MinecraftServer server, UUID player, String id) {
        Decks ds = of(server, player);
        if (ds.find(id) == null) return false;
        ds.active = id;
        save(server, player, ds);
        return true;
    }

    // ------------------------------------------------------------------ files

    private static @Nullable String cleanName(String name) {
        if (name == null) return null;
        String n = name.trim();
        if (n.isEmpty() || n.length() > NAME_MAX) return null;
        return n;
    }

    private static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("tcgshop_decks");
    }

    private static Path file(MinecraftServer server, UUID player) {
        return dir(server).resolve(player + ".json");
    }

    private static Decks load(MinecraftServer server, UUID player) {
        Decks ds = new Decks();
        Path f = file(server, player);
        if (!Files.exists(f)) return ds;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            ds.active = o.has("active") ? o.get("active").getAsString() : "";
            if (o.has("decks")) for (JsonElement el : o.getAsJsonArray("decks")) {
                JsonObject dj = el.getAsJsonObject();
                Deck d = new Deck(dj.get("id").getAsString(), dj.get("name").getAsString());
                if (dj.has("cards")) for (Map.Entry<String, JsonElement> c : dj.getAsJsonObject("cards").entrySet())
                    d.cards.put(c.getKey(), c.getValue().getAsInt());
                ds.list.add(d);
            }
        } catch (Exception ex) {
            // keep the unreadable file aside: the next save must not silently replace the player's decks
            try {
                Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
            TcgShop.LOGGER.error("[decks] could not read {}; kept as .bad: {}", f, ex.toString());
            return new Decks();
        }
        return ds;
    }

    private static void save(MinecraftServer server, UUID player, Decks ds) {
        JsonObject o = new JsonObject();
        o.addProperty("active", ds.active);
        JsonArray arr = new JsonArray();
        for (Deck d : ds.list) {
            JsonObject dj = new JsonObject();
            dj.addProperty("id", d.id);
            dj.addProperty("name", d.name);
            JsonObject cards = new JsonObject();
            for (Map.Entry<String, Integer> c : d.cards.entrySet()) cards.addProperty(c.getKey(), c.getValue());
            dj.add("cards", cards);
            arr.add(dj);
        }
        o.add("decks", arr);
        String text = GSON.toJson(o);
        Path f = file(server, player);
        Path tmp = null;
        try {
            Files.createDirectories(dir(server));
            tmp = Files.createTempFile(dir(server), player + "-", ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException ex) {
            TcgShop.LOGGER.error("[decks] could not save {}: {}", f, ex.toString());
        } finally {
            if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
        }
    }
}
