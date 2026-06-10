package me.maybeizen.ZenTPA.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.MessageManager;
import org.bukkit.command.CommandSender;

import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class ZenTPAAdminCommand {

    public static void register(Commands commands, ZenTPA plugin) {
        MessageManager messageManager = plugin.getMessageManager();

        LiteralCommandNode<CommandSourceStack> node = Commands.literal("zentpa")
                .requires(source -> source.getSender().hasPermission("zentpa.admin"))
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            messageManager.send(sender, "config-reloading");
                            plugin.reloadPlugin();
                            messageManager.send(sender, "config-reloaded");
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();

        commands.register(node, "ZenTPA admin commands", List.of());
    }
}
