package org.garsooon.discordcommandalerter;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.config.Configuration;
import org.retromc.discordcore.api.DiscordCoreAPI;
import org.retromc.discordcore.v6.DiscordCorePlugin;

public class DiscordCommandAlerter extends JavaPlugin {
    private static final String PLACEHOLDER_CHANNEL_ID = "CHANNEL_ID_HERE";
    private static final String[] CHANNEL_KEYS = {
            "worldedit-channel-id", "give-channel-id", "register-channel-id",
            "dog-kill-channel-id", "chest-channel-id", "chestshop-channel-id"
    };

    private static DiscordCommandAlerter instance;
    private DiscordCorePlugin discordCore;
    private String worldEditChannelId;
    private String giveChannelId;
    private String registerChannelId;
    private String dogKillChannelId;
    private String chestChannelId;
    private String chestShopChannelId;
    private ChestLogListener chestLog;
    private ChestShopTransactionListener chestShopLog;

    @Override
    public void onEnable() {
        instance = this;
        getDataFolder().mkdirs();

        Configuration config = getConfiguration();
        config.load();

        boolean addedKeys = false;
        for (String key : CHANNEL_KEYS) {
            if (config.getString(key) == null) {
                config.setProperty(key, PLACEHOLDER_CHANNEL_ID);
                addedKeys = true;
            }
        }
        if (addedKeys) config.save();

        worldEditChannelId = config.getString("worldedit-channel-id", PLACEHOLDER_CHANNEL_ID);
        giveChannelId = config.getString("give-channel-id", PLACEHOLDER_CHANNEL_ID);
        registerChannelId = config.getString("register-channel-id", PLACEHOLDER_CHANNEL_ID);
        dogKillChannelId = config.getString("dog-kill-channel-id", PLACEHOLDER_CHANNEL_ID);
        chestChannelId = config.getString("chest-channel-id", PLACEHOLDER_CHANNEL_ID);
        chestShopChannelId = config.getString("chestshop-channel-id", PLACEHOLDER_CHANNEL_ID);

        if (!isChannelSet(chestShopChannelId)) chestShopChannelId = chestChannelId;
        if (!isChannelSet(chestChannelId)) chestChannelId = chestShopChannelId;

        discordCore = (DiscordCorePlugin) Bukkit.getPluginManager().getPlugin("DiscordCore-6");
        if (discordCore == null) {
            System.out.println("[DiscordCommandAlerter] DiscordCore-6 not found, disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        Bukkit.getPluginManager().registerEvents(new WorldEditCommandListener(this), this);
        Bukkit.getPluginManager().registerEvents(new GiveCommandListener(this), this);
        Bukkit.getPluginManager().registerEvents(new RegisterCommandListener(this), this);
        Bukkit.getPluginManager().registerEvents(new DogKillListener(this), this);

        if (isChannelSet(chestChannelId)) {
            chestLog = new ChestLogListener(this);
            Bukkit.getPluginManager().registerEvents(chestLog, this);
            chestLog.start();
            System.out.println("[DiscordCommandAlerter] Chest logging on, posting to channel " + chestChannelId + ".");
        } else {
            System.out.println("[DiscordCommandAlerter] Neither chest-channel-id nor chestshop-channel-id is set, chest logging is off.");
        }

        if (isChannelSet(chestShopChannelId)) {
            chestShopLog = new ChestShopTransactionListener(this);
            chestShopLog.register();
            System.out.println("[DiscordCommandAlerter] ChestShop transaction logging on (reading ChestShop's console lines), posting to channel " + chestShopChannelId + ".");
        } else {
            System.out.println("[DiscordCommandAlerter] Neither chestshop-channel-id nor chest-channel-id is set, ChestShop transaction logging is off.");
        }

        System.out.println("[DiscordCommandAlerter] Enabled.");
    }

    @Override
    public void onDisable() {
        if (chestLog != null) {
            chestLog.stop();
            chestLog = null;
        }
        if (chestShopLog != null) {
            chestShopLog.unregister();
            chestShopLog = null;
        }
        System.out.println("[DiscordCommandAlerter] Disabled.");
    }

    public static DiscordCommandAlerter getInstance() {
        return instance;
    }

    public JDA getJDA() {
        return discordCore.getDiscordBot().getJDA();
    }

    public void sendEmbed(String channelId, EmbedBuilder embed) {
        try {
            DiscordCoreAPI.sendEmbed(Long.parseLong(channelId), embed);
        } catch (NumberFormatException e) {
            System.out.println("[DiscordCommandAlerter] Invalid channel id: " + channelId);
        }
    }

    public static boolean isChannelSet(String channelId) {
        try {
            Long.parseLong(channelId);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public String getWorldEditChannelId() {
        return worldEditChannelId;
    }

    public String getGiveChannelId() {
        return giveChannelId;
    }

    public String getRegisterChannelId() {
        return registerChannelId;
    }

    public String getDogKillChannelId() {
        return dogKillChannelId;
    }

    public String getChestChannelId() {
        return chestChannelId;
    }

    public String getChestShopChannelId() {
        return chestShopChannelId;
    }
}
