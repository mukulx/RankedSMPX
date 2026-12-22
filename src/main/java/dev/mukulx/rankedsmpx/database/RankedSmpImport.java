package dev.mukulx.rankedsmpx.database;

import com.google.gson.stream.JsonWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RankedSmpImport {
  private RankedSmpImport() {}

  public static final class AlreadyImportedException extends SQLException {
    AlreadyImportedException() {
      super("RankedSMP was already imported");
    }
  }

  public static Path commit(Connection connection, Path backups, RankedSmpData data,
      Map<UUID, String> names, Map<UUID, Integer> cachedRanks) throws Exception {
    if (connection == null) throw new SQLException("Destination database unavailable");
    if (!connection.getAutoCommit()) throw new SQLException("Migration requires a dedicated connection");
    if (data.ranks().isEmpty() && data.inventories().isEmpty()) {
      throw new IllegalArgumentException("No player data");
    }
    try (var statement = connection.createStatement()) {
      boolean mysql = connection.getMetaData().getDatabaseProductName().equalsIgnoreCase("MySQL");
      statement.executeUpdate("CREATE TABLE IF NOT EXISTS ranked_smp_import (id INTEGER PRIMARY KEY, imported_at BIGINT NOT NULL)"
          + (mysql ? " ENGINE=InnoDB" : ""));
      if (mysql) {
        try (var rows = statement.executeQuery("""
            SELECT COUNT(*) FROM information_schema.tables
            WHERE table_schema = DATABASE() AND engine = 'InnoDB'
            AND table_name IN ('ranks', 'extra_inventories', 'rank_history', 'ranked_smp_import')
            """)) {
          if (!rows.next() || rows.getInt(1) != 4) throw new SQLException("Migration requires InnoDB tables");
        }
      }
    }
    connection.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
    connection.setAutoCommit(false);
    try {
      validateDestination(connection, data, cachedRanks);
      Files.createDirectories(backups);
      Path file = Files.createTempFile(backups, "before-ranked-smp-", ".json");
      backup(connection, file);
      long now = System.currentTimeMillis();
      try (var marker = connection.prepareStatement("INSERT INTO ranked_smp_import VALUES (1, ?)");
          var rank = connection.prepareStatement(
              "INSERT INTO ranks (uuid, player_name, `rank`, last_updated) VALUES (?, ?, ?, ?)");
          var history = connection.prepareStatement(
              "INSERT INTO rank_history (uuid, player_name, `rank`, action, reason, timestamp) VALUES (?, ?, ?, 'GAINED', 'Migrated from RankedSMP', ?)");
          var inventory = connection.prepareStatement(
              "INSERT INTO extra_inventories (uuid, contents, last_updated, drop_on_join) VALUES (?, ?, ?, 0)")) {
        marker.setLong(1, now);
        if (marker.executeUpdate() != 1) throw new SQLException("Could not record migration");
        for (var entry : data.ranks().entrySet()) {
          for (var statement : List.of(rank, history)) {
            statement.setString(1, entry.getKey().toString());
            statement.setString(2, names.getOrDefault(entry.getKey(), "Unknown"));
            statement.setInt(3, entry.getValue());
            statement.setLong(4, now);
            if (statement.executeUpdate() != 1) throw new SQLException("Rank insert failed");
          }
        }
        for (var entry : data.inventories().entrySet()) {
          inventory.setString(1, entry.getKey().toString());
          inventory.setString(2, entry.getValue());
          inventory.setLong(3, now);
          if (inventory.executeUpdate() != 1) throw new SQLException("Inventory insert failed");
        }
      }
      connection.commit();
      connection.setAutoCommit(true);
      return file;
    } catch (Exception failure) {
      connection.rollback();
      connection.setAutoCommit(true);
      throw failure;
    }
  }

  private static void validateDestination(Connection connection, RankedSmpData data,
      Map<UUID, Integer> cachedRanks) throws SQLException {
    var occupied = new HashSet<>(data.ranks().values());
    if (occupied.size() != data.ranks().size()) throw new SQLException("Duplicate source rank");
    try (var statement = connection.createStatement()) {
      try (var rows = statement.executeQuery("SELECT id FROM ranked_smp_import")) {
        if (rows.next()) throw new AlreadyImportedException();
      }
      try (var rows = statement.executeQuery("SELECT uuid, `rank` FROM ranks")) {
        int count = 0;
        while (rows.next()) {
          UUID id = UUID.fromString(rows.getString(1));
          int rank = rows.getInt(2);
          if (!Integer.valueOf(rank).equals(cachedRanks.get(id))) throw new SQLException("Rank cache out of sync");
          if (data.ranks().containsKey(id) || !occupied.add(rank)) {
            throw new SQLException("Rank conflict for " + id + " at #" + rank);
          }
          count++;
        }
        if (count != cachedRanks.size()) throw new SQLException("Unsaved rank changes");
      }
      try (var rows = statement.executeQuery("SELECT uuid FROM rank_blacklist")) {
        while (rows.next()) {
          if (data.ranks().containsKey(UUID.fromString(rows.getString(1)))) {
            throw new SQLException("Blacklisted player " + rows.getString(1));
          }
        }
      }
      try (var rows = statement.executeQuery("SELECT uuid FROM extra_inventories")) {
        while (rows.next()) {
          if (data.inventories().containsKey(UUID.fromString(rows.getString(1)))) {
            throw new SQLException("Inventory already exists for " + rows.getString(1));
          }
        }
      }
    }
  }

  private static void backup(Connection connection, Path file) throws Exception {
    try (var out = new JsonWriter(Files.newBufferedWriter(file));
        var statement = connection.createStatement()) {
      out.beginObject();
      for (String table : List.of("ranks", "rank_history", "extra_inventories")) {
        out.name(table).beginArray();
        try (var rows = statement.executeQuery("SELECT * FROM " + table)) {
          var columns = rows.getMetaData();
          while (rows.next()) {
            out.beginObject();
            for (int i = 1; i <= columns.getColumnCount(); i++) {
              out.name(columns.getColumnLabel(i)).value(rows.getString(i));
            }
            out.endObject();
          }
        }
        out.endArray();
      }
      out.endObject();
    }
  }
}
