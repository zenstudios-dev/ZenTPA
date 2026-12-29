package com.zenstudios.zentpa.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.zenstudios.zenlib.api.ZenLibApi;
import com.zenstudios.zenlib.api.message.MessageBundle;
import com.zenstudios.zenlib.api.message.MessagePlaceholder;
import com.zenstudios.zentpa.api.RequestDirection;
import com.zenstudios.zentpa.api.TeleportRequestView;
import com.zenstudios.zentpa.application.PreferenceService;
import com.zenstudios.zentpa.application.TpaService;
import com.zenstudios.zentpa.config.ZenTpaConfig;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Paper Lifecycle Brigadier command registration for ZenTPA. */
@SuppressWarnings("UnstableApiUsage")
public final class ZenTpaCommands {

  private final Plugin plugin;
  private final ZenLibApi zenLib;
  private final TpaService service;
  private final PreferenceService preferences;
  private final MessageBundle messages;
  private final Supplier<ZenTpaConfig> configSupplier;
  private final RequestGui gui;
  private final Runnable reloadAction;

  public ZenTpaCommands(
      Plugin plugin,
      ZenLibApi zenLib,
      TpaService service,
      PreferenceService preferences,
      MessageBundle messages,
      Supplier<ZenTpaConfig> configSupplier,
      RequestGui gui,
      Runnable reloadAction) {
    this.plugin = plugin;
    this.zenLib = zenLib;
    this.service = service;
    this.preferences = preferences;
    this.messages = messages;
    this.configSupplier = configSupplier;
    this.gui = gui;
    this.reloadAction = reloadAction;
  }

  public void register(Commands commands) {
    registerRequestCommand(
        commands,
        "tpa",
        "zentpa.tpa",
        RequestDirection.TO_TARGET,
        "Request to teleport to a player");
    registerRequestCommand(
        commands,
        "tpahere",
        "zentpa.tpahere",
        RequestDirection.TO_SENDER,
        "Request a player to teleport to you");

    registerTargetAction(
        commands,
        "tpaccept",
        "zentpa.accept",
        "Accept a pending teleport request",
        (player, arg) -> service.acceptRequest(player.getUniqueId(), arg));
    registerTargetAction(
        commands,
        "tpdeny",
        "zentpa.deny",
        "Deny a pending teleport request",
        (player, arg) -> service.denyRequest(player.getUniqueId(), arg));
    registerTargetAction(
        commands,
        "tpcancel",
        "zentpa.cancel",
        "Cancel an outgoing teleport request",
        (player, arg) -> service.cancelRequest(player.getUniqueId(), arg));

    registerSimple(
        commands,
        "tpatoggle",
        List.of("tptoggle"),
        "zentpa.toggle",
        "Toggle incoming teleport requests",
        player -> {
          boolean on = preferences.toggleAccepting(player.getUniqueId());
          messages.send(player, on ? "toggle-on" : "toggle-off");
        });

    registerSimple(
        commands,
        "tpauto",
        List.of(),
        "zentpa.auto",
        "Toggle automatic request acceptance",
        player -> {
          if (!configSupplier.get().allowAutoAccept()) {
            messages.send(player, "auto-accept-disabled");
            return;
          }
          boolean on = preferences.toggleAutoAccept(player.getUniqueId());
          messages.send(player, on ? "auto-accept-on" : "auto-accept-off");
        });

    registerSimple(
        commands,
        "tparequests",
        List.of("tplist"),
        "zentpa.requests",
        "View pending teleport requests",
        player -> {
          if (configSupplier.get().enableGui()) {
            gui.open(player);
          } else {
            showTextList(player);
          }
        });

    registerIgnoreCommand(commands, "tpignore", true);
    registerIgnoreCommand(commands, "tpunignore", false);
    registerAdminCommand(commands);
  }

  private void registerRequestCommand(
      Commands commands, String name, String permission, RequestDirection dir, String desc) {
    LiteralArgumentBuilder<CommandSourceStack> node =
        Commands.literal(name)
            .requires(src -> src.getSender().hasPermission(permission))
            .then(
                Commands.argument("player", StringArgumentType.word())
                    .suggests(this::suggestOnlinePlayers)
                    .executes(ctx ->
                        requirePlayer(
                            ctx.getSource(),
                            sender -> {
                              Player target =
                                  Bukkit.getPlayerExact(
                                      StringArgumentType.getString(ctx, "player"));
                              if (target == null) {
                                messages.send(sender, "player-not-found");
                              } else {
                                service.sendRequest(sender, target, dir);
                              }
                            })));
    commands.register(node.build(), desc, List.of());
  }

  private void registerTargetAction(
      Commands commands,
      String name,
      String permission,
      String desc,
      java.util.function.BiConsumer<Player, String> handler) {
    LiteralArgumentBuilder<CommandSourceStack> node =
        Commands.literal(name)
            .requires(src -> src.getSender().hasPermission(permission))
            .executes(ctx -> requirePlayer(ctx.getSource(), p -> handler.accept(p, null)))
            .then(
                Commands.argument("target", StringArgumentType.word())
                    .suggests(this::suggestOnlinePlayers)
                    .executes(ctx ->
                        requirePlayer(
                            ctx.getSource(),
                            p -> handler.accept(p, StringArgumentType.getString(ctx, "target")))));
    commands.register(node.build(), desc, List.of());
  }

