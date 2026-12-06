package ru.vanilika.puti;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Секретные коды: админ создаёт, игрок вводит. */
final class Codes implements Listener, TabExecutor {
    private static final class Editor implements InventoryHolder {
        final String code;
        Inventory inventory;

        Editor(String code) { this.code = code; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private static final List<String> SUBS = List.of("new", "edit", "money", "uses", "cmd", "clearcmd", "delete", "list");

    private final VanilikaPuti plugin;
    private final YamlConfiguration yaml = new YamlConfiguration();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    Codes(VanilikaPuti plugin) throws IOException, InvalidConfigurationException {
        this.plugin = plugin;
        File file = new File(plugin.getDataFolder(), "codes.yml");
        if (file.exists()) yaml.load(file);
    }

    private boolean save() {
        return plugin.saveYaml(yaml, "codes.yml");
    }

    private ConfigurationSection get(String code) {
        return yaml.getConfigurationSection("codes." + code);
    }

    private boolean editing(String code) {
        return Bukkit.getOnlinePlayers().stream().anyMatch(p ->
                p.getOpenInventory().getTopInventory().getHolder() instanceof Editor e && e.code.equals(code));
    }

    // ---------- игрок вводит код ----------

    private void redeem(Player player, String code) {
        long now = System.currentTimeMillis();
        if (now < cooldown.getOrDefault(player.getUniqueId(), 0L)) {
            VanilikaPuti.send(player, "Не так быстро, подождите пару секунд.");
            return;
        }
        cooldown.put(player.getUniqueId(), now + 3000);

        ConfigurationSection section = valid(code) ? get(code) : null;
        if (section == null) {
            VanilikaPuti.send(player, "<red>Такого кода нет.");
            return;
        }
        List<String> used = new ArrayList<>(section.getStringList("used"));
        String id = player.getUniqueId().toString();
        if (used.contains(id)) {
            VanilikaPuti.send(player, "<red>Вы уже использовали этот код.");
            return;
        }
        int max = section.getInt("uses");
        if (max > 0 && used.size() >= max) {
            VanilikaPuti.send(player, "<red>Код закончился.");
            return;
        }
        long money = section.getLong("money");
        List<String> commands = section.getStringList("commands");
        List<ItemStack> items = section.getStringList("items").stream().map(VanilikaPuti::decode).toList();
        if (editing(code) || (money <= 0 && items.isEmpty() && commands.isEmpty())) {
            VanilikaPuti.send(player, "Этот код ещё настраивается.");
            return;
        }
        if (!plugin.rewards().canReceive(player, money, items)) return;

        // сначала отмечаем использование, потом выдаём
        used.add(id);
        section.set("used", used);
        if (!save() || !plugin.rewards().deliver(player, money, items)) {
            used.remove(id);
            section.set("used", used);
            save();
            return;
        }
        for (String line : commands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line.replace("%player%", player.getName()));
        }
        VanilikaPuti.send(player, "<green>Код принят! Награда выдана" + (money > 0 ? " (<gold>" + money + " монет</gold>)" : "") + ".");
    }

    /** Только буквы, цифры, _ и -: точка сломала бы файл. */
    private static boolean valid(String code) {
        return code.matches("[\\p{L}\\p{N}_-]{3,32}");
    }

