package me.maybeizen.ZenTPA.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.manager.RequestManager;
import org.bukkit.entity.Player;

import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class TpToggleCommand {

    public static void register(Commands commands, ZenTPA plugin) {
        MessageManager messageManager = plugin.getMessageManager();
        RequestManager requestManager = plugin.getRequestManager();

        LiteralCommandNode<CommandSourceStack> node = Commands.literal("tptoggle")
                .requires(source -> source.getSender().hasPermission("zentpa.use"))
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        messageManager.send(ctx.getSource().getSender(), "player-only");
                        return Command.SINGLE_SUCCESS;
                    }

                    boolean nowAccepting = requestManager.toggle(player);
                    messageManager.send(player, nowAccepting ? "toggle-on" : "toggle-off");
                    return Command.SINGLE_SUCCESS;
                })
                .build();

        commands.register(node, "Toggle whether you accept TPA requests", List.of());
    }
}
