package fr.k0bus.creativemanager.log;

import fr.k0bus.creativemanager.CreativeManager;
import java.io.File;
import java.io.IOException;
import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;

public class DataManager {

  Connection conn;
  final String dbname;
  final HashMap<Location, BlockLog> blockLogHashMap;
  final CreativeManager plugin;

  public DataManager(String dbname, CreativeManager plugin) {
    this.blockLogHashMap = new HashMap<>();
    this.dbname = dbname;
    this.plugin = plugin;
    this.conn = startConnection();
    init();
    load();
  }

  public BlockLog getBlockFrom(Location location) {
    synchronized (blockLogHashMap) {
      return blockLogHashMap.get(location);
    }
  }

  public void moveBlock(Location from, Location to) {
    synchronized (blockLogHashMap) {
      BlockLog blockLog = blockLogHashMap.remove(from);
      if (blockLog == null) return;
      blockLog.setLocation(to);
      blockLogHashMap.put(to, blockLog);
    }
  }

  public void removeBlock(Location location) {
    BlockLog blockLog;
    synchronized (blockLogHashMap) {
      blockLog = blockLogHashMap.remove(location);
    }
    if (blockLog != null)
      Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> delete(blockLog));
  }

  public void addBlock(BlockLog log) {
    synchronized (blockLogHashMap) {
      blockLogHashMap.put(log.getLocation(), log);
    }
  }

  public void saveAsync() {
    Bukkit.getScheduler().runTaskAsynchronously(plugin, this::save);
  }

  public void save() {
    int n = 0;
    // Only copy references under the map lock. Never block game events on SQL.
    List<BlockLog> snapshot;
    synchronized (blockLogHashMap) {
      snapshot = new ArrayList<>(blockLogHashMap.values());
    }
    for (BlockLog log : snapshot) {
      if (log.isSaved()) continue;
      saveAsync(log);
      n++;
    }
    if (n > 0) plugin.getLog().log("&2Log saved to database ! &7[" + n + "]");
  }

  public synchronized void delete(BlockLog log) {
    if (log != null)
      try {
        PreparedStatement ps = conn.prepareStatement("DELETE FROM block_log WHERE uuid=?");
        ps.setString(1, log.getUuid().toString());
        ps.executeUpdate();
        ps.close();
      } catch (SQLException ex) {
        Bukkit.getLogger().log(Level.SEVERE, "Unable to retrieve connection", ex);
      }
  }

  public synchronized void saveAsync(BlockLog log) {
    // Serialize writes with delete so a stale snapshot cannot resurrect a removed block.
    Location location;
    synchronized (blockLogHashMap) {
      location = log.getLocation();
      if (blockLogHashMap.get(location) != log) return;
    }
    if (location.getWorld() == null) {
      delete(log);
      return;
    }
    PreparedStatement ps = null;
    try {
      ps =
          conn.prepareStatement(
              "REPLACE INTO block_log (uuid,world,x,y, z, player) VALUES(?,?,?,?,?,?)");
      ps.setString(1, log.getUuid().toString());
      ps.setString(2, location.getWorld().getName());
      ps.setInt(3, location.getBlockX());
      ps.setInt(4, location.getBlockY());
      ps.setInt(5, location.getBlockZ());
      ps.setString(6, log.getPlayer().getUniqueId().toString());
      ps.executeUpdate();
      synchronized (blockLogHashMap) {
        if (blockLogHashMap.get(location) == log) log.setSaved(true);
      }
    } catch (SQLException ex) {
      Bukkit.getLogger().log(Level.SEVERE, ex.toString());
    } finally {
      try {
        if (ps != null) ps.close();
      } catch (SQLException ex) {
        Bukkit.getLogger().log(Level.SEVERE, ex.toString());
      }
    }
  }

  public Connection startConnection() {
    if (this.conn != null) return this.conn;
    File dataFolder = new File(plugin.getDataFolder(), this.dbname + ".db");
    if (!dataFolder.exists())
      try {
        @SuppressWarnings("unused")
        boolean ignored = dataFolder.createNewFile();
      } catch (IOException e) {
        Bukkit.getLogger().log(Level.SEVERE, "File write error: " + this.dbname + ".db");
      }
    try {
      Class.forName("org.sqlite.JDBC");
      return DriverManager.getConnection("jdbc:sqlite:" + dataFolder);
    } catch (SQLException ex) {
      Bukkit.getLogger().log(Level.SEVERE, "SQLite exception on initialize");
      Bukkit.getLogger().log(Level.SEVERE, ex.toString());
    } catch (ClassNotFoundException ex) {
      Bukkit.getLogger()
          .log(Level.SEVERE, "You need the SQLite JBDC library. Google it. Put it in /lib folder.");
    }
    return null;
  }

  public void init() {
    try {
      this.conn = startConnection();
      Statement s = this.conn.createStatement();
      // Create table if not exist
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS block_log ("
              + "`uuid` text NOT NULL,"
              + "`world` text NOT NULL,"
              + "`x` int NOT NULL,"
              + "`y` int NOT NULL,"
              + "`z` int NOT NULL,"
              + "`player` text NOT NULL,"
              + "PRIMARY KEY(`uuid`));");
      // Update table if exist
      s.close();
    } catch (SQLException e) {
      plugin.getLogger().log(Level.SEVERE, "SQL ERROR", e);
    }
  }

  private void load() {
    try {
      PreparedStatement ps = conn.prepareStatement("SELECT * FROM block_log");
      ResultSet rs = ps.executeQuery();
      while (rs.next()) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(UUID.fromString(rs.getString("player")));
        Location location =
            new Location(
                Bukkit.getWorld(rs.getString("world")),
                rs.getInt("x"),
                rs.getInt("y"),
                rs.getInt("z"));
        UUID uuid = UUID.fromString(rs.getString("uuid"));
        BlockLog loaded = new BlockLog(location, player, uuid);
        loaded.setSaved(true);
        addBlock(loaded);
      }
      ps.close();
      rs.close();
    } catch (SQLException ex) {
      Bukkit.getLogger().log(Level.SEVERE, "Unable to retrieve connection", ex);
    }
  }

  public void load(World world) {
    try {
      PreparedStatement ps =
          conn.prepareStatement("SELECT * FROM block_log WHERE world= '" + world.getName() + "'");
      ResultSet rs = ps.executeQuery();
      while (rs.next()) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(UUID.fromString(rs.getString("player")));
        Location location =
            new Location(
                Bukkit.getWorld(rs.getString("world")),
                rs.getInt("x"),
                rs.getInt("y"),
                rs.getInt("z"));
        UUID uuid = UUID.fromString(rs.getString("uuid"));
        BlockLog loaded = new BlockLog(location, player, uuid);
        loaded.setSaved(true);
        addBlock(loaded);
      }
      ps.close();
      rs.close();
    } catch (SQLException ex) {
      Bukkit.getLogger().log(Level.SEVERE, "Unable to retrieve connection", ex);
    }
  }

  /** Live map. Synchronize on the returned map when accessing it directly. */
  public HashMap<Location, BlockLog> getBlockLogHashMap() {
    return blockLogHashMap;
  }
}
