package dev.mukulx.rankedsmpx.managers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import dev.mukulx.rankedsmpx.RankedSMPXPlugin;
import dev.mukulx.rankedsmpx.database.DatabaseManager;
import dev.mukulx.rankedsmpx.listeners.PlayerDeathListener;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

class SharedHammerTest {
  private final RankedSMPXPlugin plugin = mock(RankedSMPXPlugin.class);

  @Test
  void sharedModeRequiresAPositiveRankAndDisablesReplacements() {
    var config = new YamlConfiguration();
    config.set("hierarchy-hammer.auto-give-on-start", true);
    when(plugin.getConfig()).thenReturn(config);
    var database = mock(DatabaseManager.class);
    when(plugin.getDatabaseManager()).thenReturn(database);
    var ranks = mock(RankManager.class);
    var hammers = new HierarchyHammerManager(plugin, ranks);
    UUID id = UUID.randomUUID();
    when(ranks.getRank(id)).thenReturn(2);
    assertFalse(hammers.shouldHaveHammer(id));
    assertTrue(hammers.isAutoGiveEnabled());
    config.set("hierarchy-hammer.allow-all-ranked", true);
    assertTrue(hammers.canUseHammer(id));
    assertFalse(hammers.isAutoGiveEnabled());
    assertFalse(hammers.canUseHammer(UUID.randomUUID()));
    when(database.isBlacklisted(id)).thenReturn(true);
    assertFalse(hammers.canUseHammer(id));
  }

  @Test
  void deniedPickupLeavesHammerAvailableForAnotherPlayer() {
    var hammers = mock(HierarchyHammerManager.class);
    when(plugin.getHierarchyHammerManager()).thenReturn(hammers);
    when(hammers.isShared()).thenReturn(true);
    var listener = new PlayerDeathListener(plugin, null, null, null, null);
    var item = mock(Item.class);
    var stack = mock(ItemStack.class);
    when(item.getItemStack()).thenReturn(stack);
    when(hammers.isHierarchyHammer(stack)).thenReturn(true);
    var player = mock(Player.class);
    UUID id = UUID.randomUUID();
    when(player.getUniqueId()).thenReturn(id);
    var pickup = mock(EntityPickupItemEvent.class);
    when(pickup.getItem()).thenReturn(item);
    when(pickup.getEntity()).thenReturn(player);
    listener.onHammerPickup(pickup);
    verify(pickup).setCancelled(true);
    when(hammers.shouldHaveHammer(id)).thenReturn(true);
    listener.onHammerPickup(pickup);
    verify(pickup, times(1)).setCancelled(true);
    when(hammers.hasHammer(player)).thenReturn(true);
    listener.onHammerPickup(pickup);
    verify(pickup, times(2)).setCancelled(true);
    verify(item, never()).remove();

    var despawn = mock(ItemDespawnEvent.class);
    when(despawn.getEntity()).thenReturn(item);
    listener.onHammerDespawn(despawn);
    verify(despawn).setCancelled(true);
    when(hammers.isShared()).thenReturn(false);
    listener.onHammerDespawn(despawn);
    verify(despawn, times(1)).setCancelled(true);
  }
}
