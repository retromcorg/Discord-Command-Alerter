package org.garsooon.discordcommandalerter;

import net.dv8tion.jda.api.EmbedBuilder;
import net.minecraft.server.Container;
import net.minecraft.server.EntityPlayer;
import net.minecraft.server.IInventory;
import net.minecraft.server.InventoryLargeChest;
import net.minecraft.server.ItemStack;
import net.minecraft.server.Slot;
import net.minecraft.server.TileEntity;
import net.minecraft.server.TileEntityChest;
import net.minecraft.server.TileEntityDispenser;
import net.minecraft.server.TileEntityFurnace;
import net.minecraft.server.TileEntityRecordPlayer;
import net.minecraft.server.World;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public class ChestLogListener implements Listener, Runnable {
    private static final Color EMBED_COLOR = new Color(0x8E44AD);

    private static final long POLL_TICKS = 2L;
    private static final long CLICK_MEMORY_MS = 5000L;

    private static final int MAX_LINES_PER_KIND = 20;

    private final DiscordCommandAlerter plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Click> lastClicks = new HashMap<>();
    private int taskId = -1;

    public ChestLogListener(DiscordCommandAlerter plugin) {
        this.plugin = plugin;
    }

    public void start() {
        taskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this, POLL_TICKS, POLL_TICKS);
    }

    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
        for (Session session : new ArrayList<>(sessions.values())) {
            report(session);
        }
        sessions.clear();
        lastClicks.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        lastClicks.put(event.getPlayer().getUniqueId(),
                new Click(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), System.currentTimeMillis()));

        if (block.getType() == Material.JUKEBOX && !event.isCancelled()) {
            watchJukebox(event.getPlayer().getName(), block);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastClicks.remove(id);

        Session session = sessions.remove(id);
        if (session != null) report(session);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmelt(FurnaceSmeltEvent event) {
        if (sessions.isEmpty()) return;

        org.bukkit.inventory.ItemStack source = event.getSource();
        org.bukkit.inventory.ItemStack result = event.getResult();
        adjust(event.getFurnace(), Key.of(source.getTypeId(), source.getDurability()), -1);
        adjust(event.getFurnace(), Key.of(result.getTypeId(), result.getDurability()), result.getAmount());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(FurnaceBurnEvent event) {
        // the server only takes the fuel when the furnace really lights
        if (sessions.isEmpty() || !event.isBurning() || event.getBurnTime() <= 0) return;

        org.bukkit.inventory.ItemStack fuel = event.getFuel();
        adjust(event.getFurnace(), Key.of(fuel.getTypeId(), fuel.getDurability()), -1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (sessions.isEmpty()) return;

        org.bukkit.inventory.ItemStack item = event.getItem();
        adjust(event.getBlock(), Key.of(item.getTypeId(), item.getDurability()), -1);
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!(player instanceof CraftPlayer)) continue;
            UUID id = player.getUniqueId();
            IInventory open = openContainer(((CraftPlayer) player).getHandle());
            Session session = sessions.get(id);

            if (session != null && session.chest() == open) continue;

            if (session != null) {
                sessions.remove(id);
                report(session);
            }
            if (open != null) {
                sessions.put(id, new Session(player.getName(), open, snapshot(open), position(player)));
            }
        }
    }

    private static IInventory openContainer(EntityPlayer handle) {
        Container container = handle.activeContainer;
        if (container == handle.defaultContainer) return null;

        for (Slot slot : container.e) {
            if (slot.inventory == handle.inventory) continue;
            return isWatched(slot.inventory) ? slot.inventory : null;
        }
        return null;
    }

    private static boolean isWatched(IInventory inventory) {
        return inventory instanceof TileEntityChest
                || inventory instanceof InventoryLargeChest
                || inventory instanceof TileEntityDispenser
                || inventory instanceof TileEntityFurnace;
    }

    private static String kind(IInventory inventory) {
        if (inventory instanceof TileEntityFurnace) return "furnace";
        if (inventory instanceof TileEntityDispenser) return "dispenser";
        return inventory.getSize() > 27 ? "double chest" : "chest";
    }

    private String position(Player player) {
        Click click = lastClicks.get(player.getUniqueId());
        if (click != null && System.currentTimeMillis() - click.time() <= CLICK_MEMORY_MS) {
            return at(click.world(), click.x(), click.y(), click.z());
        }
        Location location = player.getLocation();
        return at(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    private static String at(String world, int x, int y, int z) {
        return world + " `/tppos " + x + " " + y + " " + z + "`";
    }

    private static Map<Key, Integer> snapshot(IInventory inventory) {
        Map<Key, Integer> counts = new HashMap<>();
        for (ItemStack stack : inventory.getContents()) {
            if (stack == null || stack.count <= 0) continue;
            counts.merge(Key.of(stack.id, stack.damage), stack.count, Integer::sum);
        }
        return counts;
    }

    private void adjust(Block block, Key key, int delta) {
        adjustAt(((CraftWorld) block.getWorld()).getHandle(), block.getX(), block.getY(), block.getZ(), key, delta);
    }

    private void adjustAt(World world, int x, int y, int z, Key key, int delta) {
        for (Session session : sessions.values()) {
            if (session.chest() instanceof TileEntity tile && tile.world == world && tile.x == x && tile.y == y && tile.z == z) {
                session.before().merge(key, delta, Integer::sum);
            }
        }
    }

    private void report(Session session) {
        String desc = describe(session, snapshot(session.chest()));
        if (desc != null) post(session.player(), desc);
    }

    private void post(String player, String desc) {
        try {
            EmbedBuilder embed = new EmbedBuilder()
                    .setTitle("Chest Logger")
                    .setDescription(desc)
                    .setColor(EMBED_COLOR);

            plugin.sendEmbed(plugin.getChestChannelId(), embed);
        } catch (RuntimeException e) {
            System.out.println("[DiscordCommandAlerter] Could not log container change for " + player + ": " + e);
        }
    }

    private static String describe(Session session, Map<Key, Integer> after) {
        Set<Key> keys = new LinkedHashSet<>(session.before().keySet());
        keys.addAll(after.keySet());

        Map<String, Integer> added = new TreeMap<>();
        Map<String, Integer> removed = new TreeMap<>();
        for (Key key : keys) {
            int change = after.getOrDefault(key, 0) - session.before().getOrDefault(key, 0);
            if (change > 0) added.put(key.displayName(), change);
            else if (change < 0) removed.put(key.displayName(), -change);
        }
        if (added.isEmpty() && removed.isEmpty()) return null;

        return render(session.player(), kind(session.chest()), session.position(), added, removed);
    }

    private static String render(String player, String kind, String position, Map<String, Integer> added, Map<String, Integer> removed) {
        StringBuilder desc = new StringBuilder()
                .append('`').append(player).append("` changed the contents of a ").append(kind)
                .append("\nPosition: ").append(position)
                .append("\n```diff");
        appendLines(desc, "+ ", added);
        appendLines(desc, "- ", removed);
        return desc.append("\n```").toString();
    }

    private static void appendLines(StringBuilder desc, String sign, Map<String, Integer> changes) {
        int shown = 0;
        for (Map.Entry<String, Integer> change : changes.entrySet()) {
            if (shown == MAX_LINES_PER_KIND) break;
            desc.append('\n').append(sign).append(change.getValue()).append("x ").append(change.getKey());
            shown++;
        }
        if (changes.size() > shown) {
            desc.append("\n... and ").append(changes.size() - shown).append(" more");
        }
    }

    private void watchJukebox(String player, Block block) {
        int dataBefore = block.getData(); // 0 when empty
        int recordBefore = jukeboxRecord(block);

        Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> {
            int dataAfter = block.getData();
            if (dataBefore == 0 && dataAfter != 0) {
                reportJukebox(player, block, jukeboxRecord(block), true);
            } else if (dataBefore != 0 && dataAfter == 0) {
                reportJukebox(player, block, recordBefore, false);
            }
        }, 1L);
    }

    private static int jukeboxRecord(Block block) {
        TileEntity tile = ((CraftWorld) block.getWorld()).getHandle().getTileEntity(block.getX(), block.getY(), block.getZ());
        return tile instanceof TileEntityRecordPlayer ? ((TileEntityRecordPlayer) tile).a : 0;
    }

    private void reportJukebox(String player, Block block, int recordId, boolean inserted) {
        Material record = Material.getMaterial(recordId);
        Map<String, Integer> record1 = new TreeMap<>();
        record1.put(record == null ? ItemNames.unknown(recordId) : ItemNames.of(record, 0), 1);

        Map<String, Integer> none = new TreeMap<>();
        String position = at(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        post(player, render(player, "jukebox", position, inserted ? record1 : none, inserted ? none : record1));
    }

    private record Session(String player, IInventory chest, Map<Key, Integer> before, String position) {
    }

    private record Click(String world, int x, int y, int z, long time) {
    }

    private record Key(int id, int data) {
        static Key of(int id, int damage) {
            Material material = Material.getMaterial(id);
            boolean wearable = material != null && material.getMaxDurability() > 0;
            return new Key(id, wearable ? 0 : damage);
        }

        String displayName() {
            Material material = Material.getMaterial(id);
            return material == null ? ItemNames.unknown(id) : ItemNames.of(material, data);
        }
    }
}
