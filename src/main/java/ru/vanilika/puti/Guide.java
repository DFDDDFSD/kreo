package ru.vanilika.puti;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.*;

/** Книги, донат и всё, что зовёт игрока в /puti. */
final class Guide implements Listener, TabExecutor {
    private final VanilikaPuti plugin;
    private final BossBar bar = BossBar.bossBar(
            VanilikaPuti.mm("<yellow><bold>Напишите /puti</bold> <white>- там награды и всё о сервере!"),
            1f, BossBar.Color.PINK, BossBar.Overlay.PROGRESS);

    Guide(VanilikaPuti plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        boolean newbie = !plugin.rewards().seenMenu(player.getUniqueId());
        // позже других плагинов, чтобы наш заголовок не перебили
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.showTitle(Title.title(VanilikaPuti.mm("<gradient:#ffd86f:#ff7eb3><bold>/puti</bold></gradient>"),
                    VanilikaPuti.mm("<white>Напишите это в чат: там бесплатные награды"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(5), Duration.ofSeconds(1))));
            player.sendMessage(VanilikaPuti.mm("<newline>  " + VanilikaPuti.BRAND + "<newline>"
                    + "  <white>Вас ждут <gold>награды до 1 250 000 монет</gold><newline>"
                    + "  <click:run_command:'/puti'><hover:show_text:'Открыть путеводитель'><green><bold>[ ▶ НАЖМИТЕ, ЧТОБЫ ОТКРЫТЬ /puti ]</bold></green></hover></click><newline>"));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            if (!plugin.rewards().seenMenu(player.getUniqueId())) player.showBossBar(bar);
            else if (plugin.rewards().dailyReady(player.getUniqueId())) {
                VanilikaPuti.send(player, "<click:run_command:'/free'><yellow>Ежедневная награда ждёт: <underlined>/free</underlined></yellow></click>");
            }
        }, 60L);

        if (newbie && plugin.getConfig().getBoolean("open-on-first-join", true)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                // не перебиваем чужое открытое окно
                if (player.isOnline() && !player.isDead() && !plugin.rewards().seenMenu(player.getUniqueId())
                        && player.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
                    plugin.menus().openMain(player);
                }
            }, 200L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hideBar(event.getPlayer());
    }

    void hideBar(Player player) {
        player.hideBossBar(bar);
    }

    void shutdown() {
        Bukkit.getOnlinePlayers().forEach(this::hideBar);
    }

    // ---------- книги ----------

    private void open(Player player, List<Component> pages) {
        player.openBook(Book.book(Component.text("Vanilika"), Component.text("Vanilika"), pages));
    }

    private List<Component> pages(String path) {
        List<Component> result = new ArrayList<>();
        for (String page : plugin.getConfig().getStringList(path)) result.add(VanilikaPuti.mm(page));
        return result;
    }

    void openGuide(Player player) {
        List<Component> pages = pages("guide-pages");
        if (!pages.isEmpty()) open(player, pages);
    }

    /** Текст из настроек + настоящие команды установленного плагина поселений. */
    void openSettlements(Player player) {
        List<Component> pages = pages("settlement-pages");
        Plugin settlements = Bukkit.getPluginManager().getPlugin(
                plugin.getConfig().getString("settlement-plugin", "SettlementPlugin"));
        if (settlements != null) {
            settlements.getDescription().getCommands().forEach((name, info) -> {
                Object description = info.get("description");
                Object usage = info.get("usage");
                Component page = Component.text("/" + name).color(net.kyori.adventure.text.format.NamedTextColor.BLUE)
                        .clickEvent(ClickEvent.suggestCommand("/" + name + " "))
                        .append(Component.text("\n\n" + (description == null ? "" : description.toString())
                                + (usage == null ? "" : "\n\n" + usage.toString().replace("<command>", name)))
                                .color(net.kyori.adventure.text.format.NamedTextColor.BLACK));
                pages.add(page);
            });
        }
        if (pages.isEmpty()) {
            VanilikaPuti.send(player, "Информация о поселениях пока не заполнена.");
            return;
        }
        open(player, pages);
    }

    // ---------- донат ----------

    private void openDonate(Player player) {
        String url = plugin.getConfig().getString("donate.url", "");
        if (!url.startsWith("https://") && !url.startsWith("http://") || url.contains("example.com")) {
            VanilikaPuti.send(player, "Донат скоро откроется!");
            return;
        }
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(VanilikaPuti.mm(VanilikaPuti.BRAND + " <gold>· Донат"))
                        .body(List.of(DialogBody.plainMessage(VanilikaPuti.mm(
                                "<yellow>★ Поддержите Vanilika ★<newline><newline><white>Спасибо, что играете с нами!<newline><gray>Нажмите кнопку, чтобы открыть сайт."))))
                        .build())
                .type(DialogType.notice(ActionButton.create(
                        VanilikaPuti.mm("<gradient:#ffd700:#ff55ff><bold>✦ Тык! ✦</bold></gradient>"),
                        VanilikaPuti.mm("<gray>Открыть сайт в браузере"),
                        200,
                        DialogAction.staticAction(ClickEvent.openUrl(url))))));
        player.showDialog(dialog);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) openDonate(player);
        else sender.sendMessage("Команда только для игроков.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
