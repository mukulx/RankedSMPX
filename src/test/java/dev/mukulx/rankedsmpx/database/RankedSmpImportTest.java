package dev.mukulx.rankedsmpx.database;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RankedSmpImportTest {
  @TempDir Path folder;
  private final UUID alice = UUID.randomUUID();
  private final UUID bob = UUID.randomUUID();

  @Test
  void readsVersionOneInventoriesEvenWhenEmpty() throws Exception {
    Files.createDirectories(folder.resolve("data/inventories"));
    Files.writeString(folder.resolve("data/ranks.yml"), "ranks:\n  " + alice + ": 2\n");
    Files.writeString(folder.resolve("data/inventories/" + alice + ".yml"), "version: 1\nslots: 54\n");
    var data = RankedSmpData.read(folder, 20);
    assertEquals(Map.of(alice, 2), data.ranks());
    assertFalse(data.inventories().get(alice).isEmpty());
    assertEquals(data, RankedSmpData.read(folder, 20));
  }

  @Test
  void importsLegacySqliteAndPlayerConfigWithoutChangingSource() throws Exception {
    Files.writeString(folder.resolve("config.yml"), "players:\n  " + alice + ":\n    rank: 3\n");
    Path file = folder.resolve("data.db");
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = db.createStatement()) {
      sql.execute("CREATE TABLE extra_inventories(uuid TEXT, inventory TEXT, slots INTEGER)");
      String encoded = Base64.getEncoder().encodeToString("items: {}".getBytes(StandardCharsets.UTF_8));
      sql.execute("INSERT INTO extra_inventories VALUES ('" + alice + "','" + encoded + "',27)");
    }
    byte[] before = Files.readAllBytes(file);
    var data = RankedSmpData.read(folder, 20);
    assertEquals(Map.of(alice, 3), data.ranks());
    assertTrue(data.inventories().containsKey(alice));
    assertArrayEquals(before, Files.readAllBytes(file));
  }

  @Test
  void rejectsDuplicatePlayersAndRanksAndInvalidNumbers() throws Exception {
    Files.createDirectories(folder.resolve("data"));
    for (String row : new String[]{bob + ": 2", alice + ": 1", bob + ": 21", bob + ": -1", "bad: 3"}) {
      Files.writeString(folder.resolve("data/ranks.yml"), "ranks:\n  " + alice + ": 2\n  " + row);
      assertThrows(Exception.class, () -> RankedSmpData.read(folder, 20), row);
    }
  }

  @Test
  void rejectsUnknownVersionsBadSlotsAndMalformedItems() throws Exception {
    Files.createDirectories(folder.resolve("data/inventories"));
    for (String text : new String[]{"version: 2\nslots: 9", "version: 1\nslots: 100",
        "version: 1\nslots: 9\nitems:\n  '9': {}", "version: 1\nslots: 9\nitems:\n  '0': bad"}) {
      Files.writeString(folder.resolve("data/inventories/" + alice + ".yml"), text);
      assertThrows(Exception.class, () -> RankedSmpData.read(folder, 20));
    }
  }

  private Connection destination() throws SQLException {
    var db = DriverManager.getConnection("jdbc:sqlite::memory:");
    try (var sql = db.createStatement()) {
      sql.execute("CREATE TABLE ranks(uuid TEXT PRIMARY KEY, player_name TEXT, rank INT, last_updated INT)");
      sql.execute("CREATE TABLE rank_blacklist(uuid TEXT)");
      sql.execute("CREATE TABLE rank_history(uuid TEXT,player_name TEXT,rank INT,action TEXT,reason TEXT,timestamp INT)");
      sql.execute("CREATE TABLE extra_inventories(uuid TEXT PRIMARY KEY,contents TEXT,last_updated INT,drop_on_join INT)");
      sql.execute("INSERT INTO ranks VALUES ('" + bob + "', 'Bob', 2, 123)");
    }
    return db;
  }

  private Path commit(Connection db, int rank) throws Exception {
    return RankedSmpImport.commit(db, folder, new RankedSmpData(Map.of(alice, rank), Map.of(alice, "encoded")),
        Map.of(alice, "Alice"), Map.of(bob, 2));
  }

  @Test
  void rollbackIncludesHistoryAndMarkerAndAllowsRetry() throws Exception {
    try (var db = destination(); var sql = db.createStatement()) {
      sql.execute("CREATE TRIGGER interrupt BEFORE INSERT ON extra_inventories BEGIN SELECT RAISE(ABORT, 'stop'); END");
      assertThrows(SQLException.class, () -> commit(db, 1));
      assertEquals(1, sql.executeQuery("SELECT COUNT(*) FROM ranks").getInt(1));
      assertEquals(0, sql.executeQuery("SELECT COUNT(*) FROM rank_history").getInt(1));
      sql.execute("DROP TRIGGER interrupt");
      Path backup = commit(db, 1);
      assertTrue(Files.readString(backup).contains("Bob"));
      assertFalse(Files.readString(backup).contains("Alice"));
      sql.execute("DELETE FROM extra_inventories");
      sql.execute("DELETE FROM ranks WHERE rank=1");
      assertThrows(RankedSmpImport.AlreadyImportedException.class, () -> commit(db, 1));
      assertEquals(0, sql.executeQuery("SELECT COUNT(*) FROM extra_inventories").getInt(1));
    }
  }

  @Test
  void conflictsNeverOverwriteExistingItemsOrRanks() throws Exception {
    try (var db = destination(); var sql = db.createStatement()) {
      assertThrows(SQLException.class, () -> commit(db, 2));
      sql.execute("INSERT INTO extra_inventories VALUES ('" + alice + "', 'original', 100, 1)");
      assertThrows(SQLException.class, () -> commit(db, 1));
      assertEquals("original", sql.executeQuery("SELECT contents FROM extra_inventories").getString(1));
      assertEquals(1, sql.executeQuery("SELECT COUNT(*) FROM ranks").getInt(1));
    }
  }
}
