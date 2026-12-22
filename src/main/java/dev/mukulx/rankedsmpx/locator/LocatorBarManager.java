package dev.mukulx.rankedsmpx.locator;

import dev.mukulx.rankedsmpx.utils.SchedulerUtil;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

final class LocatorBarManager {

  enum Mode {
    HIDDEN,
    MANAGED,
    VANILLA
  }

  static final class Session {
    final UUID holder;
    volatile Mode mode = Mode.MANAGED;
    final Set<UUID> targets = ConcurrentHashMap.newKeySet();
    volatile double range = -1;
    volatile Set<UUID> allowedIds = Set.of();
    final Map<UUID, BlockPosition> shownIds = new ConcurrentHashMap<>();

    Session(UUID holder) {
      this.holder = holder;
    }
  }

  private record BlockPosition(int x, int y, int z) {}

  private static volatile LocatorBarManager instance;
  private static final NamespacedKey HIDE = new NamespacedKey("rankedsmpx", "hide_waypoints");

  static void set(LocatorBarManager m) {
    instance = m;
  }

  static LocatorBarManager get() {
    return instance;
  }

  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
  // Publish each player's position from their own region for distant viewers.
  private final Map<UUID, Location> positions = new ConcurrentHashMap<>();
  private volatile boolean globalHidden = false;
  private volatile boolean loggingEnabled = true;

  void setLoggingEnabled(boolean enabled) {
    this.loggingEnabled = enabled;
  }

  boolean isLoggingEnabled() {
    return this.loggingEnabled;
  }
  void setGlobalHidden(boolean hidden) {
    globalHidden = hidden;
    JavaPlugin pl = LocatorBarAPI.getPlugin();
    for (Player p : Bukkit.getOnlinePlayers()) {
      if (pl != null && SchedulerUtil.isFolia()) {
        SchedulerUtil.runOnPlayer(pl, p, player -> setHidden(player, hidden));
      } else {
        setHidden(p, hidden);
      }
    }
    if (SchedulerUtil.isFolia()) return;
    if (hidden) {
      WaypointManagerHelper.hideAll();
    } else {
      WaypointManagerHelper.showAllPlayers();
    }
  }

