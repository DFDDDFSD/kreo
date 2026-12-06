package ru.vanilika.puti;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class VanilikaPuti extends JavaPlugin {
    static final String BRAND = "<gradient:#ffd86f:#ff7eb3><bold>Vanilika</bold></gradient>";
    static final String ADMIN = "vanilikaputi.admin";

    private Rewards rewards;
    private Codes codes;
    private Menus menus;
    private Guide guide;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            rewards = new Rewards(this);
            codes = new Codes(this);
        } catch (Exception e) {
            // повреждённые данные не затираем, а выключаемся
            getLogger().severe("Не читаются data.yml или codes.yml, плагин выключен: " + e.getMessage());
            rewards = null;
            codes = null;
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        guide = new Guide(this);
        menus = new Menus(this);

        getServer().getPluginManager().registerEvents(menus, this);
        getServer().getPluginManager().registerEvents(codes, this);
        getServer().getPluginManager().registerEvents(guide, this);
        register("puti", menus);
        register("free", menus);
        register("donate", guide);
        register("codes", codes);
        getServer().getScheduler().runTaskTimer(this, rewards::tick, 100L, 100L);
    }

    private void register(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) return;
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    @Override
    public void onDisable() {
        if (codes != null) codes.shutdown();
        if (guide != null) guide.shutdown();
        if (menus != null) menus.shutdown();
        if (rewards != null) rewards.save();
    }

    Rewards rewards() { return rewards; }
    Menus menus() { return menus; }
    Guide guide() { return guide; }

    Economy economy() {
        RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
        return provider == null ? null : provider.getProvider();
    }

    // ---------- общие мелочи ----------

    static Component mm(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    static Component plain(String text) {
        return mm(text).decoration(TextDecoration.ITALIC, false);
    }

    static void send(CommandSender to, String text) {
        to.sendMessage(mm(BRAND + " <dark_gray>»</dark_gray> <gray>" + text));
    }

    /** "DIAMOND:3" -> предметы, большие количества делятся на стаки. */
    List<ItemStack> parseItems(List<String> lines) {
        List<ItemStack> result = new ArrayList<>();
        for (String line : lines) {
            String[] part = line.split(":");
            Material material = Material.matchMaterial(part[0].trim());
            if (material == null || !material.isItem()) {
                getLogger().warning("Неизвестный предмет в config.yml: " + line);
                continue;
            }
            int amount = 1;
            if (part.length > 1) {
                try {
                    amount = Integer.parseInt(part[1].trim());
                } catch (NumberFormatException e) {
                    getLogger().warning("Неверное количество: " + line);
                }
            }
            while (amount > 0) {
                int stack = Math.min(amount, material.getMaxStackSize());
                result.add(new ItemStack(material, stack));
                amount -= stack;
            }
        }
        return result;
    }

    static String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    static ItemStack decode(String text) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(text));
    }

    boolean saveYaml(YamlConfiguration yaml, String name) {
        try {
            Files.createDirectories(getDataFolder().toPath());
            File temp = new File(getDataFolder(), name + ".tmp");
            yaml.save(temp);
            Files.move(temp.toPath(), new File(getDataFolder(), name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            getLogger().severe("Не удалось сохранить " + name + ": " + e.getMessage());
            return false;
        }
    }
}
