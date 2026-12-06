package ru.vanilika.puti;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.function.Consumer;

/** Меню /puti и /free. */
final class Menus implements Listener, TabExecutor {
    private static final class Menu implements InventoryHolder {
        final Map<Integer, Consumer<Player>> actions = new HashMap<>();
        Inventory inventory;

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private static final int[] LEVEL_SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40,
            41, 42, 43, 10, 11, 12, 13, 14, 15, 16, 46, 47};

    private final VanilikaPuti plugin;

    Menus(VanilikaPuti plugin) {
        this.plugin = plugin;
    }

    private Menu create(int size, String title) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, size, VanilikaPuti.mm(title));
        return menu;
    }

    private ItemStack icon(Material material, String model, boolean glow, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(VanilikaPuti.plain(name));
        meta.lore(Arrays.stream(lore).map(VanilikaPuti::plain).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        if (glow) meta.setEnchantmentGlintOverride(true);
        if (model != null && plugin.getConfig().getBoolean("use-resource-pack", false)) {
            meta.setItemModel(new NamespacedKey("vanilika", model));
        }
        item.setItemMeta(meta);
        return item;
    }

    private void put(Menu menu, int slot, ItemStack item, Consumer<Player> action) {
        menu.inventory.setItem(slot, item);
        if (action != null) menu.actions.put(slot, action);
    }

    private Consumer<Player> run(String command) {
        return player -> {
            player.closeInventory();
            String name = command.split(" ")[0];
            if (Bukkit.getCommandMap().getCommand(name) == null) {
                VanilikaPuti.send(player, "<red>Команда /" + name + " пока не установлена на сервере.");
            } else {
                player.performCommand(command);
            }
        };
    }

    // ---------- /puti ----------

    void openMain(Player player) {
        Menu menu = create(54, "<dark_gray>✦ " + VanilikaPuti.BRAND + " <dark_gray>· Путеводитель");
        ItemStack pane = icon(Material.PINK_STAINED_GLASS_PANE, null, false, " ");
        for (int slot = 0; slot < 54; slot++) {
            if (slot < 9 || slot > 44 || slot % 9 == 0 || slot % 9 == 8) put(menu, slot, pane, null);
        }
        // золотая рамка вокруг доната, чтобы он выделялся
        ItemStack gold = icon(Material.YELLOW_STAINED_GLASS_PANE, null, false, "<gold>★ Донат в центре ★");
        for (int slot : new int[]{12, 13, 14, 21, 23, 30, 31, 32}) put(menu, slot, gold, null);

        put(menu, 22, icon(Material.NETHER_STAR, "donate", true,
                "<gradient:#ffd700:#ff55ff><bold>★ ДОНАТ ★</bold></gradient>",
                "<yellow>Поддержите Vanilika", "<gray>и получите бонусы", "", "<green>▶ Нажмите!"), run("donate"));
        put(menu, 19, icon(Material.CHEST_MINECART, "free", true, "<green><bold>Бесплатные награды",
                "<gray>Набор новичка, ежедневные,", "<gray>награды за время и коды", "<white>До <gold>1 250 000</gold> монет за 1.5 часа",
                "", "<yellow>▶ /free"), run("free"));
        put(menu, 25, icon(Material.BELL, "settlement", false, "<light_purple><bold>Поселения",
                "<gray>Что это и как создать", "", "<yellow>▶ Открыть книгу"), p -> {
            p.closeInventory();
            plugin.guide().openSettlements(p);
        });
        put(menu, 38, icon(Material.WRITABLE_BOOK, "quest", false, "<aqua><bold>Задания",
                "<gray>Квесты с наградами", "", "<yellow>▶ /quest"), run(plugin.getConfig().getString("commands.quest", "quest")));
        put(menu, 42, icon(Material.ENDER_CHEST, "crates", false, "<dark_purple><bold>Кейсы",
                "<gray>Кейсы с призами", "<gray>и бесплатный раз в день", "", "<yellow>▶ /crates"),
                run(plugin.getConfig().getString("commands.crates", "crates")));
        put(menu, 40, icon(Material.BOOK, "info", false, "<yellow><bold>Всё о сервере",
                "<gray>Смерть, сундуки, участки,", "<gray>спавн и команды", "", "<yellow>▶ Открыть книгу"), p -> {
            p.closeInventory();
            plugin.guide().openGuide(p);
        });
        put(menu, 49, icon(Material.RECOVERY_COMPASS, null, false, "<red>Вернуться к месту смерти",
                "<yellow>▶ /vanilresi"), run("vanilresi"));
        player.openInventory(menu.inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
    }

    // ---------- /free ----------

    void openFree(Player player) {
        Rewards rewards = plugin.rewards();
        UUID id = player.getUniqueId();
        Menu menu = create(54, "<dark_gray>✦ " + VanilikaPuti.BRAND + " <dark_gray>· Награды");

        boolean starter = rewards.starterTaken(id);
        put(menu, 2, icon(starter ? Material.GRAY_DYE : Material.BUNDLE, null, !starter, "<green><bold>Набор новичка",
                "<gray>Инструменты, еда, кровать и монеты", starter ? "<red>Уже получен" : "<yellow>▶ Забрать"),
                p -> { rewards.claimStarter(p); openFree(p); });

        boolean daily = rewards.dailyReady(id);
        int streak = rewards.nextStreak(id);
        put(menu, 4, icon(daily ? Material.CLOCK : Material.GRAY_DYE, null, daily, "<gold><bold>Ежедневная награда",
                "<gray>День подряд: <white>" + streak + " из 7", "<gray>Монеты: <gold>" + rewards.dailyMoney(streak),
                "<gray>На 7-й день бонус", daily ? "<yellow>▶ Забрать" : "<red>Приходите завтра"),
                p -> { rewards.claimDaily(p); openFree(p); });

        put(menu, 6, icon(Material.NAME_TAG, null, false, "<light_purple><bold>Секретный код",
                "<gray>Есть код? Нажмите сюда", "<yellow>▶ /codes КОД"), p -> {
            p.closeInventory();
            VanilikaPuti.send(p, "<click:suggest_command:'/codes '><yellow><underlined>Нажмите здесь</underlined></yellow></click> и допишите свой код.");
        });

        int seconds = rewards.seconds(id);
        List<Rewards.Level> levels = rewards.levels();
        for (int i = 0; i < levels.size() && i < LEVEL_SLOTS.length; i++) {
            Rewards.Level level = levels.get(i);
            boolean taken = rewards.levelTaken(id, level.minutes());
            boolean ready = !taken && seconds >= level.minutes() * 60;
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Монеты: <gold>" + level.money());
            for (ItemStack item : level.items()) {
                lore.add("<gray>• <white><lang:" + item.getType().translationKey() + "> x" + item.getAmount());
            }
            lore.add(taken ? "<dark_gray>Получено" : ready ? "<yellow>▶ Забрать"
                    : "<red>Осталось " + ((level.minutes() * 60 - seconds + 59) / 60) + " мин.");
            put(menu, LEVEL_SLOTS[i], icon(taken ? Material.LIME_DYE : ready ? Material.CHEST : Material.GRAY_DYE, null, ready,
                    "<aqua>Уровень " + (i + 1) + " · " + level.minutes() + " минут", lore.toArray(String[]::new)),
                    p -> { if (rewards.claimLevel(p, level)) openFree(p); });
        }

        put(menu, 45, icon(Material.ARROW, null, false, "<gray>← Назад"), this::openMain);
        put(menu, 49, icon(Material.EXPERIENCE_BOTTLE, null, false, "<white>Вы отыграли: <aqua>" + seconds / 60 + " мин."), null);
        put(menu, 53, icon(Material.HOPPER, null, false, "<green>Забрать всё готовое"), p -> {
            for (Rewards.Level level : rewards.levels()) {
                boolean ready = !rewards.levelTaken(id, level.minutes()) && rewards.seconds(id) >= level.minutes() * 60;
                if (ready && !rewards.claimLevel(p, level)) break;
            }
            openFree(p);
        });
        player.openInventory(menu.inventory);
    }

    // ---------- события и команды ----------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getInventory()) return;
        Consumer<Player> action = menu.actions.get(event.getSlot());
        if (action == null) return;
        // на следующем тике и только если это меню ещё открыто (защита от двойных кликов)
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == menu) action.accept(player);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (!event.getPlayer().isSneaking() || !plugin.getConfig().getBoolean("shift-f-opens-menu", true)) return;
        event.setCancelled(true);
        openMain(event.getPlayer());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("puti") && args.length > 0 && args[0].equalsIgnoreCase("reload")
                && sender.hasPermission(VanilikaPuti.ADMIN)) {
            plugin.reloadConfig();
            VanilikaPuti.send(sender, "<green>Настройки перезагружены.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда только для игроков.");
            return true;
        }
        if (command.getName().equals("free")) openFree(player);
        else {
            // подсказка пропадает, только когда игрок сам набрал команду
            plugin.rewards().markSeen(player.getUniqueId());
            plugin.guide().hideBar(player);
            openMain(player);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }

    void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) player.closeInventory();
        }
    }
}
