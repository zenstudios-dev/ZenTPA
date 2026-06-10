package me.maybeizen.ZenTPA.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.maybeizen.ZenTPA.ZenTPA;
import me.maybeizen.ZenTPA.config.MessageManager;
import me.maybeizen.ZenTPA.manager.RequestManager;
import me.maybeizen.ZenTPA.model.RequestType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class TpaHereCommand {

    public static void register(Commands commands, ZenTPA plugin) {
        MessageManager messageManager = plugin.getMessageManager();
        RequestManager requestManager = plugin.getRequestManager();

        LiteralCommandNode<CommandSourceStack> node = Commands.literal("tpahere")
                .requires(source -> source.getSender().hasPermission("zentpa.use"))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            if (ctx.getSource().getSender() instanceof Player self) {
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    if (online.equals(self)) continue;
                                    if (online.getName().toLowerCase()
                                            .startsWith(builder.getRemainingLowerCase())) {
                                        builder.suggest(online.getName());
                                    }
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player sender)) {
                                messageManager.send(ctx.getSource().getSender(), "player-only");
                                return Command.SINGLE_SUCCESS;
                            }

                            String targetName = StringArgumentType.getString(ctx, "player");
                            Player target = Bukkit.getPlayerExact(targetName);

                            if (target == null || !target.isOnline()) {
                                messageManager.send(sender, "player-not-found");
                                return Command.SINGLE_SUCCESS;
                            }

                            requestManager.send(sender, target, RequestType.TPA_HERE);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();

        commands.register(node, "Request another player to teleport to you", List.of());
    }
}
