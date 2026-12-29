package me.maybeizen.zentpa.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import me.maybeizen.zentpa.application.RequestService;
import me.maybeizen.zentpa.application.port.PlayerGateway.PlayerRef;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import me.maybeizen.zentpa.domain.RequestType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

@SuppressWarnings("UnstableApiUsage")
public final class CommandRegistrar {
  private final RequestService requests;
  private final PaperPresentation messages;
  private final TaskScheduler scheduler;
  private final Runnable reload;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Logger logger;

  public CommandRegistrar(
      RequestService requests,
      PaperPresentation messages,
      TaskScheduler scheduler,
      Runnable reload,
      Logger logger) {
    this.requests = requests;
    this.messages = messages;
    this.scheduler = scheduler;
    this.reload = reload;
    this.logger = logger;
  }

  public void register(Commands commands) {
    requestCommand(commands, "tpa", RequestType.TPA);
    requestCommand(commands, "tpahere", RequestType.TPA_HERE);
    responseCommand(commands, "tpaccept", requests::accept);
    responseCommand(commands, "tpdeny", requests::deny);
    register(
        commands,
        base("tpcancel").executes(context -> player(context.getSource(), requests::cancel)),
        "Cancel your outgoing TPA request");
    register(
        commands,
        base("tplist").executes(context -> player(context.getSource(), requests::list)),
        "List your pending TPA requests");
    register(
        commands,
        base("tptoggle")
            .executes(
                context ->
                    player(
                        context.getSource(),
                        player ->
                            messages.message(
                                player.id(),
                                requests.toggle(player) ? "toggle-on" : "toggle-off"))),
        "Toggle incoming requests");
    register(
        commands,
        Commands.literal("zentpa")
            .requires(source -> source.getSender().hasPermission("zentpa.admin"))
            .then(
                Commands.literal("reload")
                    .executes(
                        context -> {
                          var sender = context.getSource().getSender();
                          messages.send(sender, "config-reloading");
                          scheduler.global(
                              () -> {
                                try {
                                  reload.run();
                                  messages.send(sender, "config-reloaded");
                                } catch (RuntimeException e) {
                                  logger.log(Level.WARNING, "Configuration reload failed", e);
                                  messages.send(sender, "config-reload-failed");
                                }
                              });
                          return Command.SINGLE_SUCCESS;
                        })),
        "ZenTPA admin commands");
  }

  private LiteralArgumentBuilder<CommandSourceStack> base(String name) {
    return Commands.literal(name)
        .requires(source -> source.getSender().hasPermission("zentpa.use"));
  }

  private int player(CommandSourceStack source, Consumer<PlayerRef> action) {
    if (source.getSender() instanceof Player player) action.accept(PaperPlayers.reference(player));
    else messages.send(source.getSender(), "player-only");
    return Command.SINGLE_SUCCESS;
  }

  private void responseCommand(
      Commands commands, String name, BiConsumer<PlayerRef, String> action) {
    register(
        commands,
        base(name)
            .executes(
                context -> player(context.getSource(), current -> action.accept(current, null)))
            .then(
                Commands.argument("player", StringArgumentType.word())
                    .executes(
                        context ->
                            player(
                                context.getSource(),
                                current ->
                                    action.accept(
                                        current,
                                        StringArgumentType.getString(context, "player"))))),
        "Respond to a teleport request");
  }

  private void requestCommand(Commands commands, String name, RequestType type) {
    register(
        commands,
        base(name)
            .then(
                Commands.argument("player", StringArgumentType.word())
                    .suggests(
                        (context, builder) -> {
                          for (Player online : Bukkit.getOnlinePlayers()) {
                            if (online.equals(context.getSource().getSender())) continue;
                            if (online
                                .getName()
                                .toLowerCase(Locale.ROOT)
                                .startsWith(builder.getRemainingLowerCase()))
                              builder.suggest(online.getName());
                          }
                          return builder.buildFuture();
                        })
                    .executes(
                        context ->
                            player(
                                context.getSource(),
                                sender -> {
                                  Player target =
                                      Bukkit.getPlayerExact(
                                          StringArgumentType.getString(context, "player"));
                                  if (target == null)
                                    messages.message(sender.id(), "player-not-found");
                                  else requests.send(sender, PaperPlayers.reference(target), type);
                                }))),
        "Send a teleport request");
  }

  private void register(
      Commands commands, LiteralArgumentBuilder<CommandSourceStack> builder, String description) {
    commands.register(builder.build(), description, List.of());
  }
}
