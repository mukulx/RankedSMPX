package dev.mukulx.rankedsmpx.locator;

import dev.mukulx.rankedsmpx.utils.SchedulerUtil;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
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
    final Set<UUID> shownIds = ConcurrentHashMap.newKeySet();

    Session(UUID holder) {
      this.holder = holder;
    }
  }

  private static LocatorBarManager instance;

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
    try {
      AttributeInstance inst = p.getAttribute(Attribute.WAYPOINT_RECEIVE_RANGE);
      if (inst != null) {
        inst.setBaseValue(hidden ? 0 : inst.getDefaultValue());
      }
    } catch (Throwable ignored) {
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
      WaypointManagerHelper.hidePlayer(p);

      for (UUID u : new HashSet<>(s.shownIds)) {
        LocatorBarWaypoint.untrack(p, u);
      }
      s.shownIds.clear();

      for (Player other : Bukkit.getOnlinePlayers()) {
        if (!other.getUniqueId().equals(id)) {
          LocatorBarWaypoint.untrack(p, other.getUniqueId());
        }
      }
    } else {
      s.mode = Mode.MANAGED;
      s.targets.clear();
      s.range = -1;
      s.shownIds.clear();
      s.allowedIds = Set.of();
      applyReceiveRange(p, true);
      WaypointManagerHelper.showPlayer(p);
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

  void tick(JavaPlugin plugin) {
    if (SchedulerUtil.isFolia() && sessions.values().stream().anyMatch(s -> s.mode == Mode.MANAGED)) {
      for (Player target : Bukkit.getOnlinePlayers()) {
        SchedulerUtil.runOnPlayer(plugin, target, player -> {
          if (player.isValid() && !player.isDead()) {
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
    if (holder == null || !holder.isOnline() || s.mode != Mode.MANAGED) return;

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
        if (!tu.isValid() || tu.isDead()) continue;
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

    for (UUID shown : new HashSet<>(s.shownIds)) {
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

      if (!s.shownIds.contains(targetId)) {
        LocatorBarWaypoint.track(holder, targetId, bx, by, bz);
        s.shownIds.add(targetId);
      } else {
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
    } else {
      setHidden(p, false);
    }
  }

  void onPlayerQuit(Player p) {
    UUID id = p.getUniqueId();
    positions.remove(id);
    Session s = sessions.remove(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
    }
    for (Session otherSession : sessions.values()) {
      if (otherSession.shownIds.remove(id)) {
        Player viewer = Bukkit.getPlayer(otherSession.holder);
        if (viewer != null && viewer.isOnline()) {
          SchedulerUtil.runOnPlayer(LocatorBarAPI.getPlugin(), viewer,
              player -> LocatorBarWaypoint.untrack(player, id));
        }
      }
    }
  }

  void onPlayerWorldChange(Player p) {
    positions.remove(p.getUniqueId());
    UUID id = p.getUniqueId();
    Session s = sessions.get(id);
    if (s != null) {
      s.shownIds.clear();
      s.allowedIds = Set.of();
    }
    for (Session otherSession : sessions.values()) {
      if (otherSession.shownIds.remove(id)) {
        Player viewer = Bukkit.getPlayer(otherSession.holder);
        if (viewer != null && viewer.isOnline()) {
          SchedulerUtil.runOnPlayer(LocatorBarAPI.getPlugin(), viewer,
              player -> LocatorBarWaypoint.untrack(player, id));
        }
      }
    }
  }

  void onPlayerRespawn(Player p) {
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
      for (UUID u : new HashSet<>(s.shownIds)) {
        LocatorBarWaypoint.untrack(p, u);
      }
      s.shownIds.clear();
    }

    for (Player other : Bukkit.getOnlinePlayers()) {
      if (!other.getUniqueId().equals(id)) {
        LocatorBarWaypoint.untrack(p, other.getUniqueId());
      }
    }
    try {
      AttributeInstance inst = p.getAttribute(Attribute.WAYPOINT_RECEIVE_RANGE);
      if (inst != null) inst.setBaseValue(inst.getDefaultValue());
    } catch (Throwable ignored) {
    }
    WaypointManagerHelper.showPlayer(p);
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
    WaypointManagerHelper.showAllPlayers();
  }
}
