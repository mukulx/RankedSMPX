package dev.mukulx.rankedsmpx.listeners;

import dev.mukulx.rankedsmpx.RankedSMPXPlugin;
import dev.mukulx.rankedsmpx.locator.LocatorBarAPI;
import dev.mukulx.rankedsmpx.utils.SchedulerUtil;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.jetbrains.annotations.NotNull;

public class DragonEggLocatorListener implements Listener {

  private volatile boolean active = true;
  private final Map<UUID, SchedulerUtil.TaskHandle> checks = new ConcurrentHashMap<>();

  private final RankedSMPXPlugin plugin;
  private final Set<UUID> playersWithEgg = ConcurrentHashMap.newKeySet();

  public DragonEggLocatorListener(@NotNull RankedSMPXPlugin plugin) {
    this.plugin = plugin;
  }

  public void initializeOnlinePlayers() {
    for (Player player : Bukkit.getOnlinePlayers()) {
      watch(player);
    }
  }

  private void watch(Player player) {
    // Commands and other plugins can modify inventories without firing inventory events.
    UUID id = player.getUniqueId();
    checks.computeIfAbsent(id, ignored -> SchedulerUtil.runTimerForEntity(
        plugin, player, task -> {
          if (!player.isOnline()) {
            checks.remove(id, task);
            task.cancel();
            return;
          }
          checkAndUpdate(player);
        }, 1L, 10L));
  }

  public void initializePlayer(@NotNull Player player) {
    boolean hasEgg = hasEggInInventory(player);
    if (hasEgg) playersWithEgg.add(player.getUniqueId());
    else playersWithEgg.remove(player.getUniqueId());
    if (hasEgg) LocatorBarAPI.show(player);
    else LocatorBarAPI.hide(player);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerJoin(PlayerJoinEvent event) {
    watch(event.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerQuit(PlayerQuitEvent event) {
    UUID id = event.getPlayer().getUniqueId();
    playersWithEgg.remove(id);
    SchedulerUtil.TaskHandle task = checks.remove(id);
    if (task != null) task.cancel();
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerDeath(PlayerDeathEvent event) {
    Player player = event.getPlayer();
    if (playersWithEgg.remove(player.getUniqueId())) LocatorBarAPI.hide(player);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerRespawn(PlayerRespawnEvent event) {
    Player player = event.getPlayer();
    SchedulerUtil.runForEntityLater(plugin, player, () -> {
      if (active && player.isOnline()) initializePlayer(player);
    }, 2L);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onInventoryClick(InventoryClickEvent event) {
    HumanEntity humanEntity = event.getWhoClicked();
    if (humanEntity instanceof Player) {
      scheduleCheck((Player) humanEntity);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onInventoryClose(InventoryCloseEvent event) {
    HumanEntity humanEntity = event.getPlayer();
    if (humanEntity instanceof Player) {
      scheduleCheck((Player) humanEntity);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onItemDrop(PlayerDropItemEvent event) {
    if (event.getItemDrop().getItemStack().getType() == Material.DRAGON_EGG) {
      scheduleCheck(event.getPlayer());
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onBlockPlace(BlockPlaceEvent event) {
    if (event.getBlock().getType() == Material.DRAGON_EGG) {
      if (plugin.getConfig().getBoolean("dragon-egg-locator.prevent-drop", false)) {
        event.setCancelled(true);
        event.getPlayer().sendMessage("§cYou cannot place the Dragon Egg!");
      } else {
        scheduleCheck(event.getPlayer());
      }
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onItemPickup(EntityPickupItemEvent event) {
    LivingEntity livingEntity = event.getEntity();
    if (!(livingEntity instanceof Player)) return;

    if (event.getItem().getItemStack().getType() == Material.DRAGON_EGG) {
      scheduleCheck((Player) livingEntity);
    }
  }

  private void scheduleCheck(@NotNull Player player) {
    SchedulerUtil.runForEntityLater(
        plugin, player, () -> checkAndUpdate(player), 2L);
  }

  private void checkAndUpdate(@NotNull Player player) {
    if (!active || !player.isOnline()) return;
    if (hasEggInInventory(player) != playersWithEgg.contains(player.getUniqueId())) {
      initializePlayer(player);
    }
  }

  public boolean hasEggInInventory(@NotNull Player player) {
    if (player.isDead()) return false;
    var inventory = player.getInventory();
    return inventory.contains(Material.DRAGON_EGG)
        || inventory.getItemInOffHand().getType() == Material.DRAGON_EGG
        || player.getItemOnCursor().getType() == Material.DRAGON_EGG;
  }

  public void cleanup() {
    active = false;
    checks.values().forEach(SchedulerUtil.TaskHandle::cancel);
    checks.clear();
    playersWithEgg.clear();
    org.bukkit.event.HandlerList.unregisterAll(this);
  }
}