    // ---------- команда ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission(VanilikaPuti.ADMIN);
        if (args.length == 0) {
            VanilikaPuti.send(sender, "Введите: /codes КОД");
            if (admin) {
                VanilikaPuti.send(sender, "Админ: /codes new КОД, edit КОД, money КОД СУММА, uses КОД ЧИСЛО");
                VanilikaPuti.send(sender, "/codes cmd КОД команда %player%, clearcmd КОД, delete КОД, list");
            }
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!admin || !SUBS.contains(sub)) {
            if (sender instanceof Player player) redeem(player, sub);
            return true;
        }
        if (sub.equals("list")) {
            ConfigurationSection all = yaml.getConfigurationSection("codes");
            if (all == null || all.getKeys(false).isEmpty()) VanilikaPuti.send(sender, "Кодов пока нет.");
            else for (String code : all.getKeys(false)) {
                ConfigurationSection s = get(code);
                VanilikaPuti.send(sender, "<white>" + code + "</white>: " + s.getLong("money") + " монет, предметов "
                        + s.getStringList("items").size() + ", команд " + s.getStringList("commands").size()
                        + ", использован " + s.getStringList("used").size() + "/" + (s.getInt("uses") == 0 ? "∞" : s.getInt("uses")));
            }
            return true;
        }
        if (args.length < 2) {
            VanilikaPuti.send(sender, "<red>Укажите код.");
            return true;
        }
        String code = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("new")) {
            if (!valid(code) || SUBS.contains(code) || get(code) != null) {
                VanilikaPuti.send(sender, "<red>Нужен новый код: 3-32 буквы или цифры.");
                return true;
            }
            yaml.createSection("codes." + code).set("uses", 0);
            save();
            VanilikaPuti.send(sender, "<green>Код создан. Положите награду в окно, деньги: /codes money " + code + " 50000");
            if (sender instanceof Player player) openEditor(player, code);
            return true;
        }
        ConfigurationSection section = valid(code) ? get(code) : null;
        if (section == null) {
            VanilikaPuti.send(sender, "<red>Такого кода нет.");
            return true;
        }
        switch (sub) {
            case "edit" -> {
                if (sender instanceof Player player) openEditor(player, code);
                return true;
            }
            case "money", "uses" -> {
                long value;
                try {
                    value = args.length > 2 ? Long.parseLong(args[2]) : -1;
                } catch (NumberFormatException e) {
                    value = -1;
                }
                if (value < 0 || value > 1_000_000_000L) {
                    VanilikaPuti.send(sender, "<red>Укажите число от 0.");
                    return true;
                }
                section.set(sub, value);
            }
            case "cmd" -> {
                if (args.length < 3) {
                    VanilikaPuti.send(sender, "<red>Пример: /codes cmd " + code + " crates give %player% resursik 1");
                    return true;
                }
                List<String> commands = new ArrayList<>(section.getStringList("commands"));
                String line = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                commands.add(line.startsWith("/") ? line.substring(1) : line);
                section.set("commands", commands);
            }
            case "clearcmd" -> section.set("commands", null);
            case "delete" -> yaml.set("codes." + code, null);
            default -> { }
        }
        save();
        VanilikaPuti.send(sender, "<green>Готово.");
        return true;
    }

    // ---------- окно с предметами ----------

    private void openEditor(Player player, String code) {
        if (editing(code)) {
            VanilikaPuti.send(player, "<red>Этот код уже редактируют.");
            return;
        }
        Editor editor = new Editor(code);
        editor.inventory = Bukkit.createInventory(editor, 36, VanilikaPuti.mm("<dark_gray>Награда кода " + code));
        List<String> items = get(code).getStringList("items");
        for (int i = 0; i < items.size() && i < 36; i++) editor.inventory.setItem(i, VanilikaPuti.decode(items.get(i)));
        player.openInventory(editor.inventory);
    }

    private void store(Editor editor) {
        ConfigurationSection section = get(editor.code);
        if (section == null) return;
        List<String> items = new ArrayList<>();
        for (ItemStack item : editor.inventory.getContents()) {
            if (item != null && !item.getType().isAir()) items.add(VanilikaPuti.encode(item));
        }
        section.set("items", items);
        save();
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Editor editor)) return;
        store(editor);
        VanilikaPuti.send(event.getPlayer(), "<green>Награда кода сохранена.");
    }

    void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Editor editor) {
                store(editor);
                player.closeInventory();
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        // игрокам коды не подсказываем
        if (!sender.hasPermission(VanilikaPuti.ADMIN)) return List.of();
        if (args.length == 1) return SUBS.stream().filter(s -> s.startsWith(args[0])).toList();
        ConfigurationSection all = yaml.getConfigurationSection("codes");
        if (args.length == 2 && all != null) return all.getKeys(false).stream().filter(s -> s.startsWith(args[1])).toList();
        return List.of();
    }
}
