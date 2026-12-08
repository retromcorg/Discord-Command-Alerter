package org.garsooon.discordcommandalerter;

import net.dv8tion.jda.api.EmbedBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.awt.Color;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChestShopTransactionListener extends Handler {
    private static final String LOGGER_NAME = "ChestShop";
    private static final Color EMBED_COLOR = new Color(0xF1C40F);

    private static final Pattern TRADE = Pattern.compile(
            "^(?:\\[ChestShop\\] )?(\\S+) (bought|sold) (\\d+) (\\S+) for (\\S+) (?:from|to) (.+?)( \\(website order\\))?$");

    private final DiscordCommandAlerter plugin;
    private Logger logger;

    private final Map<Trade, Integer> pending = new LinkedHashMap<>();
    private boolean flushScheduled;

    public ChestShopTransactionListener(DiscordCommandAlerter plugin) {
        this.plugin = plugin;
    }

    public void register() {
        logger = Logger.getLogger(LOGGER_NAME);
        logger.addHandler(this);
    }

    public void unregister() {
        if (logger != null) {
            logger.removeHandler(this);
            logger = null;
        }
    }

    @Override
    public void publish(LogRecord record) {
        try {
            String message = record.getMessage();
            if (message == null) return;

            Matcher m = TRADE.matcher(message);
            if (!m.matches()) return;

            Trade trade = new Trade(m.group(1), m.group(2).equals("bought"), Integer.parseInt(m.group(3)),
                    m.group(4), m.group(5), m.group(6), m.group(7) != null);

            synchronized (pending) {
                pending.merge(trade, 1, Integer::sum);
                if (flushScheduled) return;
                flushScheduled = true;
            }
            Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, this::flush, 1L);
        } catch (Exception e) {
            synchronized (pending) {
                flushScheduled = false;
            }
            System.out.println("[DiscordCommandAlerter] Could not read a ChestShop log line: " + e);
        }
    }

    @Override
    public void flush() {
        Map<Trade, Integer> batch;
        synchronized (pending) {
            batch = new LinkedHashMap<>(pending);
            pending.clear();
            flushScheduled = false;
        }

        for (Map.Entry<Trade, Integer> entry : batch.entrySet()) {
            try {
                EmbedBuilder embed = new EmbedBuilder()
                        .setTitle("ChestShop Transaction Logger")
                        .setDescription(describe(entry.getKey(), entry.getValue()))
                        .setColor(EMBED_COLOR);

                plugin.sendEmbed(plugin.getChestShopChannelId(), embed);
            } catch (RuntimeException e) {
                System.out.println("[DiscordCommandAlerter] Could not log ChestShop transaction for " + entry.getKey().player() + ": " + e);
            }
        }
    }

    @Override
    public void close() {
        unregister();
    }

    static String describe(Trade trade, int times) {
        Material material = Material.getMaterial(trade.material());
        String item = material == null ? trade.material() : ItemNames.of(material, 0);
        String shop = trade.owner().equalsIgnoreCase("Admin Shop") ? "an admin shop" : "`" + trade.owner() + "`'s shop";

        return "`" + trade.player() + "` " + (trade.buying() ? "bought " : "sold ") + (trade.amount() * times) + "x " + item
                + " for `" + totalPrice(trade.price(), times) + "`" + (trade.buying() ? " from " : " to ") + shop
                + (trade.websiteOrder() ? " (website order)" : "");
    }

    private static String totalPrice(String price, int times) {
        if (times == 1) return price;
        try {
            return new BigDecimal(price).multiply(BigDecimal.valueOf(times)).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return price;
        }
    }

    record Trade(String player, boolean buying, int amount, String material, String price, String owner, boolean websiteOrder) {
    }
}
