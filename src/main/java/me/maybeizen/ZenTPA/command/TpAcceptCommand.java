package me.maybeizen.ZenTPA.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.manager.RequestManager;
import org.bukkit.entity.Player;

import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class TpAcceptCommand {

    public static void register(Commands commands, ZenTPA plugin) {
        MessageManager messageManager = plugin.getMessageManager();
        RequestManager requestManager = plugin.getRequestManager();

        LiteralCommandNode<CommandSourceStack> node = Commands.literal("tpaccept")
                .requires(source -> source.getSender().hasPermission("zentpa.use"))
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player target)) {
                        messageManager.send(ctx.getSource().getSender(), "player-only");
                        return Command.SINGLE_SUCCESS;
                    }
                    requestManager.accept(target, null);
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("player", StringArgumentType.word())
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player target)) {
                                messageManager.send(ctx.getSource().getSender(), "player-only");
                                return Command.SINGLE_SUCCESS;
                            }
                            String senderName = StringArgumentType.getString(ctx, "player");
                            requestManager.accept(target, senderName);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();

        commands.register(node, "Accept a pending TPA request", List.of());
    }
}
