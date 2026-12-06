package ru.vanilika.puti;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Прогресс игроков и выдача наград. */
final class Rewards {
    record Level(int minutes, long money, List<ItemStack> items) {}

    private final VanilikaPuti plugin;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, float[]> lastLook = new HashMap<>();
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private int saveCounter;

    Rewards(VanilikaPuti plugin) throws IOException, InvalidConfigurationException {
        this.plugin = plugin;
        File file = new File(plugin.getDataFolder(), "data.yml");
        if (file.exists()) data.load(file);
    }

    private static String path(UUID id, String key) {
        return "players." + id + "." + key;
    }

    boolean save() {
        return plugin.saveYaml(data, "data.yml");
    }

    // ---------- время ----------

    /** Раз в 5 секунд. Стоящим AFK время не засчитывается. */
    void tick() {
        long now = System.currentTimeMillis();
        long afk = plugin.getConfig().getInt("afk-seconds", 180) * 1000L;
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Location at = player.getLocation();
            float[] look = {at.getYaw(), at.getPitch()};
            float[] old = lastLook.put(id, look);
            if (old == null || !Arrays.equals(old, look)) lastActive.put(id, now);
            if (now - lastActive.getOrDefault(id, now) > afk) continue;

            int before = seconds(id);
            int after = before + 5;
            data.set(path(id, "seconds"), after);
            for (Level level : levels()) {
                int need = level.minutes() * 60;
                if (before < need && after >= need) {
                    VanilikaPuti.send(player, "<green>Награда за " + level.minutes() + " минут готова! "
                            + "<click:run_command:'/free'><yellow><underlined>Забрать в /free</underlined></yellow></click>");
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                }
            }
        }
        if (++saveCounter >= 12) {
            saveCounter = 0;
            save();
        }
    }

    int seconds(UUID id) {
        return data.getInt(path(id, "seconds"));
    }

    List<Level> levels() {
        List<Level> result = new ArrayList<>();
        for (Map<?, ?> map : plugin.getConfig().getMapList("playtime")) {
            if (!(map.get("minutes") instanceof Number minutes)) continue;
            long money = map.get("money") instanceof Number m ? m.longValue() : 0;
            List<String> items = new ArrayList<>();
            if (map.get("items") instanceof List<?> list) list.forEach(o -> items.add(String.valueOf(o)));
            result.add(new Level(minutes.intValue(), money, plugin.parseItems(items)));
        }
        return result;
    }

    // ---------- выдача ----------

    /** Хватит ли места и есть ли экономика. Ничего не выдаёт. */
    boolean canReceive(Player player, long money, List<ItemStack> items) {
        if (money > 0 && plugin.economy() == null) {
            VanilikaPuti.send(player, "<red>Нет плагина экономики (EssentialsX). Сообщите админу.");
            return false;
        }
        long free = Arrays.stream(player.getInventory().getStorageContents())
                .filter(i -> i == null || i.getType().isAir()).count();
        if (free < items.size()) {
            VanilikaPuti.send(player, "<red>Освободите слоты в инвентаре: нужно " + items.size() + ".");
            return false;
        }
        return true;
    }

    boolean deliver(Player player, long money, List<ItemStack> items) {
        if (money > 0) {
            Economy economy = plugin.economy();
            if (economy == null || !economy.depositPlayer(player, money).transactionSuccess()) {
                VanilikaPuti.send(player, "<red>Не удалось выдать деньги, попробуйте позже.");
                return false;
            }
        }
        for (ItemStack item : items) {
            player.getInventory().addItem(item.clone()).values()
                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        player.saveData();
        return true;
    }

    /** Сначала записываем, что награда забрана, потом выдаём: так её не получить дважды. */
    private boolean claim(Player player, String key, Object value, long money, List<ItemStack> items) {
        if (!canReceive(player, money, items)) return false;
        String path = path(player.getUniqueId(), key);
        Object old = data.get(path);
        data.set(path, value);
        if (!save() || !deliver(player, money, items)) {
            data.set(path, old);
            save();
            return false;
        }
        VanilikaPuti.send(player, "<green>Награда получена" + (money > 0 ? ": <gold>" + money + " монет" : "") + "!");
        return true;
    }

    boolean starterTaken(UUID id) {
        return data.getBoolean(path(id, "starter"));
    }

    void claimStarter(Player player) {
        if (starterTaken(player.getUniqueId())) return;
        claim(player, "starter", true, plugin.getConfig().getLong("starter.money"),
                plugin.parseItems(plugin.getConfig().getStringList("starter.items")));
    }

    boolean levelTaken(UUID id, int minutes) {
        return data.getIntegerList(path(id, "levels")).contains(minutes);
    }

    boolean claimLevel(Player player, Level level) {
        UUID id = player.getUniqueId();
        if (levelTaken(id, level.minutes()) || seconds(id) < level.minutes() * 60) return false;
        List<Integer> taken = new ArrayList<>(data.getIntegerList(path(id, "levels")));
        taken.add(level.minutes());
        return claim(player, "levels", taken, level.money(), level.items());
    }

    private long today() {
        ZoneId zone;
        try {
            zone = ZoneId.of(plugin.getConfig().getString("timezone", "Europe/Moscow"));
        } catch (RuntimeException e) {
            zone = ZoneId.systemDefault();
        }
        return LocalDate.now(zone).toEpochDay();
    }

    boolean dailyReady(UUID id) {
        return data.getLong(path(id, "daily"), -1) != today();
    }

    /** Какой по счёту день подряд будет у следующей награды (1..7, потом снова 1). */
    int nextStreak(UUID id) {
        long last = data.getLong(path(id, "daily"), -1);
        int streak = data.getInt(path(id, "streak"));
        if (last == today()) return streak;
        return last == today() - 1 ? streak % 7 + 1 : 1;
    }

    long dailyMoney(int streak) {
        return plugin.getConfig().getLong("daily.money", 5000)
                + plugin.getConfig().getLong("daily.money-per-streak-day", 1000) * (streak - 1);
    }

    void claimDaily(Player player) {
        UUID id = player.getUniqueId();
        if (!dailyReady(id)) {
            VanilikaPuti.send(player, "Сегодня уже забрано. Приходите завтра!");
            return;
        }
        int streak = nextStreak(id);
        List<ItemStack> items = new ArrayList<>(plugin.parseItems(plugin.getConfig().getStringList("daily.items")));
        if (streak == 7) items.addAll(plugin.parseItems(plugin.getConfig().getStringList("daily.seventh-day-items")));
        int oldStreak = data.getInt(path(id, "streak"));
        data.set(path(id, "streak"), streak);
        if (!claim(player, "daily", today(), dailyMoney(streak), items)) data.set(path(id, "streak"), oldStreak);
        else save();
    }

    boolean seenMenu(UUID id) {
        return data.getBoolean(path(id, "seen"));
    }

    void markSeen(UUID id) {
        data.set(path(id, "seen"), true);
    }
}
