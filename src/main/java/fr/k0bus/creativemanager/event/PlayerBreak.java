package fr.k0bus.creativemanager.event;

import fr.k0bus.creativemanager.CreativeManager;
import fr.k0bus.creativemanager.log.BlockLog;
import fr.k0bus.creativemanager.settings.Protections;
import fr.k0bus.creativemanager.utils.BlockUtils;
import fr.k0bus.creativemanager.utils.CMUtils;
import fr.k0bus.creativemanager.utils.SearchUtils;
import fr.k0bus.k0buscore.utils.StringUtils;
import java.util.HashMap;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/** Player break block listener. */
public class PlayerBreak implements Listener {
  private final CreativeManager plugin;

  /**
   * Instantiates a new Player break.
   *
   * @param instance the instance.
   */
  public PlayerBreak(CreativeManager instance) {
    plugin = instance;
  }

  /**
   * On block break.
   *
   * @param e the event.
   */
  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void onBreak(BlockBreakEvent e) {
    Player p = e.getPlayer();
    if (!p.getGameMode().equals(GameMode.CREATIVE)) return;
    if (!CreativeManager.getSettings().getProtection(Protections.BUILD)) return;
    if (p.hasPermission("creativemanager.bypass.build")) return;
    if (p.getGameMode() == GameMode.CREATIVE) {
      if (CreativeManager.getSettings().getConfiguration().getBoolean("send-player-messages"))
        CMUtils.sendMessage(p, "permission.build");
      e.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void checkBlacklist(BlockBreakEvent e) {
    Player p = e.getPlayer();
    String blockName = e.getBlock().getType().name().toLowerCase();
    if (!p.getGameMode().equals(GameMode.CREATIVE)) return;
    if (p.hasPermission("creativemanager.bypass.blacklist.break")) return;
    if (p.hasPermission("creativemanager.bypass.blacklist.break." + blockName)) return;
    List<String> blacklist = CreativeManager.getSettings().getBreakBL();
    if ((CreativeManager.getSettings()
                .getConfiguration()
                .getString("list.mode.break")
                .equals("whitelist")
            && !SearchUtils.inList(blacklist, e.getBlock()))
        || (!CreativeManager.getSettings()
                .getConfiguration()
                .getString("list.mode.break")
                .equals("whitelist")
            && SearchUtils.inList(blacklist, e.getBlock()))) {
      HashMap<String, String> replaceMap = new HashMap<>();
      replaceMap.put("{BLOCK}", StringUtils.proper(e.getBlock().getType().name()));
      if (CreativeManager.getSettings().getConfiguration().getBoolean("send-player-messages"))
        CMUtils.sendMessage(p, "blacklist.place", replaceMap);
      e.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void checkLog(BlockBreakEvent e) {
    Player player = e.getPlayer();
    if (player.getGameMode() == GameMode.CREATIVE) return;
    for (Block block : BlockUtils.getBlockStructure(e.getBlock())) {
      BlockLog log = plugin.getDataManager().getBlockFrom(block.getLocation());
      if (log == null || !log.isCreative()) continue;

      if (CreativeManager.getSettings().getProtection(Protections.BREAK)
          && !player.hasPermission("creativemanager.bypass.break-creative")) {
        e.setCancelled(true);
        return;
      }

      if (CreativeManager.getSettings().getProtection(Protections.LOOT)
          && !player.hasPermission("creativemanager.bypass.log")) {
        e.setDropItems(false);
        e.setExpToDrop(0);
      }
      return;
    }
  }

  // Keep the log if another protection plugin cancels the break.
  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void removeBrokenLogs(BlockBreakEvent e) {
    for (Block block : BlockUtils.getBlockStructure(e.getBlock())) {
      if (plugin.getDataManager().getBlockFrom(block.getLocation()) != null) {
        plugin.getDataManager().removeBlock(block.getLocation());
      }
    }
  }
}
