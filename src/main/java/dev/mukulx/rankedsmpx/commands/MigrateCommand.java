package dev.mukulx.rankedsmpx.commands;

import dev.mukulx.rankedsmpx.RankedSMPXPlugin;
import dev.mukulx.rankedsmpx.database.RankedSmpData;
import dev.mukulx.rankedsmpx.database.RankedSmpImport;
import dev.mukulx.rankedsmpx.utils.SchedulerUtil;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public final class MigrateCommand implements Listener {
  private enum State { READY, RUNNING, PLAYERS_JOINED }

  private final RankedSMPXPlugin plugin;
  private final AtomicReference<State> state = new AtomicReference<>(State.READY);
  private RankedSmpData preview;
  private long expires;

  public MigrateCommand(RankedSMPXPlugin plugin) {
    this.plugin = plugin;
    Bukkit.getPluginManager().registerEvents(this, plugin);
    if (!Bukkit.getOnlinePlayers().isEmpty()) state.set(State.PLAYERS_JOINED);
  }

  @EventHandler
  public void beforeLogin(AsyncPlayerPreLoginEvent event) {
    if (state.compareAndExchange(State.READY, State.PLAYERS_JOINED) == State.RUNNING) {
      event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
          plugin.getMessageManager().getMessageComponent("migration.busy"));
    }
  }

  public boolean running() {
    return state.get() == State.RUNNING;
  }

  public void execute(CommandSender sender) {
    var messages = plugin.getMessageManager();
    if (!(sender instanceof ConsoleCommandSender) || !sender.hasPermission("rankedsmp.admin")
        || state.get() == State.PLAYERS_JOINED) {
      messages.sendMessage(sender, "migration.maintenance");
      return;
    }
    if (Bukkit.getPluginManager().getPlugin("RankedSMP") != null) {
      messages.sendMessage(sender, "migration.loaded");
      return;
    }
    if (!state.compareAndSet(State.READY, State.RUNNING)) {
      messages.sendMessage(sender, "migration.busy");
      return;
    }
    RankedSmpData expected = System.nanoTime() < expires ? preview : null;
    preview = null;
    int limit = plugin.getConfigManager().getTotalRanks();
    var folder = plugin.getDataFolder().toPath();
    SchedulerUtil.runAsync(plugin, () -> {
      try {
        var data = RankedSmpData.read(folder.resolveSibling("RankedSMP"), limit);
        if (expected != null) {
          if (!expected.equals(data)) throw new IOException("Source changed since preview");
          var names = new HashMap<UUID, String>();
          for (UUID id : data.ranks().keySet()) {
            String name = Bukkit.getOfflinePlayer(id).getName();
            if (name != null) names.put(id, name);
          }
          try (var connection = plugin.getDatabaseManager().getConnection()) {
            var backup = RankedSmpImport.commit(connection, folder.resolve("backups"), data, names,
                plugin.getRankManager().getAllRanks());
            plugin.getLogger().info("RankedSMP migration committed. Backup: " + backup);
          }
          plugin.getRankManager().acceptImportedRanks(data.ranks());
        }
        SchedulerUtil.run(plugin, () -> {
          state.set(State.READY);
          if (data.ranks().isEmpty() && data.inventories().isEmpty()) {
            messages.sendMessage(sender, "migration.empty");
            return;
          }
          if (expected == null) {
            preview = data;
            expires = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
          } else if (!data.ranks().isEmpty()) {
            plugin.getGameManager().setGameActive(true);
          }
          messages.sendMessage(sender, expected == null ? "migration.preview" : "migration.complete",
              Map.of("ranks", String.valueOf(data.ranks().size()),
                  "inventories", String.valueOf(data.inventories().size())));
        });
      } catch (RankedSmpImport.AlreadyImportedException e) {
        plugin.getLogger().info(e.getMessage());
        SchedulerUtil.run(plugin, () -> {
          state.set(State.READY);
          messages.sendMessage(sender, "migration.already-imported");
        });
      } catch (Exception e) {
        plugin.getLogger().log(Level.SEVERE, "RankedSMP migration failed", e);
        SchedulerUtil.run(plugin, () -> {
          state.set(State.READY);
          messages.sendMessage(sender, "migration.failed");
        });
      }
    });
  }

  public void confirmMigration(CommandSender sender, String confirmId) {
    plugin.getMessageManager().sendMessage(sender, "migration.maintenance");
  }
}