  private void registerSimple(
      Commands commands,
      String name,
      List<String> aliases,
      String permission,
      String desc,
      Consumer<Player> handler) {
    LiteralArgumentBuilder<CommandSourceStack> node =
        Commands.literal(name)
            .requires(src -> src.getSender().hasPermission(permission))
            .executes(ctx -> requirePlayer(ctx.getSource(), handler));
    commands.register(node.build(), desc, aliases);
  }

  private void registerIgnoreCommand(Commands commands, String name, boolean ignore) {
    LiteralArgumentBuilder<CommandSourceStack> node =
        Commands.literal(name)
            .requires(src -> src.getSender().hasPermission("zentpa.ignore"))
            .then(
                Commands.argument("player", StringArgumentType.word())
                    .suggests(this::suggestOnlinePlayers)
                    .executes(ctx ->
                        requirePlayer(
                            ctx.getSource(),
                            player -> {
                              String targetName = StringArgumentType.getString(ctx, "player");
                              Player online = Bukkit.getPlayerExact(targetName);
                              if (online == null) {
                                messages.send(player, "player-not-found");
                                return;
                              }
                              if (online.getUniqueId().equals(player.getUniqueId())) {
                                messages.send(player, "cannot-target-self");
                                return;
                              }
                              boolean changed =
                                  ignore
                                      ? preferences.ignore(
                                          player.getUniqueId(), online.getUniqueId())
                                      : preferences.unignore(
                                          player.getUniqueId(), online.getUniqueId());
                              messages.send(
                                  player,
                                  changed
                                      ? (ignore ? "player-ignored" : "player-unignored")
                                      : (ignore ? "already-ignored" : "not-ignored"),
                                  MessagePlaceholder.unparsed("player", online.getName()));
                            })));
    commands.register(
        node.build(),
        ignore ? "Ignore teleport requests from a player" : "Unignore a player",
        List.of());
  }

  private void registerAdminCommand(Commands commands) {
    LiteralArgumentBuilder<CommandSourceStack> root =
        Commands.literal("zentpa")
            .executes(ctx -> sendHelp(ctx.getSource().getSender()))
            .then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource().getSender())))
            .then(
                Commands.literal("version")
                    .requires(src -> src.getSender().hasPermission("zentpa.admin.version"))
                    .executes(ctx -> {
                      messages.send(
                          ctx.getSource().getSender(),
                          "version-info",
                          MessagePlaceholder.unparsed(
                              "version", plugin.getPluginMeta().getVersion()),
                          MessagePlaceholder.unparsed("zenlib", zenLib.apiVersion().toString()));
                      return Command.SINGLE_SUCCESS;
                    }))
            .then(
                Commands.literal("debug")
                    .requires(src -> src.getSender().hasPermission("zentpa.admin.debug"))
                    .executes(ctx -> {
                      messages.send(
                          ctx.getSource().getSender(),
                          "debug-status",
                          MessagePlaceholder.number("pending", service.totalPendingRequests()),
                          MessagePlaceholder.number("active", service.activeOperationsCount()));
                      return Command.SINGLE_SUCCESS;
                    }))
            .then(
                Commands.literal("reload")
                    .requires(src -> src.getSender().hasPermission("zentpa.admin.reload"))
                    .executes(ctx -> {
                      CommandSender sender = ctx.getSource().getSender();
                      messages.send(sender, "config-reloading");
                      zenLib
                          .scheduler()
                          .runGlobal(
                              plugin,
                              () -> {
                                try {
                                  reloadAction.run();
                                  messages.send(sender, "config-reloaded");
                                } catch (RuntimeException error) {
                                  messages.send(sender, "config-reload-failed");
                                }
                              });
                      return Command.SINGLE_SUCCESS;
                    }));
    commands.register(root.build(), "ZenTPA administration and help", List.of());
  }

  private int sendHelp(CommandSender sender) {
    messages.send(sender, "help-header");
    messages.sendRaw(sender, "help-body");
    return Command.SINGLE_SUCCESS;
  }

  private void showTextList(Player player) {
    List<TeleportRequestView> incoming = service.findIncoming(player.getUniqueId());
    List<TeleportRequestView> outgoing = service.findOutgoing(player.getUniqueId());
    if (incoming.isEmpty() && outgoing.isEmpty()) {
      messages.send(player, "list-empty");
      return;
    }
    messages.send(player, "list-header");
    for (TeleportRequestView req : incoming) {
      messages.sendRaw(
          player,
          req.direction() == RequestDirection.TO_TARGET
              ? "list-entry-incoming"
              : "list-entry-incoming-here",
          MessagePlaceholder.unparsed("sender", req.senderName()),
          MessagePlaceholder.unparsed("id", req.id()));
    }
    for (TeleportRequestView req : outgoing) {
      messages.sendRaw(
          player,
          "list-entry-outgoing",
          MessagePlaceholder.unparsed("target", req.targetName()),
          MessagePlaceholder.unparsed("id", req.id()));
    }
    messages.send(player, "list-footer");
  }

  private int requirePlayer(CommandSourceStack source, Consumer<Player> action) {
    if (source.getSender() instanceof Player player) {
      action.accept(player);
    } else {
      messages.send(source.getSender(), "player-only");
    }
    return Command.SINGLE_SUCCESS;
  }

  private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions>
      suggestOnlinePlayers(
          com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx,
          com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
    String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (online.equals(ctx.getSource().getSender())) {
        continue;
      }
      if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
        builder.suggest(online.getName());
      }
    }
    return builder.buildFuture();
  }
}