  private void applyReceiveRange(Player p, boolean hidden) {
    var inst = p.getAttribute(Attribute.WAYPOINT_RECEIVE_RANGE);
    if (inst == null) return;
    var modifier = inst.getModifier(HIDE);
    if (hidden && modifier == null) {
      inst.addTransientModifier(new AttributeModifier(HIDE, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    } else if (!hidden && modifier != null) {
      inst.removeModifier(modifier);
    }
  }

  void setHidden(Player p, boolean hidden) {
    UUID id = p.getUniqueId();
    Session s = sessions.computeIfAbsent(id, Session::new);
    if (hidden) {
      s.mode = Mode.HIDDEN;
      s.targets.clear();
      s.allowedIds = Set.of();

      applyReceiveRange(p, true);
      if (!SchedulerUtil.isFolia()) WaypointManagerHelper.hidePlayer(p);
      for (UUID shown : s.shownIds.keySet()) LocatorBarWaypoint.untrack(p, shown);
      s.shownIds.clear();
    } else {
      if (!LocatorBarWaypoint.isAvailable() || !LocatorBarFilter.isAvailable()) {
        s.mode = Mode.HIDDEN;
        applyReceiveRange(p, true);
        return;
      }
      s.mode = Mode.MANAGED;
      s.targets.clear();
      s.range = -1;
      s.shownIds.clear();
      s.allowedIds = Set.of();
      applyReceiveRange(p, true);
    }
  }

  boolean isHidden(Player p) {
    Session s = sessions.get(p.getUniqueId());
    return s != null && s.mode == Mode.HIDDEN;
  }
  void clearTracking(Player holder) {
    UUID id = holder.getUniqueId();
    Session s = sessions.get(id);
    if (s != null) {
      s.targets.clear();
      s.range = -1;
      s.mode = Mode.MANAGED;
    }
  }

  boolean isTracking(Player holder) {
    Session s = sessions.get(holder.getUniqueId());
    return s != null && s.mode == Mode.MANAGED && !s.targets.isEmpty();
  }

  boolean shouldCancel(UUID viewerId, UUID waypointId, boolean isUntrack) {
    if (isUntrack) return false;

    Session s = sessions.get(viewerId);
    if (s == null) return globalHidden;
    if (s.mode == Mode.HIDDEN) return true;
    if (s.mode == Mode.MANAGED) {
      if (waypointId == null) return true;
      return !s.allowedIds.contains(waypointId);
    }
    return false;
  }

  // Read pose, equipment and effects only on the target's owning region.
  static boolean canTransmit(Player player) {
    if (!player.isValid() || player.isDead() || player.isSneaking()
        || player.isInvisible() || player.getGameMode() == GameMode.SPECTATOR) {
      return false;
    }
    var helmet = player.getInventory().getHelmet();
    if (helmet == null) return true;
    Material material = helmet.getType();
    String type = material.name();
    return material != Material.CARVED_PUMPKIN
        && !type.endsWith("_HEAD") && !type.endsWith("_SKULL");
  }

  void tick(JavaPlugin plugin) {
    if (SchedulerUtil.isFolia()) {
      if (sessions.values().stream().noneMatch(s -> s.mode == Mode.MANAGED)) {
        positions.clear();
        return;
      }
      for (Player target : Bukkit.getOnlinePlayers()) {
        SchedulerUtil.runOnPlayer(plugin, target, player -> {
          if (canTransmit(player)) {
            positions.put(player.getUniqueId(), player.getLocation());
          } else {
            positions.remove(player.getUniqueId());
          }
        });
      }
    }
    for (Session s : sessions.values()) {
      if (s.mode != Mode.MANAGED) continue;
      Player holder = Bukkit.getPlayer(s.holder);
      if (holder == null || !holder.isOnline()) continue;

      if (plugin != null && SchedulerUtil.isFolia()) {
        SchedulerUtil.runOnPlayer(plugin, holder, (p) -> tickViewer(p, s));
      } else {
        tickViewer(holder, s);
      }
    }
  }

  private void tickViewer(Player holder, Session s) {
    if (holder == null || !holder.isOnline() || holder.isDead() || s.mode != Mode.MANAGED) return;

    if (sessions.get(s.holder) != s) return;
    Collection<? extends Player> candidates =
        s.targets.isEmpty() ? Bukkit.getOnlinePlayers() : resolve(s.targets);

    Location hl = holder.getLocation();
    Map<UUID, Location> visible = new java.util.HashMap<>();
    for (Player tu : candidates) {
      if (tu == null || !tu.isOnline()) continue;
      if (tu.getUniqueId().equals(s.holder)) continue;
      Location tl;
      if (SchedulerUtil.isFolia()) {
        tl = positions.get(tu.getUniqueId());
      } else {
        if (!canTransmit(tu)) continue;
        tl = tu.getLocation();
      }
      if (tl == null || !hl.getWorld().equals(tl.getWorld())) continue;
      if (!holder.canSee(tu)) continue;

      if (s.range > 0) {
        double dx = hl.getX() - tl.getX();
        double dy = hl.getY() - tl.getY();
        double dz = hl.getZ() - tl.getZ();
        if (dx * dx + dy * dy + dz * dz > s.range * s.range) continue;
      }

      visible.put(tu.getUniqueId(), tl);
    }

    Set<UUID> desired = Set.copyOf(visible.keySet());
    s.allowedIds = desired;

    for (UUID shown : s.shownIds.keySet()) {
      if (!desired.contains(shown)) {
        LocatorBarWaypoint.untrack(holder, shown);
        s.shownIds.remove(shown);
      }
    }

    for (UUID targetId : desired) {
      Location loc = visible.get(targetId);
      int bx = loc.getBlockX();
      int by = loc.getBlockY();
      int bz = loc.getBlockZ();

      var position = new BlockPosition(bx, by, bz);
      var previous = s.shownIds.put(targetId, position);
      if (previous == null) {
        LocatorBarWaypoint.track(holder, targetId, bx, by, bz);
      } else if (!position.equals(previous)) {
        LocatorBarWaypoint.update(holder, targetId, bx, by, bz);
      }
    }
  }

  private Collection<Player> resolve(Set<UUID> ids) {
    Set<Player> out = new HashSet<>();
    for (UUID id : ids) {
      Player p = Bukkit.getPlayer(id);
      if (p != null) out.add(p);
    }
    return out;
  }

  void onPlayerJoin(Player p) {
    UUID id = p.getUniqueId();
    Session s = sessions.get(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
      if (s.mode == Mode.HIDDEN || globalHidden) {
        setHidden(p, true);
      } else {
        setHidden(p, false);
      }
    } else if (globalHidden) {
      setHidden(p, true);
    }
  }

  void onPlayerQuit(Player p) {
    applyReceiveRange(p, false);
    UUID id = p.getUniqueId();
    positions.remove(id);
    Session s = sessions.remove(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
    }
    untrackTarget(id);
  }

  void onPlayerWorldChange(Player p) {
    applyReceiveRange(p, globalHidden);
    positions.remove(p.getUniqueId());
    UUID id = p.getUniqueId();
    Session s = sessions.get(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
    }
    untrackTarget(id);
  }

  private void untrackTarget(UUID id) {
    for (Session otherSession : sessions.values()) {
      if (otherSession.shownIds.containsKey(id)) {
        Player viewer = Bukkit.getPlayer(otherSession.holder);
        if (viewer != null && viewer.isOnline()) {
          SchedulerUtil.runOnPlayer(LocatorBarAPI.getPlugin(), viewer,
              player -> {
                if (otherSession.shownIds.remove(id) != null) LocatorBarWaypoint.untrack(player, id);
              });
        }
      }
    }
  }

  void onPlayerRespawn(Player p) {
    applyReceiveRange(p, globalHidden);
    UUID id = p.getUniqueId();
    Session s = sessions.get(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
    }
  }

  void reset(Player p) {
    UUID id = p.getUniqueId();
    Session s = sessions.remove(id);
    if (s != null) {
      for (UUID u : s.shownIds.keySet()) {
        LocatorBarWaypoint.untrack(p, u);
      }
      s.shownIds.clear();
    }

    applyReceiveRange(p, false);
    if (!SchedulerUtil.isFolia()) WaypointManagerHelper.showPlayer(p);
  }

  void revertAll() {
    globalHidden = false;
    JavaPlugin pl = LocatorBarAPI.getPlugin();
    for (Player p : Bukkit.getOnlinePlayers()) {
      if (pl != null && SchedulerUtil.isFolia()) {
        SchedulerUtil.runOnPlayer(pl, p, this::reset);
      } else {
        reset(p);
      }
    }
  }
}
