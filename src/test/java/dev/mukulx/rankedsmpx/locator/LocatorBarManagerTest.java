package dev.mukulx.rankedsmpx.locator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import dev.mukulx.rankedsmpx.listeners.DragonEggLocatorListener;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;

class LocatorBarManagerTest {
  @Test
  void hiddenTargetsStayOffTheBar() {
    var target = mock(Player.class);
    var inventory = mock(PlayerInventory.class);
    when(target.isValid()).thenReturn(true);
    when(target.getInventory()).thenReturn(inventory);
    assertTrue(LocatorBarManager.canTransmit(target));
    when(target.isSneaking()).thenReturn(true);
    assertFalse(LocatorBarManager.canTransmit(target));
    when(target.isSneaking()).thenReturn(false);
    when(target.isInvisible()).thenReturn(true);
    assertFalse(LocatorBarManager.canTransmit(target));
    when(target.isInvisible()).thenReturn(false);
    when(target.getGameMode()).thenReturn(GameMode.SPECTATOR);
    assertFalse(LocatorBarManager.canTransmit(target));
    when(target.getGameMode()).thenReturn(GameMode.SURVIVAL);
    var helmet = mock(ItemStack.class);
    when(inventory.getHelmet()).thenReturn(helmet);
    when(helmet.getType()).thenReturn(Material.CARVED_PUMPKIN, Material.PLAYER_HEAD, Material.IRON_HELMET);
    assertFalse(LocatorBarManager.canTransmit(target));
    assertFalse(LocatorBarManager.canTransmit(target));
    assertTrue(LocatorBarManager.canTransmit(target));
  }

  @Test
  void eggCountsInInventoryOffhandOrCursorUntilRemoved() {
    var listener = new DragonEggLocatorListener(mock(dev.mukulx.rankedsmpx.RankedSMPXPlugin.class));
    var player = mock(Player.class);
    var inventory = mock(PlayerInventory.class);
    var offhand = mock(ItemStack.class);
    var cursor = mock(ItemStack.class);
    when(player.getInventory()).thenReturn(inventory);
    when(inventory.getItemInOffHand()).thenReturn(offhand);
    when(player.getItemOnCursor()).thenReturn(cursor);
    when(inventory.contains(Material.DRAGON_EGG)).thenReturn(true, false);
    when(offhand.getType()).thenReturn(Material.DRAGON_EGG, Material.AIR);
    when(cursor.getType()).thenReturn(Material.DRAGON_EGG, Material.AIR);
    assertTrue(listener.hasEggInInventory(player));
    assertTrue(listener.hasEggInInventory(player));
    assertTrue(listener.hasEggInInventory(player));
    assertFalse(listener.hasEggInInventory(player));
    when(player.isDead()).thenReturn(true);
    when(inventory.contains(Material.DRAGON_EGG)).thenReturn(true);
    assertFalse(listener.hasEggInInventory(player));
  }

  @Test
  void unknownViewersStayHiddenAndUntrackPacketsAlwaysPass() {
    var manager = new LocatorBarManager();
    try (var bukkit = mockStatic(Bukkit.class)) {
      bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of());
      manager.setGlobalHidden(true);
      var viewer = UUID.randomUUID();
      var target = UUID.randomUUID();
      assertTrue(manager.shouldCancel(viewer, target, false));
      assertFalse(manager.shouldCancel(viewer, target, true));
    }
  }
}
