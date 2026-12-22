package dev.mukulx.rankedsmpx.locator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;

class LocatorBarManagerTest {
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
