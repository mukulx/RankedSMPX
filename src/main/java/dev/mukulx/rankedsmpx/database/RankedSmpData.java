package dev.mukulx.rankedsmpx.database;

import dev.mukulx.rankedsmpx.managers.InventoryManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public record RankedSmpData(Map<UUID, Integer> ranks, Map<UUID, String> inventories) {
  public RankedSmpData {
    ranks = Map.copyOf(ranks);
    inventories = Map.copyOf(inventories);
  }

  public static RankedSmpData read(Path folder, int limit) throws Exception {
    var ranks = new HashMap<UUID, Integer>();
    var inventories = new HashMap<UUID, String>();
    Path modern = folder.resolve("data/ranks.yml");
    Path legacy = folder.resolve("config.yml");
    if (Files.exists(modern) || Files.exists(legacy)) {
      boolean current = Files.exists(modern);
      var root = parse(Files.readString(current ? modern : legacy));
      Object players = root.get(current ? "ranks" : "players");
      if (players != null || current) {
        for (var entry : section(players).entrySet()) {
          UUID id = uuid(entry.getKey().toString());
          Object value = current ? entry.getValue() : section(entry.getValue()).get("rank");
          if (!current && (value == null || Integer.valueOf(0).equals(value))) continue;
          if (!(value instanceof Integer rank) || rank < 1 || rank > limit
              || ranks.containsValue(rank) || ranks.putIfAbsent(id, rank) != null) {
            throw new IOException("Invalid or duplicate rank for " + id);
          }
        }
      }
    }

    Path files = folder.resolve("data/inventories");
    if (Files.exists(files)) {
      try (var paths = Files.newDirectoryStream(files, "*.yml")) {
        for (Path file : paths) {
          String name = file.getFileName().toString();
          UUID id = uuid(name.substring(0, name.length() - 4));
          String text = Files.readString(file);
          if (inventories.putIfAbsent(id, inventory(text, null)) != null) {
            throw new IOException("Duplicate inventory for " + id);
          }
        }
      }
    } else {
      Path db = folder.resolve("data.db");
      if (Files.exists(db)) {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db.toUri() + "?mode=ro");
            var statement = connection.createStatement();
            var rows = statement.executeQuery("SELECT uuid, inventory, slots FROM extra_inventories")) {
          while (rows.next()) {
            UUID id = uuid(rows.getString(1));
            String text = new String(Base64.getDecoder().decode(rows.getString(2)), StandardCharsets.UTF_8);
            if (inventories.putIfAbsent(id, inventory(text, rows.getInt(3))) != null) {
              throw new IOException("Duplicate inventory for " + id);
            }
          }
        }
      }
    }
    return new RankedSmpData(ranks, inventories);
  }

  private static UUID uuid(String text) throws IOException {
    UUID id = UUID.fromString(text);
    if (!id.toString().equalsIgnoreCase(text)) throw new IOException("Invalid player UUID: " + text);
    return id;
  }

  private static Map<?, ?> parse(String text) throws IOException {
    var options = new LoaderOptions();
    options.setAllowDuplicateKeys(false);
    var yaml = new Yaml(new SafeConstructor(options));
    return section(yaml.load(text));
  }

  private static Map<?, ?> section(Object value) throws IOException {
    if (value instanceof Map<?, ?> map) return map;
    throw new IOException("Expected a YAML mapping");
  }

  private static String inventory(String text, Integer legacySlots) throws Exception {
    var root = parse(text);
    if (legacySlots == null && !Integer.valueOf(1).equals(root.get("version"))) {
      throw new IOException("Unknown RankedSMP inventory version");
    }
    Object size = legacySlots == null ? root.get("slots") : legacySlots;
    if (!(size instanceof Integer slots) || slots < 1 || slots > 54
        || !Set.of("slots", "version", "items").containsAll(root.keySet())) {
      throw new IOException("Invalid extra inventory format or size");
    }
    var items = new ItemStack[slots];
    if (root.containsKey("items")) {
      var entries = section(root.get("items"));
      var yaml = new YamlConfiguration();
      yaml.loadFromString(text);
      for (var entry : entries.entrySet()) {
        String key = entry.getKey().toString();
        int slot = Integer.parseInt(key);
        var raw = section(entry.getValue());
        ItemStack item = yaml.getItemStack("items." + key);
        if (slot < 0 || slot >= slots || items[slot] != null || !key.equals(Integer.toString(slot))
            || item == null || item.getType().isAir() || item.getType() == Material.BARRIER
            || item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()
            || (raw.containsKey("count") && !Integer.valueOf(item.getAmount()).equals(raw.get("count")))) {
          throw new IOException("Invalid extra inventory item at slot " + key);
        }
        items[slot] = item;
      }
    }
    return InventoryManager.encodeImportedInventory(items);
  }
}
